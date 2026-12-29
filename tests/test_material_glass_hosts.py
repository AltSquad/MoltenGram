"""Static source-scanning tests for Compose MaterialGlass hosts.

These tests deliberately avoid Gradle/Android: they read the Kotlin sources under
TMessagesProj/.../app/exteraless/glass and assert the safety/lifecycle invariants that
matter for the Java-facing host bridges:

1. Inline hosts (Switch/Checkbox/Radio, plus any other inline host that ever hides a
   legacy view) never hide the legacy control with View.INVISIBLE unless the Compose
   host has been proven attached/rendered, and the legacy control can be restored to
   View.VISIBLE.
2. MaterialGlassTheme.kt throttles backdrop capture with a time-based interval
   instead of calling captureBackdropRegionBitmap unconditionally on every draw.
3. Host disposal/detach methods cancel pending work, detach listeners and release
   Compose compositions.
4. The public @JvmStatic / controller API used from Java call sites still exists.

The checks are regex/brace-scanner based and tolerate whitespace/formatting changes.
"""

from pathlib import Path
import re

import pytest


REPO_ROOT = Path(__file__).resolve().parent.parent
GLASS_DIR = (
    REPO_ROOT
    / "TMessagesProj"
    / "src"
    / "main"
    / "kotlin"
    / "app"
    / "exteraless"
    / "glass"
)
THEME_FILE = "MaterialGlassTheme.kt"


# ---------------------------------------------------------------------------
# Small Kotlin source helpers
# ---------------------------------------------------------------------------


def _read(name: str) -> str:
    path = GLASS_DIR / name
    assert path.is_file(), f"missing MaterialGlass source file: {path}"
    return path.read_text(encoding="utf-8")


def _strip_comments(src: str) -> str:
    """Remove Kotlin // and /* */ comments while keeping strings/newlines intact."""
    out = []
    i = 0
    n = len(src)
    state = None  # None, "line", "block", '"', "'"
    while i < n:
        ch = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if state == "line":
            if ch == "\n":
                state = None
                out.append(ch)
            else:
                out.append(" ")
            i += 1
            continue
        if state == "block":
            if ch == "*" and nxt == "/":
                state = None
                out.append("  ")
                i += 2
            else:
                out.append("\n" if ch == "\n" else " ")
                i += 1
            continue
        if state in ('"', "'"):
            out.append(ch)
            if ch == "\\" and i + 1 < n:
                out.append(src[i + 1])
                i += 2
                continue
            if ch == state:
                state = None
            i += 1
            continue
        if ch == "/" and nxt == "/":
            state = "line"
            out.append("  ")
            i += 2
            continue
        if ch == "/" and nxt == "*":
            state = "block"
            out.append("  ")
            i += 2
            continue
        if ch == '"':
            if src[i : i + 3] == '"""':
                end = src.find('"""', i + 3)
                if end == -1:
                    out.append(src[i:])
                    break
                out.append(src[i : end + 3])
                i = end + 3
                continue
            state = '"'
            out.append(ch)
            i += 1
            continue
        if ch == "'":
            state = "'"
            out.append(ch)
            i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out)


def _match_pair(text: str, open_idx: int, open_ch: str, close_ch: str) -> int:
    assert text[open_idx] == open_ch, f"expected {open_ch!r} at {open_idx}"
    depth = 0
    for i in range(open_idx, len(text)):
        ch = text[i]
        if ch == open_ch:
            depth += 1
        elif ch == close_ch:
            depth -= 1
            if depth == 0:
                return i
    raise AssertionError(f"unbalanced {open_ch}{close_ch} starting at offset {open_idx}")


def _match_paren(text: str, open_idx: int) -> int:
    return _match_pair(text, open_idx, "(", ")")


def _match_brace(text: str, open_idx: int) -> int:
    return _match_pair(text, open_idx, "{", "}")


def _body_after_paren(text: str, close_paren: int) -> tuple:
    """Given the closing ')' of a function header, return (body_start, body_end) or None."""
    n = len(text)
    j = close_paren + 1
    while j < n and text[j].isspace():
        j += 1
    if j < n and text[j] == ":":
        # Skip a return type up to the opening brace or end of line.
        j += 1
        while j < n and text[j] not in "{=\n":
            j += 1
        if j < n and text[j] == "\n":
            while j < n and text[j].isspace():
                j += 1
    if j < n and text[j] == "{":
        end = _match_brace(text, j)
        return j + 1, end
    return None


def _all_functions(text: str) -> list:
    """Return block-bodied Kotlin functions as dicts (name, params, body, header).

    Supports simple extension-receiver declarations like `fun GlassScope.Foo(...)`.
    """
    results = []
    pattern = re.compile(
        r"\bfun\s+(?:<[^>]*>\s*)?"
        r"(?:[A-Za-z_][\w.]*(?:<[^>]*>)?\.)?"
        r"([A-Za-z_]\w*)\s*(?:<[^>]*>)?\s*\("
    )
    for match in pattern.finditer(text):
        open_idx = match.end() - 1
        try:
            close = _match_paren(text, open_idx)
        except AssertionError:
            continue
        body_range = _body_after_paren(text, close)
        if body_range is None:
            continue
        body_start, body_end = body_range
        results.append(
            {
                "name": match.group(1),
                "match": match,
                "params": text[open_idx + 1 : close],
                "header": text[match.start() : close + 1],
                "body": text[body_start:body_end],
                "body_start": body_start,
                "body_end": body_end,
            }
        )
    return results


def _functions_named(text: str, name: str) -> list:
    return [fn for fn in _all_functions(text) if fn["name"] == name]


def _function_body_by_pattern(text: str, pattern: str) -> str:
    """Extract body of a block-bodied function matched by pattern (e.g. receiver function)."""
    match = re.search(pattern, text)
    assert match, f"function pattern not found: {pattern}"
    open_idx = text.find("(", match.start())
    assert open_idx != -1, f"no parameter list for pattern: {pattern}"
    close = _match_paren(text, open_idx)
    body_range = _body_after_paren(text, close)
    assert body_range is not None, f"no block body for pattern: {pattern}"
    return text[body_range[0] : body_range[1]]


def _called_helper_functions(text: str, body: str, depth: int = 2) -> list:
    """Collect same-file helper functions called from body (transitively, bounded)."""
    funcs = _all_functions(text)
    found = []
    seen = set()
    frontier = [body]
    for _ in range(depth):
        next_frontier = []
        for chunk in frontier:
            for fn in funcs:
                name = fn["name"]
                if name in seen:
                    continue
                if re.search(rf"\b{re.escape(name)}\s*\(", chunk):
                    seen.add(name)
                    found.append(fn)
                    next_frontier.append(fn["body"])
        frontier = next_frontier
        if not frontier:
            break
    return found


def _class_body(text: str, class_name: str):
    match = re.search(rf"\bclass\s+{re.escape(class_name)}\b", text)
    if not match:
        return None
    open_brace = text.find("{", match.end())
    if open_brace == -1:
        return None
    close_brace = _match_brace(text, open_brace)
    return text[open_brace + 1 : close_brace]


def _if_blocks(text: str) -> list:
    """Parse if/else blocks in a region (brace or single-statement bodies)."""
    blocks = []
    for match in re.finditer(r"\bif\s*\(", text):
        open_idx = match.end() - 1
        try:
            close = _match_paren(text, open_idx)
        except AssertionError:
            continue
        cond = text[open_idx + 1 : close]
        j = close + 1
        while j < len(text) and text[j].isspace():
            j += 1
        after_true = j
        if j < len(text) and text[j] == "{":
            close_brace = _match_brace(text, j)
            body_start, body_end = j + 1, close_brace
            after_true = close_brace + 1
        else:
            newline = text.find("\n", j)
            body_start = j
            body_end = len(text) if newline == -1 else newline
            after_true = body_end

        else_start = else_end = None
        k = after_true
        while k < len(text) and text[k].isspace():
            k += 1
        if text.startswith("else", k) and (k + 4 >= len(text) or not text[k + 4].isalnum()):
            k += 4
            while k < len(text) and text[k].isspace():
                k += 1
            if k < len(text) and text[k] == "{":
                close_else = _match_brace(text, k)
                else_start, else_end = k + 1, close_else
            elif not text.startswith("if", k):
                newline = text.find("\n", k)
                else_start = k
                else_end = len(text) if newline == -1 else newline

        blocks.append(
            {
                "cond": cond,
                "body_start": body_start,
                "body_end": body_end,
                "body": text[body_start:body_end],
                "else_start": else_start,
                "else_end": else_end,
                "else_body": text[else_start:else_end] if else_start is not None else "",
            }
        )
    return blocks


