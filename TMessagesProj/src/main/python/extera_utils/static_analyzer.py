"""Open-source static security analyzer for MoltenGram plugins.

Scans single .plugin/.py files and .elyx/.eaf/.zip archives using Python's AST,
embedded-DEX string/symbol inspection, and obfuscation heuristics to produce a
structured severity report (info / caution / danger / critical) with categories,
localized titles & descriptions, and file/line evidence.
"""

from __future__ import annotations

import ast
import json
import os
import re
import zipfile
from typing import Any, Dict, List, Optional, Tuple

from extera_utils import capability_scan

SEVERITY_NONE = -1
SEVERITY_INFO = 0
SEVERITY_CAUTION = 1
SEVERITY_DANGER = 2
SEVERITY_CRITICAL = 3

_ARCHIVE_EXTS = (".elyx", ".eaf", ".zip")
_MAX_EVIDENCE_PER_RULE = 6
_MAX_EXCERPT_LEN = 120
_MAX_MEMBER_BYTES = 16 * 1024 * 1024
_MAX_ARCHIVE_BYTES = 48 * 1024 * 1024

_SENSITIVE_SECURITY_TOKENS = (
    "TL_account_deleteAccount",
    "TL_account_resetAuthorization",
    "TL_auth_resetAuthorizations",
    "TL_account_updatePasswordSettings",
    "TL_account_changePhone",
    "TL_account_setAccountTTL",
    "TL_auth_exportLoginToken",
    "TL_auth_acceptLoginToken",
    "TL_auth_logOut",
)

_SENSITIVE_PAYMENT_TOKENS = (
    "TL_payments_sendStarsForm",
    "TL_payments_transferStarGift",
    "TL_payments_convertStarGift",
    "TL_payments_upgradeStarGift",
    "TL_payments_buyGiftUpgrade",
    "TL_payments_refundStarsCharge",
    "TL_payments_sendPaymentForm",
)

_LOGIN_CODE_RE = re.compile(r"\b777000\b|login[_\s]?code|auth[_\s]?code", re.IGNORECASE)
_SESSION_PATH_RE = re.compile(r"tgnet\.dat|cache4\.db|shared_prefs|userconfing|mainconfig", re.IGNORECASE)
_APK_INSTALL_RE = re.compile(
    r"ACTION_INSTALL_PACKAGE|PackageInstaller|REQUEST_INSTALL_PACKAGES|application/vnd\.android\.package-archive",
    re.IGNORECASE,
)
_APP_TAMPER_RE = re.compile(
    r"PluginsController|PluginsEngine|PluginManager|PythonPluginsEngine|DexPathList|dexElements|"
    r"PluginPermissions|PluginTrustLevel|PluginSinkGate|SignedGrantPreferences|PluginGrantStore|"
    r"WalletPluginFreeze|dev_server",
)
_SHELL_EXEC_RE = re.compile(
    r"Runtime\.getRuntime|ProcessBuilder|Os\.execve?|subprocess\.(Popen|run|call|check_output|check_call)|"
    r"os\.(system|popen|execv|execve|execl|execle|spawnv|spawnl)",
)
_ROOT_SHIZUKU_RE = re.compile(
    r"ShizukuController|ShizukuConfig|rikka\.shizuku|moe\.shizuku|"
    r"/dev/block|/dev/mtd|by-name/(xbl|abl|boot)|/system/x?bin/su|/data/adb/|\bsu\s+-c\b|\bdd\s+if=",
    re.IGNORECASE,
)
_JAVA_NET_RE = re.compile(
    r"java\.net\.(URL|Socket|HttpURLConnection|DatagramSocket|ServerSocket)|"
    r"okhttp3\.|OkHttpClient|HttpURLConnection|javax\.net\.ssl|SocketChannel",
)
_REFLECTION_RE = re.compile(
    r"setAccessible\s*\(\s*True\s*\)|getDeclaredField|getDeclaredMethod",
)
_CLIPBOARD_RE = re.compile(r"ClipboardManager|getPrimaryClip|CLIPBOARD_SERVICE")
_PERSONAL_DATA_RE = re.compile(
    r"ContactsContract|ContactsController|get_contacts_controller|LocationManager|getLastKnownLocation|"
    r"Settings\$Secure|Settings\.Secure|ANDROID_ID|TelephonyManager|AccountManager|ContentResolver",
)
_NOTIF_RE = re.compile(
    r"NotificationListenerService|NotificationManager|StatusBarNotification|NotificationCompat|"
    r"NotificationsController|ActiveNotifications|getActiveNotifications",
)
_BACKGROUND_RE = re.compile(
    r"BroadcastReceiver|registerReceiver|JobScheduler|WorkManager|AlarmManager|"
    r"ForegroundService|MediaSession|MediaBrowserService|IntentFilter",
)
_OTHER_APPS_RE = re.compile(
    r"PackageManager|getLaunchIntentForPackage|queryIntentActivities|startActivity|sendBroadcast|"
    r"IntentsManager|ACTION_VIEW|ACTION_SEND|AudioManager|MediaController",
)
_FILE_IO_RE = re.compile(
    r"FileInputStream|FileOutputStream|FileWriter|FileReader|RandomAccessFile|Environment\.getExternalStorage",
)
_PACKED_RE = re.compile(
    r"base64\.b64decode|zlib\.decompress|gzip\.decompress|lzma\.decompress|bz2\.decompress|"
    r"marshal\.loads|pickle\.loads|codecs\.decode|bytes\.fromhex",
)
_URL_RE = re.compile(r"https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]+")
_DEX_LOAD_RE = re.compile(r"DexClassLoader|InMemoryDexClassLoader|PathClassLoader|defineClass|System\.loadLibrary|System\.load\b")

