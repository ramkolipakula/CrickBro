# CrickBro — Phase 16 Python Dependency Reproducibility Report

**Date:** `2026-12-31`
**Branch / Base HEAD:** `release/v1.0.0-rc1` @ `4933d83aaf6d0488c3507b4ac33751c8743228e5` *(uncommitted local Phase 16 edits only)*
**Status:** **`LOCALLY VERIFIED (Python 3.12.14 + 3.15.0rc2 via uv & PyPI SHA-256) — HOSTED LINUX/DOCKER REBUILD PENDING PUSH AUTH`**

---

## 1. `ml/pyproject.toml` `requires-python` Correction

Direct PyPI JSON API inspection (`D:\CrickBro-data\phase16-hardening\pypi_wheel_matrix_p14.json`) across all `36` external dependencies installed by Phase 14 Stage 5 (`52891810593`):
- **`>=3.12` required by:** `numpy==2.6.0`, `scipy==1.18.1`, `scikit-learn==1.10.0`
- **`>=3.11` required by:** `annotated-doc==0.0.7`, `annotated-types==0.9.0`, `anyio==4.17.0`, `fastapi==0.170.8`, `narwhals==2.31.0`, `starlette==1.11.2`, `uvicorn==0.58.0`, `websockets==17.4`
- **No package requires `>=3.13` or `>=3.15`.**
- **Applied diff (`ml/pyproject.toml:9`):**
```diff
--- a/ml/pyproject.toml
+++ b/ml/pyproject.toml
@@ -6,7 +6,7 @@
 name = "crickbro-ml"
 version = "0.1.0"
 description = "CrickBro Stage 2 Python ML training, evaluation, and FastAPI inference service"
-requires-python = ">=3.11"
+requires-python = ">=3.12"
```
Zero dependency version constraints in `ml/pyproject.toml` were upgraded or altered.

---

## 2. Hash-Pinned Universal Lockfile Strategy (`uv pip compile --universal --generate-hashes`)

**Why this format:** `ml/Dockerfile` (Chainguard builder) and GitHub Actions CI already use `pip` with zero extra bootstrap tools required. Standard `pip`-compatible hash-pinned requirements lockfiles generated with `uv 0.12.10` (`--universal --python-version 3.12 --generate-hashes --no-annotate`, constrained strictly to exact Phase 14 Stage 5 validated versions — **zero package upgrades!**) deliver cross-Python (`3.12`–`3.15`) + cross-platform (`linux x86_64`, `linux aarch64`, `win_amd64`) SHA-256 verification natively in `pip` and `uv`.

| Lockfile | Size (B) | SHA-256 | Pinned Reqs | SHA-256 Wheel Hashes | Environment Markers |
|---|---:|---|---:|---:|---|
| `ml/requirements-runtime.lock` | `74,104` | `3D26565C862F31816D922FF7564AA224129FAB3FB9164A0FE2658A2B3B6979FA` | **`28`** | `850` | `uvloop==0.24.0` POSIX-only (`platform_python_implementation != 'PyPy' and sys_platform != 'cygwin' and sys_platform != 'win32'`) |
| `ml/requirements-dev.lock` | `75,843` | `AAD4B8BFBF23CC50F240391B0AB05655575B8A62B376CCE2990B3D48E008C105` | **`37`** | `868` | Same `uvloop` marker + `colorama==0.4.6 ; sys_platform == 'win32'` |

- **Zero temp paths** inside either lockfile.
- **Exact subset proof (`verify_lock_hashes_pypi.py`, `exit 0`):** All `28` runtime packages in `requirements-runtime.lock` have identical versions and SHA-256 hash sets to `requirements-dev.lock`.
- **Linux `3.12` vs `3.15` resolution parity:** `uv pip compile --python-version 3.12 --python-platform x86_64-unknown-linux-gnu` == `--python-version 3.15` (`True`, identical `28` packages!).
- **PyPI wheel & hash matrix proof:** All **`36/36`** external packages ship prebuilt wheels for **both `cp312` and `cp315`** on **both `manylinux x86_64` and `manylinux aarch64`** (`0` missing). **`154/154`** target wheel SHA-256 hashes verified directly against PyPI JSON API (`missing=0`).
- **Trove-classifier caveat (non-blocking):** `10/36` packages omit the `Programming Language :: Python :: 3.15` trove classifier (`click`, `cloudpickle`, `h11`, `httpcore`, `httptools`, `httpx`, `joblib`, `pluggy`, `pydantic-core`, `uvloop`), though all `10` either ship `cp315`/pure-Python wheels and passed both Stage 5 (`3.15.3` Linux) and local `3.15.0rc2` tests.

---

## 3. Wired Consumers (Exact Chainguard Digests Preserved)

