# Production FastAPI ML inference service for CrickBro
# Single worker per container (--workers 1) preserves thread-safe ModelRegistry & drift state.

FROM python:3.12-slim AS runtime
WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    CRICKBRO_ML_ENABLED=false \
    CRICKBRO_TOURNAMENT_SIM_ENABLED=false \
    CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS=1.0

RUN groupadd -g 10001 crickbro \
    && useradd -u 10001 -g crickbro -m -s /sbin/nologin crickbro

COPY pyproject.toml ./
COPY src/ src/

RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir . \
    && mkdir -p /app/artifacts \
    && chown -R 10001:10001 /app

USER 10001:10001
EXPOSE 8000

HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=3 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=2)" || exit 1

CMD ["uvicorn", "crickbro_ml.app:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--timeout-graceful-shutdown", "15"]