# ---------------------------------------------------------------------------
# Readiness/throttle condition helpers
# ---------------------------------------------------------------------------

# Tokens that, when part of an identifier in a guard condition, indicate the code is
# checking whether the Compose host is actually attached/rendered/active.
_READY_WORD_RE = re.compile(
    r"attached|rendered|ready|composedOnce|composed|windowToken|isActive|hasRendered|canRender",
    re.IGNORECASE,
)


def _identifier_spans(text: str) -> list:
    return [(m.start(), m.end(), m.group(0)) for m in re.finditer(r"[A-Za-z_][\w.]*", text)]


def _span_negated(expr: str, start: int, end: int) -> bool:
    i = start - 1
    while i >= 0 and expr[i] in " \t\n\r(":
        i -= 1
    if i >= 0 and expr[i] == "!":
        return True
    before = expr[max(0, start - 16) : start]
    if re.search(r"!=\s*true\s*$", before, re.IGNORECASE):
        return True
    after = expr[end : end + 16].lstrip()
    if re.match(r"==\s*false\b", after, re.IGNORECASE):
        return True
    if re.match(r"!=\s*true\b", after, re.IGNORECASE):
        return True
    if re.match(r"\.not\s*\(\s*\)", after):
        return True
    return False


def _ready_span_spans(expr: str, ready_vars, ready_helpers) -> list:
    spans = []
    for start, end, token in _identifier_spans(expr):
        if _READY_WORD_RE.search(token):
            spans.append((start, end))
            continue
        if token in ready_vars:
            spans.append((start, end))
            continue
        # ready helper calls appear as tokens (dot-qualified allowed)
        last = token.split(".")[-1]
        if last in ready_helpers:
            spans.append((start, end))
    return spans


def _condition_asserts_ready(expr: str, ready_vars, ready_helpers) -> bool:
    spans = _ready_span_spans(expr, ready_vars, ready_helpers)
    if not spans:
        return False
    # Every readiness token in the condition must be non-negated, e.g.
    # `host.isAttachedToWindow && compose.isAttachedToWindow`.
    return all(not _span_negated(expr, s, e) for s, e in spans)


def _condition_asserts_not_ready(expr: str, ready_vars, ready_helpers) -> bool:
    spans = _ready_span_spans(expr, ready_vars, ready_helpers)
    if not spans:
        return False
    # e.g. `!host.isAttachedToWindow || !compose.isAttachedToWindow`
    return all(_span_negated(expr, s, e) for s, e in spans)


def _ready_helper_names(funcs: list, exclude_body: str) -> set:
    names = set()
    for fn in funcs:
        if fn["body"] == exclude_body:
            continue
        if _READY_WORD_RE.search(fn["body"]) or re.search(
            r"isAttachedToWindow|isRendered|composedOnce", fn["body"]
        ):
            names.add(fn["name"])
    # Ignore generic helpers that are never readiness checks in practice.
    names.discard("sync")
    return names


def _ready_variable_names(body: str, ready_helpers: set) -> set:
    names = set()
    pattern = re.compile(r"\b(?:val|var)\s+([A-Za-z_]\w*)\s*(?::\s*[^=\n]+)?=\s*([^\n]*)")
    for match in pattern.finditer(body):
        name, rhs = match.group(1), match.group(2)
        if _ready_span_spans(rhs, set(), ready_helpers):
            names.add(name)
        elif re.search(r"ready|rendered|attached|composed|active", name, re.IGNORECASE) and re.search(
            r"\w+\s*\(", rhs
        ):
            names.add(name)
    return names


def _assignment_is_guarded_by_ready(
    body: str,
    token_pos: int,
    ready_vars: set,
    ready_helpers: set,
) -> bool:
    for block in _if_blocks(body):
        cond = block["cond"]
        if block["body_start"] <= token_pos < block["body_end"]:
            if _condition_asserts_ready(cond, ready_vars, ready_helpers):
                return True
        if (
            block["body_end"] <= token_pos
            and re.search(r"\breturn(?:@\w+)?\b", block["body"])
            and _condition_asserts_not_ready(cond, ready_vars, ready_helpers)
        ):
            return True
        if (
            block["else_start"] is not None
            and block["else_start"] <= token_pos < block["else_end"]
            and _condition_asserts_not_ready(cond, ready_vars, ready_helpers)
        ):
            return True
    return False


# ---------------------------------------------------------------------------
# 1. Inline hosts: legacy control hiding is gated on Compose host readiness
# ---------------------------------------------------------------------------

INLINE_LEGACY_HOSTS = [
    ("MaterialGlassSwitchHost.kt", "legacySwitch"),
    ("MaterialGlassCheckboxHost.kt", "legacyCheck"),
    ("MaterialGlassRadioHost.kt", "legacyRadio"),
]

ALL_INLINE_HOST_FILES = [
    "MaterialGlassSwitchHost.kt",
    "MaterialGlassCheckboxHost.kt",
    "MaterialGlassRadioHost.kt",
    "MaterialGlassButtonHost.kt",
    "MaterialGlassSliderHost.kt",
    "MaterialGlassSegmentedHost.kt",
    "MaterialGlassSearchHost.kt",
]


_LEGACY_INVISIBLE_RE = re.compile(
    r"\b(\w*(?:legacy|control)\w*)\s*\.visibility\s*=\s*View\.INVISIBLE\b",
    re.IGNORECASE,
)
_LEGACY_VISIBLE_RE = re.compile(
    r"\b(\w*(?:legacy|control)\w*)\s*\.visibility\s*=\s*View\.VISIBLE\b",
    re.IGNORECASE,
)


def _legacy_invisible_assignments(body: str) -> list:
    """Return offsets of View.INVISIBLE assigned to a legacy/control receiver."""
    return [m.start() for m in _LEGACY_INVISIBLE_RE.finditer(body)]


def _check_legacy_invisible_guards(filename: str, legacy_param: str) -> None:
    text = _strip_comments(_read(filename))
    funcs = _all_functions(text)
    sync_funcs = [fn for fn in funcs if fn["name"] == "sync"]
    assert sync_funcs, f"{filename}: missing sync(...) bridge function"

    for sync_fn in sync_funcs:
        body = sync_fn["body"]
        helpers = _called_helper_functions(text, body)
        expanded = body + "\n" + "\n".join(fn["body"] for fn in helpers)

        # A readiness primitive must exist in sync or its same-file helpers.
        assert (
            _READY_WORD_RE.search(expanded)
            or re.search(r"isAttachedToWindow|isRendered|composedOnce", expanded)
        ), f"{filename}: sync() hides legacy control without any attached/rendered readiness check"

        # The legacy control must be restorable to VISIBLE (fallback / not-ready path).
        # Restore may be implemented via a helper like restoreLegacy(legacy), so check the
        # whole sync/helper expansion rather than only the sync parameter name.
        assert _LEGACY_VISIBLE_RE.search(expanded), (
            f"{filename}: legacy control {legacy_param} cannot be restored to View.VISIBLE "
            "when the Compose host is unavailable/not ready"
        )

        # Hiding may live directly in sync() or in a called helper such as refreshHost().
        checked_hiding = False
        for candidate in [sync_fn] + helpers:
            candidate_body = candidate["body"]
            invisible_offsets = _legacy_invisible_assignments(candidate_body)
            if not invisible_offsets:
                continue
            ready_helpers = _ready_helper_names(funcs, candidate_body)
            ready_vars = _ready_variable_names(candidate_body, ready_helpers)
            for token_pos in invisible_offsets:
                assert _assignment_is_guarded_by_ready(
                    candidate_body, token_pos, ready_vars, ready_helpers
                ), (
                    f"{filename}: {candidate['name']}() sets the legacy control to "
                    "View.INVISIBLE unconditionally (no attached/rendered guard)"
                )
            checked_hiding = True

        # If there is no hiding at all (legacy stays visible), that is also safe.
        assert checked_hiding or not _LEGACY_INVISIBLE_RE.search(expanded)


