# Production FastAPI ML inference service for CrickBro
# Base: Chainguard Wolfi glibc Python 3.15.3 pinned to Phase 13 validated immutable multi-arch digests
#       (Run 52718705445: 0 CRITICAL, 0 HIGH, 0 secrets; 84/84 non-PG tests PASS; SMOKE_OK; libgomp bundled).
# NOTE: Chainguard free tier serves rolling :latest / :latest-dev only (:3.12-:3.15 return HTTP 404).
#       Always update BOTH digests deliberately together after CI validation + Trivy rescan.
# Single worker per container (--workers 1) preserves thread-safe ModelRegistry & drift state.
# Multi-stage build keeps build tooling (setuptools/wheel/pip) and tests out of the runtime image.

FROM cgr.dev/chainguard/python:latest-dev@sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb AS builder
WORKDIR /build

ENV PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

USER root
COPY pyproject.toml requirements-runtime.lock ./
COPY src/ src/

RUN python -m venv /opt/venv \
    && /opt/venv/bin/pip install --upgrade "pip==26.3.1" "setuptools==84.2.1" "wheel==0.48.0" \
    && /opt/venv/bin/pip install --require-hashes --no-deps -r requirements-runtime.lock \
    && /opt/venv/bin/pip install --no-build-isolation --no-deps . \
    && /opt/venv/bin/pip uninstall -y setuptools wheel pip \
    && mkdir -p /app/artifacts

FROM cgr.dev/chainguard/python:latest@sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86 AS runtime
WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PATH="/opt/venv/bin:/usr/bin:/bin" \
    PYTHONPATH="/opt/venv/lib/python3.15/site-packages" \
    CRICKBRO_ML_ENABLED=false \
    CRICKBRO_TOURNAMENT_SIM_ENABLED=false \
    CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS=1.0

COPY --from=builder --chown=10001:10001 /opt/venv /opt/venv
COPY --from=builder --chown=10001:10001 /app/artifacts /app/artifacts

USER 10001:10001
# Exec-form required (no /bin/sh in Chainguard runtime). Verifies full native stack & scikit-learn BLAS/OpenMP.
RUN ["/usr/bin/python", "-c", "import crickbro_ml.app, crickbro_ml.db, uvicorn, fastapi, pydantic, pydantic_core, uvloop, httptools, websockets, yaml, click, anyio, numpy, scipy, sklearn.ensemble, sklearn.linear_model, sklearn.calibration, joblib, psycopg2; import numpy as np; from sklearn.linear_model import LogisticRegression; from sklearn.ensemble import HistGradientBoostingClassifier; X=np.array([[0.,1.],[1.,0.],[0.2,0.8],[0.8,0.2]]); y=np.array([0,1,0,1]); LogisticRegression().fit(X,y).predict_proba(X[:1]); HistGradientBoostingClassifier(max_iter=5, min_samples_leaf=1).fit(X,y).predict_proba(X[:1])"]
EXPOSE 8000

HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=3 \
    CMD ["/usr/bin/python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2)"]

ENTRYPOINT []
CMD ["/usr/bin/python", "-m", "uvicorn", "crickbro_ml.app:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--timeout-graceful-shutdown", "15"]
