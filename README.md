# Nimbus

Fast, lightweight Rust coding agent CLI & HTTP/WebSocket daemon (`~3.9 MB` binary, `~5.4 MB` RAM) paired with a native Android **Material 3 Expressive + Monet** companion shell.

## Structure
- `cli/` — Rust coding agent CLI (`nimbus`) & daemon (`nimbus serve`) with real-time SSE streaming (Gemini, OpenAI, OpenRouter, Anthropic, Ollama), Codex-style tools (`read_file`, `write_file`, `apply_patch`, `list_files`, `grep_search`, `run_shell`), `/undo` checkpoints, and `/diff`.
- `android/` — Native Jetpack Compose Android app with Material 3 Expressive UI, Android 12+ Monet Dynamic Color, AMOLED Pure Black mode, live WebSocket streaming, collapsible thinking cards, colored diff viewer, and 1-tap Approve/Deny with haptics.

## CI Builds
GitHub Actions automatically builds:
- **Android Debug APK** (`.github/workflows/build-android.yml`)
- **Linux x86_64 Rust CLI binary** (`.github/workflows/build-cli.yml`)