@pytest.mark.parametrize(
    "filename,legacy_param",
    INLINE_LEGACY_HOSTS,
    ids=[name.replace("MaterialGlass", "").replace("Host.kt", "") for name, _ in INLINE_LEGACY_HOSTS],
)
def test_inline_host_hides_legacy_only_when_compose_host_ready(filename, legacy_param):
    """Switch/Checkbox/Radio must not hide their legacy view until Compose is attached/rendered."""
    _check_legacy_invisible_guards(filename, legacy_param)


@pytest.mark.parametrize(
    "filename",
    ALL_INLINE_HOST_FILES,
    ids=[name.replace("MaterialGlass", "").replace("Host.kt", "") for name in ALL_INLINE_HOST_FILES],
)
def test_inline_hosts_never_set_legacy_invisible_unconditionally(filename):
    """Any inline host that hides a legacy control must gate it on readiness and allow restore."""
    text = _strip_comments(_read(filename))
    if not _LEGACY_INVISIBLE_RE.search(text):
        # Hosts that never hide the legacy control (or only use INVISIBLE for the Compose
        # wrapper) trivially satisfy the invariant.
        return

    funcs = _all_functions(text)
    checked_any = False
    for fn in funcs:
        body = fn["body"]
        invisible_offsets = _legacy_invisible_assignments(body)
        if not invisible_offsets:
            continue
        helpers = _called_helper_functions(text, body, depth=1)
        expanded = body + "\n" + "\n".join(h["body"] for h in helpers)
        assert _LEGACY_VISIBLE_RE.search(expanded), (
            f"{filename}: {fn['name']}() hides the legacy control with View.INVISIBLE "
            "but has no View.VISIBLE restore path in the same function/helpers"
        )
        ready_helpers = _ready_helper_names(funcs, body)
        ready_vars = _ready_variable_names(body, ready_helpers)
        for token_pos in invisible_offsets:
            assert _assignment_is_guarded_by_ready(
                body, token_pos, ready_vars, ready_helpers
            ), (
                f"{filename}: {fn['name']}() assigns View.INVISIBLE to the legacy control "
                "without an attached/rendered readiness guard"
            )
            checked_any = True
    assert checked_any, f"{filename}: expected guarded legacy View.INVISIBLE assignment pattern"


# ---------------------------------------------------------------------------
# 2. MaterialGlassTheme.kt: backdrop capture throttling/caching
# ---------------------------------------------------------------------------

_TIME_SOURCE_RE = re.compile(
    r"SystemClock\s*\.\s*(?:uptimeMillis|elapsedRealtime)\s*\(\s*\)"
    r"|System\s*\.\s*nanoTime\s*\(\s*\)"
    r"|System\s*\.\s*currentTimeMillis\s*\(\s*\)"
)

_INTERVAL_CONST_RE = re.compile(
    r"\b(?:private\s+|internal\s+|public\s+)?(?:const\s+)?(?:val|var)\s+"
    r"([A-Za-z_][A-Za-z0-9_]*)\s*(?::\s*Long\s*)?=\s*[0-9][0-9_]*L?\b"
)


def _interval_constant_names(text: str) -> list:
    """Named Long millisecond interval/throttle/TTL constants (const val or configurable var)."""
    names = []
    for name in _INTERVAL_CONST_RE.findall(text):
        if re.match(r"(?:last|captured)", name, re.IGNORECASE):
            continue
        if re.search(
            r"throttle|interval|ttl|capture.*(?:ms|millis)|backdrop.*(?:ms|millis)"
            r"|(?:min|max|refresh|frame|cooldown).*(?:ms|millis|interval|ttl)",
            name,
            re.IGNORECASE,
        ):
            names.append(name)
    return names


def _backdrop_capture_analysis_block(theme_text: str, function_body: str):
    """Return (block_text, capture_pos, support_text) around captureBackdropRegionBitmap."""
    helpers = _called_helper_functions(theme_text, function_body)
    support = function_body + "\n" + "\n".join(fn["body"] for fn in helpers)

    draw_blocks = []
    for dm in re.finditer(r"\bdrawBehind\s*\{", function_body):
        open_idx = dm.end() - 1
        close = _match_brace(function_body, open_idx)
        draw_blocks.append(function_body[open_idx + 1 : close])
    direct = [b for b in draw_blocks if "captureBackdropRegionBitmap" in b]
    if direct:
        block = direct[-1]
        return block, block.index("captureBackdropRegionBitmap"), support

    # Tolerate capture being moved into a same-file helper called from drawBehind.
    for fn in helpers:
        if "captureBackdropRegionBitmap" in fn["body"]:
            block = fn["body"]
            return block, block.index("captureBackdropRegionBitmap"), support

    raise AssertionError(
        "GlassCapturedBackdrop no longer reaches captureBackdropRegionBitmap from drawBehind"
    )


def _throttle_condition_matches(cond: str, time_source_match, interval_names, throttle_vars) -> bool:
    if _TIME_SOURCE_RE.search(cond):
        return True
    for name in interval_names:
        if re.search(rf"\b{re.escape(name)}\b", cond):
            return True
    for var in throttle_vars:
        if re.search(rf"\b{re.escape(var)}\b", cond):
            return True
    if re.search(
        r"\b\w*(?:last|cached|previous|capture|backdrop|frame|draw)\w*"
        r"(?:Ms|Time|At|Uptime)?\b",
        cond,
        re.IGNORECASE,
    ) and re.search(r">=|<=|>|<", cond):
        return True
    if re.search(
        r"shouldCapture|captureDue|isCaptureDue|canCapture|shouldRefresh|needsCapture|"
        r"fresh|cacheHit|throttle|interval|due",
        cond,
        re.IGNORECASE,
    ):
        return True
    return False


def _capture_is_throttle_guarded(block: str, capture_pos: int, ctx: dict) -> bool:
    for if_block in _if_blocks(block):
        cond = if_block["cond"]
        if not _throttle_condition_matches(cond, **ctx):
            continue
        if if_block["body_start"] <= capture_pos < if_block["body_end"]:
            return True
        if (
            if_block["body_end"] <= capture_pos
            and re.search(r"\breturn(?:@\w+)?\b", if_block["body"])
        ):
            return True
        if (
            if_block["else_start"] is not None
            and if_block["else_start"] <= capture_pos < if_block["else_end"]
        ):
            return True
    return False


