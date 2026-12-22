# Multi-stage production build for CrickBro Flutter Web
# Serves static release bundle via unprivileged Nginx (UID 101) on port 8080.

FROM ghcr.io/cirruslabs/flutter:3.27.4 AS builder
WORKDIR /app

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

FROM nginxinc/nginx-unprivileged:1.27-alpine AS runtime
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/build/web /usr/share/nginx/html

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1
