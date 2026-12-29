<p align="center">
  <img src="docs/img/01-empty.png" width="190" alt="Silica for Android empty workspace">
  <img src="docs/img/02-reading.png" width="190" alt="Reading view with tables, callouts and math block">
  <img src="docs/img/04-canvas.png" width="190" alt="JSON Canvas board">
  <img src="docs/img/13-light-reading.png" width="190" alt="Moonstone light theme">
</p>

<h1 align="center">Silica for Android</h1>

<p align="center">
  A native Android vault client in the shape of Obsidian mobile —
  tabs, drawer, live-preview editor, graph, canvas, PDF, rich Markdown —
  syncing to the desktop over <b>LAN Direct</b>: no account, no subscription, no cloud.
</p>

<p align="center">
  <a href="https://github.com/lw-xiong/silica-android/actions/workflows/ci.yml"><img src="https://github.com/lw-xiong/silica-android/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://app.codspeed.io/lw-xiong/silica-android?utm_source=badge"><img src="https://img.shields.io/endpoint?url=https://codspeed.io/badge.json" alt="CodSpeed"/></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84.svg" alt="Android 8+">
  <img src="https://img.shields.io/badge/runtime%20dependencies-0-brightgreen.svg" alt="Zero runtime dependencies">
  <img src="https://img.shields.io/badge/APK-0.9%20MB-brightgreen.svg" alt="0.9 MB APK">
  <img src="https://img.shields.io/badge/cold%20start-0.4%20s-brightgreen.svg" alt="0.4 s cold start">
</p>

<p align="center">
  <img src="docs/img/demo-tour.gif" width="300" alt="Tour: empty, reading, editing, canvas, PDF, graph, drawer, switcher, palette, search, sync, color schemes, light theme">
</p>

## Screens

<p align="center"><b>Empty workspace</b> &nbsp;·&nbsp; <b>Reading view</b> &nbsp;·&nbsp; <b>Live preview</b></p>

<p align="center">
  <img src="docs/img/01-empty.png" width="200" alt="Empty workspace with the Silica logo">
  <img src="docs/img/02-reading.png" width="200" alt="Reading view with tables, callouts and math">
  <img src="docs/img/03-editing.png" width="200" alt="Live-preview editor">
</p>

<p align="center"><b>Canvas</b> &nbsp;·&nbsp; <b>PDF</b> &nbsp;·&nbsp; <b>Graph</b></p>

<p align="center">
  <img src="docs/img/04-canvas.png" width="200" alt="JSON Canvas board">
  <img src="docs/img/05-pdf.png" width="200" alt="PDF viewer">
  <img src="docs/img/06-graph.png" width="200" alt="Link graph with live physics">
</p>

<p align="center"><b>Drawer</b> &nbsp;·&nbsp; <b>Quick switcher</b> &nbsp;·&nbsp; <b>Command palette</b></p>

<p align="center">
  <img src="docs/img/07-drawer.png" width="200" alt="Files drawer">
  <img src="docs/img/08-switcher.png" width="200" alt="Quick switcher">
  <img src="docs/img/09-palette.png" width="200" alt="Command palette">
</p>

<p align="center"><b>Search</b> &nbsp;·&nbsp; <b>Sync &amp; hub</b> &nbsp;·&nbsp; <b>Color schemes</b></p>

<p align="center">
  <img src="docs/img/10-search.png" width="200" alt="Full-text search">
  <img src="docs/img/11-sync.png" width="200" alt="Sync and hub pane">
  <img src="docs/img/12-schemes.png" width="200" alt="Color scheme picker">
</p>

More captions and the light-theme captures: [docs/DEMOS.md](docs/DEMOS.md).

## Features

- **Vault workspace** — tab strip (one tab per note/view, icon + title + ×,
  long-press menu), floating pill navbar (back, forward, quick switcher, new
  note, tab switcher with count, drawer), drawer file tree with collapsible
  folders and views.
- **Reading view** — Obsidian typography: h1 1.618 em → h6 1 em, 16 sp / 1.5,
  muted bullets, accent links, monospace code, struck-through checked tasks,
  frontmatter cards, Linked mentions with context lines, word count.
  Renders **GFM tables**, **callouts** (`> [!note]` … with coloured bars and
  titles), `==highlight==`, `#tags`, `![[embeds]]` and `$$ … $$` math blocks.
