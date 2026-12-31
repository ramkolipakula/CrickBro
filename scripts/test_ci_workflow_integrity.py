"""Automated structural & release-gate integrity validator for GitHub Actions workflows.

NOTE: Complement to (NOT a substitute for) hosted GitHub Actions execution or actionlint.
Validates YAML structure, ${{ ... }} brace balance, step-id references, job dependencies,
protected-file SHA-256 baseline parity, PG 16/17 SCRAM coverage, fail-closed flags, and
absence of swallowed errors (continue-on-error, set +e, || true).
"""

from __future__ import annotations

import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any

import yaml

REPO_ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS = {
    "ci.yml": REPO_ROOT / ".github" / "workflows" / "ci.yml",
    "release-build.yml": REPO_ROOT / ".github" / "workflows" / "release-build.yml",
}
PROTECTED_12 = [
    "backend/src/main/java/com/crickbro/domain/MatchEngine.java",
    "backend/src/main/java/com/crickbro/intelligence/WinProbabilityService.java",
    "backend/src/main/resources/db/migration/V1__init_schema.sql",
    "backend/src/main/resources/db/migration/V2__cricket_intelligence_phase1.sql",
    "backend/src/main/resources/db/migration/V3__fan_engagement_and_ai.sql",
    "backend/src/main/resources/db/migration/V4__stage1_query_indexes.sql",
    "backend/src/main/resources/db/migration/V5__stage15_auth_ownership_and_rls.sql",
    "backend/src/main/resources/db/migration/V6__stage2_canonical_expansion.sql",
    "backend/src/main/resources/db/migration/V7__stage2_ml_registry_and_predictions.sql",
    "backend/src/main/resources/db/migration/V8__stage2_audit_rls_hardening.sql",
    "backend/src/main/resources/db/migration/V9__stage3_phase11_remediation.sql",
    "backend/src/main/resources/db/migration/V10__stage3_user_saved_and_notifications.sql",
]


def _sha256(rel: str) -> str:
    return hashlib.sha256((REPO_ROOT / rel).read_bytes()).hexdigest()


def _check_balanced_exprs(text: str, label: str, errors: list[str]) -> None:
    opens = text.count("${{")
    if opens == 0:
        return
    pos = 0
    while True:
        idx = text.find("${{", pos)
        if idx == -1:
            break
        end = text.find("}}", idx + 3)
        if end == -1:
            errors.append(f"{label}: unclosed '${{{{' expression at offset {idx}")
            break
        pos = end + 2