def test_glass_captured_backdrop_throttles_capture_with_time_interval():
    """GlassCapturedBackdrop must gate captureBackdropRegionBitmap with a time-based interval."""
    text = _strip_comments(_read(THEME_FILE))
    body = _function_body_by_pattern(
        text, r"\bfun\s+GlassScope\.GlassCapturedBackdrop\s*\("
    )
    assert "captureBackdropRegionBitmap" in body, (
        "GlassCapturedBackdrop must still capture the backdrop region"
    )

    block, capture_pos, support = _backdrop_capture_analysis_block(text, body)
    helpers = _called_helper_functions(text, body)
    support = body + "\n" + "\n".join(fn["body"] for fn in helpers)

    # A monotonic/clock time source must be consulted near the capture.
    assert _TIME_SOURCE_RE.search(support), (
        "GlassCapturedBackdrop backdrop capture must use SystemClock.uptimeMillis() "
        "or an equivalent time source"
    )

    # A named Long interval/throttle/TTL constant must exist and be referenced by the capture path.
    all_constants = _interval_constant_names(text)
    assert all_constants, (
        "MaterialGlassTheme.kt must define a named time-based capture interval/throttle constant"
    )
    referenced_constants = [
        name
        for name in all_constants
        if re.search(rf"\b{re.escape(name)}\b", support)
    ]
    assert referenced_constants, (
        "GlassCapturedBackdrop must use the named backdrop capture interval constant"
    )

    # The timestamp state for the throttle/cache must live somewhere (e.g. holder.lastAttemptMs).
    assert re.search(
        r"\b(?:var|val)\s+last\w*(?:Capture|Draw|Bmp|Backdrop|Frame)?\w*(?:Ms|Time|At|Uptime)?\b"
        r"|\blastCapture\w*\b",
        support + "\n" + text,
        re.IGNORECASE,
    ), "backdrop capture must remember a last-capture timestamp for throttling/caching"

    # Track local aliases (e.g. `val throttleMs = GlassBackdropCapture.throttleIntervalMs...`)
    # so comparisons against aliases count as using the named interval constant.
    alias_names = set()
    for match in re.finditer(
        r"\b(?:val|var)\s+([A-Za-z_]\w*)\s*(?::[^=\n]+)?=\s*([^\n]*)", support
    ):
        alias, rhs = match.group(1), match.group(2)
        if any(re.search(rf"\b{re.escape(c)}\b", rhs) for c in referenced_constants):
            alias_names.add(alias)
    compared_names = referenced_constants + sorted(alias_names)

    # The interval constant (or an alias) must participate in a time-delta comparison,
    # e.g. `if (now - lastAttemptMs >= throttleMs)` or `sinceAttempt < throttleMs`.
    normalized_support = re.sub(r"\s+", " ", support)
    has_time_delta = bool(
        re.search(
            r"\b\w*(?:now|uptime|elapsed|time|clock)\w*\s*-\s*[\w.]+",
            normalized_support,
            re.IGNORECASE,
        )
    )
    assert has_time_delta, (
        "backdrop capture throttle must compare a time delta (e.g. now - lastAttemptMs)"
    )
    compared = False
    for line in support.splitlines():
        if not re.search(r">=|<=|>|<", line):
            continue
        if any(re.search(rf"\b{re.escape(name)}\b", line) for name in compared_names):
            compared = True
            break
    if not compared:
        for if_block in _if_blocks(support):
            cond = if_block["cond"]
            if re.search(r">=|<=|>|<", cond) and any(
                re.search(rf"\b{re.escape(name)}\b", cond) for name in compared_names
            ):
                compared = True
                break
    assert compared, (
        "backdrop capture interval constant must be checked against a time delta "
        "(e.g. sinceAttempt < throttleMs)"
    )

    # Variables that carry time/cache state; a guard mentioning them counts as a throttle check.
    throttle_vars = set()
    var_re = re.compile(r"\b(?:val|var)\s+([A-Za-z_]\w*)\s*(?::[^=\n]+)?=\s*([^\n]*)")
    for m in var_re.finditer(support):
        name, rhs = m.group(1), m.group(2)
        name_hint = bool(
            re.search(
                r"now|time|last|elapsed|uptime|tick|capture|throttl|interval|due|fresh|cache|bmp|bitmap|frame",
                name,
                re.IGNORECASE,
            )
        )
        rhs_hint = bool(
            _TIME_SOURCE_RE.search(rhs)
            or re.search(
                r"last\w*|capture|interval|throttl|due|fresh|cache|bmp|bitmap|refresh",
                rhs,
                re.IGNORECASE,
            )
        )
        if name_hint and rhs_hint:
            throttle_vars.add(name)
        elif re.search(r"should|captur|due|fresh|cache|throttl", name, re.IGNORECASE):
            throttle_vars.add(name)

    ctx = {
        "time_source_match": _TIME_SOURCE_RE.search(support),
        "interval_names": referenced_constants,
        "throttle_vars": throttle_vars,
    }
    assert _capture_is_throttle_guarded(block, capture_pos, ctx), (
        "GlassCapturedBackdrop calls captureBackdropRegionBitmap on every draw without "
        "a throttle/cache guard (if/early-return) around it"
    )


# ---------------------------------------------------------------------------
# 3. Host lifecycle cleanup
# ---------------------------------------------------------------------------


def _disposer_bodies(filename: str, names=("dispose", "detach", "release")) -> list:
    text = _strip_comments(_read(filename))
    funcs = _all_functions(text)
    bodies = []
    for fn in funcs:
        if fn["name"] in names:
            helpers = _called_helper_functions(text, fn["body"])
            expanded = fn["body"] + "\n" + "\n".join(h["body"] for h in helpers)
            bodies.append((fn, expanded))
    return bodies


def test_surface_and_header_detach_cancel_callbacks_and_dispose_composition():
    """Surface/Header controllers remove posted callbacks, attach listeners and Compose."""
    for filename in ("MaterialGlassSurfaceHost.kt", "MaterialGlassHeaderButtonHost.kt"):
        disposers = _disposer_bodies(filename, names=("detach",))
        assert disposers, f"{filename}: missing detach() lifecycle method"
        for fn, expanded in disposers:
            body = fn["body"]
            assert re.search(r"\bdisposed\s*=\s*true\b", body), (
                f"{filename}: detach() must mark the controller disposed"
            )
            assert re.search(r"\bif\s*\([^)]*disposed[^)]*\)\s*return\b", body), (
                f"{filename}: detach() must be idempotent (early return when disposed)"
            )
            assert re.search(
                r"removeCallbacks(?:AndMessages)?\s*\(", expanded
            ), f"{filename}: detach() must cancel posted callbacks"
            assert "removeOnAttachStateChangeListener" in expanded, (
                f"{filename}: detach() must remove its attach-state listener"
            )
            assert "disposeComposition" in expanded, (
                f"{filename}: detach()/cleanup helper must dispose the Compose composition"
            )
            assert "removeView" in expanded, (
                f"{filename}: detach()/cleanup helper must remove the guard container from its parent"
            )


def test_fab_and_tabs_dispose_release_composition_and_listeners():
    """Fab/Tabs controllers expose idempotent dispose() that tears down Compose resources."""
    for filename in ("MaterialGlassFabHost.kt", "MaterialGlassTabsHost.kt"):
        disposers = _disposer_bodies(filename, names=("dispose",))
        assert disposers, f"{filename}: missing dispose() lifecycle method"
        for fn, expanded in disposers:
            body = fn["body"]
            assert re.search(r"\b\w*\.?disposed\s*=\s*true\b", body), (
                f"{filename}: dispose() must mark render state disposed"
            )
            assert re.search(r"\bif\s*\([^)]*disposed[^)]*\)\s*return\b", body), (
                f"{filename}: dispose() must be idempotent"
            )
            assert "disposeComposition" in expanded, (
                f"{filename}: dispose() must release the Compose composition"
            )

    tabs_disposers = _disposer_bodies("MaterialGlassTabsHost.kt", names=("dispose",))
    assert any(
        "removeOnLayoutChangeListener" in expanded for _, expanded in tabs_disposers
    ), "MaterialGlassTabsHost dispose() must remove its parent layout listener"


def test_media_controls_host_disposes_controllers_and_clears_handler_callbacks():
    """Media host lifecycle cleanup cancels handler callbacks and releases/detaches Compose hosts."""
    text = _strip_comments(_read("MaterialGlassMediaControlsHost.kt"))

    # Existing native guard handler cleanup on detach must remain.
    detach_hooks = _functions_named(text, "onDetachedFromWindow")
    assert any(
        "removeCallbacks" in fn["body"] and "super.onDetachedFromWindow" in fn["body"]
        for fn in detach_hooks
    ), "Media long-press guard must cancel its Handler callback in onDetachedFromWindow()"

    cleanup_token_re = re.compile(
        r"disposeComposition\s*\(|removeView\s*\(|removeOnAttachStateChangeListener\s*\("
        r"|removeOnLayoutChangeListener\s*\(|removeCallbacks(?:AndMessages)?\s*\("
        r"|clearImage\s*\(|recycle\s*\("
    )
    controller_classes = [
        "TransportController",
        "IconButtonController",
        "ActionGroupController",
        "MiniPillBackdropController",
        "MiniButtonsController",
    ]

    # Pattern A (preferred): every controller exposes a disposal method that releases resources.
    controller_classes_bodies = {}
    for class_name in controller_classes:
        class_body = _class_body(text, class_name)
        assert class_body is not None, f"Media host missing controller class {class_name}"
        controller_classes_bodies[class_name] = class_body

    explicit_disposal_ok = True
    for class_name, class_body in controller_classes_bodies.items():
        disposers = [
            fn
            for fn in _all_functions(class_body)
            if re.search(r"dispose|detach|release|cleanup", fn["name"], re.IGNORECASE)
        ]
        if not disposers:
            explicit_disposal_ok = False
            continue
        for fn in disposers:
            helpers = _called_helper_functions(text, fn["body"])
            expanded = fn["body"] + "\n" + "\n".join(h["body"] for h in helpers)
            assert cleanup_token_re.search(expanded), (
                f"{class_name}.{fn['name']}() must release resources "
                "(disposeComposition/remove listener/remove view/cancel callbacks)"
            )

    # Pattern B: view-detach listener cleanup wired around the Compose host.
    detach_listener_cleanup = bool(
        re.search(
            r"onViewDetachedFromWindow[\s\S]{0,500}"
            r"(?:disposeComposition|removeOnAttachStateChangeListener|removeOnLayoutChangeListener"
            r"|removeCallbacks|removeView)",
            text,
        )
    )

    # Pattern C: lifecycle-safe Compose composition strategy + detachment guards in controller
    # invalidations (the existing Media host pattern). Every controller creation must opt into a
    # detach/lifecycle-disposing strategy and every invalidation hook must bail out when detached.
    strategy_count = len(
        re.findall(
            r"setViewCompositionStrategy\s*\(\s*ViewCompositionStrategy\."
            r"(?:DisposeOnDetachedFromWindowOrReleasedFromPool|DisposeOnViewTreeLifecycleDestroyed)\s*\)",
            text,
        )
    )
    detached_guard_count = len(
        re.findall(r"if\s*\(\s*!\s*view\.isAttachedToWindow\s*\)\s*return\b", text)
    )
    strategy_pattern_ok = (
        strategy_count >= len(controller_classes)
        and detached_guard_count >= len(controller_classes)
    )

    assert explicit_disposal_ok or detach_listener_cleanup or strategy_pattern_ok, (
        "Media hosts need lifecycle cleanup: per-controller dispose/detach/release methods, "
        "detach-listener cleanup, or dispose-on-detach composition strategies with detached guards"
    )


