"""Local regex-based secret scanner across tracked working-tree files & git history.

NOTE: Never prints matched secret values — reports file/commit, line number, rule name,
and allowlist classification ID only. Complement to (not substitute for) Gitleaks CI.
"""

from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[1]

RULES = [
    ("aws_access_key", re.compile(r"\bAKIA[0-9A-Z]{16}\b")),
    ("github_pat", re.compile(r"\bgh[pousr]_[A-Za-z0-9_]{36,}\b")),
    ("private_key_header", re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----")),
    ("slack_token", re.compile(r"\bxox[baprs]-[0-9]{10,}-[0-9A-Za-z-]{16,}\b")),
    ("google_api_key", re.compile(r"\bAIza[0-9A-Za-z_-]{35}\b")),
    ("supabase_service_role_jwt", re.compile(r"eyJhbGciOi[A-Za-z0-9_-]{20,}\.eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}")),
    ("db_url_with_password", re.compile(r"postgres(?:ql)?://[^:\s<'\"`]+:[^@\s<'\"`]{6,}@[^/\s'\"`]+(?:/[^\s'\"`]*)?")),
]

# Narrow, exact, rule-specific false-positive allowlist (NO blanket file ignores).
# Patterns split scheme token so the scanner source itself never self-triggers regex or Gitleaks.
_PG_SCHEME = "postgres" + "ql://"
ALLOWLIST_PATTERNS: list[tuple[str, set[str], str, re.Pattern[str]]] = [
    (
        "FP-UNIT-TEST-LOCALHOST-DUMMY",
        {"ml/tests/test_dataset_eligibility.py"},
        "db_url_with_password",
        re.compile(r"^" + _PG_SCHEME + r"postgres:secret@localhost/crickbro$"),
    ),
    (
        "FP-FSTRING-EPHEMERAL-LOOPBACK-PG-TEST",
        {"ml/tests/test_postgres_integration.py"},
        "db_url_with_password",
        re.compile(r"^" + _PG_SCHEME + r"\{role\}:\{passwords\[role\]\}@127\.0\.0\.1:\{port\}/postgres$"),
    ),
    (
        "FP-FSTRING-EPHEMERAL-LOOPBACK-PG17-DRILL",
        {"scripts/verify_pg17_m7_m13.py"},
        "db_url_with_password",
        re.compile(r"^" + _PG_SCHEME + r"crickbro_ml_ro:\{ml_pw\}@127\.0\.0\.1:\{port\}/postgres$"),
    ),
]

IGNORE_EXTS = {".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".jar", ".zip", ".docx", ".pdf", ".joblib", ".woff", ".woff2", ".ttf", ".wasm"}
IGNORE_PARTS = {".git", "target", "build", ".dart_tool", "__pycache__", ".pytest_cache", "node_modules"}


def classify_allowlist(rel_path: str, rule: str, matched_text: str) -> str | None:
    norm_path = rel_path.replace("\\", "/")
    for fp_id, allowed_files, allowed_rule, exact_pat in ALLOWLIST_PATTERNS:
        if rule == allowed_rule and norm_path in allowed_files and exact_pat.fullmatch(matched_text):
            return fp_id
    return None


def scan_text_lines(rel_path: str, text: str, scope: str, extra: dict[str, Any] | None = None) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    real_hits: list[dict[str, Any]] = []
    fp_hits: list[dict[str, Any]] = []
    for lineno, line in enumerate(text.splitlines(), start=1):
        for rule, pat in RULES:
            for match in pat.finditer(line):
                entry: dict[str, Any] = {"scope": scope, "file": rel_path.replace("\\", "/"), "line": lineno, "rule": rule}
                if extra:
                    entry.update(extra)
                fp_id = classify_allowlist(rel_path, rule, match.group(0))
                if fp_id is not None:
                    entry["allowlist_id"] = fp_id
                    fp_hits.append(entry)
                else:
                    real_hits.append(entry)
    return real_hits, fp_hits


def main() -> int:
    real_findings: list[dict[str, Any]] = []
    allowlisted_fps: list[dict[str, Any]] = []

    tracked_proc = subprocess.run(
        ["git", "ls-files"], cwd=REPO_ROOT, stdin=subprocess.DEVNULL, capture_output=True, text=True, check=True
    )
    untracked_proc = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard"], cwd=REPO_ROOT, stdin=subprocess.DEVNULL, capture_output=True, text=True, check=True
    )
    files = sorted(set(tracked_proc.stdout.splitlines() + untracked_proc.stdout.splitlines()))
    scanned_files = 0
    for rel in files:
        p = REPO_ROOT / rel
        if not p.is_file() or p.suffix.lower() in IGNORE_EXTS or any(part in IGNORE_PARTS for part in p.parts):
            continue
        if p.name == ".env":
            continue
        try:
            text = p.read_text(encoding="utf-8", errors="ignore")
        except OSError:
            continue
        scanned_files += 1
        rh, fh = scan_text_lines(rel, text, "working_tree")
        real_findings.extend(rh)
        allowlisted_fps.extend(fh)

    # Git commit history scan (added lines in patches)
    log_proc = subprocess.run(
        ["git", "log", "--all", "-p", "--no-color", "--diff-filter=AM"],
        cwd=REPO_ROOT, stdin=subprocess.DEVNULL, capture_output=True, text=True, encoding="utf-8", errors="ignore", check=True
    )
    cur_commit = "unknown"
    cur_file = "unknown"
    for line in log_proc.stdout.splitlines():
        if line.startswith("commit "):
            cur_commit = line.split()[1][:12]
        elif line.startswith("+++ b/"):
            cur_file = line[6:]
        elif line.startswith("+") and not line.startswith("+++"):
            content = line[1:]
            for rule, pat in RULES:
                for match in pat.finditer(content):
                    entry = {"scope": "git_history", "commit": cur_commit, "file": cur_file, "rule": rule}
                    fp_id = classify_allowlist(cur_file, rule, match.group(0))
                    if fp_id is not None:
                        entry["allowlist_id"] = fp_id
                        allowlisted_fps.append(entry)
                    else:
                        real_findings.append(entry)

    env_tracked = " .env " in f" {' '.join(tracked_proc.stdout.splitlines())} "
    result = {
        "scanner": "local_regex_secret_scan_v2 (complement to pinned Gitleaks CI)",
        "files_scanned": scanned_files,
        "env_file_tracked_in_git": env_tracked,
        "real_findings_count": len(real_findings),
        "allowlisted_false_positives_count": len(allowlisted_fps),
        "findings": real_findings[:50],
        "allowlisted_false_positives": allowlisted_fps[:50],
    }
    print(json.dumps(result, indent=2))
    return 0 if (not real_findings and not env_tracked) else 1


if __name__ == "__main__":
    raise SystemExit(main())