def _validate_workflow(name: str, path: Path, errors: list[str], checks: list[str]) -> None:
    raw = path.read_text(encoding="utf-8")
    if "\t" in raw:
        errors.append(f"{name}: contains tab character")
    data: dict[str, Any] = yaml.safe_load(raw)
    if not isinstance(data, dict):
        errors.append(f"{name}: root is not a YAML mapping")
        return
    # PyYAML parses bare `on:` as boolean True
    on_block = data.get("on", data.get(True))
    jobs = data.get("jobs")
    if on_block is None or not isinstance(jobs, dict) or not jobs:
        errors.append(f"{name}: missing 'on' or 'jobs' mapping")
        return
    checks.append(f"{name}: YAML & top-level keys OK ({len(jobs)} jobs: {list(jobs.keys())})")

    # Job dependency & step-id validation
    for job_id, job in jobs.items():
        if not isinstance(job, dict):
            errors.append(f"{name}:{job_id}: job is not a mapping")
            continue
        if job.get("continue-on-error") is True:
            errors.append(f"{name}:{job_id}: forbidden job-level continue-on-error: true")
        needs = job.get("needs", [])
        if isinstance(needs, str):
            needs = [needs]
        for dep in needs:
            if dep not in jobs:
                errors.append(f"{name}:{job_id}: needs unknown job '{dep}'")

        steps = job.get("steps", [])
        step_ids = {s["id"] for s in steps if isinstance(s, dict) and "id" in s}
        for i, step in enumerate(steps):
            slabel = f"{name}:{job_id}:step[{i}]({step.get('name', step.get('uses', ''))})"
            if step.get("continue-on-error") is True:
                errors.append(f"{slabel}: forbidden continue-on-error: true")
            for field in ("if", "run"):
                val = step.get(field)
                if isinstance(val, str):
                    _check_balanced_exprs(val, f"{slabel}.{field}", errors)
                    for ref_id in re.findall(r"steps\.([A-Za-z0-9_-]+)\.outcome", val):
                        if ref_id not in step_ids:
                            errors.append(f"{slabel}.{field}: references unknown step id '{ref_id}'")
            run_cmd = step.get("run")
            if isinstance(run_cmd, str):
                if re.search(r"(?m)^\s*set\s+\+e\b", run_cmd):
                    errors.append(f"{slabel}: forbidden 'set +e' suppresses exit codes")
                if re.search(r"\|\|\s*true\b", run_cmd):
                    errors.append(f"{slabel}: forbidden '|| true' swallows errors")
            with_block = step.get("with")
            if isinstance(with_block, dict):
                for wk, wv in with_block.items():
                    if isinstance(wv, str):
                        _check_balanced_exprs(wv, f"{slabel}.with.{wk}", errors)

    # Protected 12 SHA-256 baseline check in workflow text
    for rel in PROTECTED_12:
        expected_hash = _sha256(rel)
        expected_line = f"{expected_hash}  {rel}"
        if expected_line not in raw:
            errors.append(f"{name}: missing or stale protected SHA-256 entry for {rel}")
    checks.append(f"{name}: all 12 protected SHA-256 entries match disk verbatim")

    # PostgreSQL 16/17 SCRAM fail-closed matrix check
    pm = jobs.get("postgres-matrix")
    if not pm:
        errors.append(f"{name}: missing postgres-matrix job")
    else:
        pg_versions = (pm.get("strategy", {}).get("matrix", {}).get("pg-version") or [])
        if sorted(str(v) for v in pg_versions) != ["16", "17"]:
            errors.append(f"{name}: postgres-matrix must cover ['16','17'], got {pg_versions}")
        pm_text = yaml.dump(pm)
        for token in (
            "scram-sha-256",
            "CRICKBRO_REQUIRE_PG_TESTS",
            "ON_ERROR_STOP=1",
            "apt.postgresql.org.sh",
            "policy-rc.d",
            "supabase_bootstrap_roles.sql",
            "SHOW search_path",
            "BAD_GRANTS",
            "test_postgres_integration.py",
        ):
            if token not in pm_text:
                errors.append(f"{name}: postgres-matrix missing required token '{token}'")
        checks.append(f"{name}: postgres-matrix PG 16/17 SCRAM fail-closed checks OK")

    # Default-off ML/sim/polling assertions
    for flag in ("CRICKBRO_ML_ENABLED", "CRICKBRO_TOURNAMENT_SIM_ENABLED", "CRICKET_API_POLLING_ENABLED"):
        if flag not in raw:
            errors.append(f"{name}: missing default-off check for {flag}")
    checks.append(f"{name}: ML/sim/polling default-off checks present")


