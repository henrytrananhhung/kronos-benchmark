# syntax=docker/dockerfile:1
# Build context: repository root.

FROM --platform=$BUILDPLATFORM eclipse-temurin:21.0.13.1_2-jdk-noble AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties lombok.config ./
COPY gradle gradle
COPY contract contract
COPY core core
COPY worker worker
COPY mock-app/build.gradle.kts mock-app/
COPY portal/backend/build.gradle.kts portal/backend/
RUN --mount=type=cache,target=/root/.gradle,sharing=locked sh ./gradlew --no-daemon --no-configuration-cache -q :worker:installDist

FROM grafana/k6:2.4.0 AS k6

FROM eclipse-temurin:21.0.13.1_2-jre-noble
RUN groupadd --gid 10001 kronos \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin kronos \
    && install -d -o kronos -g kronos -m 0750 /data /secrets /run/kronos
COPY --from=k6 /usr/bin/k6 /usr/local/bin/k6
COPY --from=build /src/worker/build/install/worker/lib /opt/kronos/lib
COPY worker/k6 /opt/kronos/k6
USER kronos
ENV KRONOS_DATA_DIR=/data KRONOS_RUNTIME_DIR=/run/kronos KRONOS_K6_DIR=/opt/kronos/k6
# Java is the container's main process: when it ends for any reason, Linux ends everything in the container, k6 included.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+ExitOnOutOfMemoryError", "-cp", "/opt/kronos/lib/*", "com.kronos.benchmark.worker.cli.WorkerApplication"]
