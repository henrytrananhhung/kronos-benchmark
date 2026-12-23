# Anthropic skills: source record

`webapp-testing` is an unmodified copy from the official Anthropic repository.
`devops`, `engineer` and `kronos-review` are project-authored and not covered here.

| Field | Value |
|---|---|
| Repository | https://github.com/anthropics/skills |
| Commit | `e4bb5d960d87126ff3b3a8af1a104b7db67560ba` (was `main` HEAD at install) |
| Installed | 2026-11-28 |
| Method | fetched by exact commit SHA (not by branch), sparse checkout of `skills/<name>`, `core.autocrlf=false` |
| Local changes | none; the folder is byte-identical to upstream (verified against the commit's git blob hashes) |

| Skill | Upstream path | Files | Bytes | Git tree hash at commit |
|---|---|---|---|---|
| webapp-testing | `skills/webapp-testing` | 6 | 22,394 | `5ffb7dc66b9fd4c25c3e400a4c00da99a349b714` |

License: the skill's upstream `LICENSE.txt` is kept.

## Reproduce or verify (Git Bash)

```bash
SHA=e4bb5d960d87126ff3b3a8af1a104b7db67560ba
D=$(mktemp -d)
git -C "$D" init -q
git -C "$D" config core.autocrlf false
git -C "$D" remote add origin https://github.com/anthropics/skills.git
git -C "$D" sparse-checkout set skills/webapp-testing
git -C "$D" fetch -q --depth 1 --filter=blob:none origin "$SHA"
git -C "$D" checkout -q FETCH_HEAD
diff -r "$D/skills/webapp-testing" .claude/skills/webapp-testing && echo identical
```

Run from the repo root. Use cone-mode `sparse-checkout set` paths without a leading `/`: Git Bash rewrites `/skills/...` into a Windows path.

## Updating later

Re-run the block above with a new SHA, review the upstream diff, replace the folder whole, then update this file. Do not edit files inside it. Put local notes outside it so the next update stays a clean replace.

## Setup on Windows

The skill needs Python 3, `playwright` and its Chromium. Keep them outside the repository, in PowerShell:

```powershell
$Deps = "$env:USERPROFILE\.claude-skill-deps"
py -3.13 -m venv "$Deps\venv"
& "$Deps\venv\Scripts\python.exe" -m pip install playwright
& "$Deps\venv\Scripts\python.exe" -m playwright install chromium
```

Claude Code runs the skill's commands in Git Bash. Set the path per session, not globally:

```bash
export PATH="$HOME/.claude-skill-deps/venv/Scripts:$PATH"
```

`with_server.py` starts the server with `shell=True`. On Windows, stopping it may end only `cmd.exe` and leave the server on its port: check with `Get-NetTCPConnection -LocalPort <port>` and stop the process that is left.
