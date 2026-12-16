# Decisions

The architecture comes from Revision 4 of the design and the owner's later corrections. This file records what changed
and choices made while building. Newest last.

| # | Decision | Reason |
|---|---|---|
| 1 | `result.json` replaces the HTML report made in Java; Angular presents it | Owner's brief. One report implementation |
| 2 | `core` is separate from `contract` | Worker and portal must share one request builder |
| 3 | The official worker will run on a Compute Engine VM | Owner's brief. Closes the "VM or Cloud Run Job" question |
| 4 | One global worker lock, plus one marker per batch | A full benchmark uses three batches under one lock |
| 5 | Only a released operating-system lock proves that a worker stopped. No `--force`, and deadlines never override it | Owner's correction |
| 6 | k6 holds its own lock | When a process dies, Linux can release its file locks shortly before it ends the child processes |
| 7 | Users may repeat spaces and deposit amounts. Match quality is reported | Owner's correction. Realistic load without hidden requirements |
| 8 | Operation index and arrival slot are separate | Iterations can be dropped at any time; an index is taken only when an iteration starts |
| 9 | The mock does not depend on `core` | Participants cannot either. The boundary is HTTP and JSON |
| 10 | Each execution has its own evidence folder | A full benchmark has three executions |
| 11 | Spring Boot 4.1.3 instead of 4.2.0 | 4.2.0 is the first release of its line. Both use Jackson 3.1.8, the version networknt 3.0.9 is built with |
| 12 | TypeScript stays at 6.0 | Angular 22.3 supports 6.0 only |
| 13 | Tailwind without Preflight | Preflight resets borders and headings that Angular Material needs |
| 14 | Gradle checksum verification is added in Phase 5 | Dependencies are still changing. Versions are locked already |

## Waiting for the mentor

Until these are approved, results that use them are marked `provisional`:
loss tolerance (proposed 1% per 10 s block) · backlog growth rule · request timeout (proposed 30 s, affects the score) ·
settlement wait · minimum financial evidence · status of paged space APIs.