# ---------------------------------------------------------------------------
# 4. Public Java-facing API signatures
# ---------------------------------------------------------------------------

# Each entry: (kts filename, [raw declaration regexes], [(method, jvm_static, [param regexes])])
# Parameter regexes are matched against whitespace-normalized parameter lists.
API_SPECS = [
    (
        "MaterialGlassSwitchHost.kt",
        [r"\bobject\s+MaterialGlassSwitchHost\b"],
        [
            ("isActive", True, [r"cell\s*:\s*FrameLayout"]),
            ("sync", True, [r"legacySwitch\s*:\s*Switch\?", r"visible\s*:\s*Boolean"]),
            ("syncChecked", True, [r"legacySwitch\s*:\s*Switch\?", r"checked\s*:\s*Boolean"]),
            ("syncEnabled", True, [r"enabled\s*:\s*Boolean"]),
        ],
    ),
    (
        "MaterialGlassCheckboxHost.kt",
        [r"\bobject\s+MaterialGlassCheckboxHost\b"],
        [
            ("isActive", True, [r"cell\s*:\s*FrameLayout"]),
            ("sync", True, [r"legacyCheck\s*:\s*View\?", r"checked\s*:\s*Boolean", r"visible\s*:\s*Boolean"]),
            ("syncChecked", True, [r"cell\s*:\s*FrameLayout", r"checked\s*:\s*Boolean"]),
            ("syncEnabled", True, [r"enabled\s*:\s*Boolean"]),
            ("syncTranslationX", True, [r"cell\s*:\s*FrameLayout", r"translationX\s*:\s*Float"]),
        ],
    ),
    (
        "MaterialGlassRadioHost.kt",
        [r"\bobject\s+MaterialGlassRadioHost\b"],
        [
            ("isActive", True, [r"cell\s*:\s*FrameLayout"]),
            ("sync", True, [r"legacyRadio\s*:\s*View\?", r"selected\s*:\s*Boolean", r"visible\s*:\s*Boolean"]),
            ("syncSelected", True, [r"cell\s*:\s*FrameLayout", r"selected\s*:\s*Boolean"]),
            ("syncEnabled", True, [r"enabled\s*:\s*Boolean"]),
        ],
    ),
    (
        "MaterialGlassButtonHost.kt",
        [r"\bobject\s+MaterialGlassButtonHost\b"],
        [
            ("isActive", True, [r"button\s*:\s*FrameLayout"]),
            (
                "sync",
                True,
                [
                    r"button\s*:\s*FrameLayout",
                    r"label\s*:\s*CharSequence\?",
                    r"subLabel\s*:\s*CharSequence\?",
                    r"filled\s*:\s*Boolean",
                    r"neutral\s*:\s*Boolean",
                    r"enabled\s*:\s*Boolean",
                    r"visible\s*:\s*Boolean",
                ],
            ),
        ],
    ),
    (
        "MaterialGlassSliderHost.kt",
        [r"\bobject\s+MaterialGlassSliderHost\b"],
        [
            ("isActive", True, [r"host\s*:\s*FrameLayout"]),
            (
                "sync",
                True,
                [
                    r"host\s*:\s*FrameLayout",
                    r"fraction\s*:\s*Float",
                    r"steps\s*:\s*Int",
                    r"enabled\s*:\s*Boolean",
                    r"visible\s*:\s*Boolean",
                    r"listener\s*:\s*ChangeListener\?",
                ],
            ),
            ("syncValue", True, [r"host\s*:\s*FrameLayout", r"fraction\s*:\s*Float"]),
            ("isDragging", True, [r"host\s*:\s*FrameLayout"]),
        ],
    ),
    (
        "MaterialGlassSegmentedHost.kt",
        [r"\bobject\s+MaterialGlassSegmentedHost\b"],
        [
            ("isActive", True, [r"host\s*:\s*FrameLayout"]),
            (
                "sync",
                True,
                [
                    r"host\s*:\s*FrameLayout",
                    r"titles\s*:\s*List<CharSequence>\?",
                    r"selectedIndex\s*:\s*Int",
                    r"equalWidth\s*:\s*Boolean",
                    r"listener\s*:\s*SelectListener\?",
                ],
            ),
            ("syncSelected", True, [r"host\s*:\s*FrameLayout", r"selectedIndex\s*:\s*Int"]),
            ("invalidateBackdrop", True, [r"host\s*:\s*FrameLayout"]),
        ],
    ),
    (
        "MaterialGlassSearchHost.kt",
        [r"\bobject\s+MaterialGlassSearchHost\b"],
        [
            ("isActive", True, [r"field\s*:\s*FrameLayout"]),
            (
                "sync",
                True,
                [
                    r"field\s*:\s*FrameLayout",
                    r"backdropRoot\s*:\s*View\?",
                    r"legacyText\s*:\s*CharSequence\?",
                    r"hintText\s*:\s*CharSequence\?",
                    r"allowed\s*:\s*Boolean",
                    r"onTextChanged\s*:\s*TextCallback\?",
                    r"onClose\s*:\s*CloseCallback\?",
                ],
            ),
            ("syncText", True, [r"field\s*:\s*FrameLayout", r"legacyText\s*:\s*CharSequence\?"]),
            ("invalidateBackdrop", True, [r"field\s*:\s*FrameLayout"]),
        ],
    ),
    (
        "MaterialGlassFilterChipsHost.kt",
        [r"\bobject\s+MaterialGlassFilterChipsHost\b", r"\bdata\s+class\s+ChipEntry\b"],
        [
            ("isActive", True, [r"host\s*:\s*FrameLayout"]),
            (
                "sync",
                True,
                [
                    r"host\s*:\s*FrameLayout",
                    r"entries\s*:\s*List<ChipEntry>\?",
                    r"selectedId\s*:\s*Int",
                    r"allowed\s*:\s*Boolean",
                    r"listener\s*:\s*ChipSelectListener\?",
                ],
            ),
            ("invalidateBackdrop", True, [r"host\s*:\s*FrameLayout"]),
            ("syncSelected", True, [r"host\s*:\s*FrameLayout", r"selectedId\s*:\s*Int"]),
        ],
    ),
    (
        "MaterialGlassSurfaceHost.kt",
        [r"\bobject\s+MaterialGlassSurfaceHost\b", r"\bclass\s+SurfaceController\b"],
        [
            ("resolveActivityBackdropRoot", True, []),
            (
                "attachMenu",
                True,
                [r"parent\s*:\s*ViewGroup", r"backdropRoot\s*:\s*View\?", r"listener\s*:\s*AttachListener\?"],
            ),
            (
                "attachDialog",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"cornerDp\s*:\s*Float",
                    r"listener\s*:\s*AttachListener\?",
                ],
            ),
            (
                "attachSheet",
                True,
                [r"parent\s*:\s*ViewGroup", r"backdropRoot\s*:\s*View\?", r"listener\s*:\s*AttachListener\?"],
            ),
            ("isAttached", False, []),
            ("detach", False, []),
            ("setBackdropRoot", False, [r"root\s*:\s*View\?"]),
            ("setVisible", False, [r"visible\s*:\s*Boolean"]),
            (
                "syncToView",
                False,
                [r"target\s*:\s*View", r"padLeft\s*:\s*Int", r"padRight\s*:\s*Int"],
            ),
        ],
    ),
    (
        "MaterialGlassFabHost.kt",
        [r"\bobject\s+MaterialGlassFabHost\b", r"\bclass\s+Controller\b"],
        [
            (
                "create",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onAction\s*:\s*ActionListener",
                    r"onSimpleClick\s*:\s*SimpleCallback",
                    r"useMenu\s*:\s*Boolean",
                ],
            ),
            ("create", True, [r"onExpandedChanged\s*:\s*ExpandedListener\?"]),
            ("create", True, [r"onReady\s*:\s*Runnable\?"]),
            ("isRendered", False, []),
            ("dispose", False, []),
            ("updateBackdropRoot", False, [r"root\s*:\s*View\?"]),
            ("updateActions", False, [r"list\s*:\s*List<ActionEntry>"]),
            ("updateBottomOffset", False, [r"px\s*:\s*Int"]),
            ("setExpanded", False, [r"open\s*:\s*Boolean"]),
            ("invalidateBackdrop", False, []),
            ("invalidateBackdropSoft", False, []),
        ],
    ),
    (
        "MaterialGlassTabsHost.kt",
        [r"\bobject\s+MaterialGlassTabsHost\b", r"\bclass\s+Controller\b"],
        [
            (
                "create",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View",
                    r"onTabClick\s*:\s*TabClickListener",
                ],
            ),
            ("create", True, [r"account\s*:\s*Int", r"onTabLongClick\s*:\s*TabLongClickListener\?"]),
            ("create", True, [r"onReady\s*:\s*Runnable\?"]),
            ("isRendered", False, []),
            ("dispose", False, []),
            ("getHeightPx", False, []),
            ("updateTabs", False, [r"list\s*:\s*List<TabEntry>"]),
            ("updateSelected", False, [r"position\s*:\s*Int"]),
            ("updateBottomInset", False, [r"extraPx\s*:\s*Int"]),
            ("refreshAvatar", False, [r"account\s*:\s*Int"]),
            ("refreshTheme", False, []),
        ],
    ),
    (
        "MaterialGlassHeaderButtonHost.kt",
        [r"\bobject\s+MaterialGlassHeaderButtonHost\b", r"\bclass\s+Controller\b"],
        [
            ("isEnabledNow", True, []),
            ("create", True, [r"actionBar\s*:\s*ViewGroup"]),
            (
                "sync",
                False,
                [r"backButton\s*:\s*View\?", r"menu\s*:\s*ViewGroup\?", r"allowMutateHierarchy\s*:\s*Boolean"],
            ),
            ("isAttached", False, []),
            ("detach", False, []),
            ("ensureAtBack", False, []),
        ],
    ),
    (
        "MaterialGlassMediaControlsHost.kt",
        [
            r"\bobject\s+MaterialGlassMediaControlsHost\b",
            r"\bclass\s+TransportController\b",
            r"\bclass\s+IconButtonController\b",
            r"\bclass\s+ActionGroupController\b",
            r"\bclass\s+MiniPillBackdropController\b",
            r"\bclass\s+MiniButtonsController\b",
        ],
        [
            (
                "createTransportController",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onPlayingChange\s*:\s*PlayingToggle",
                    r"onReplay\s*:\s*TransportAction",
                    r"onForward\s*:\s*TransportAction",
                ],
            ),
            (
                "createSkipTransportController",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onPlayingChange\s*:\s*PlayingToggle",
                    r"onPrevious\s*:\s*TransportAction",
                    r"onNext\s*:\s*TransportAction",
                ],
            ),
            (
                "createArtworkTransportController",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onPlayingChange\s*:\s*PlayingToggle",
                    r"onPrevious\s*:\s*TransportAction",
                    r"onNext\s*:\s*TransportAction",
                ],
            ),
            (
                "createIconButtonController",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"iconType\s*:\s*Int",
                    r"onClick\s*:\s*TransportAction",
                ],
            ),
            (
                "createActionGroupController",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onAction\s*:\s*ActionCallback",
                ],
            ),
            (
                "createMiniPillBackdrop",
                True,
                [r"parent\s*:\s*ViewGroup", r"backdropRoot\s*:\s*View\?"],
            ),
            (
                "createMiniButtons",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"onPlayToggle\s*:\s*TransportAction",
                    r"onNext\s*:\s*TransportAction",
                    r"onClose\s*:\s*TransportAction",
                ],
            ),
            ("attachMiniButtonsLayoutParams", True, []),
            ("updatePlaying", False, [r"isPlaying\s*:\s*Boolean"]),
            ("updateScale", False, [r"scale\s*:\s*Float"]),
            ("updateModes", False, [r"showModes\s*:\s*Boolean", r"repeatMode\s*:\s*Int"]),
            ("updateAccentColor", False, [r"accentArgb\s*:\s*Int"]),
            ("setActive", False, [r"active\s*:\s*Boolean"]),
            ("updateActions", False, [r"actions\s*:\s*List<String>", r"island\s*:\s*Boolean"]),
            ("updateStates", False, [r"speedActive\s*:\s*Boolean", r"likeActive\s*:\s*Boolean"]),
            ("setCornerRadiusDp", False, [r"radiusDp\s*:\s*Float"]),
            ("setMorphProgress", False, [r"progress\s*:\s*Float"]),
            ("updateProgress", False, [r"progress\s*:\s*Float"]),
            ("setBackdropRoot", False, [r"root\s*:\s*View\?"]),
            ("invalidateBackdrop", False, []),
        ],
    ),
    (
        "MaterialGlassSnackbarHost.kt",
        [r"\bobject\s+MaterialGlassSnackbarHost\b", r"\bclass\s+Controller\b"],
        [
            (
                "create",
                True,
                [
                    r"parent\s*:\s*ViewGroup",
                    r"backdropRoot\s*:\s*View\?",
                    r"initialMessage\s*:\s*CharSequence\?",
                    r"initialActionLabel\s*:\s*CharSequence\?",
                    r"onAction\s*:\s*ActionCallback\?",
                    r"onDismiss\s*:\s*ActionCallback\?",
                ],
            ),
            ("defaultParams", True, []),
            ("show", False, [r"text\s*:\s*String", r"action\s*:\s*String\?"]),
            ("hide", False, []),
            ("detach", False, []),
        ],
    ),
]