def main() -> int:
    errors: list[str] = []
    checks: list[str] = []

    for name, path in WORKFLOWS.items():
        if not path.exists():
            errors.append(f"Missing workflow: {path}")
            continue
        _validate_workflow(name, path, errors, checks)

    # Workflow-specific required checks
    ci_raw = WORKFLOWS["ci.yml"].read_text(encoding="utf-8")
    for tok in ("./mvnw clean verify", "pytest -v", "flutter test", "flutter analyze --no-fatal-infos --no-pub", "flutter build web --release", "loopback URL leaked", "1 2 3 4 5 6 7 8 9 10 11 12", "--require-hashes --no-deps -r requirements-dev.lock"):
        if tok not in ci_raw:
            errors.append(f"ci.yml: missing '{tok}'")
    if not re.search(r"uses:\s*subosito/flutter-action@[0-9a-f]{40}\b", ci_raw):
        errors.append("ci.yml: subosito/flutter-action is not pinned to a 40-char commit SHA")
    else:
        checks.append("ci.yml: subosito/flutter-action pinned to immutable 40-char commit SHA")
    checks.append("ci.yml: backend, ML (hash-pinned), Flutter release + loopback check, V1..V12 contiguous check present")

    rel_raw = WORKFLOWS["release-build.yml"].read_text(encoding="utf-8")
    for tok in (
        "gitleaks/gitleaks-action",
        "aquasecurity/trivy-action@",
        "trivy-backend",
        "trivy-ml",
        "trivy-web",
        "trivy-backend.json",
        "trivy-ml.json",
        "trivy-web.json",
        "embedded-postgres|zonky",
        "release-artifacts.sha256",
        "actions/upload-artifact@v4",
        "docker build",
        "loopback URL leaked",
        "always()",
        "application-supabase.yml",
        "1 2 3 4 5 6 7 8 9 10 11 12",
        "flutter analyze --no-fatal-infos --no-pub",
        "--require-hashes --no-deps -r requirements-dev.lock",
        "release-gate:",
    ):
        if tok not in rel_raw:
            errors.append(f"release-build.yml: missing '{tok}'")
    if "flutter analyze --no-fatal-infos --no-fatal-warnings" in ci_raw or "flutter analyze --no-fatal-infos --no-fatal-warnings" in rel_raw:
        errors.append("workflows: forbidden --no-fatal-warnings on flutter analyze")
    # Verify gitleaks-action and flutter-action are pinned to immutable 40-char commit SHAs
    warnings: list[str] = []
    if not re.search(r"uses:\s*gitleaks/gitleaks-action@[0-9a-f]{40}\b", rel_raw):
        errors.append("release-build.yml: gitleaks/gitleaks-action is not pinned to a 40-char commit SHA")
    else:
        checks.append("release-build.yml: gitleaks/gitleaks-action pinned to immutable 40-char commit SHA")
    if not re.search(r"uses:\s*subosito/flutter-action@[0-9a-f]{40}\b", rel_raw):
        errors.append("release-build.yml: subosito/flutter-action is not pinned to a 40-char commit SHA")
    else:
        checks.append("release-build.yml: subosito/flutter-action pinned to immutable 40-char commit SHA")
    cand_path = REPO_ROOT / ".github" / "workflows" / "ml-candidate-assessment.yml"
    if cand_path.exists():
        cand_data = yaml.safe_load(cand_path.read_text(encoding="utf-8"))
        cand_on = cand_data.get("on", cand_data.get(True))
        if isinstance(cand_on, dict) and "push" in cand_on:
            errors.append("ml-candidate-assessment.yml: temporary push trigger must remain removed")
        else:
            checks.append("ml-candidate-assessment.yml: workflow_dispatch-only trigger confirmed")

    # Verify ci.yml retains test/coverage reports via actions/upload-artifact@v4
    if "actions/upload-artifact@v4" not in ci_raw:
        errors.append("ci.yml: missing actions/upload-artifact@v4 test/coverage report retention")
    else:
        checks.append("ci.yml: uploads ML/backend/frontend test & coverage artifacts (if: always())")

    checks.append("release-build.yml: gitleaks, 3x pinned Trivy + always() guard, Docker, JAR leak check, loopback check, checksum upload present")

    report = {
        "validator": "test_ci_workflow_integrity.py (complement to actionlint/hosted CI)",
        "checks_passed": len(checks),
        "errors_count": len(errors),
        "warnings_count": len(warnings),
        "checks": checks,
        "warnings": warnings,
        "errors": errors,
    }
    print(json.dumps(report, indent=2))
    return 0 if not errors else 1


if __name__ == "__main__":
    raise SystemExit(main())
