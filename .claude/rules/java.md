---
paths:
  - "**/*.java"
  - "**/*.gradle.kts"
---
# Java rules

- Java 21. Records for data, sealed types where they help, constructor injection, no wildcard imports.
- Lombok removes boilerplate, nothing else: `@RequiredArgsConstructor` where a constructor only assigns, `@With` for a changed
  copy of a record, `@Getter` with fluent accessors in classes. A constructor that computes, checks or explains stays written.
  `lombok.config` makes `@Data`, `@Value`, `@ToString`, `@EqualsAndHashCode` and `@SneakyThrows` errors: a generated `toString`
  would print keys and tokens.
- MapStruct only in `mock-app` and `portal`, for plain translations between objects and DTOs. A target field without a source is an
  error. What decides who may see something (`SharedResult`, `InfrastructureReport`, roles) stays written out field by field.
- Log through SLF4J; Log4j 2 is the only implementation. Never add Logback or a bridge from Log4j to SLF4J. The worker logs to stderr,
  because stdout holds results, and `log4j2.xml` keeps Log4j's shutdown hook off, so that the cleanup of `ShutdownGuard` is logged.
- Money is `long` minor units. Parse decimals as `BigDecimal` and convert exactly; rounding is an error. Never `double`.
- `core` must not import Spring, Docker or cloud SDKs. JSON is Jackson 3 (`tools.jackson.*`); annotations stay in
  `com.fasterxml.jackson.annotation`.
- Spring modules: controller -> service -> repository. Thin controllers, one `@RestControllerAdvice`,
  `@ConfigurationProperties` records instead of scattered `@Value`.
- Add an interface only when there are two implementations or a real boundary, such as storage or process launching.
- One verification class per rule group. Every check states expected, actual, offenders and evidence source.
- Tests use JUnit and AssertJ, named after behaviour. A rule that can fail needs a test in which it does fail.
