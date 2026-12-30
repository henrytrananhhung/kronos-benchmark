---
paths:
  - "**/*.java"
  - "**/*.gradle.kts"
---
# Java rules

- Java 21. Records for data, sealed types where they help, constructor injection, no wildcard imports.
- Lombok removes boilerplate, nothing else: `@RequiredArgsConstructor` where a constructor only assigns,
  `@NoArgsConstructor(access = AccessLevel.PRIVATE)` for classes with only static members, `@With` for a changed copy of a record,
  `@Getter` in classes and enums. Each with the access that the written one would need, such as `@Getter(AccessLevel.PACKAGE)`.
- A constructor that computes, checks, explains its parameters or calls `super(...)` stays written. Of two constructors in a class
  Lombok writes the one that only assigns; the other calls it, and in a Spring bean it has `@Autowired`. A bean keeps its settings
  record as a field and reads a value where it needs it, instead of a constructor that takes the value out.
- `lombok.config` makes accessors fluent, like those of records, and makes `@Data`, `@Value`, `@ToString`, `@EqualsAndHashCode` and
  `@SneakyThrows` errors: a generated `toString` would print keys and tokens.
- `@Builder` only for answers of an HTTP API with many values. Never for results, evidence and requests in files, where a
  forgotten value has to be a compile error, and never for a type with a key or token: the builder has a `toString`.
- No `@Setter`: state changes through a method that says what happens.
- MapStruct only in `mock-app` and `portal`, for plain translations between objects and DTOs. A target field without a source is an
  error. What decides who may see something (`SharedResult`, `InfrastructureReport`, roles) stays written out field by field.
- The `MappingRules` of a module switch implicit conversions off, so that cents never become dollars by accident: write a conversion as
  a `@Named` method. A mapper sees no fluent accessors, and it takes the `with` methods of `@With` for setters.
- Log through SLF4J; Log4j 2 is the only implementation. Never add Logback or a bridge from Log4j to SLF4J. The worker logs to stderr,
  because stdout holds results, and `log4j2.xml` keeps Log4j's shutdown hook off, so that the cleanup of `ShutdownGuard` is logged.
- Money is `long` minor units. Parse decimals as `BigDecimal` and convert exactly; rounding is an error. Never `double`.
- Files that several processes share go through `JsonFiles`. `find`: a missing file is normal, an unreadable one is an error.
  `findReadable`: an unreadable one is no answer yet, for readers that ask again or can do without. An audit grows with `appendLine`,
  written by one thread of one process at a time; `readLines` leaves out what cannot be read.
- `core` must not import Spring, Docker or cloud SDKs. JSON is Jackson 3 (`tools.jackson.*`); annotations stay in
  `com.fasterxml.jackson.annotation`.
- Spring modules: controller -> service -> repository. Thin controllers, one `@RestControllerAdvice`,
  `@ConfigurationProperties` records instead of scattered `@Value`.
- Packages of `mock-app` and `portal`: technical layer first, such as `service`. A layer is divided by feature, such as `service/run`,
  only when it is large and has several features; a small feature and what several share stay directly in the layer. Two levels at
  most, and neither two packages nor two layers use each other. The layers are in `docs/architecture.md`; `PackagesTest` checks
  them and the circles.
- A type gets a file of its own when others use it without the type around it: another type holds it, a class with behaviour hands it
  on, or rules elsewhere are written in its terms. It stands beside the outer type; in `mock-app` and `portal` in the layer of its
  use, so what a service returns is in `model`. It stays nested as a detail of one class, as a part of one document that is reached
  only through it, or when its name means something only together with the outer one, such as `CleanupResponse.Status`.
- Visibility: controllers and their endpoint methods are `public`. Every other class is `public` only when another package uses it
  or a public signature shows it. Constructors of Spring beans are package-private, also in controllers
  (`@RequiredArgsConstructor(access = AccessLevel.PACKAGE)`), and so are `@Configuration` classes, `@Bean` methods and the
  `@RestControllerAdvice`: only Spring calls them. A generated mapper has the visibility of its interface.
- After changing a dependency, write locks and checksums with the command in `CLAUDE.md` and review both differences: every new file
  needs a reason. Gradle keeps the checksums of old versions, so remove them. Without `--refresh-dependencies` it leaves out files that it
  has read before, and then the images cannot be built.
- That command misses three files that only IntelliJ downloads, and without them its Gradle sync fails. After a Gradle upgrade, enter
  them by hand: `gradle-<version>-src.zip`, and `kotlin-reflect` (`.pom`) and `kotlin-stdlib` (`.module`) in the Kotlin version that
  `./gradlew --version` names. Compare them with what Gradle publishes and with Maven Central.
- Add an interface only when there are two implementations or a real boundary, such as storage or process launching.
- One verification class per rule group. Every check states expected, actual, offenders and evidence source.
- Tests use JUnit and AssertJ, and Awaitility to wait for a condition instead of a sleep; no Mockito and no Testcontainers. They are
  named after behaviour. A rule that can fail needs a test in which it does fail.
