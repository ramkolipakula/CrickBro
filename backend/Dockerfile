# Multi-stage production build for CrickBro Spring Boot Backend
# Excludes embedded-postgres from runtime JAR; runs as non-root UID 10001.

FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS builder
WORKDIR /build

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime
WORKDIR /app

RUN apk update \
    && apk upgrade --no-cache \
    && addgroup -g 10001 -S crickbro \
    && adduser -u 10001 -S crickbro -G crickbro \
    && mkdir -p /tmp \
    && chown 10001:10001 /app

COPY --from=builder --chown=10001:10001 /build/target/crickbro-backend-1.0.0-SNAPSHOT.jar /app/app.jar

ENV TZ=UTC \
    SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=supabase \
    CRICKBRO_ML_ENABLED=false \
    CRICKET_API_POLLING_ENABLED=false \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

USER 10001:10001
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health/liveness || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
