# Nimbus Android (Material 3 Expressive + On-Device Alpine Linux)

Standalone Jetpack Compose Android app for **Nimbus v0.3.0** with an embedded Rust daemon and Alpine Linux 3.21 environment — no VPS, no Termux, and no root required.

## Features
- **Zero-Server On-Device Runtime:** bundles the static ARM64 `nimbus` Rust daemon (`libnimbus.so`), Android-native `proot` (`libproot.so` + `libproot-loader.so`), and official Alpine Linux 3.21 minirootfs directly inside the APK.
- **Full Alpine Linux Shell:** `run_shell` executes inside Alpine Linux (`apk`, `git`, `python3`, `nodejs`, `curl`, etc.) with your project workspace mounted at `/workspace`.
- **In-App API Keys for 20 Providers:** paste your API key for Gemini, OpenAI, Anthropic, OpenRouter, DeepSeek, Groq, xAI, Mistral, Qwen, Ollama, or any custom OpenAI-compatible endpoint right inside the Model & Provider sheet.
- **Material 3 Expressive + Native Monet Dynamic Color:** Android 12+ wallpaper palette, optional AMOLED Pure Black mode, spring-animated thinking cards, interactive diff approvals, and 1-tap Undo.
- **Optional Remote Mode:** switch to a remote VPS / Tailscale daemon anytime in Settings.