def _declarations_named(text: str, name: str) -> list:
    """Return function signature info for all `fun <name>(` declarations in text."""
    declarations = []
    pattern = re.compile(rf"\bfun\s+{re.escape(name)}\s*\(")
    for match in pattern.finditer(text):
        open_idx = match.end() - 1
        close = _match_paren(text, open_idx)
        declarations.append(
            {
                "params": re.sub(r"\s+", " ", text[open_idx + 1 : close]).strip(),
                "pos": match.start(),
            }
        )
    return declarations


def _has_jvm_static_annotation(text: str, fun_pos: int) -> bool:
    line_start = text.rfind("\n", 0, fun_pos) + 1
    if "@JvmStatic" in text[line_start:fun_pos]:
        return True
    idx = line_start
    for _ in range(6):
        if idx <= 0:
            break
        end = idx - 1
        start = text.rfind("\n", 0, end) + 1
        line = text[start:end].strip()
        if line.startswith("@"):
            if line.startswith("@JvmStatic"):
                return True
            idx = start
        else:
            break
    return False


@pytest.mark.parametrize(
    "filename,decl_regexes,method_specs",
    API_SPECS,
    ids=[spec[0].replace("MaterialGlass", "").replace("Host.kt", "").replace(".kt", "") for spec in API_SPECS],
)
def test_host_public_java_facing_api_signatures(filename, decl_regexes, method_specs):
    """Public host objects/controllers and @JvmStatic bridge methods remain available to Java."""
    text = _strip_comments(_read(filename))

    for pattern in decl_regexes:
        assert re.search(pattern, text), (
            f"{filename}: missing required declaration matching /{pattern}/"
        )

    for method_name, must_be_jvm_static, param_patterns in method_specs:
        declarations = _declarations_named(text, method_name)
        assert declarations, f"{filename}: missing public method {method_name}(...)"
        if must_be_jvm_static:
            assert any(
                _has_jvm_static_annotation(text, decl["pos"]) for decl in declarations
            ), f"{filename}: {method_name}(...) must keep @JvmStatic for Java callers"

        matching = [
            decl
            for decl in declarations
            if all(re.search(pattern, decl["params"]) for pattern in param_patterns)
        ]
        assert matching, (
            f"{filename}: {method_name}(...) no longer has the expected parameter signature "
            f"(expected patterns {param_patterns!r}; found {[d['params'] for d in declarations]!r})"
        )


