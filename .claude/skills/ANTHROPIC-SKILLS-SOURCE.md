# Anthropic skills: source record

`webapp-testing` is a copy from the official Anthropic repository, with its upstream `LICENSE.txt` and unchanged text. Only the line
endings (CRLF) and the executable bit of `with_server.py` differ. Never edit files inside it. `kronos-review` belongs to this project.

| Field | Value |
|---|---|
| Repository | https://github.com/anthropics/skills, folder `skills/webapp-testing` |
| Commit | `e4bb5d960d87126ff3b3a8af1a104b7db67560ba`, installed 2026-11-28 |
| Content upstream | 6 files, 22,394 bytes, Git tree `5ffb7dc66b9fd4c25c3e400a4c00da99a349b714` |

## Verify or update (Git Bash, from the repository root)

```bash
SHA=e4bb5d960d87126ff3b3a8af1a104b7db67560ba
D=$(mktemp -d)
git -C "$D" init -q
git -C "$D" config core.autocrlf false
git -C "$D" remote add origin https://github.com/anthropics/skills.git
git -C "$D" sparse-checkout set skills/webapp-testing    # no leading "/": Git Bash would make a Windows path of it
git -C "$D" fetch -q --depth 1 --filter=blob:none origin "$SHA"
git -C "$D" checkout -q FETCH_HEAD
diff -r --strip-trailing-cr "$D/skills/webapp-testing" .claude/skills/webapp-testing && echo "same text"
```

To update, run it with a new commit, review the difference, replace the whole folder, and change the table above.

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

On Windows, stopping `with_server.py` may leave the server on its port. Check with `Get-NetTCPConnection -LocalPort <port>` and stop
the process that is left.
