# Silica for Android

![CI](https://github.com/lw-xiong/silica-android/actions/workflows/ci.yml/badge.svg)

The Android companion for [Silica](https://github.com/lw-xiong/Silica): a
native vault client in the shape of Obsidian mobile — tabs, drawer file tree,
reading view, live-preview editor, link graph, search, quick switcher, command
palette — syncing to the desktop over **LAN Direct** (token-checked plain HTTP
on the local Wi-Fi, no cloud account, no Syncthing).

## What the app does

- **Tab strip** (top, 40 dp): one tab per open note or view, icon + title + ×,
  long-press for rename / delete / close; `+` creates a note in a new tab.
- **Floating pill navbar** (bottom): back, forward, search (quick switcher),
  `+` (new note), tab switcher with count, menu (drawer) — Obsidian mobile's
  exact action order.
- **Drawer**: vault name, New note, file tree (collapsible folders, note rows,
  long-press to rename/delete), and the views list: Graph view, Search, Sync &
  hub, Command palette.
- **Reading view**: Obsidian typography — h1 1.618 em → h6 1 em, 16 sp / 1.5,
  muted bullets, accent links, monospace code blocks, checked tasks struck
  through, frontmatter pills, **Linked mentions** with context lines, word
  count. Wikilinks and markdown links are tappable. Also rendered: **GFM
  tables** (aligned monospace columns, bold header), **callouts** (`> [!note]`
  … with coloured bars and titles for note/tip/warning/danger), `==highlight==`,
  `#tags`, `![[embeds]]` (bold accent link) and `$$ … $$` math blocks (styled
  monospace TeX source — see Limitations).
- **Live-preview editor**: markers (`#`, `**`, `*`, `~~`, `` ` ``, `[[ ]]`,
  `>`) hide on every line except the cursor's line, headings scale, links turn
  accent, code goes monospace — Obsidian's live preview rule set. Insert
  toolbar (`[[ ]]`, B, I, S, #, code, bullet, task, quote, link) above the
  keyboard. Saves on toggle, pause, and before navigation.
- **Quick switcher** (search icon): fuzzy title match + "Create new note".
- **Command palette** (from the drawer or the debug hook): new note, quick
  switcher, graph, search, sync, toggle reading/editing, sync now, close tab,
  rename, delete.
- **Search view**: case-insensitive full-text search with highlighted matches
  and per-file hit counts; tap opens the note in a new tab.
- **Canvas view** (`.canvas`, JSON Canvas 1.0): text / file / link / group
  cards with preset colours, curved edges with labels, pan, pinch zoom,
  double-tap to fit, tap a file card to open its note.
- **PDF view**: `.pdf` files render with the platform `PdfRenderer` — white
  page sheets stacked vertically.
- **Attachments**: `.pdf` and `.canvas` files appear in the drawer tree and
  quick switcher alongside notes and sync over LAN like any other vault file.
- **Graph view**: force-directed layout using Silica desktop's constants
  (`crates/silica/src/graph/layout.rs`); node radius `2.5 + sqrt(degree)*1.2`,
  muted nodes, accent focus, labels fading by zoom. Tap opens the note.
- **Sync & hub**: connect (address, port, pairing code), Sync now, activity
  log, reset sync state.

## Color schemes

Five schemes, switchable from the drawer → **Color scheme** (or the command
palette), persisted and applied instantly:

| Scheme | Base | Accent |
|---|---|---|
| Silica | Obsidian dark | `#D92D20` signal red (default) |
| Obsidian | Obsidian dark | `#A882FF` violet (desktop Silica's default accent) |
| Moonstone | Obsidian light (`moonstone`) | `#7B5CF6` violet |
| Magma | warm dark (`#1A1210`) | `#F27127` magma orange |
| Pacific | cool dark (`#141821`) | `#5B9DFF` blue |

The dark and light palettes follow desktop Silica's `obsidian` / `moonstone`
base themes (crates/silica/src/theme). Every view and drawable reads theme
attributes (`?attr/c*`), so switching styles before `setContentView` re-themes
the whole app including the editor highlighter, graph and drawer.

The empty-state mark is the official Silica logo master
(`crates/silica/assets/logo.png` from the desktop repo), never a redraw.

## Why this instead of Obsidian mobile

- **Obsidian's feel, without the account.** Same dark tokens, five color
  schemes (dark and light), tab strip, floating pill navbar, drawer,
  live-preview editor and graph — but the vault syncs over your own LAN to
  your desktop through a token-checked local hub: no Obsidian account, no
  Sync subscription, no Syncthing relay, no cloud.
- **Sync on save.** Saving an edit while connected pushes it to the hub in the
  background; the three-way engine never overwrites a concurrent edit (it keeps
  a conflict copy on the phone instead).
- **Native and tiny.** One Kotlin activity, framework views, zero runtime
  dependencies — no WebView, ~1 MB APK, MIT licensed.
- **Where Obsidian is still ahead.** Plugin ecosystem, themes, canvas, PDF
  export, tables/callouts/embeds/math/mermaid rendering, rename-updates-links,
  and the import of an existing on-device vault. This app is for people who
  want an Obsidian-shaped vault client and free LAN sync to their desktop, not
  a full platform replacement.

## How the repos connect

The pattern is the one [9router-go](https://github.com/9router-go) uses between
its gateway and companion repos:

- `lw-xiong/Silica` is the **source of truth** for the wire protocol. The hub
  lives in `crates/silica-lan-sync` and its header documents every route. When
  the app and the hub disagree, the hub is right.
- This repo is the **APK release source** and holds the client: `HubClient.kt`
  implements the protocol, `SyncEngine.kt` the three-way sync. `AGENTS.md`
  records the contract and the Obsidian dissection notes.

## Quick start

```sh
# on the desktop, inside the Silica checkout
cargo run -p silica-lan-sync -- /path/to/vault --port 8788
# or alongside the app
silica /path/to/vault --lan-sync
```

The hub prints the LAN address, port and a six-digit pairing code. In the app:
open the drawer → **Sync & hub**, enter address + port + pairing code,
**Connect**, then **Sync now**.

## Sync model

- Three-way: the hub manifest, the local vault, and the last-synced hashes
  decide every file. Deletions only propagate when the other side is unchanged
  since the last sync; concurrent edits keep the local file at the path and
  write the hub's version to a `name.sync-conflict-<timestamp>-phone.md` copy.
- Writes are atomic (temp file + rename); downloads are verified against the
  manifest's sha256 before landing.
- The hub's exclusion list (`workspace.json`, `lan-sync.json`,
  `.silica-versions/`, `.trash/`, `.stfolder/`, conflict copies, …) is mirrored
  in `SyncEngine.isExcluded`; excluded paths never move in either direction.

## Build and test

```sh
./gradlew test            # JVM tests: sync engine, markdown, syntax, notes, graph
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JDK 17, Android SDK 34. On a MIUI device, adb install needs Developer options
→ *Install via USB*.

## Design notes

Obsidian Android (md.obsidian 1.15.1) is a Capacitor WebView around the same
web app as desktop; its mobile chrome is CSS (`is-mobile`, `.mobile-navbar`,
`.mobile-toolbar`) and the native layer is only plugins, widgets and Quick
Settings tiles. This app stays native (zero runtime dependencies) but mirrors
the tokens and interaction model: Obsidian's dark palette (`#1C1C1C` /
`#282828` / `#DADADA` / `#B3B3B3`), its 40 dp tab strip, floating pill navbar,
drawer, live-preview rule (hide markers off the cursor line), quick switcher,
command palette and graph defaults — with Silica's red `#D92D20` as the accent.
The full dissection is in `AGENTS.md`.

## Limitations

- The transport is cleartext HTTP with a static pairing code — fine on a home
  Wi-Fi, not on shared networks. TLS and a rotating code are the desktop's
  stated follow-ups.
- Sync is manual (one tap); there is no background watcher by design.
- The vault is app-private; there is no import of an on-device vault folder.
- Markdown covers headings, emphasis, strike, code, fences, quotes, lists,
  tasks, hr, wikilinks, links, frontmatter, tables, callouts, highlights, tags,
  embeds and math blocks. Math is shown as styled monospace TeX source, not
  typeset (no KaTeX engine yet); mermaid diagrams are not rendered; images
  are shown as `[image: alt]` placeholders rather than inline bitmaps.
- The canvas is read-only (view, pan, zoom, open file cards); nodes cannot be
  edited or created on the phone yet.

## License

MIT, same as Silica.