# ---------------------------------------------------------------------------
# 5. Cross-file regressions: Tabs/FAB, Sliders, Player, Addons, Icons
# ---------------------------------------------------------------------------


def _read_repo(rel_path: str) -> str:
    path = REPO_ROOT / rel_path
    assert path.is_file(), f"missing source file: {path}"
    return path.read_text(encoding="utf-8")


def test_main_tabs_clear_views_and_no_double_dp():
    """MainTabsActivity disposes materialGlassTabs in clearViews() and avoids double-dp()."""
    tabs_activity = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java")
    assert "MainTabsUiHelper.getTabsViewHeightDp()" in tabs_activity
    assert "MainTabsUiHelper.getTabsViewHeight(0)" not in tabs_activity
    assert "materialGlassTabs.getView().getParent() != tabsViewWrapper" in tabs_activity

    clear_idx = tabs_activity.find("public void clearViews()")
    assert clear_idx != -1, "MainTabsActivity.clearViews() not found"
    open_brace = tabs_activity.find("{", clear_idx)
    close_brace = _match_brace(tabs_activity, open_brace)
    clear_body = tabs_activity[open_brace + 1 : close_brace]
    assert "materialGlassTabs.dispose()" in clear_body
    assert "materialGlassTabs = null;" in clear_body

    tabs_layout = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/MainTabsLayout.java")
    assert "dp(MainTabsUiHelper.getBackgroundRadius())" not in tabs_layout


def test_dialogs_fab_clear_views_and_shape_fallback():
    """DialogsActivity disposes materialGlassFab in clearViews() and supports all 44 Md3AvatarShapes."""
    dialogs = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java")
    assert "AppearanceConfig.fabShape()" in dialogs
    assert "AppearanceConfig.fabActiveShape()" in dialogs
    assert "materialGlassFab.getView().getParent() != rootView" in dialogs
    assert not re.search(
        r"fabShape\s*>=\s*0\s*&&\s*fabShape\s*<\s*2\s*&&\s*fabActiveShape\s*>=\s*0\s*&&\s*fabActiveShape\s*<\s*2",
        dialogs,
    )
    assert re.search(r"isMaterialGlassFabShapeSupported\s*\(\s*\)\s*\{\s*return\s+true\s*;", dialogs)
    assert re.search(r"updateFullConfig\([^;]*fabShape\s*,\s*fabActiveShape", dialogs, re.S)

    fab_host = _strip_comments(_read("MaterialGlassFabHost.kt"))
    assert "Md3AvatarShapes.SHAPES_COUNT" in fab_host
    assert "Md3AvatarShapes.getShapePath(" in fab_host
    assert "Md3AvatarShapes.getMorphPath(" in fab_host
    assert "fabCustomPath = fabCustomPath" in fab_host

    clear_idx = dialogs.find("public void clearViews()")
    assert clear_idx != -1, "DialogsActivity.clearViews() not found"
    open_brace = dialogs.find("{", clear_idx)
    close_brace = _match_brace(dialogs, open_brace)
    clear_body = dialogs[open_brace + 1 : close_brace]
    assert "materialGlassFab.dispose()" in clear_body
    assert "materialGlassFab = null;" in clear_body


def test_slider_host_opaque_thumb_and_is_dragging():
    """MaterialGlassSliderHost uses opaque thumbColor (no double-alpha) and exposes isDragging."""
    slider = _strip_comments(_read("MaterialGlassSliderHost.kt"))
    assert re.search(r"\bthumbColor\s*=\s*activeColor\b", slider)
    assert not re.search(r"\bthumbColor\s*=\s*activeColor\.copy\(", slider)
    assert re.search(r"@JvmStatic\s+fun\s+isDragging\s*\(\s*host\s*:\s*FrameLayout\s*\)\s*:\s*Boolean", slider)
    assert "if (state.isDragging) return" in slider

    seekbar = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/Components/SeekBarView.java")
    assert "MaterialGlassSliderHost.isDragging(this)" in seekbar


def test_hosts_invalidate_glass_backdrop_capture():
    """GlassBackdropCapture.invalidate is exposed and called across backdrop-backed hosts."""
    theme = _strip_comments(_read(THEME_FILE))
    assert "object GlassBackdropCapture" in theme
    assert re.search(r"\bfun\s+invalidate\s*\(", theme)

    for host in (
        "MaterialGlassTabsHost.kt",
        "MaterialGlassFabHost.kt",
        "MaterialGlassMediaControlsHost.kt",
        "MaterialGlassSearchHost.kt",
        "MaterialGlassFilterChipsHost.kt",
        "MaterialGlassSegmentedHost.kt",
        "MaterialGlassSnackbarHost.kt",
        "MaterialGlassSurfaceHost.kt",
    ):
        text = _strip_comments(_read(host))
        assert "GlassBackdropCapture.invalidate(" in text, (
            f"{host}: expected GlassBackdropCapture.invalidate(...) call"
        )


def test_player_sheet_decouples_glass_and_preserves_mini_player():
    """PlayerSheet decouples glass material from full-bleed layout and BottomSheet excludes it."""
    sheet = _read_repo("TMessagesProj/src/main/java/app/exteraless/player/PlayerSheet.java")
    assert "artworkBackdropView" not in sheet
    assert "playerBackdropView" in sheet
    assert "public static void onStyleSettingsChanged()" in sheet
    assert "isFullBleedArtwork()" in sheet

    presets = _read_repo("TMessagesProj/src/main/java/app/exteraless/settings/UiStylePresetHelper.java")
    apply_idx = presets.find("private static void applyLiquidGlass()")
    assert apply_idx != -1, "UiStylePresetHelper.applyLiquidGlass() not found"
    open_brace = presets.find("{", apply_idx)
    close_brace = _match_brace(presets, open_brace)
    apply_body = presets[open_brace + 1 : close_brace]
    assert "md3MiniPlayer.setConfigBool(false)" not in apply_body

    bottom_sheet = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/ActionBar/BottomSheet.java")
    assert "private static boolean solegramGlass()" not in bottom_sheet
    assert "private boolean solegramGlass()" in bottom_sheet
    sg_idx = bottom_sheet.find("private boolean solegramGlass()")
    open_brace = bottom_sheet.find("{", sg_idx)
    close_brace = _match_brace(bottom_sheet, open_brace)
    sg_body = bottom_sheet[open_brace + 1 : close_brace]
    assert "PlayerSheet" in sg_body


def test_no_bundled_tor_or_vosk_in_main_app():
    """Main app source must not reference bundled Tor/IPtProxy/Vosk packages directly."""
    banned = re.compile(r"\b(?:org\.torproject\.jni|net\.freehaven\.tor|IPtProxy|org\.vosk)\b")
    hits = []
    src_root = REPO_ROOT / "TMessagesProj" / "src"
    for path in src_root.rglob("*"):
        if path.suffix not in (".java", ".kt", ".xml"):
            continue
        text = path.read_text(encoding="utf-8", errors="ignore")
        if banned.search(text):
            hits.append(str(path.relative_to(REPO_ROOT)))
    assert not hits, f"unexpected bundled Tor/Vosk references in: {hits}"


