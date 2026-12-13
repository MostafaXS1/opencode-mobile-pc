# OpenCode Mobile for desktop (Linux)

A third, desktop target of the same Kotlin Multiplatform app: the screens, themes,
ViewModels and generated OpenCode client are the shared `commonMain` code; this module
adds only a JVM window and the `desktopMain` implementations of the platform seams
(next to `androidMain`/`iosMain` in each library module).

## Run from source

Needs a JDK with `jpackage` (17+; the Gradle toolchain provisions JDK 21 itself) and,
for configuring the Android targets, an Android SDK with platform 37
(`ANDROID_HOME`, e.g. `~/Android/Sdk` with `platforms;android-37.0` installed).

```bash
cd android
./gradlew :desktopApp:run            # window, 1280x800
./gradlew :desktopApp:desktopTest    # common tests on the desktop target
```

## Build the AppImage

```bash
cd android
./desktopApp/build-appimage.sh       # writes OpenCodeMobile-<version>-<arch>.AppImage at the repo root
```

The script builds the Compose Desktop distributable (jpackage app image with its own
runtime, so no JRE is needed on the target machine), assembles an AppDir and packs it
with `appimagetool` (downloaded once to `~/.cache/opencode-mobile/appimage-tools`),
falling back to a manually appended squashfs image. It needs `curl` and `mksquashfs`
(`squashfs-tools`). The release (ProGuard) distributable currently fails on unresolved
optional-dependency references from Ktor/OkHttp, so the script uses the unobfuscated
`createDistributable` build type.

Packages for distro installs come from the same distributable setup
(`nativeDistributions` in `build.gradle.kts`):

```bash
cd android
./gradlew :desktopApp:packageDeb :desktopApp:packageRpm   # needs dpkg-deb / rpmbuild (+ fakeroot)
```

Releases of this fork are published at
<https://github.com/MostafaXS1/opencode-mobile-pc/releases> with the AppImage, `.deb` and
`.rpm` attached plus a `SHA256SUMS` file. The AppImage build checks those releases in-app
and can download, verify and swap in a newer AppImage (restarting itself); deb/rpm installs
update through the system package manager, so the app only links to the release page there.

## Connecting to your server

On the same machine there is nothing to pair: at launch the app looks for the local
OpenCode background service and connects to it directly (`LocalOpencodeConnector`):

1. It reads the service's own `service.json` (`~/.local/state/opencode/service.json`,
   plus the config copy under `~/.config/opencode/`) for its loopback URL and password,
   and saves it as a password server named "This computer" — no pairing code involved.
   Re-read on every launch, so a restarted service (new port/password) replaces the
   stale auto profile instead of stranding the app on the connect screen.
2. When nothing answers at those addresses (the server is not running — a stale
   `service.json` alone never short-circuits into a dead profile), it starts the
   background service through the CLI (`opencode service start`, polled with a TCP probe
   until reachable) and re-reads the password file the service just wrote.
3. Failing that, it redeems a one-time `opencode pair` link through the shared pairing
   flow, like the phone's QR scan.

Manual setups keep working: there is no camera QR scan on desktop (the button is
hidden), so for another machine use **Paste link** with an `opencode pair` link, or
enter a server URL with a **Password**. LAN discovery also finds `opencode serve`
instances on port 4096.

Saved servers live in `~/.config/opencode-mobile/servers.properties` (owner-only),
settings and drafts in JVM preferences under `opencode-mobile/*`, and the Room
transcript cache in `~/.cache/opencode-mobile/`.

## Desktop differences

- **Title bar and window frame** (Settings → Appearance): *System* keeps the window
  manager's decorations; *OpenCode* drops them (`WindowDecoration.Undecorated`, with
  built-in resize strips and a hairline border) and draws the app's own title bar —
  icon and name, drag to move, double-click to maximize, minimize/maximize/close
  buttons — themed like the app. The frame is chosen at launch, so toggling applies
  after a restart. Desktop only. With the app's own frame, the open-session tabs (below)
  sit in the title bar beside the app name instead of in a row under it.
- The window uses the existing large-screen layout (chat beside the session list),
  scaled to 85% of the system density by default: the shared UI is sized for touch,
  which reads oversized on a desktop display. **Ctrl+plus/minus** scales it (0.60–1.60,
  persisted), **Ctrl+0** resets — handled at window level (an AWT key dispatcher), so
  they work whatever holds focus, except inside the CEF terminal, which keeps its keys.
  Minimum window size is 960×620.
- The session list pane is fixed-width (320dp) on desktop: resizing the window never
  stretches it — below the split width it hides (full-screen chat) and reappears when
  widened again. The divider handle resizes it by dragging (240–520dp, persisted) and
  collapses or brings it back with a click, like on wide screens; **Ctrl+B** toggles it
  from the keyboard. A **system tray** icon (where the desktop has one) offers New
  session, Show window and Quit.