_NETWORK_MODULES = {
    "requests", "urllib", "urllib3", "http", "httpx", "aiohttp", "socket", "ssl", "websockets",
}
_SHELL_MODULES = {"subprocess", "pty"}
_NATIVE_MODULES = {"ctypes", "_ctypes", "cffi"}
_HOOK_NAMES = {
    "hook_method", "hook_all_methods", "hook_all_constructors", "XposedBridge",
    "java_subclass", "generate_proxy_class", "joverride", "unhook_method",
}
_SEND_MSG_NAMES = {
    "send_message", "sendMessage", "forwardMessages", "send_request",
}
_READ_MSG_NAMES = {
    "get_messages_controller", "MessagesController", "getMessages", "loadMessages",
}
_INTENT_NAMES = {
    "Intent", "startActivity", "sendBroadcast", "IntentsManager",
}
_BG_MODULES = {"threading", "concurrent", "asyncio", "sched"}
_EXEC_NAMES = {"exec", "eval", "compile", "__import__", "import_module"}

# rule_id -> (severity, category, title_ru, desc_ru, title_en, desc_en)
_RULE_META: Dict[str, Tuple[int, str, str, str, str, str]] = {
    "account_security": (
        SEVERITY_CRITICAL,
        "security",
        "Безопасность аккаунта",
        "Меняет пароль, телефон или активные сессии",
        "Account security",
        "Modifies password, phone number, or active sessions",
    ),
    "stars_and_gifts": (
        SEVERITY_CRITICAL,
        "payments",
        "Звёзды и подарки",
        "Может тратить звёзды или передавать подарки",
        "Stars and gifts",
        "Can spend Telegram Stars or transfer gifts",
    ),
    "login_codes": (
        SEVERITY_CRITICAL,
        "security",
        "Коды входа",
        "Ищет коды подтверждения Telegram (777000)",
        "Login codes",
        "Looks for Telegram login verification codes",
    ),
    "session_exfil": (
        SEVERITY_CRITICAL,
        "security",
        "Утечка данных сессии",
        "Читает файлы сессии и имеет доступ к сети",
        "Session data access",
        "Reads session storage alongside network access",
    ),
    "remote_exec": (
        SEVERITY_CRITICAL,
        "code",
        "Выполнение кода из сети",
        "Запускает динамический код при наличии сети",
        "Remote code execution",
        "Executes dynamic code with network access",
    ),
    "shell_exec": (
        SEVERITY_CRITICAL,
        "code",
        "Запуск системных команд",
        "Запускает внешние процессы или shell-команды",
        "Shell command execution",
        "Spawns external processes or shell commands",
    ),
    "root_shizuku": (
        SEVERITY_CRITICAL,
        "security",
        "Доступ к Root / Shizuku",
        "Обращается к Shizuku, su или системным блочным разделам",
        "Root / Shizuku access",
        "Attempts to access Shizuku, su, or raw system block partitions",
    ),
    "native_ffi": (
        SEVERITY_DANGER,
        "code",
        "Нативный код (FFI)",
        "Загружает нативные библиотеки через ctypes или cffi",
        "Native FFI access",
        "Loads native libraries via ctypes or cffi",
    ),
    "app_tampering": (
        SEVERITY_DANGER,
        "app",
        "Вмешательство в приложение",
        "Меняет работу приложения или других плагинов",
        "App tampering",
        "Modifies the app or other plugins",
    ),
    "install_apk": (
        SEVERITY_DANGER,
        "device",
        "Установка приложений",
        "Может устанавливать другие приложения",
        "App installation",
        "Can install other applications",
    ),
    "clipboard_network": (
        SEVERITY_DANGER,
        "device",
        "Буфер обмена и сеть",
        "Читает буфер обмена при наличии доступа к сети",
        "Clipboard with network",
        "Reads clipboard alongside network access",
    ),
    "messages_network": (
        SEVERITY_DANGER,
        "messages",
        "Сообщения и сеть",
        "Читает переписки при наличии доступа к сети",
        "Messages with network",
        "Reads messages alongside external network access",
    ),
    "mass_send": (
        SEVERITY_DANGER,
        "messages",
        "Массовая отправка",
        "Отправляет или пересылает сообщения в цикле",
        "Mass messaging",
        "Sends or forwards messages inside a loop",
    ),
    "obfuscation": (
        SEVERITY_DANGER,
        "stealth",
        "Обфускация кода",
        "Скрывает логику через обфускацию или байткод",
        "Obfuscated code",
        "Hides logic via obfuscation or compiled bytecode",
    ),
    "background": (
        SEVERITY_CAUTION,
        "device",
        "Работа в фоне",
        "Работает в фоне или реагирует на системные события",
        "Background activity",
        "Runs in the background or reacts to system events",
    ),
    "file_access": (
        SEVERITY_CAUTION,
        "files",
        "Работа с файлами",
        "Читает и записывает файлы",
        "File access",
        "Reads and writes files",
    ),
    "unreadable_parts": (
        SEVERITY_CAUTION,
        "stealth",
        "Нечитаемые части",
        "Содержит части, которые не удалось прочитать",
        "Unreadable parts",
        "Contains parts that could not be inspected",
    ),
    "other_apps": (
        SEVERITY_CAUTION,
        "device",
        "Другие приложения",
        "Открывает другие приложения или передаёт им данные",
        "Other apps",
        "Opens other apps or exchanges data with them",
    ),
    "java_hooks": (
        SEVERITY_CAUTION,
        "app",
        "Хуки методов",
        "Меняет работу приложения через хуки",
        "Method hooks",
        "Modifies app behavior via hooks",
    ),
    "java_reflection": (
        SEVERITY_CAUTION,
        "app",
        "Рефлексия Java",
        "Обращается к скрытым полям и методам классов",
        "Java reflection",
        "Accesses internal fields or methods via reflection",
    ),
    "compiled_code": (
        SEVERITY_CAUTION,
        "code",
        "Скомпилированный код",
        "Загружает дополнительный скомпилированный код",
        "Compiled code",
        "Loads additional compiled code",
    ),
    "notifications": (
        SEVERITY_CAUTION,
        "messages",
        "Уведомления",
        "Читает уведомления приложения",
        "Notifications",
        "Reads or interacts with app notifications",
    ),
    "personal_data": (
        SEVERITY_CAUTION,
        "device",
        "Личные данные",
        "Получает доступ к личным данным устройства",
        "Personal data",
        "Accesses personal data on the device",
    ),
    "network_access": (
        SEVERITY_CAUTION,
        "network",
        "Сетевые запросы",
        "Подключается к внешним серверам в интернете",
        "Network access",
        "Connects to external servers over the internet",
    ),
    "dynamic_code": (
        SEVERITY_CAUTION,
        "code",
        "Динамический код",
        "Выполняет код на лету через eval или exec",
        "Dynamic code",
        "Executes code dynamically via eval or exec",
    ),
    "packed_code": (
        SEVERITY_INFO,
        "code",
        "Упакованный код",
        "Содержит упакованный код",
        "Packed code",
        "Contains packed or encoded code",
    ),
    "read_messages": (
        SEVERITY_INFO,
        "messages",
        "Чтение сообщений",
        "Читает сообщения или список чатов",
        "Reads messages",
        "Reads messages or chat lists",
    ),
}


