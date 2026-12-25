# Production FastAPI ML inference service for CrickBro
# Single worker per container (--workers 1) preserves thread-safe ModelRegistry & drift state.
# Multi-stage build keeps build tooling (setuptools/wheel/pip) out of the runtime virtualenv.

FROM python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76 AS builder
WORKDIR /build

ENV PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

COPY pyproject.toml ./
COPY src/ src/

RUN python -m venv /opt/venv \
    && /opt/venv/bin/pip install --upgrade "pip==26.3.1" "setuptools==84.2.1" "wheel==0.48.0" \
    && /opt/venv/bin/pip install --no-build-isolation . \
    && /opt/venv/bin/pip uninstall -y setuptools wheel pip

FROM python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76 AS runtime
WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PATH="/opt/venv/bin:${PATH}" \
    CRICKBRO_ML_ENABLED=false \
    CRICKBRO_TOURNAMENT_SIM_ENABLED=false \
    CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS=1.0

RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && rm -rf /var/lib/apt/lists/* \
    && (/usr/local/bin/python -m pip uninstall -y setuptools wheel || true) \
    && groupadd -g 10001 crickbro \
    && useradd -u 10001 -g crickbro -m -s /sbin/nologin crickbro \
    && mkdir -p /app/artifacts \
    && chown -R 10001:10001 /app

COPY --from=builder --chown=10001:10001 /opt/venv /opt/venv

USER 10001:10001
RUN python -c "import crickbro_ml.app, uvicorn"
EXPOSE 8000

HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2)" || exit 1

CMD ["uvicorn", "crickbro_ml.app:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--timeout-graceful-shutdown", "15"]
