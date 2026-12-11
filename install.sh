#!/usr/bin/env sh
set -eu

REPO="AltSquad/Nimbus"
INSTALL_DIR="${NIMBUS_INSTALL_DIR:-$HOME/.local/bin}"

OS="$(uname -s)"
ARCH="$(uname -m)"

case "$OS" in
  Linux)
    case "$ARCH" in
      x86_64|amd64) ASSET="nimbus-linux-x86_64" ;;
      aarch64|arm64) ASSET="nimbus-linux-aarch64" ;;
      *) echo "Unsupported Linux architecture: $ARCH" >&2; exit 1 ;;
    esac
    ;;
  *)
    echo "Unsupported OS: $OS (on Windows use install.ps1)" >&2
    exit 1
    ;;
esac

URL="https://github.com/$REPO/releases/latest/download/$ASSET"
mkdir -p "$INSTALL_DIR"
TMP_FILE="$INSTALL_DIR/.nimbus.tmp.$$"

echo "Downloading $ASSET from $REPO..."
if command -v curl >/dev/null 2>&1; then
  curl -fsSL "$URL" -o "$TMP_FILE"
elif command -v wget >/dev/null 2>&1; then
  wget -qO "$TMP_FILE" "$URL"
else
  echo "Neither curl nor wget found." >&2
  exit 1
fi

chmod +x "$TMP_FILE"
mv -f "$TMP_FILE" "$INSTALL_DIR/nimbus"

case ":${PATH:-}:" in
  *":$INSTALL_DIR:"*) ;;
  *)
    PROFILE=""
    if [ -n "${ZSH_VERSION:-}" ] || [ -f "$HOME/.zshrc" ]; then
      PROFILE="$HOME/.zshrc"
    elif [ -f "$HOME/.bashrc" ]; then
      PROFILE="$HOME/.bashrc"
    else
      PROFILE="$HOME/.profile"
    fi
    if ! grep -qs "$INSTALL_DIR" "$PROFILE" 2>/dev/null; then
      printf '\nexport PATH="%s:$PATH"\n' "$INSTALL_DIR" >> "$PROFILE"
      echo "Added $INSTALL_DIR to $PROFILE"
    fi
    export PATH="$INSTALL_DIR:$PATH"
    ;;
esac

"$INSTALL_DIR/nimbus" init >/dev/null 2>&1 || true
echo "Installed Nimbus to $INSTALL_DIR/nimbus"
echo "Run: nimbus login gemini <YOUR_API_KEY> --default"
echo "Then: nimbus"