def test_no_material_icons_extended_in_gradle():
    """No Gradle build script may depend on material-icons-extended."""
    hits = []
    for ext in ("*.gradle", "*.kts"):
        for path in REPO_ROOT.rglob(ext):
            if ".git" in path.parts:
                continue
            text = path.read_text(encoding="utf-8", errors="ignore")
            if "material-icons-extended" in text:
                hits.append(str(path.relative_to(REPO_ROOT)))
    assert not hits, f"unexpected material-icons-extended references in: {hits}"


def test_gpu_backdrop_draw_sharp_and_listeners():
    """GlassSourceRenderNode exposes drawSharp + listeners and MaterialGlassTheme uses GPU fast path."""
    source_node = _read_repo("TMessagesProj/src/main/java/org/telegram/utils/glass/source/GlassSourceRenderNode.java")
    for sig in (
        "public long getInvalidationVersion()",
        "public void addInvalidationListener(",
        "public void removeInvalidationListener(",
        "public void notifyInvalidated()",
        "public boolean isInRecording()",
        "public boolean drawSharp(",
    ):
        assert sig in source_node, f"GlassSourceRenderNode missing: {sig}"

    theme = _strip_comments(_read(THEME_FILE))
    assert "glassSource: GlassSourceRenderNode? = null" in theme
    assert "private fun computeBackdropTransform(" in theme
    assert "source.addInvalidationListener(listener)" in theme
    assert "source.removeInvalidationListener(listener)" in theme
    assert "source.drawSharp(" in theme
    assert "Build.VERSION_CODES.UPSIDE_DOWN_CAKE" in theme
    assert "!source.inRecording()" in theme

    player_sheet = _read_repo("TMessagesProj/src/main/java/app/exteraless/player/PlayerSheet.java")
    assert "isComposeGlassSourceActive()" in player_sheet
    assert "composeSourceActive ? 0f" in player_sheet
    player_mini = _read_repo("TMessagesProj/src/main/java/app/exteraless/player/PlayerMiniView.java")
    assert "factory.getSource() instanceof GlassSourceRenderNode" in player_mini
    assert "public void setGlassSource(GlassSourceRenderNode source)" in player_mini


def test_dialogs_parent_tabs_glass_invalidation_callback():
    """DialogsActivity overrides setParentTabsGlassInvalidationCallback and invokes it on invalidations."""
    dialogs = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java")
    assert re.search(
        r"@Override\s+public\s+void\s+setParentTabsGlassInvalidationCallback\s*\(\s*Runnable\s+callback\s*\)",
        dialogs,
    )
    assert dialogs.count("parentTabsGlassInvalidationCallback.run();") >= 2
    assert "MaterialGlassSearchHost.setGlassSource(fragmentSearchField, iBlur3SourceGlass)" in dialogs
    assert "filterTabsView.setGlassSource(iBlur3SourceGlass)" in dialogs
    assert "materialGlassFab.setGlassSource(iBlur3SourceGlass, sourceRoot)" in dialogs


def test_fab_menu_border_after_graphics_layer_and_outline_borderless():
    """GlassFabMenu places item border after graphicsLayer; OUTLINE style is optically borderless."""
    fab_menu = _strip_comments(
        _read_repo("TMessagesProj_Modules/materialglass/src/main/java/dev/supergooey/materialglass/components/GlassFabMenu.kt")
    )
    gl_idx = fab_menu.find(".graphicsLayer { alpha = contentAlpha }")
    border_idx = fab_menu.find("Modifier.border(", gl_idx)
    assert gl_idx != -1, "GlassFabMenu missing .graphicsLayer { alpha = contentAlpha }"
    assert border_idx > gl_idx, "GlassFabMenu Modifier.border must appear after graphicsLayer"
    assert "fabCustomPath:" in fab_menu
    assert "MAX_GLASS_SHAPES" in fab_menu

    fab_host = _strip_comments(_read("MaterialGlassFabHost.kt"))
    assert re.search(r"\bval\s+itemBorderColor\s*=\s*Color\.Transparent\b", fab_host)
    assert re.search(r"\bval\s+itemBorderWidth\s*=\s*0\.dp\b", fab_host)


def test_filter_tabs_preserves_spanned_local_icons_and_syncs():
    """FilterTabsView preserves Spanned titles, forwards localIconId/glassSource, and syncs on icon refresh."""
    filter_tabs = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/Components/FilterTabsView.java")
    assert "public void setGlassSource(GlassSourceRenderNode source)" in filter_tabs
    assert "label != null ? label : \"\"" in filter_tabs
    assert "tab.localIconId" in filter_tabs
    assert "tab.noanimate" in filter_tabs
    refresh_idx = filter_tabs.find("private void refreshLocalFolderIcons()")
    assert refresh_idx != -1, "FilterTabsView.refreshLocalFolderIcons() not found"
    open_brace = filter_tabs.find("{", refresh_idx)
    close_brace = _match_brace(filter_tabs, open_brace)
    assert "syncMaterialGlassChips();" in filter_tabs[open_brace + 1 : close_brace]

    chips_host = _strip_comments(_read("MaterialGlassFilterChipsHost.kt"))
    assert "val title: CharSequence" in chips_host
    assert "val localIconId: Long = 0L" in chips_host
    assert "fun setGlassSource(host: FrameLayout, source: GlassSourceRenderNode?)" in chips_host
    assert "private fun AnimatedEmojiIcon(" in chips_host
    assert "private fun ChipTitleText(" in chips_host


def test_main_tabs_popup_anchor_sync_layout_and_scrim_disabled():
    """MainTabsActivity synchronously lays out materialGlassPopupAnchor and disables scrim on all 6 selectors."""
    tabs = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java")
    assert "materialGlassPopupAnchor.measure(" in tabs
    assert "materialGlassPopupAnchor.layout(" in tabs
    assert tabs.count("setDrawScrim(false)") >= 6
    assert "pageSource.drawSharp(" in tabs
    assert "miniPlayer.setGlassSource(iBlur3SourceTabGlass)" in tabs
    assert "materialGlassTabs.setGlassSource(iBlur3SourceTabGlass)" in tabs


def test_liquid_controls_setting_and_seekbar_unblocked():
    """LiquidGlassSettingsActivity restores ID_LIQUID_CONTROLS and SeekBarView no longer gates liquid on MD3."""
    settings = _read_repo("TMessagesProj/src/main/java/app/exteraless/settings/LiquidGlassSettingsActivity.java")
    assert "UItem.asCheck(ID_LIQUID_CONTROLS" in settings
    assert "case ID_LIQUID_CONTROLS:" in settings
    assert "UiStylePresetHelper.dispatchLiveStyleRefresh(this)" in settings

    config = _read_repo("TMessagesProj/src/main/java/app/exteraless/glass/LiquidGlassConfig.java")
    assert 'p.getBoolean(PREFIX + "liquidControls", glassOn)' in config

    seekbar = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/Components/SeekBarView.java")
    assert "needCustomDraw() != SLIDER_STYLE_MD3" not in seekbar
    assert "MaterialGlassSliderHost.shouldSuppressCanvas(this)" in seekbar


def test_slide_choose_view_extends_frame_layout_and_wires_slider_host():
    """SlideChooseView extends FrameLayout and wires Compose MaterialGlassSliderHost + LiquidControls."""
    slide = _read_repo("TMessagesProj/src/main/java/org/telegram/ui/Components/SlideChooseView.java")
    assert "public class SlideChooseView extends FrameLayout" in slide
    assert "MaterialGlassSliderHost.sync(" in slide
    assert "MaterialGlassSliderHost.syncValue(" in slide
    assert "MaterialGlassSliderHost.shouldSuppressCanvas(sliderHost)" in slide
    assert "MaterialGlassSliderHost.isActive(sliderHost)" in slide
    assert "LiquidControls.drawSliderThumb(" in slide
    assert "LiquidControls.clipOutThumb(" in slide

    slider_host = _strip_comments(_read("MaterialGlassSliderHost.kt"))
    assert re.search(
        r"@JvmStatic\s+fun\s+shouldSuppressCanvas\s*\(\s*host\s*:\s*FrameLayout\s*\)\s*:\s*Boolean",
        slider_host,
    )
