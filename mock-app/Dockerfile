# syntax=docker/dockerfile:1
# Build context: repository root.

FROM --platform=$BUILDPLATFORM eclipse-temurin:21.0.13.1_2-jdk-noble AS build
WORKDIR /src
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties lombok.config ./
COPY gradle gradle
COPY contract/build.gradle.kts contract/
COPY core/build.gradle.kts core/
COPY worker/build.gradle.kts worker/
COPY portal/backend/build.gradle.kts portal/backend/
COPY mock-app mock-app
RUN --mount=type=cache,target=/root/.gradle,sharing=locked sh ./gradlew --no-daemon --no-configuration-cache -q :mock-app:bootJar \
    && java -Djarmode=tools -jar mock-app/build/libs/mock-app-0.1.0.jar extract --layers --destination /extracted

FROM eclipse-temurin:21.0.13.1_2-jre-noble
RUN groupadd --gid 10001 kronos \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin kronos
WORKDIR /app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER kronos
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=40s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+ExitOnOutOfMemoryError", "-jar", "mock-app-0.1.0.jar"]
