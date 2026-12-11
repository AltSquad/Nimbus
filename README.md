# Nimbus v0.3.0

Ultra-fast Rust coding agent CLI & HTTP/WebSocket daemon (`~3.5 MB` binary, `~3.3 MB` RAM) + native Android **Material 3 Expressive + Monet** shell.

## Quick Install

### Windows (PowerShell)
```powershell
irm https://raw.githubusercontent.com/AltSquad/Nimbus/main/install.ps1 | iex
```

### Linux (Universal: Ubuntu, Debian, Arch, Fedora, Alpine, WSL)
```sh
curl -fsSL https://raw.githubusercontent.com/AltSquad/Nimbus/main/install.sh | sh
```
- **Debian / Ubuntu / Mint**: download `nimbus_0.3.0_amd64.deb` from Releases and run `sudo apt install ./nimbus_0.3.0_amd64.deb`
- **Fedora / RHEL / openSUSE**: download `nimbus-0.3.0-1.x86_64.rpm` from Releases and run `sudo dnf install ./nimbus-0.3.0-1.x86_64.rpm`
- **Arch / Manjaro / EndeavourOS**: use `packaging/arch/PKGBUILD` (`makepkg -si`)

### Android
Download `nimbus-android.apk` from Releases and install directly on Android 10+ (Monet Dynamic Color on Android 12+).

## Quick Start

Save any API key in one command (no manual TOML editing needed):
```sh
nimbus login gemini YOUR_API_KEY --default
nimbus
```
Or inside interactive mode:
```
/providers
/key deepseek YOUR_API_KEY
/model deepseek-reasoner
```

## 20 Built-in Providers

| Provider | Env Var | Default Model |
|---|---|---|
| `gemini` | `GEMINI_API_KEY` | `gemini-2.5-pro` |
| `openai` | `OPENAI_API_KEY` | `gpt-4.1` |
| `anthropic` | `ANTHROPIC_API_KEY` | `claude-sonnet-4-20250514` |
| `openrouter` | `OPENROUTER_API_KEY` | `google/gemini-2.5-pro` |
| `deepseek` | `DEEPSEEK_API_KEY` | `deepseek-chat` |
| `groq` | `GROQ_API_KEY` | `llama-3.3-70b-versatile` |
| `xai` | `XAI_API_KEY` | `grok-3` |
| `mistral` | `MISTRAL_API_KEY` | `codestral-latest` |
| `together` | `TOGETHER_API_KEY` | `Qwen/Qwen2.5-Coder-32B-Instruct` |
| `fireworks` | `FIREWORKS_API_KEY` | `accounts/fireworks/models/deepseek-r1` |
| `cerebras` | `CEREBRAS_API_KEY` | `llama-3.3-70b` |
| `sambanova` | `SAMBANOVA_API_KEY` | `DeepSeek-R1` |
| `perplexity` | `PERPLEXITY_API_KEY` | `sonar-pro` |
| `cohere` | `COHERE_API_KEY` | `command-a-03-2025` |
| `nvidia` | `NVIDIA_API_KEY` | `deepseek-ai/deepseek-r1` |
| `github` | `GITHUB_TOKEN` | `gpt-4.1` |
| `qwen` | `DASHSCOPE_API_KEY` | `qwen3-coder-plus` |
| `ollama` | local | `qwen2.5-coder:14b` |
| `lmstudio` | local | `local-model` |
| `custom` | `CUSTOM_API_KEY` | `default` |
