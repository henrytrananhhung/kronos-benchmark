# syntax=docker/dockerfile:1
# Build context: repository root.

FROM --platform=$BUILDPLATFORM node:24.24.0-bookworm-slim AS frontend
WORKDIR /src
COPY portal/frontend/package.json portal/frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY portal/frontend ./
RUN npm run build

FROM --platform=$BUILDPLATFORM eclipse-temurin:21.0.13.1_2-jdk-noble AS backend
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties lombok.config ./
COPY gradle gradle
COPY contract contract
COPY docs/integration-guide.md docs/workloads.md docs/
COPY core core
COPY worker/build.gradle.kts worker/
COPY mock-app/build.gradle.kts mock-app/
COPY portal/backend portal/backend
COPY portal/frontend/src/app/features/application/utils/troubleshooting.json portal/frontend/src/app/features/application/utils/
RUN --mount=type=cache,target=/root/.gradle,sharing=locked sh ./gradlew --no-daemon --no-configuration-cache -q :portal:backend:bootJar \
    && java -Djarmode=tools -jar portal/backend/build/libs/backend-0.1.0.jar extract --layers --destination /extracted

FROM eclipse-temurin:21.0.13.1_2-jre-noble
RUN groupadd --gid 10001 kronos \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin kronos \
    && install -d -o kronos -g kronos -m 0750 /data /secrets
WORKDIR /app
COPY --from=backend /extracted/dependencies/ ./
COPY --from=backend /extracted/spring-boot-loader/ ./
COPY --from=backend /extracted/snapshot-dependencies/ ./
COPY --from=backend /extracted/application/ ./
COPY --from=frontend /src/dist/kronos-portal/browser /app/static
USER kronos
ENV KRONOS_PORTAL_FRONTEND=file:/app/static/
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=40s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+ExitOnOutOfMemoryError", "-jar", "backend-0.1.0.jar"]