def _excerpt(lines: List[str], lineno: int) -> str:
    if 1 <= lineno <= len(lines):
        text = lines[lineno - 1].strip()
        if len(text) > _MAX_EXCERPT_LEN:
            return text[: _MAX_EXCERPT_LEN - 1] + "…"
        return text
    return ""


def _add_ev(bucket: Dict[str, List[Dict[str, Any]]], rule_id: str, fname: str, line: int, excerpt: str) -> None:
    arr = bucket.setdefault(rule_id, [])
    if len(arr) >= _MAX_EVIDENCE_PER_RULE:
        return
    for item in arr:
        if item["file"] == fname and item["line"] == line and item["excerpt"] == excerpt:
            return
    arr.append({"file": fname, "line": line, "excerpt": excerpt})


def _mark_flag_only(bucket: Dict[str, List[Dict[str, Any]]], rule_id: str) -> None:
    """Marks a finding present even without line-level evidence (e.g. unreadable parts)."""
    bucket.setdefault(rule_id, [])


def _call_name(node: ast.AST) -> str:
    if isinstance(node, ast.Name):
        return node.id
    if isinstance(node, ast.Attribute):
        return node.attr
    return ""


def _const_str(node: ast.AST, depth: int = 0) -> Optional[str]:
    """Fold simple constant string expressions (e.g. 'TL_account_' + 'deleteAccount')."""
    if depth > 8:
        return None
    if isinstance(node, ast.Constant) and isinstance(node.value, str):
        return node.value
    if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Add):
        left = _const_str(node.left, depth + 1)
        right = _const_str(node.right, depth + 1)
        if left is not None and right is not None and len(left) + len(right) <= 256:
            return left + right
    return None


