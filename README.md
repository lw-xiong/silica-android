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
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3ddc84.svg" alt="Android 8+">
  <img src="https://img.shields.io/badge/runtime%20dependencies-0-brightgreen.svg" alt="Zero runtime dependencies">
</p>

<p align="center">
  <img src="docs/img/demo-tour.gif" width="300" alt="Tour: empty, reading, editing, canvas, PDF, graph, drawer, switcher, palette, search, sync, color schemes, light theme">
</p>

## Screens

| Empty & schemes | Reading | Live preview |
|---|---|---|
| ![Empty](docs/img/01-empty.png) | ![Reading](docs/img/02-reading.png) | ![Editor](docs/img/03-editing.png) |
| **Canvas** | **PDF** | **Graph** |
| ![Canvas](docs/img/04-canvas.png) | ![PDF](docs/img/05-pdf.png) | ![Graph](docs/img/06-graph.png) |
| **Drawer** | **Quick switcher** | **Command palette** |
| ![Drawer](docs/img/07-drawer.png) | ![Switcher](docs/img/08-switcher.png) | ![Palette](docs/img/09-palette.png) |
| **Search** | **Sync & hub** | **Color scheme** |
| ![Search](docs/img/10-search.png) | ![Sync](docs/img/11-sync.png) | ![Schemes](docs/img/12-schemes.png) |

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
  dependencies — no WebView, ~1 MB APK, MIT licensed.
- **Sync on save**, conflict copies, sha256-verified transfers.
- **Where Obsidian is still ahead** (honestly): plugin ecosystem, community
  themes, typeset math (KaTeX), mermaid diagrams, inline images, editing on
  the canvas, PDF annotations, rename-updates-links, import of an existing
  on-device vault.

## Build and test

```sh
./gradlew test            # 37 JVM tests
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JDK 17, Android SDK 34, `minSdk 26`. On MIUI, adb install needs Developer
options → *Install via USB*. MIUI also blocks adb tap injection, so the debug
build exposes `am start` extras that call the same methods as the UI buttons —
see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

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
  the protocol source of truth (`crates/silica-lan-sync`) and the vault
  formats this client mirrors. Repo relationship follows 9router-go's pattern:
  main repo owns protocol/release assets, companion repos consume it.
- The empty-state logo is the official master
  (`crates/silica/assets/logo.png` from the desktop repo).

## License

MIT — same as Silica.
