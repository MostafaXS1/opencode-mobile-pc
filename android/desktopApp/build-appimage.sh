#!/usr/bin/env bash
# Builds OpenCodeMobile-<version>-<arch>.AppImage at the repository root:
# Compose Desktop distributable (jpackage app image with its own runtime), assembled
# into an AppDir and packed with appimagetool (fetched once into ~/.cache), falling
# back to a manually appended squashfs image when appimagetool is unavailable.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ANDROID_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$ANDROID_DIR/.." && pwd)"
cd "$ANDROID_DIR"

# --- toolchain ---------------------------------------------------------------
if [ -z "${JAVA_HOME:-}" ]; then
  for candidate in /usr/lib/jvm/java-25* /usr/lib/jvm/java-21* /usr/lib/jvm/java-17* "$HOME"/.gradle/jdks/*/bin; do
    if [ -x "$candidate/bin/java" ] && [ -x "$candidate/bin/jpackage" ]; then
      JAVA_HOME="$(cd "$candidate" && pwd)"
      break
    fi
  done
fi
: "${JAVA_HOME:?JAVA_HOME must point at a JDK with jpackage}"
export JAVA_HOME
# Prefer a per-user SDK (with licenses accepted) over the system one.
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk/platforms" ]; then
  ANDROID_HOME="$HOME/Android/Sdk"
fi
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"

VERSION="$(tr -d '[:space:]' < "$REPO_ROOT/version.txt")"
ARCH="${ARCH:-$(uname -m)}"
OUT="$REPO_ROOT/OpenCodeMobile-$VERSION-$ARCH.AppImage"

# --- distributable ------------------------------------------------------------
echo "==> Building the Compose Desktop distributable"
./gradlew :desktopApp:createDistributable --console=plain

DIST="$ANDROID_DIR/desktopApp/build/compose/binaries/main/app/opencode-mobile"
[ -x "$DIST/bin/opencode-mobile" ] || { echo "Distributable not found at $DIST" >&2; exit 1; }

# --- AppDir -------------------------------------------------------------------
echo "==> Assembling AppDir"
APPDIR="$ANDROID_DIR/desktopApp/build/appimage/AppDir"
rm -rf "$APPDIR"
mkdir -p "$APPDIR/usr/share/applications" "$APPDIR/usr/share/icons/hicolor/160x160/apps"
cp -a "$DIST/." "$APPDIR/usr/"

cat > "$APPDIR/AppRun" <<'EOF'
#!/bin/sh
exec "$(dirname "$0")/usr/bin/opencode-mobile" "$@"
EOF
chmod +x "$APPDIR/AppRun"

desktop_entry() {
  local exec_line="$1"
  cat <<EOF
[Desktop Entry]
Type=Application
Name=OpenCode Mobile
Comment=Follow live OpenCode sessions, send prompts and approve permissions
Exec=$exec_line %U
Icon=opencode-mobile
Categories=Development;
Terminal=false
EOF
}
desktop_entry "AppRun" > "$APPDIR/opencode-mobile.desktop"
desktop_entry "opencode-mobile" > "$APPDIR/usr/share/applications/opencode-mobile.desktop"

ICON="$SCRIPT_DIR/src/desktopMain/resources/opencode-mobile.png"
cp "$ICON" "$APPDIR/opencode-mobile.png"
cp "$ICON" "$APPDIR/usr/share/icons/hicolor/160x160/apps/opencode-mobile.png"

# --- pack ---------------------------------------------------------------------
TOOLS="$HOME/.cache/opencode-mobile/appimage-tools"
mkdir -p "$TOOLS"
APPIMAGETOOL="$TOOLS/appimagetool-x86_64.AppImage"
if ! command -v appimagetool >/dev/null 2>&1 && [ ! -x "$APPIMAGETOOL" ]; then
  echo "==> Downloading appimagetool"
  curl -fL --retry 3 -o "$APPIMAGETOOL" \
    "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage"
  chmod +x "$APPIMAGETOOL"
fi

packed=""
if command -v mksquashfs >/dev/null 2>&1; then
  if command -v appimagetool >/dev/null 2>&1; then
    ARCH="$ARCH" appimagetool --appimage-extract-and-run "$APPDIR" "$OUT" && packed=1
  elif ARCH="$ARCH" "$APPIMAGETOOL" --appimage-extract-and-run "$APPDIR" "$OUT"; then
    packed=1
  fi
fi

if [ -z "$packed" ]; then
  echo "==> appimagetool unavailable or failed; packing runtime + squashfs manually"
  command -v mksquashfs >/dev/null 2>&1 || { echo "mksquashfs (squashfs-tools) is required" >&2; exit 1; }
  RUNTIME="$TOOLS/runtime-$ARCH"
  if [ ! -f "$RUNTIME" ]; then
    curl -fL --retry 3 -o "$RUNTIME" \
      "https://github.com/AppImage/type2-runtime/releases/download/continuous/runtime-$ARCH"
  fi
  mksquashfs "$APPDIR" "$TOOLS/squashfs.img" -noappend -comp xz -root-owned >/dev/null
  cat "$RUNTIME" "$TOOLS/squashfs.img" > "$OUT"
  chmod +x "$OUT"
fi

echo "Built: $OUT ($(du -h "$OUT" | cut -f1))"