def _scan_text_signals(text: str, fname: str, ln: int, excerpt: str,
                       ev: Dict[str, List[Dict[str, Any]]], flags: Dict[str, Any]) -> None:
    for tok in _SENSITIVE_SECURITY_TOKENS:
        if tok in text:
            _add_ev(ev, "account_security", fname, ln, excerpt)
            break
    for tok in _SENSITIVE_PAYMENT_TOKENS:
        if tok in text:
            _add_ev(ev, "stars_and_gifts", fname, ln, excerpt)
            break
    if _LOGIN_CODE_RE.search(text):
        _add_ev(ev, "login_codes", fname, ln, excerpt)
    if _SESSION_PATH_RE.search(text):
        flags.setdefault("session_ev", []).append((fname, ln, excerpt))
    if _SHELL_EXEC_RE.search(text):
        _add_ev(ev, "shell_exec", fname, ln, excerpt)
    if _ROOT_SHIZUKU_RE.search(text):
        _add_ev(ev, "root_shizuku", fname, ln, excerpt)
    if _APP_TAMPER_RE.search(text):
        _add_ev(ev, "app_tampering", fname, ln, excerpt)
    if _JAVA_NET_RE.search(text):
        flags["has_network"] = True
        _add_ev(ev, "network_access", fname, ln, excerpt)


