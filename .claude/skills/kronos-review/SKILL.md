---
name: kronos-review
description: Verify finished Kronos work, record it, commit it locally and pack it for an independent review. Never pushes.
disable-model-invocation: true
argument-hint: "[what to review, for example: Phase 5 part 1]"
---

# Kronos review checkpoint

Scope given by the owner: $ARGUMENTS

If that is empty, take the scope from the current task and `docs/status.md`.

**This skill gives no permission for anything.** Pushing, destructive Git or Docker commands, official `sustained` or `full`
runs, requests to real participant applications and cloud resources all still need the owner's explicit approval. The rules of
the project are in `CLAUDE.md`; this file only gives the order of work.

Go through the stages in order. If a stage fails, report it and stop before the commit, unless the owner decides otherwise.

## 1. Scope

- `git status`, `git diff --stat`, `git diff`, and `git log --oneline origin/master..HEAD`.
- Compare every changed file with the approved scope. List unrelated changes and unfinished work.
- Never discard, stash or revert a change you did not make. Ask.

## 2. Automated checks

Run what the change can break, with the commands in `CLAUDE.md` ("Build, test and run"):

| Changed | Run |
|---|---|
| Java, Gradle | `gradlew build` |
| `contract/**` | `gradlew build` (schemas, examples, old configurations and reports), then the frontend tests, because the guide is compared with the schema |
| `portal/frontend/**` | `npm run build`, `npm test`, `npm run lint`, `npm run format:check` |
| `worker/k6/**`, `worker/src/test/k6/**` | `node --test "worker/src/test/k6/*.test.mjs"` |
| This skill's scripts | `node --test ".claude/skills/kronos-review/*.test.mjs"` |
| Only documents or instructions | Links, paths, commands and numbers against the code. No full build |

- `UP-TO-DATE` from Gradle proves nothing new. Use `--rerun-tasks` when you report test numbers for a checkpoint.
- Report failed and skipped tests with their numbers. Never weaken or delete a test to make it pass.

## 3. Running system

Skip this stage, and say so, when nothing that runs has changed.

- Rebuild and restart only the changed services: `docker compose build <service>`, `docker compose up -d --wait <service>`.
- `docker compose ps`: all healthy, and the images are newer than the last source change.
- Integration trials against the mocks, with the configurations the change touches. An official race against a mock is fine. Nothing longer.
- For a visible change: the real pages in a desktop browser. Screenshots go to a temporary folder outside Git.
- Remove only the test applications and containers you created.

## 4. Environment and secrets

- Compare with the state before the work: saved applications, keys (count and checksum, never the value), runs, reports, the volumes
  `kronos_kronos-data` and `kronos_kronos-secrets`, and services that do not belong to this work.
- If something ran, search logs and new run files for the management key and login tokens. Print counts, never values.
- Look at screenshots yourself before you show them to anybody. No script reads pictures.

## 5. Documents

- The documents, the guide and the contract say what the program really does now.
- Decisions of the owner go to `docs/decisions.md`. Proposals are marked as proposals.
- Update `docs/status.md`: checkpoint, open checks, what was not tested, limitations, the exact next task, and that it is waiting
  for review and not pushed. It holds only the present; results belong in the report of stage 8, not in Git (decision 109).

## 6. Local commits

- Only when the current task allows commits. Small, meaningful commits; no mention of Claude and no co-author lines.
- Afterwards `git status` is clean, or you name what is left and why.

## 7. Review archive

```bash
node .claude/skills/kronos-review/review-archive.mjs
```

It refuses uncommitted work and checks what Git has stored, in `HEAD` and in every commit that is not pushed yet: files that do
not belong in Git, the secrets of the local `.env`, common secret patterns and attribution. A finding in an earlier commit cannot be
solved with another commit; the owner decides about rewriting the unpushed commits. Then it packs the commit into `../kronos-review` with a SHA-256 file. Solve what it finds; do not
work around it. It knows only these patterns, so never report it as proof that no secret exists.

## 8. Report

Short, in this order: what changed · automated tests · trials against the mocks · browser checks · secrets and environment · commits ·
archive, file count and SHA-256 · limitations · what is still open.

Keep these apart, and say "not done" where it applies: automated tests, runs against the mock, browser checks by a script, a person
who tried it, and qualification under the full official load. One never stands for another.

## 9. Stop

End here and wait for the independent review. Your own review, or that of another agent, does not replace it.
Push only after the owner says so in a message for this checkpoint. An earlier approval does not count.
