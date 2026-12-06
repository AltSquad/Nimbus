# Nimbus Android (Material 3 Expressive + Monet)

Native Jetpack Compose Android shell for the **Nimbus v0.2.0** Rust coding agent daemon.

## Features
- **Material 3 Expressive + Native Monet Dynamic Color** (Android 12+ system wallpaper palette + optional AMOLED Pure Black mode).
- **Live WebSocket streaming:** real-time `text_delta` and collapsible spring-animated `thinking_delta` cards.
- **Interactive Tool & Diff Cards:** syntax-colored unified diff viewer (`+`/`-`/`@@`) with 1-tap **Approve / Deny** pill buttons and tactile haptics.
- **Full Daemon Control:** session drawer, live provider/model/approval-mode switcher, 1-tap **Undo** (`POST /api/sessions/:id/undo`), and Workspace Inspector (`Git Diff` + file tree).
- **Ready-to-build GitHub Actions CI:** push to GitHub and download the built APK from Actions Artifacts.

## Quick Setup
1. Start the Rust daemon on your VPS (or Termux):
   ```bash
   ./nimbus-linux-x86_64 -C /path/to/repo serve --host 0.0.0.0 --port 8787 --token "my-secret"
   ```
2. Open **Nimbus Android**, tap the ⚙️ **Settings** icon, enter your server URL (`http://<vps-or-tailscale-ip>:8787`) and Bearer token, then tap **Save & Connect**.