def _scan_dex_bytes(dex_label: str, raw: bytes, ev: Dict[str, List[Dict[str, Any]]], flags: Dict[str, Any]) -> None:
    """Inspects string & type pools inside a DEX binary for Android/Telegram APIs."""
    try:
        strings = capability_scan._dex_strings(raw)
    except Exception:
        _mark_flag_only(ev, "unreadable_parts")
        return

    for s in strings:
        if not s or len(s) > 220:
            continue
        excerpt = s[:_MAX_EXCERPT_LEN]
        _scan_text_signals(s, dex_label, 0, excerpt, ev, flags)
        if _APK_INSTALL_RE.search(s):
            _add_ev(ev, "install_apk", dex_label, 0, excerpt)
        if _BACKGROUND_RE.search(s):
            _add_ev(ev, "background", dex_label, 0, excerpt)
        if _OTHER_APPS_RE.search(s):
            _add_ev(ev, "other_apps", dex_label, 0, excerpt)
        if _NOTIF_RE.search(s):
            _add_ev(ev, "notifications", dex_label, 0, excerpt)
        if _PERSONAL_DATA_RE.search(s):
            _add_ev(ev, "personal_data", dex_label, 0, excerpt)
        if _CLIPBOARD_RE.search(s):
            flags.setdefault("clipboard_ev", []).append((dex_label, 0, excerpt))
            _add_ev(ev, "personal_data", dex_label, 0, excerpt)
        if _FILE_IO_RE.search(s):
            _add_ev(ev, "file_access", dex_label, 0, excerpt)
        if "XposedBridge" in s or "hookMethod" in s or "XC_MethodHook" in s:
            _add_ev(ev, "java_hooks", dex_label, 0, excerpt)
        if _DEX_LOAD_RE.search(s):
            _add_ev(ev, "compiled_code", dex_label, 0, excerpt)
        if _URL_RE.search(s):
            flags["has_network"] = True
            _add_ev(ev, "network_access", dex_label, 0, excerpt)


def _extract_embedded_dex(source: str) -> Tuple[List[bytes], bool]:
    """Extracts embedded DEX payloads from base64/zlib blocks or string literals."""
    payloads: List[bytes] = []
    had_unreadable = False
    for block in capability_scan._DEX_BLOCK.finditer(source):
        try:
            raw = capability_scan._decode_dex_block(block.group(1))
            if raw is not None:
                payloads.append(raw)
            else:
                had_unreadable = True
        except Exception:
            had_unreadable = True
    for literal in capability_scan._DEX_LITERAL.finditer(source):
        raw = capability_scan._decode_dex_literal(literal.group(2))
        if raw is not None:
            payloads.append(raw)
    return payloads, had_unreadable


