"""Open-source static security analyzer for MoltenGram plugins.

Scans single .plugin/.py files and .elyx/.eaf/.zip archives using Python's AST,
embedded-DEX inspection, and obfuscation heuristics to produce a structured
severity report (info / caution / danger / critical) with file/line evidence.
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
_MAX_EVIDENCE_PER_RULE = 5
_MAX_EXCERPT_LEN = 120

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
    r"ACTION_INSTALL_PACKAGE|PackageInstaller|application/vnd\.android\.package-archive",
    re.IGNORECASE,
)
_CLIPBOARD_RE = re.compile(r"ClipboardManager|getPrimaryClip|CLIPBOARD_SERVICE")
_URL_RE = re.compile(r"https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]+")
_DEX_LOAD_RE = re.compile(r"DexClassLoader|InMemoryDexClassLoader|PathClassLoader|defineClass")

_NETWORK_MODULES = {
    "requests", "urllib", "urllib3", "http", "httpx", "aiohttp", "socket", "ssl", "websockets",
}
_HOOK_NAMES = {
    "hook_method", "hook_all_methods", "hook_all_constructors", "XposedBridge",
    "java_subclass", "generate_proxy_class", "joverride",
}
_SEND_MSG_NAMES = {
    "send_message", "sendMessage", "forwardMessages", "send_request",
}
_READ_MSG_NAMES = {
    "get_messages_controller", "MessagesController", "getMessages", "loadMessages",
}
_CONTACTS_NAMES = {
    "ContactsController", "get_contacts_controller", "getContacts",
}
_INTENT_NAMES = {
    "Intent", "startActivity", "sendBroadcast", "IntentsManager",
}
_BG_MODULES = {"threading", "concurrent", "asyncio", "sched"}
_EXEC_NAMES = {"exec", "eval", "compile", "__import__"}


_RULE_META: Dict[str, Tuple[int, str, str, str]] = {
    "account_security": (
        SEVERITY_CRITICAL,
        "security",
        "Изменение безопасности аккаунта или сессий",
        "Account security or session tampering",
    ),
    "stars_and_gifts": (
        SEVERITY_CRITICAL,
        "payments",
        "Операции со звёздами или подарками",
        "Telegram Stars or gift transactions",
    ),
    "login_codes": (
        SEVERITY_CRITICAL,
        "security",
        "Доступ к кодам входа (777000)",
        "Access to login verification codes",
    ),
    "session_exfil": (
        SEVERITY_CRITICAL,
        "security",
        "Чтение данных сессии/приложения с выходом в сеть",
        "Reads app/session storage alongside network access",
    ),
    "remote_exec": (
        SEVERITY_CRITICAL,
        "code",
        "Динамическое выполнение кода при наличии сети",
        "Dynamic code execution combined with network access",
    ),
    "obfuscation": (
        SEVERITY_DANGER,
        "code",
        "Обфускация или скомпилированный байткод",
        "Obfuscated code or compiled bytecode",
    ),
    "embedded_dex": (
        SEVERITY_DANGER,
        "code",
        "Вшитый DEX или динамическая загрузка классов",
        "Embedded DEX or dynamic class loading",
    ),
    "install_apk": (
        SEVERITY_DANGER,
        "system",
        "Попытка установки приложений (APK)",
        "Attempts to install Android packages (APK)",
    ),
    "clipboard_network": (
        SEVERITY_DANGER,
        "privacy",
        "Чтение буфера обмена при наличии сети",
        "Clipboard access combined with network access",
    ),
    "messages_network": (
        SEVERITY_DANGER,
        "privacy",
        "Чтение сообщений при наличии внешней сети",
        "Reads messages alongside external network access",
    ),
    "mass_send": (
        SEVERITY_DANGER,
        "messages",
        "Отправка сообщений внутри цикла",
        "Sends or forwards messages inside a loop",
    ),
    "java_hooks": (
        SEVERITY_CAUTION,
        "app",
        "Перехват и изменение методов приложения (хуки)",
        "Hooks or modifies app Java methods",
    ),
    "network_access": (
        SEVERITY_CAUTION,
        "network",
        "Сетевые запросы в интернет",
        "Makes external network requests",
    ),
    "dynamic_code": (
        SEVERITY_CAUTION,
        "code",
        "Динамическое выполнение кода (eval / exec)",
        "Dynamic code execution (eval / exec)",
    ),
    "file_access": (
        SEVERITY_CAUTION,
        "files",
        "Чтение и запись файлов на устройстве",
        "Reads or writes device files",
    ),
    "contacts_access": (
        SEVERITY_CAUTION,
        "privacy",
        "Доступ к списку контактов",
        "Accesses contacts list",
    ),
    "intents": (
        SEVERITY_INFO,
        "app",
        "Запуск сторонних экранов или приложений (Intents)",
        "Launches external screens or apps (Intents)",
    ),
    "background": (
        SEVERITY_INFO,
        "app",
        "Фоновые потоки или отложенные задачи",
        "Runs background threads or scheduled tasks",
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
        if item["file"] == fname and item["line"] == line:
            return
    arr.append({"file": fname, "line": line, "excerpt": excerpt})


def _call_name(node: ast.AST) -> str:
    if isinstance(node, ast.Name):
        return node.id
    if isinstance(node, ast.Attribute):
        return node.attr
    return ""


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
        if _CLIPBOARD_RE.search(raw_line):
            flags.setdefault("clipboard_ev", []).append((fname, idx, _excerpt(lines, idx)))
        if _DEX_LOAD_RE.search(raw_line):
            _add_ev(ev, "embedded_dex", fname, idx, _excerpt(lines, idx))
        m_url = _URL_RE.search(raw_line)
        if m_url:
            flags["has_network"] = True
            _add_ev(ev, "network_access", fname, idx, m_url.group(0)[:_MAX_EXCERPT_LEN])

    # Obfuscation & embedded DEX via existing capability_scan helpers
    obf = capability_scan._detect_obfuscation(source)
    if obf:
        _add_ev(ev, "obfuscation", fname, 1, ", ".join(obf[:3]))
    dex_caps = capability_scan._scan_embedded_dex(source)
    if dex_caps:
        _add_ev(ev, "embedded_dex", fname, 1, "Embedded DEX payload detected")

    # AST analysis
    try:
        tree = ast.parse(source)
    except SyntaxError:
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
            self.generic_visit(node)

        def visit_ImportFrom(self, node: ast.ImportFrom) -> None:
            root = (node.module or "").split(".")[0]
            if root in _NETWORK_MODULES:
                flags["has_network"] = True
                _add_ev(ev, "network_access", fname, node.lineno, _excerpt(lines, node.lineno))
            elif root in _BG_MODULES:
                _add_ev(ev, "background", fname, node.lineno, _excerpt(lines, node.lineno))
            self.generic_visit(node)

        def visit_Call(self, node: ast.Call) -> None:
            name = _call_name(node.func)
            ln = getattr(node, "lineno", 1)
            ex = _excerpt(lines, ln)
            if name in _EXEC_NAMES:
                flags.setdefault("exec_ev", []).append((fname, ln, ex))
            if name in _HOOK_NAMES:
                _add_ev(ev, "java_hooks", fname, ln, ex)
            if name in _SEND_MSG_NAMES and self.loop_depth > 0:
                _add_ev(ev, "mass_send", fname, ln, ex)
            if name in _READ_MSG_NAMES:
                flags.setdefault("read_msg_ev", []).append((fname, ln, ex))
            if name in _CONTACTS_NAMES:
                _add_ev(ev, "contacts_access", fname, ln, ex)
            if name in _INTENT_NAMES:
                _add_ev(ev, "intents", fname, ln, ex)
            if name == "open" and len(node.args) >= 1:
                _add_ev(ev, "file_access", fname, ln, ex)
            self.generic_visit(node)

        def visit_Name(self, node: ast.Name) -> None:
            if node.id in _HOOK_NAMES:
                _add_ev(ev, "java_hooks", fname, node.lineno, _excerpt(lines, node.lineno))
            elif node.id in _READ_MSG_NAMES:
                flags.setdefault("read_msg_ev", []).append((fname, node.lineno, _excerpt(lines, node.lineno)))
            elif node.id in _CONTACTS_NAMES:
                _add_ev(ev, "contacts_access", fname, node.lineno, _excerpt(lines, node.lineno))
            elif node.id in _INTENT_NAMES:
                _add_ev(ev, "intents", fname, node.lineno, _excerpt(lines, node.lineno))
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
            with zipfile.ZipFile(path, "r") as zf:
                for info in zf.infolist():
                    if info.is_dir():
                        continue
                    name = info.filename
                    raw = zf.read(info)
                    if capability_scan._is_bytecode(name, raw):
                        _add_ev(ev, "obfuscation", name, 1, "Compiled Python bytecode (.pyc)")
                    elif name.lower().endswith(".dex"):
                        _add_ev(ev, "embedded_dex", name, 1, f"DEX binary ({len(raw)} bytes)")
                    elif name.lower().endswith((".py", ".plugin")):
                        text = raw.decode("utf-8", errors="replace")
                        _scan_python_text(name, text, ev, flags)
        except Exception:
            _add_ev(ev, "obfuscation", os.path.basename(path), 1, "Unreadable archive")
    else:
        try:
            with open(path, "rb") as f:
                raw = f.read()
            fname = os.path.basename(path)
            if capability_scan._is_bytecode(fname, raw):
                _add_ev(ev, "obfuscation", fname, 1, "Compiled Python bytecode (.pyc)")
            else:
                text = raw.decode("utf-8", errors="replace")
                _scan_python_text(fname, text, ev, flags)
        except Exception:
            pass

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

    findings: List[Dict[str, Any]] = []
    max_sev = SEVERITY_NONE
    for rule_id, evidence in ev.items():
        meta = _RULE_META.get(rule_id)
        if not meta or not evidence:
            continue
        sev, cat, title_ru, title_en = meta
        if sev > max_sev:
            max_sev = sev
        findings.append({
            "id": rule_id,
            "severity": sev,
            "category": cat,
            "title_ru": title_ru,
            "title_en": title_en,
            "evidence": evidence,
        })

    findings.sort(key=lambda item: (-item["severity"], item["id"]))
    return {
        "max_severity": max_sev,
        "findings": findings,
    }


def analyze_json(path: str) -> str:
    return json.dumps(analyze(path), ensure_ascii=False)
