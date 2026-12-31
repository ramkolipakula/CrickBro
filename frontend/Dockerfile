# Multi-stage production build for CrickBro Flutter Web
# Serves static release bundle via unprivileged Nginx (UID 101) on port 8080.

# Official Debian builder with pinned Flutter SDK tarball + SHA-256 verification.
# ghcr.io/cirruslabs/flutter:3.27.4 returns 404 and newer cirruslabs tags stop at 3.44.0,
# below pubspec.yaml's Dart ^3.14.2 requirement (first shipped in Flutter 3.50.2).
FROM debian:bookworm-slim@sha256:8fc23199a66929a35c183c2592c022cd5a99f07fd512fc0e1b9cee4b7329fe2c AS builder
WORKDIR /app

ARG FLUTTER_VERSION=3.50.4
ARG FLUTTER_SHA256=42e2c5ae1fb14b1653570b17d5f7b30d11cc3fb412d03e695ef8150bb8abf468

ENV FLUTTER_ROOT=/opt/flutter \
    FLUTTER_SUPPRESS_ANALYTICS=true \
    PATH="/opt/flutter/bin:/opt/flutter/bin/cache/dart-sdk/bin:${PATH}"

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        ca-certificates \
        curl \
        git \
        libglu1-mesa \
        unzip \
        xz-utils \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL "https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/flutter_linux_${FLUTTER_VERSION}-stable.tar.xz" -o /tmp/flutter.tar.xz \
    && echo "${FLUTTER_SHA256}  /tmp/flutter.tar.xz" | sha256sum -c - \
    && tar -xJf /tmp/flutter.tar.xz -C /opt \
    && rm -f /tmp/flutter.tar.xz \
    && git config --global --add safe.directory /opt/flutter \
    && flutter --version

ARG CRICKBRO_API_BASE_URL
ARG SUPABASE_URL
ARG SUPABASE_ANON_KEY

RUN test -n "$CRICKBRO_API_BASE_URL" \
    && echo "$CRICKBRO_API_BASE_URL" | grep -qE '^https://' \
    && test -n "$SUPABASE_URL" \
    && echo "$SUPABASE_URL" | grep -qE '^https://' \
    && test -n "$SUPABASE_ANON_KEY"

COPY pubspec.yaml pubspec.lock ./
RUN flutter pub get

COPY . .
RUN flutter build web --release --no-pub \
    --dart-define=CRICKBRO_API_BASE_URL="$CRICKBRO_API_BASE_URL" \
    --dart-define=SUPABASE_URL="$SUPABASE_URL" \
    --dart-define=SUPABASE_ANON_KEY="$SUPABASE_ANON_KEY"

# Official maintained unprivileged Nginx repo (migrated from archived nginxinc/nginx-unprivileged).
# 1.30.9-alpine3.24-slim resolves CVE-2026-113425, CVE-2026-121810, CVE-2026-123007, CVE-2026-123633,
# CVE-2026-118899, and CVE-2026-123634 (all fixed in >= 1.30.7-r0).
# Digest verified via Docker Hub Registry API on 2026-12-28 (8 archs incl. linux/amd64, linux/arm64).
FROM nginx/nginx-unprivileged:1.30.9-alpine3.24-slim@sha256:724b24441f3c0fd23b91bfcdb046038729a8662826745c1ef6e450fea87573c9 AS runtime
USER root
RUN apk update && apk upgrade --no-cache
USER 101
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/build/web /usr/share/nginx/html

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1