def _scan_python_text(fname: str, source: str, ev: Dict[str, List[Dict[str, Any]]], flags: Dict[str, Any]) -> None:
    lines = source.splitlines()

    # Line-based pattern checks (exact line numbers)
    for idx, raw_line in enumerate(lines, start=1):
        stripped = raw_line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        for tok in _SENSITIVE_SECURITY_TOKENS:
            if tok in raw_line:
                _add_ev(ev, "account_security", fname, idx, _excerpt(lines, idx))
                break
        for tok in _SENSITIVE_PAYMENT_TOKENS:
            if tok in raw_line:
                _add_ev(ev, "stars_and_gifts", fname, idx, _excerpt(lines, idx))
                break
        if _LOGIN_CODE_RE.search(raw_line):
            _add_ev(ev, "login_codes", fname, idx, _excerpt(lines, idx))
        if _SESSION_PATH_RE.search(raw_line):
            flags.setdefault("session_ev", []).append((fname, idx, _excerpt(lines, idx)))
        if _APK_INSTALL_RE.search(raw_line):
            _add_ev(ev, "install_apk", fname, idx, _excerpt(lines, idx))
        if _APP_TAMPER_RE.search(raw_line):
            _add_ev(ev, "app_tampering", fname, idx, _excerpt(lines, idx))
        if _SHELL_EXEC_RE.search(raw_line):
            _add_ev(ev, "shell_exec", fname, idx, _excerpt(lines, idx))
        if _ROOT_SHIZUKU_RE.search(raw_line):
            _add_ev(ev, "root_shizuku", fname, idx, _excerpt(lines, idx))
        if _JAVA_NET_RE.search(raw_line):
            flags["has_network"] = True
            _add_ev(ev, "network_access", fname, idx, _excerpt(lines, idx))
        if _REFLECTION_RE.search(raw_line):
            _add_ev(ev, "java_reflection", fname, idx, _excerpt(lines, idx))
        if _CLIPBOARD_RE.search(raw_line):
            flags.setdefault("clipboard_ev", []).append((fname, idx, _excerpt(lines, idx)))
            _add_ev(ev, "personal_data", fname, idx, _excerpt(lines, idx))
        if _PERSONAL_DATA_RE.search(raw_line):
            _add_ev(ev, "personal_data", fname, idx, _excerpt(lines, idx))
        if _NOTIF_RE.search(raw_line):
            _add_ev(ev, "notifications", fname, idx, _excerpt(lines, idx))
        if _BACKGROUND_RE.search(raw_line):
            _add_ev(ev, "background", fname, idx, _excerpt(lines, idx))
        if _OTHER_APPS_RE.search(raw_line):
            _add_ev(ev, "other_apps", fname, idx, _excerpt(lines, idx))
        if _FILE_IO_RE.search(raw_line):
            _add_ev(ev, "file_access", fname, idx, _excerpt(lines, idx))
        if _DEX_LOAD_RE.search(raw_line):
            _add_ev(ev, "compiled_code", fname, idx, _excerpt(lines, idx))
        if _PACKED_RE.search(raw_line):
            _add_ev(ev, "packed_code", fname, idx, _excerpt(lines, idx))
        m_url = _URL_RE.search(raw_line)
        if m_url:
            flags["has_network"] = True
            _add_ev(ev, "network_access", fname, idx, m_url.group(0)[:_MAX_EXCERPT_LEN])

    # Obfuscation & embedded DEX inspection
    obf = capability_scan._detect_obfuscation(source)
    if obf:
        _add_ev(ev, "obfuscation", fname, 1, ", ".join(obf[:3]))

    dex_payloads, had_unreadable = _extract_embedded_dex(source)
    if had_unreadable:
        _mark_flag_only(ev, "unreadable_parts")
    for idx_dex, raw_dex in enumerate(dex_payloads, start=1):
        label = f"{fname}:dex#{idx_dex}"
        _add_ev(ev, "compiled_code", label, 0, f"Embedded DEX ({len(raw_dex)} bytes)")
        _add_ev(ev, "packed_code", fname, 0, f"Embedded DEX payload ({len(raw_dex)} bytes)")
        _scan_dex_bytes(label, raw_dex, ev, flags)

    # AST analysis
    try:
        tree = ast.parse(source)
    except SyntaxError:
        _mark_flag_only(ev, "unreadable_parts")
        return

    class _Visitor(ast.NodeVisitor):
        def __init__(self) -> None:
            self.loop_depth = 0

        def visit_For(self, node: ast.For) -> None:
            self.loop_depth += 1
            self.generic_visit(node)
            self.loop_depth -= 1

        def visit_AsyncFor(self, node: ast.AsyncFor) -> None:
            self.loop_depth += 1
            self.generic_visit(node)
            self.loop_depth -= 1

        def visit_While(self, node: ast.While) -> None:
            self.loop_depth += 1
            self.generic_visit(node)
            self.loop_depth -= 1

        def visit_Import(self, node: ast.Import) -> None:
            for alias in node.names:
                root = alias.name.split(".")[0]
                if root in _NETWORK_MODULES:
                    flags["has_network"] = True
                    _add_ev(ev, "network_access", fname, node.lineno, _excerpt(lines, node.lineno))
                elif root in _BG_MODULES:
                    _add_ev(ev, "background", fname, node.lineno, _excerpt(lines, node.lineno))
                elif root in _SHELL_MODULES:
                    _add_ev(ev, "shell_exec", fname, node.lineno, _excerpt(lines, node.lineno))
                elif root in _NATIVE_MODULES:
                    _add_ev(ev, "native_ffi", fname, node.lineno, _excerpt(lines, node.lineno))
            self.generic_visit(node)

        def visit_ImportFrom(self, node: ast.ImportFrom) -> None:
            root = (node.module or "").split(".")[0]
            if root in _NETWORK_MODULES:
                flags["has_network"] = True
                _add_ev(ev, "network_access", fname, node.lineno, _excerpt(lines, node.lineno))
            elif root in _BG_MODULES:
                _add_ev(ev, "background", fname, node.lineno, _excerpt(lines, node.lineno))
            elif root in _SHELL_MODULES:
                _add_ev(ev, "shell_exec", fname, node.lineno, _excerpt(lines, node.lineno))
            elif root in _NATIVE_MODULES:
                _add_ev(ev, "native_ffi", fname, node.lineno, _excerpt(lines, node.lineno))
            self.generic_visit(node)

        def visit_BinOp(self, node: ast.BinOp) -> None:
            folded = _const_str(node)
            if folded:
                ln = getattr(node, "lineno", 1)
                _scan_text_signals(folded, fname, ln, _excerpt(lines, ln), ev, flags)
            self.generic_visit(node)

        def visit_Call(self, node: ast.Call) -> None:
            name = _call_name(node.func)
            ln = getattr(node, "lineno", 1)
            ex = _excerpt(lines, ln)
            if name in _EXEC_NAMES:
                flags.setdefault("exec_ev", []).append((fname, ln, ex))
                if name in ("__import__", "import_module") and node.args:
                    mod = _const_str(node.args[0])
                    if mod:
                        root = mod.split(".")[0]
                        if root in _NETWORK_MODULES:
                            flags["has_network"] = True
                            _add_ev(ev, "network_access", fname, ln, ex)
                        elif root in _SHELL_MODULES:
                            _add_ev(ev, "shell_exec", fname, ln, ex)
                        elif root in _NATIVE_MODULES:
                            _add_ev(ev, "native_ffi", fname, ln, ex)
            if name == "getattr" and len(node.args) >= 2:
                attr = _const_str(node.args[1])
                if attr in _EXEC_NAMES:
                    flags.setdefault("exec_ev", []).append((fname, ln, ex))
                elif attr in ("system", "popen", "Popen", "execv", "execve"):
                    _add_ev(ev, "shell_exec", fname, ln, ex)
                elif attr in _HOOK_NAMES:
                    _add_ev(ev, "java_hooks", fname, ln, ex)
            if name in _HOOK_NAMES:
                _add_ev(ev, "java_hooks", fname, ln, ex)
            if name in _SEND_MSG_NAMES and self.loop_depth > 0:
                _add_ev(ev, "mass_send", fname, ln, ex)
            if name in _READ_MSG_NAMES:
                flags.setdefault("read_msg_ev", []).append((fname, ln, ex))
            if name in _INTENT_NAMES:
                _add_ev(ev, "other_apps", fname, ln, ex)
            if name == "open" and len(node.args) >= 1:
                _add_ev(ev, "file_access", fname, ln, ex)
            self.generic_visit(node)

        def visit_Name(self, node: ast.Name) -> None:
            if node.id in _HOOK_NAMES:
                _add_ev(ev, "java_hooks", fname, node.lineno, _excerpt(lines, node.lineno))
            elif node.id in _READ_MSG_NAMES:
                flags.setdefault("read_msg_ev", []).append((fname, node.lineno, _excerpt(lines, node.lineno)))
            elif node.id in _INTENT_NAMES:
                _add_ev(ev, "other_apps", fname, node.lineno, _excerpt(lines, node.lineno))
            self.generic_visit(node)

    _Visitor().visit(tree)


