# Nimbus v0.2.0

Fast, lightweight Rust coding agent CLI & HTTP/WebSocket daemon built for terminal workflows and a native Android **Material 3 Expressive + Monet** companion shell.

## Features
- **Real-time SSE token & thinking streaming** across Google Gemini (`:streamGenerateContent?alt=sse`), OpenAI / OpenRouter / Ollama / custom OpenAI-compatible APIs, and Anthropic Claude.
- **Codex-style agent toolset:** `read_file`, `write_file`, `apply_patch`, `list_files`, `grep_search`, `run_shell` with workspace path sandboxing and colored unified diffs.
- **Edit checkpoints & instant undo:** `/undo` in CLI and `POST /api/sessions/:id/undo` in daemon restore the previous file state (or delete newly created files) with reverse diff output.
- **Interactive terminal UX:** `rustyline` command history (↑/↓, Ctrl+R), `/diff` (colored `git diff`), `/sessions`, `/resume <id>`, `/provider`, `/model`, `/mode`.
- **Two modes, one tiny binary (~5 MB RAM in daemon mode):**
  - `nimbus` — interactive terminal REPL.
  - `nimbus serve --host 0.0.0.0 --port 8787 --token <secret>` — HTTP + WebSocket daemon for the Android Material 3 Expressive shell.

## Quick Start
```bash
# 1. Create starter config at ~/.config/nimbus/config.toml
./nimbus init

# 2. Export your API key (Gemini / OpenAI / OpenRouter / Anthropic)
export GEMINI_API_KEY="your_key"

# 3. Run interactive CLI
./nimbus -C /path/to/repo

# Or start the daemon for the Android shell
./nimbus -C /path/to/repo serve --host 0.0.0.0 --port 8787 --token "my-secret"
```

## Daemon API (for Android Material 3 Expressive Shell)
Pass `Authorization: Bearer <token>` header (or `?token=<token>` for WebSocket):

- `GET /api/health` — daemon version, workspace path, default provider, session count.
- `GET /api/providers` — configured providers, models, and API key availability.
- `GET /api/files` — workspace file tree.
- `GET /api/git/diff` — workspace `git status --short` and `git diff`.
- `GET /api/sessions` / `POST /api/sessions` / `GET /api/sessions/:id` — manage persisted sessions.
- `POST /api/sessions/:id/config` — live-switch `provider`, `model`, or `approval_mode`.
- `POST /api/sessions/:id/approve` — approve/deny a pending tool call (`{ "tool_call_id", "approved" }`).
- `POST /api/sessions/:id/undo` — revert the last file edit made in the session.
- `WS /ws/sessions/:id` — bidirectional JSON stream:
  - Client → Server: `{"type":"prompt","text":"..."}`, `{"type":"approve","tool_call_id":"...","approved":true}`
  - Server → Client: `thinking_delta`, `text_delta`, `assistant_message_end`, `approval_required`, `tool_started`, `tool_finished`, `turn_complete`, `error`.
