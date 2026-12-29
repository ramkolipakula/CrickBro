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

    # 8. Real repo scan exits 0 with 0 real findings and exactly 5 allowlisted false positives
    proc = subprocess.run([sys.executable, str(Path(__file__).with_name("run_local_secret_scan.py"))], capture_output=True, text=True)
    payload = json.loads(proc.stdout)
    assert proc.returncode == 0, f"Expected exit 0, got {proc.returncode}: {proc.stdout}"
    assert payload["real_findings_count"] == 0, f"Unexpected real findings: {payload['findings']}"
    assert payload["env_file_tracked_in_git"] is False
    assert payload["allowlisted_false_positives_count"] == 5, f"Expected 5 allowlisted FPs, got {payload['allowlisted_false_positives_count']}"
    print("[PASS] 8. Full repo secret scan returns exit=0 (0 real secrets, 5 transparently listed FPs)")
    print("=== ALL 8/8 secret-scan regression tests PASSED ===")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