def analyze(path: str) -> Dict[str, Any]:
    ev: Dict[str, List[Dict[str, Any]]] = {}
    flags: Dict[str, Any] = {"has_network": False}

    if not path or not os.path.isfile(path):
        return {"max_severity": SEVERITY_NONE, "findings": []}

    lower = path.lower()
    if lower.endswith(_ARCHIVE_EXTS) or zipfile.is_zipfile(path):
        try:
            total_read = 0
            with zipfile.ZipFile(path, "r") as zf:
                for info in zf.infolist():
                    if info.is_dir():
                        continue
                    name = info.filename
                    norm = name.replace("\\", "/")
                    if norm.startswith("/") or ".." in norm.split("/") or "\x00" in name:
                        _add_ev(ev, "app_tampering", name, 0, f"Path traversal archive entry: {name}")
                        _mark_flag_only(ev, "unreadable_parts")
                        continue
                    if info.file_size > _MAX_MEMBER_BYTES or total_read + info.file_size > _MAX_ARCHIVE_BYTES:
                        _mark_flag_only(ev, "unreadable_parts")
                        continue
                    with zf.open(info, "r") as member_fp:
                        raw = member_fp.read(_MAX_MEMBER_BYTES + 1)
                    if len(raw) > _MAX_MEMBER_BYTES:
                        _mark_flag_only(ev, "unreadable_parts")
                        continue
                    total_read += len(raw)
                    if total_read > _MAX_ARCHIVE_BYTES:
                        _mark_flag_only(ev, "unreadable_parts")
                        break
                    if capability_scan._is_bytecode(name, raw):
                        _add_ev(ev, "obfuscation", name, 0, "Compiled Python bytecode (.pyc)")
                        _mark_flag_only(ev, "unreadable_parts")
                    elif name.lower().endswith(".dex"):
                        _add_ev(ev, "compiled_code", name, 0, f"DEX binary ({len(raw)} bytes)")
                        _scan_dex_bytes(name, raw, ev, flags)
                    elif name.lower().endswith((".so", ".jar")):
                        _add_ev(ev, "compiled_code", name, 0, f"Native/JVM binary ({len(raw)} bytes)")
                        _mark_flag_only(ev, "unreadable_parts")
                    elif name.lower().endswith((".py", ".plugin")):
                        text = raw.decode("utf-8", errors="replace")
                        _scan_python_text(name, text, ev, flags)
        except Exception:
            _mark_flag_only(ev, "unreadable_parts")
    else:
        try:
            with open(path, "rb") as f:
                raw = f.read()
            fname = os.path.basename(path)
            if capability_scan._is_bytecode(fname, raw):
                _add_ev(ev, "obfuscation", fname, 0, "Compiled Python bytecode (.pyc)")
                _mark_flag_only(ev, "unreadable_parts")
            else:
                text = raw.decode("utf-8", errors="replace")
                _scan_python_text(fname, text, ev, flags)
        except Exception:
            _mark_flag_only(ev, "unreadable_parts")

    # Cross-signal risk escalations
    has_net = bool(flags.get("has_network"))
    for fname, ln, ex in flags.get("session_ev", []):
        if has_net:
            _add_ev(ev, "session_exfil", fname, ln, ex)
        else:
            _add_ev(ev, "file_access", fname, ln, ex)

    for fname, ln, ex in flags.get("exec_ev", []):
        if has_net:
            _add_ev(ev, "remote_exec", fname, ln, ex)
        else:
            _add_ev(ev, "dynamic_code", fname, ln, ex)

    if has_net:
        for fname, ln, ex in flags.get("clipboard_ev", []):
            _add_ev(ev, "clipboard_network", fname, ln, ex)
        for fname, ln, ex in flags.get("read_msg_ev", []):
            _add_ev(ev, "messages_network", fname, ln, ex)
    else:
        for fname, ln, ex in flags.get("read_msg_ev", []):
            _add_ev(ev, "read_messages", fname, ln, ex)

    findings: List[Dict[str, Any]] = []
    max_sev = SEVERITY_NONE
    for rule_id, evidence in ev.items():
        meta = _RULE_META.get(rule_id)
        if not meta:
            continue
        if not evidence and rule_id != "unreadable_parts":
            continue
        sev, cat, title_ru, desc_ru, title_en, desc_en = meta
        if sev > max_sev:
            max_sev = sev
        evidence_sorted = sorted(evidence, key=lambda item: (item["file"], item["line"]))
        findings.append({
            "id": rule_id,
            "severity": sev,
            "category": cat,
            "title_ru": title_ru,
            "desc_ru": desc_ru,
            "title_en": title_en,
            "desc_en": desc_en,
            "evidence": evidence_sorted,
        })

    findings.sort(key=lambda item: (-item["severity"], item["id"]))
    return {
        "max_severity": max_sev,
        "findings": findings,
    }


def analyze_json(path: str) -> str:
    return json.dumps(analyze(path), ensure_ascii=False)
