"""Regression tests for scripts/run_local_secret_scan.py narrow allowlist & synthetic secret detection."""

from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import run_local_secret_scan as scanner  # noqa: E402


def main() -> int:
    # 1. Clean text produces 0 real findings and 0 allowlisted hits
    r, f = scanner.scan_text_lines("backend/src/Foo.java", "public class Foo { String ok = 'hello'; }", "test")
    assert not r and not f, f"Clean fixture failed: r={r} f={f}"
    print("[PASS] 1. Clean fixture -> 0 findings")

    # 2. Synthetic AWS access key (assembled dynamically so this test file never triggers real secret scanners)
    fake_aws = "AKIA" + "IOSFODNN7EXAMPLE"
    r, f = scanner.scan_text_lines("ml/tests/test_dataset_eligibility.py", f'k = "{fake_aws}"', "test")
    assert len(r) == 1 and r[0]["rule"] == "aws_access_key" and not f, f"AWS fixture missed: r={r} f={f}"
    print("[PASS] 2. Synthetic AWS key detected even inside allowlisted file path")

    # 3. Synthetic GitHub PAT
    fake_gh = "ghp_" + ("A" * 36)
    r, f = scanner.scan_text_lines("scripts/verify_pg17_m7_m13.py", f't = "{fake_gh}"', "test")
    assert len(r) == 1 and r[0]["rule"] == "github_pat" and not f
    print("[PASS] 3. Synthetic GitHub PAT detected even inside allowlisted file path")

    # 4. Synthetic real-style DB URL targeting non-localhost host
    fake_db = "postgres" + "ql://postgres:SyntheticProdPass99@db.example.supabase.co:5432/postgres"
    r, f = scanner.scan_text_lines("ml/tests/test_dataset_eligibility.py", fake_db, "test")
    assert len(r) == 1 and r[0]["rule"] == "db_url_with_password" and not f
    print("[PASS] 4. Synthetic Supabase DB URL detected even inside allowlisted file path")

    # 5. Non-allowlisted localhost password inside allowlisted file is STILL caught
    fake_local = "postgres" + "ql://postgres:DifferentLocalPw99@localhost/crickbro"
    r, f = scanner.scan_text_lines("ml/tests/test_dataset_eligibility.py", fake_local, "test")
    assert len(r) == 1 and r[0]["rule"] == "db_url_with_password" and not f
    print("[PASS] 5. Non-allowlisted localhost password still caught")

    # 6. Exact unit-test dummy URL placed in an UNALLOWLISTED file is STILL caught
    dummy_url = "postgres" + "ql://postgres:secret@localhost/crickbro"
    r, f = scanner.scan_text_lines("backend/src/main/Other.java", dummy_url, "test")
    assert len(r) == 1 and r[0]["rule"] == "db_url_with_password" and not f
    print("[PASS] 6. Dummy URL in unallowlisted file path still caught")

    # 7. All 3 exact allowlisted patterns match narrowly under their exact file paths
    cases = [
        ("ml/tests/test_dataset_eligibility.py", dummy_url, "FP-UNIT-TEST-LOCALHOST-DUMMY"),
        ("ml/tests/test_postgres_integration.py", "postgres" + "ql://{role}:{passwords[role]}@127.0.0.1:{port}/postgres", "FP-FSTRING-EPHEMERAL-LOOPBACK-PG-TEST"),
        ("scripts/verify_pg17_m7_m13.py", "postgres" + "ql://crickbro_ml_ro:{ml_pw}@127.0.0.1:{port}/postgres", "FP-FSTRING-EPHEMERAL-LOOPBACK-PG17-DRILL"),
    ]
    for path, snippet, expected_id in cases:
        r, f = scanner.scan_text_lines(path, snippet, "test")
        assert not r and len(f) == 1 and f[0]["allowlist_id"] == expected_id, f"Allowlist failed for {path}: r={r} f={f}"
    print("[PASS] 7. All 3 exact narrow false-positive patterns allowlisted transparently")

    # 8. Real repo scan exits 0 with 0 real findings and exactly 6 allowlisted false positives
    # (3 working-tree + 2 in commit 7349a304d469 + 1 in commit c2ffb61df392 for scripts/verify_pg17_m7_m13.py)
    proc = subprocess.run([sys.executable, str(Path(__file__).with_name("run_local_secret_scan.py"))], capture_output=True, text=True)
    payload = json.loads(proc.stdout)
    assert proc.returncode == 0, f"Expected exit 0, got {proc.returncode}: {proc.stdout}"
    assert payload["real_findings_count"] == 0, f"Unexpected real findings: {payload['findings']}"
    assert payload["env_file_tracked_in_git"] is False
    assert payload["allowlisted_false_positives_count"] == 6, f"Expected 6 allowlisted FPs, got {payload['allowlisted_false_positives_count']}"
    print("[PASS] 8. Full repo secret scan returns exit=0 (0 real secrets, 6 transparently listed FPs)")
    # 9. Validate .gitleaksignore contains strictly 4 exact <40-hex-sha>:<path>:<rule>:<line> fingerprints
    import re
    gli = Path(__file__).resolve().parents[1] / ".gitleaksignore"
    assert gli.exists(), ".gitleaksignore missing"
    entries = [l.strip() for l in gli.read_text(encoding="utf-8").splitlines() if l.strip() and not l.strip().startswith("#")]
    fp_re = re.compile(r"^[0-9a-f]{40}:backend/src/test/java/com/crickbro/[A-Za-z0-9_/]+\.java:generic-api-key:[1-9][0-9]*$")
    expected_fps = {
        "89c0343e400ea5009eab59377aea8e37c7f5d295:backend/src/test/java/com/crickbro/DemoSeedingIntegrationTest.java:generic-api-key:37",
        "13f429f8fd5e4e884b2a4f12edf8b88c00af4dce:backend/src/test/java/com/crickbro/persistence/V6MigrationCompatibilityTest.java:generic-api-key:17",
        "4fc81e0803245b1921f3f94c42e0a7bb29ece250:backend/src/test/java/com/crickbro/DemoSeedingIntegrationTest.java:generic-api-key:65",
        "4fc81e0803245b1921f3f94c42e0a7bb29ece250:backend/src/test/java/com/crickbro/support/JwtTestHelper.java:generic-api-key:22",
    }
    assert len(entries) == 4 and set(entries) == expected_fps, f"Unexpected .gitleaksignore entries: {entries}"
    assert all(fp_re.match(e) and "*" not in e for e in entries)
    # Confirm real synthetic secret placed in one of those exact files is STILL caught
    for p in (
        "backend/src/test/java/com/crickbro/DemoSeedingIntegrationTest.java",
        "backend/src/test/java/com/crickbro/persistence/V6MigrationCompatibilityTest.java",
        "backend/src/test/java/com/crickbro/support/JwtTestHelper.java",
    ):
        r, f = scanner.scan_text_lines(p, f'k = "{fake_aws}"', "test")
        assert len(r) == 1 and r[0]["rule"] == "aws_access_key" and not f, f"Missed synthetic secret in {p}"
    print("[PASS] 9. .gitleaksignore restricted to 4 exact historical fingerprints; synthetic secrets still caught in those files")
    print("=== ALL 9/9 secret-scan regression tests PASSED ===")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