- **Live-preview editor** — markers (`#`, `**`, `*`, `~~`, `` ` ``, `[[ ]]`,
  `>`, fence and math lines) hide on every line except the cursor line;
  headings scale; links, tags and code style live; floating insert tray
  (`[[ ]]`, B, I, S, #, code, bullet, task, quote, link).
- **Canvas** (`.canvas`, JSON Canvas 1.0) — text / file / link / group cards
  with preset colours, curved edges with labels, pan, pinch zoom, double-tap
  fit, tap a file card to open its note.
- **PDF** — rendered natively with `PdfRenderer` into stacked page sheets.
- **Graph** — live force simulation (Silica's desktop constants: repel 10, link
  distance 250, centre 0.5, alpha decay, velocity decay 0.6) animating as nodes
  settle; drag a node to pin it and watch neighbours react, release to let the
  graph relax, pinch to zoom, one-finger pan, tap to open, double-tap to
  restart the layout.
- **Search** — case-insensitive full-text with highlighted snippets; tap opens
  a new tab.
- **Quick switcher** (fuzzy, creates notes), **command palette**, **tab switcher**.
- **Sync & hub** — LAN Direct pairing (address, port, 6-digit code), one-tap
  sync, result counters and activity log. **Sync on save**: saving an edited
  note pushes it automatically when a hub is configured.
- **Five color schemes** — switch from the drawer or palette, applied live
  across the reader, editor highlighter, graph, canvas, drawer and sheets.

## By the numbers

Measured on the test phone (POCO 21121210G, Android 14, HyperOS) against the
Obsidian Android build installed on the same phone (md.obsidian 1.15.1):

| | Silica for Android | Obsidian Android |
|---|---|---|
| APK size | **0.9 MB** release (938 KB; 1.2 MB debug = installed) | 17.0 MB (base + splits) |
| Cold start (launch → first frame) | **~0.43 s** (426–442 ms, 3 runs, debug build) | ~0.93–1.06 s |
| Memory (PSS, note open) | **~82 MB** total — ~10 MB Java heap, ~7 MB native heap; 44 MB is the graphics surface for a 1080×2400 screen | ~88 MB |
| Runtime dependencies | **0** — no WebView, no JS engine | Capacitor WebView (3.4 MB JS + 595 KB CSS) |
| Test suite | 40 JVM tests | — |

Obsidian's APK is 4.7 MB of WebView code wrapped around the 13 MB desktop web
app; this client is 0.9 MB of native Kotlin because the editor, parser,
renderer, graph and canvas are all written against Android's own views.

Reproduce: `./gradlew assembleRelease` (`app/build/outputs/apk/release/`),
`adb shell am start -W -n io.lwx.silica/.MainActivity`, and
`adb shell dumpsys meminfo io.lwx.silica`. Cold start is the debug build
(release is slightly faster); the release APK is unsigned — sign before
installing.

## Color schemes

| Scheme | Base | Accent |
|---|---|---|
| **Silica** (default) | Obsidian dark | `#D92D20` signal red |
| **Obsidian** | Obsidian dark | `#A882FF` violet (desktop Silica's default accent) |
| **Moonstone** | Obsidian light | `#7B5CF6` violet |
| **Magma** | warm dark | `#F27127` magma orange |
| **Pacific** | cool dark | `#5B9DFF` blue |

Silica's dark and light bases follow desktop Silica's `obsidian` / `moonstone`
themes (`crates/silica/src/theme`). The picker shows swatches, remembers the
open note, and restores it after the theme restart.

## Sync — LAN Direct

The desktop Silica hub serves the vault over the local network:
token-checked plain HTTP, no cloud relay.

```sh
# on the desktop, inside the Silica checkout
cargo run -p silica-lan-sync -- /path/to/vault --port 8788
# or alongside the app
silica /path/to/vault --lan-sync
```

The hub prints the LAN address, port and a 6-digit pairing code. In the app:
drawer → **Sync & hub** → address + port + code → **Connect** → **Sync now**.
On emulator/USB tests: `adb reverse tcp:8788 tcp:8788` and connect to
`127.0.0.1:8788`.

Sync is three-way (hub manifest, local vault, last-synced hashes):

- Deletions propagate only when the other side is unchanged since last sync.
- Concurrent edits keep the local file at the path and write the hub's
  version to `name.sync-conflict-<timestamp>-phone.md`, then converge.
- Downloads are sha256-verified; all writes are atomic (temp + rename).
- Exclusions mirror the hub (`.obsidian/workspace.json`, `.trash/`, version
  snapshots, conflict copies, …); attachments (`.pdf`, `.canvas`) sync too.

Full contract and tested scenarios: [docs/PROTOCOL.md](docs/PROTOCOL.md).

## Why this instead of Obsidian mobile

- **Obsidian's feel, without the account.** Same dark tokens and interaction
  model, five color schemes, live-preview editor, graph, canvas and PDF — but
  the vault syncs over your own LAN to your desktop, free, with no Syncthing
  relay and no subscription.
- **Native and tiny.** One Kotlin activity, framework views, zero runtime
  dependencies, no WebView. 0.9 MB release APK vs 17 MB for Obsidian's APKs on
  the same phone; ~0.43 s cold start vs ~1 s; ~82 MB PSS vs ~88 MB. MIT
  licensed.
- **Sync on save**, conflict copies, sha256-verified transfers.
- **Where Obsidian is still ahead** (honestly): plugin ecosystem, community
  themes, typeset math (KaTeX), mermaid diagrams, inline images, editing on
  the canvas, PDF annotations, rename-updates-links, import of an existing
  on-device vault.

## Build and test

```sh
./gradlew test            # 40 JVM tests
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JDK 17, Android SDK 34, `minSdk 26`. On MIUI, adb install needs Developer
options → *Install via USB*. MIUI also blocks adb tap injection, so the debug
build exposes `am start` extras that call the same methods as the UI buttons —
see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Benchmarks

JMH benchmarks in [`benchmarks/`](benchmarks) measure the pure-Kotlin core on
the JVM: Markdown parsing and live-preview spans on a long note, the graph
layout, full-text search, backlinks, graph building and quick switcher over a
300-note vault, and a no-change sync. [CodSpeed](https://codspeed.io) runs
them on every pull request and reports regressions. They are a standalone
Gradle build (no Android SDK) and need JDK 21:

```sh
git submodule update --init benchmarks/third-party/codspeed-jvm
git -C benchmarks/third-party/codspeed-jvm submodule update --init --recursive jmh-fork
./gradlew -p benchmarks jmh                      # all benchmarks
./gradlew -p benchmarks jmh -Pbench=GraphLayout  # a subset (regex)
```

## Documentation

| Doc | Contents |
|---|---|
| [docs/DEMOS.md](docs/DEMOS.md) | Screen gallery with captions |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Modules, data flow, theming, debug automation, build |
| [docs/PROTOCOL.md](docs/PROTOCOL.md) | LAN Direct wire contract, sync semantics, test matrix |
| [docs/DESIGN.md](docs/DESIGN.md) | Obsidian mobile dissection, tokens, layout rules |
| [AGENTS.md](AGENTS.md) | Agent contract for changing this repo |

## Related

- **Silica desktop** — [lw-xiong/Silica](https://github.com/lw-xiong/Silica):
  the desktop app whose hub (`crates/silica-lan-sync`) this client pairs with
  and whose vault formats it mirrors.
- The empty-state logo is the official master
  (`crates/silica/assets/logo.png` from the desktop repo).

## FAQ

**What is Silica for Android?**
A native Android vault client in the shape of Obsidian mobile — tabs, live-preview editor, reading view, graph, canvas, PDF, search — that pairs with the Silica desktop app over LAN Direct.

**Is Silica for Android an Obsidian alternative?**
It is a clean-room, MIT-licensed Android client for Obsidian-format vaults, independent of Obsidian. It reads the same Markdown, `.canvas` and `.base` files.

**Does it need an account, cloud or subscription?**
No. Sync is LAN Direct over your local network using a 6-digit pairing code — no account, no subscription, no cloud, no Syncthing relay.

**Does it work without the desktop app?**
It pairs with the Silica desktop hub (`silica-lan-sync`) over the local network; it does not import an existing on-device vault on its own.

**How big and fast is it?**
0.9 MB release APK, zero runtime dependencies, no WebView, ~0.43 s cold start on the test phone.

**Is it free?**
Yes, MIT licensed — same as Silica.

## License

MIT — same as Silica.
