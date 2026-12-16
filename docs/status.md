# Status

**Current phase:** 2 (shared core and mock). Approved up to Phase 3, then stop for review.

## Verified

| Date | What | Result |
|---|---|---|
| 2026-12-16 | `gradlew build` with Gradle 9.9.4, Java 21, Spring Boot 4.1.3 | Successful; no tests yet |
| 2026-12-16 | `npm run build`, `npm test` in `portal/frontend` | Successful, 4 tests |
| 2026-12-16 | Images built on Windows 11, Docker 29.9.3, linux/amd64 | Worker runs Java 21.0.13.1 and k6 2.4.0 as a non-root user; mock is healthy |

| 2026-12-16 | `gradlew :contract:build` | 23 tests: examples valid, broken configurations refused at the right field, OpenAPI references resolve |

## Not tested

macOS, ARM64, anything on Google Cloud.

## Open issues

None.