- Pull-to-refresh and swipe gestures have desktop buttons instead where they matter:
  a **Refresh** button in the sessions header; switching chats is the tab bar below.
  **Right-clicking a session row** opens its context menu (pin, mark read/unread,
  rename, archive, delete) instead of a long press. Icon buttons show their label as a
  hover tooltip. The project filter is a dropdown menu (All projects / each project with
  its activity dot) instead of the phone's scrolling chip row; **right-clicking a chat
  message** opens Copy / Quote (and Revert / Fork for your own prompts) at the cursor,
  and the model picker carries **Providers** and **MCP servers** rows so a provider can
  be connected without leaving model selection. Model search is loose — every word of
  the query must appear in the name/provider/id in any order, so "Gemini Argon" finds
  "Gemini 4 Argon".
- Sheets and menus (model picker, new session, filters, rename) open as **centered
  popups** with internal padding, like the TUI's modal lists.
- **Open-session tabs** (desktop): every opened chat becomes a tab in open order
  above the chat. Click to switch, the × (or a middle-click) closes; **Ctrl+Tab /
  Ctrl+Shift+Tab** (or Alt+Down/Up) cycle, **Ctrl+1–9,0** jump to a tab, **Ctrl+W**
  closes the active tab, **Ctrl+Shift+T** reopens the last closed one. Tabs and the
  active one survive a restart. **Right-clicking a tab** offers Close tab / Close
  others / Close tabs to the right / Reopen closed tab. **Ctrl+K** opens a quick
  switcher: search every session by title or folder, arrow keys + Enter to open. The
  keyboard button at the end of the tab bar (**Ctrl+/**) lists every shortcut.
- **Chat width** (Settings → Foldable and large screens → Layout): how wide the chat
  column grows beside the session list — Standard (the readable 760dp), Wide (half
  again as wide) or Full (the whole pane).
- Keyboard shortcuts mirror OpenCode's TUI keybinds (leader = Ctrl+X, 2s window):
  `<leader>n` new session, `<leader>l` session list, `<leader>s` status/settings,
  `<leader>t` themes (Settings → Appearance), `<leader>w` close tab,
  `<leader>1–9/0` quick-switch tabs; direct bindings `ctrl+o` recent sessions,
  `ctrl+tab`/`ctrl+shift+tab`/`alt+down`/`alt+up` cycle tabs, `ctrl+shift+t` reopen
  tab, `ctrl+1–9/0` select tab; plus the GUI standards `Ctrl+N/L/P/W/comma`,
  `Ctrl+K` quick switcher, `Ctrl+B` sidebar,
  `Ctrl+T`/`Ctrl+`` ` toggle the terminal, `Ctrl+Q` quit, `Esc` back. In the composer,
  **Enter sends, Shift+Enter inserts a newline** (also on backends that deliver Enter
  as a text commit, via a text-level fallback), and **Ctrl+V attaches an image** when
  the clipboard holds one (a text clipboard still pastes its text). TUI-only actions with no GUI seam
  (model/agent cycling on Tab, rename/delete/pin keys, leader+c/m/g/x/u) are not
  bound; their features live in the chat/menus as before.
- **Terminal and Mermaid diagrams run in an embedded Chromium (JCEF)**, like the
  WebViews on Android/iOS: the bundled xterm.js/mermaid.js pages are served from the
  extracted resources with the app bridge inlined (`CefRuntime` in `:core:ui`). The
  first terminal open downloads the browser bundle (~340 MB) to
  `~/.cache/opencode-mobile/cef/`; after that it starts offline. The virtual key bar
  is hidden on desktop (there is a physical keyboard). The browser canvas takes
  keyboard focus so Chromium delivers keystrokes to xterm.js natively (clicking the
  terminal focuses it); the Compose container's key forwarder and an AWT toolkit
  listener cover the cases where it does not, each guarded so a key is never delivered
  twice. Its background is the theme's base color, like the rest of the app. Ctrl+V
  pastes; in the split layout the terminal opens beside the chat instead of over it,
  and the chat menu can open the session's folder in the file manager or a terminal
  there.
- System dictation, notifications, widgets, the app lock and QR scanning are hidden
  rather than faked, following the iOS pattern. Settings follow the same rule: the
  desktop screen capabilities hide the touchscreen-only choices (chat swipes, the
  on-screen keyboard options of the composer, the terminal key bar and its keyboard
  options, voice input, the app lock, and the list fraction/swipe/back choices the
  fixed, draggable pane replaces) — see `DESKTOP_HIDDEN_OPTIONS` in `:feature:settings`.
- Cloud voice input works (microphone via `javax.sound.sampled`); file/photo picking,
  paste-image, image save/copy and transcript export use Swing/AWT dialogs.
- Copy/share actions that need a share sheet copy to the clipboard instead.
