<p align="center">
  <img src="docs/media/app-icon.png" width="80" alt="OpenCode Mobile icon">
</p>

<h1 align="center">OpenCode Mobile — PC</h1>

<p align="center">
  <strong>The OpenCode Mobile workspace, on your Linux desktop.</strong><br>
  A community PC port of <a href="https://github.com/beppe2880/opencode-mobile">OpenCode Mobile</a> for
  <a href="https://opencode.ai">OpenCode</a>: the same interface and features, reworked for keyboard,
  mouse and wide windows — and it connects to the OpenCode already running on your machine, no pairing dance.
</p>

<p align="center">
  <a href="https://github.com/MostafaXS1/opencode-mobile-pc/releases/latest"><img src="https://img.shields.io/github/v/release/MostafaXS1/opencode-mobile-pc?style=flat-square&amp;color=5865f2" alt="Latest release"></a>
  <a href="https://github.com/MostafaXS1/opencode-mobile-pc/releases/latest"><img src="https://img.shields.io/badge/Linux-AppImage%20%C2%B7%20.deb%20%C2%B7%20.rpm-111111?style=flat-square&amp;logo=linux&amp;logoColor=white" alt="Linux AppImage, deb and rpm packages"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" alt="MIT license"></a>
</p>

<p align="center">
  <img src="docs/screenshots/desktop-main.png" width="1000" alt="OpenCode Mobile PC: session list beside the chat, tabs in the custom title bar, tool calls in the transcript (session list blurred)">
</p>

<p align="center">
  <sub>Independent community project. Not affiliated with or endorsed by the OpenCode team.
  Forked from <a href="https://github.com/beppe2880/opencode-mobile">beppe2880/opencode-mobile</a>;
  the Android and iOS apps live there.</sub>
</p>

<p align="center">
  <a href="#install">Install</a> ·
  <a href="#how-it-connects">How it connects</a> ·
  <a href="#pc-features">PC features</a> ·
  <a href="#keyboard-shortcuts">Shortcuts</a> ·
  <a href="#build-from-source">Build</a>
</p>

## Install

Download from the [latest release](https://github.com/MostafaXS1/opencode-mobile-pc/releases/latest):

- **AppImage** — `OpenCodeMobile-<version>-x86_64.AppImage`: make it executable and run it.
  The app updates itself from GitHub releases.
- **`.deb`** (Debian/Ubuntu) or **`.rpm`** (Fedora/RHEL): install with your package manager;
  updates show a link to the release page.

| Requirement | Note |
| --- | --- |
| Linux x86_64 | X11 or Wayland (XWayland) |
| OpenCode | A local `opencode serve` (the background service or CLI) — see below |
| First terminal use | Embedded Chromium downloads once (~340 MB) to `~/.cache/opencode-mobile/cef/` |

## How it connects

On launch the app looks for an OpenCode service **on this computer**: it reads the running
service's address and password from `~/.local/state/opencode/service.json` and connects as a
saved “This computer” server. If no service answers, it starts one with the installed
`opencode` CLI and connects to that instead. No QR codes, no pairing codes.

You can still add other servers (LAN/VPN) in Settings → Servers, and connect providers or MCP
servers from the model picker.

## PC features

Everything from the mobile app — live transcripts, prompts, permissions, agents/models,
diffs, files, terminal — with desktop adaptations:

- **Tabs in the title bar** (with the app's own window decorations): switch, close
  (middle-click), reopen (`Ctrl+Shift+T`), jump by number (`Ctrl+1…9`), right-click menu.
  Settings is a tab of its own.
- **Custom window frame**: drag anywhere on the title bar (tabs included), snap to the top
  to maximize or to a side to tile half/half, drag out of maximized to restore. System
  decorations remain available in Settings.
- **Keyboard-first**: `Ctrl+N` new session, `Ctrl+F` search sessions, `Ctrl+K` quick
  switcher, `Ctrl+B` sidebar, `Ctrl+T` split terminal beside the chat, `Ctrl+,` Settings,
  plus the OpenCode TUI leader layer (`Ctrl+X` then `N/L/S/T/W/1…0`). Press `Ctrl+/` for the
  full list. Shortcuts work regardless of focus; `Enter` sends, `Shift+Enter` inserts a
  newline — including while the agent is busy (the message queues and sends).
- **Mouse menus at the cursor**: right-click sessions, tabs and messages for actions
  (copy/quote, revert, fork, rename, archive, delete…), themed tooltips, centered popups
  instead of bottom sheets.
- **Resizable, collapsible sidebar** (drag the handle; width persists), chat width
  Standard/Wide/Full (Full keeps a small side inset), `Ctrl+plus/minus/0` UI scaling.
- **Real terminal** beside the chat with full keyboard support and the theme's background.
- **System tray** (new session, show window, quit) where supported.

<p align="center">
  <img src="docs/screenshots/desktop-settings.png" width="760" alt="PC Settings as a tab: server list, appearance, chat, sessions and layout sections">
</p>

## Build from source

Needs JDK 25 (or 21) with `jpackage`, and an Android SDK is **not** required for the desktop
build alone:

```bash
cd android
JAVA_HOME=/usr/lib/jvm/java-25-openjdk ./gradlew :desktopApp:run   # run it
```

Packages:

```bash
cd android/desktopApp && ./build-appimage.sh    # AppImage at the repository root
./gradlew :desktopApp:packageRpm                # .rpm in build/compose/binaries/…
# .deb: ./gradlew :desktopApp:createDistributable, then package that tree (see android/desktopApp/README.md)
```

## Relationship to upstream

This fork's `desktop-port` branch adds the Compose Desktop target (`android/desktopApp`),
the shared `desktopFormFactor` adaptations in the common UI, and the packaging above.
The Android/iOS apps, the OpenCode API client contract and the design system are unchanged
from upstream. Bug reports for the PC port go to
[MostafaXS1/opencode-mobile-pc](https://github.com/MostafaXS1/opencode-mobile-pc/issues);
upstream issues belong to [beppe2880/opencode-mobile](https://github.com/beppe2880/opencode-mobile).

## License

MIT — see [LICENSE](LICENSE). Copyright © the OpenCode Mobile contributors and this fork's contributors.