- **`ml/Dockerfile`** *(builder `sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb` and runtime `sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86` **100% unchanged**; `ml/.dockerignore` already permits `*.lock`)*:
```diff
-COPY pyproject.toml ./
+COPY pyproject.toml requirements-runtime.lock ./
 COPY src/ src/

 RUN python -m venv /opt/venv \
     && /opt/venv/bin/pip install --upgrade "pip==26.3.1" "setuptools==84.2.1" "wheel==0.48.0" \
-    && /opt/venv/bin/pip install --no-build-isolation . \
+    && /opt/venv/bin/pip install --require-hashes --no-deps -r requirements-runtime.lock \
+    && /opt/venv/bin/pip install --no-build-isolation --no-deps . \
     && /opt/venv/bin/pip uninstall -y setuptools wheel pip \
     && mkdir -p /app/artifacts
```
- **`.github/workflows/ci.yml` (`ml` & `postgres-matrix`)** and **`.github/workflows/release-build.yml` (`Py 3.12`, `Py 3.15`, `postgres-matrix`):**
  Replaced `pip install -e ".[dev]"` with:
  `pip install --require-hashes --no-deps -r requirements-dev.lock && pip install --no-deps -e .`

---

## 4. Verification Evidence & Limitations

| Check | Exact Command | Exit Code | Result |
|---|---|---:|---|
| Universal lockfile generation | `python D:\CrickBro-data\phase16-hardening\generate_clean_locks.py` | `0` | `28` reqs (`850` hashes) & `37` reqs (`868` hashes) |
| Cross-version Linux parity | `uv pip compile` (`3.12` vs `3.15`, `x86_64-unknown-linux-gnu`) | `0` | `312==315: True` (`28/28`) |
| PyPI SHA-256 hash cross-check | `python D:\CrickBro-data\phase16-hardening\verify_lock_hashes_pypi.py` | `0` | **`154/154`** target wheel hashes present (`missing=0`) |
| Local `uv` dry-run (`Py 3.12.14`) | `uv pip install --dry-run --only-binary :all: --require-hashes --no-deps -r ml/requirements-dev.lock` | `0` | `Resolved 36 packages in 4.18s` *(POSIX `uvloop` skipped)* |
| Local `uv` dry-run (`Py 3.15.0rc2`) | `uv pip install --dry-run --only-binary :all: --require-hashes --no-deps -r ml/requirements-dev.lock` | `0` | `Resolved 36 packages in 13ms` *(POSIX `uvloop` skipped)* |
| Full locked install + native smoke + `pytest` (`Py 3.12.14`) | `python D:\CrickBro-data\phase16-hardening\install_and_test_312_315.py` | `0` | `SMOKE_OK 3.12.14`; **`88 passed, 206 warnings in 34.10s`** (incl. PG `17.12` SCRAM!) |
| Full locked install + native smoke + `pytest` (`Py 3.15.0rc2`) | `python D:\CrickBro-data\phase16-hardening\install_and_test_312_315.py` | `0` | `SMOKE_OK 3.15.0rc2`; **`88 passed, 206 warnings in 28.22s`** (incl. PG `17.12` SCRAM!) |
| Windows `pip` direct install attempt | `pip.exe install --require-hashes --no-deps -r ml/requirements-dev.lock` | timeout (`300s`) | Timed out downloading wheels on local Windows connection before `uv` cached them; **hosted Linux `pip --require-hashes` install remains to be executed on the next authorized CI push** |
| Local `Py 3.14.7` `pytest` (pre-existing env) | `CRICKBRO_REQUIRE_PG_TESTS=true pytest -v` | `0` | **`88 passed, 207 warnings in 30.49s`** |

### Remaining Reproducibility Risks
1. **Hosted Linux `pip` + Chainguard Docker rebuild unverified in Phase 16:** Because `git push` and local `docker` are unavailable/unauthorized in Phase 16, actual Linux `pip install --require-hashes --no-deps` inside Chainguard `crickbro-ml` (`Python 3.15.3`) and Ubuntu CI (`3.12.16` / `3.15.3`) must pass on the next authorized CI run.
2. **PEP 517 build backend for editable `-e .` in CI:** `pip install --no-deps -e .` still fetches `setuptools>=84.2.1` inside an isolated build env unless `setuptools` is pre-cached; runtime/dev packages themselves are strictly hash-locked via `--require-hashes --no-deps`.
3. **Chainguard free-tier rolling base tags & `ml/Dockerfile:33` hardcoded `python3.15`:** Unchanged risk documented in Phase 14/15; update builder + runtime digests + `PYTHONPATH` atomically only after CI + Trivy rescan.
4. **Upstream PyPI yanks / future security updates:** Hash pinning intentionally blocks silent upgrades; CVEs in Python deps require deliberate lockfile regeneration + full `3.12`/`3.15` + Trivy verification.
