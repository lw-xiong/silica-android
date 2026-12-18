# Silica for Android

![CI](https://github.com/lw-xiong/silica-android/actions/workflows/ci.yml/badge.svg)

The Android companion for [Silica](https://github.com/lw-xiong/Silica): browse,
read, edit, and graph a vault on the phone, and sync it to the desktop over
**LAN Direct** — token-checked plain HTTP on the local Wi-Fi, no cloud account,
no Syncthing.

## What the app does

Three tabs, the same shape as Obsidian mobile's bottom bar and Silica's
desktop workspace:

- **Notes** — vault browser with search, a `+ New` note button, and the list of
  `.md` files. Long-press a row to delete it (confirm dialog; the deletion
  propagates on the next sync, guarded by the base hash). Tap a row to read.
- **Reader** — Obsidian-flavoured markdown rendered natively: headings, bold,
  italic, strikethrough, inline code, fenced code, blockquotes, lists, task
  checkboxes, frontmatter as pills, tappable red `[[wikilinks]]` and
  `[md](links)`, plus a **Linked from** backlinks list. *Edit* opens the
  editor.
- **Editor** — plain markdown source with a small insert toolbar
  (`[[ ]]`, `** **`, `#`, `` ` ` ``) like Obsidian's mobile toolbar. Saves on
  *Save*, on back, and on pause; writes are atomic (temp + rename).
- **Graph** — force-directed link graph drawn with Canvas, mirroring Silica's
  desktop layout constants (`crates/silica/src/graph/layout.rs`: golden-angle
  spiral seed, `repel*1500/d²`, `link_distance 250`, alpha annealing). Tap a
  node to open it, drag to pan, pinch to zoom.
- **Sync** — connect (address, port, pairing code), *Sync now*, per-file
  activity, reset sync state.

## How the repos connect

The pattern is the one [9router-go](https://github.com/9router-go) uses between
its gateway and companion repos:

- `lw-xiong/Silica` is the **source of truth** for the wire protocol. The hub
  lives in `crates/silica-lan-sync` and its header documents every route. When
  the app and the hub disagree, the hub is right.
- This repo is the **APK release source** and holds the client: `HubClient.kt`
  implements the protocol, `SyncEngine.kt` the three-way sync. `AGENTS.md`
  records the contract; nothing in this repo redefines the wire.

## Quick start

```sh
# on the desktop, inside the Silica checkout
cargo run -p silica-lan-sync -- /path/to/vault --port 8788
# or alongside the app
silica /path/to/vault --lan-sync
```

The hub prints the LAN address, port and a six-digit pairing code. In the app:
open **Sync**, enter address + port + pairing code, **Connect**, then
**Sync now**. The Notes and Graph tabs fill up from the pulled vault.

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
- The vault lives in the app's private storage; the sync state is one JSON
  file next to it. "Reset sync state" re-compares everything from scratch and
  asks first.

## Build and test

```sh
./gradlew test            # JVM tests: sync engine, HTTP client, markdown, graph, note store
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JDK 17, Android SDK 34. On a MIUI device, adb install needs Developer options
→ *Install via USB*.

## Design

Black, red, white — the palette Silica's dark theme reads as, with red spent on
the active tab, the primary action, kickers and problems only. Native
framework views (zero runtime dependencies), one Activity per screen (main
tabs, reader, editor). Everything scrolls or weights, so phone sizes from
~320 dp up to tablets keep the same structure; touch targets are ≥ 48 dp.
Obsidian's Android app does the same job with a Capacitor WebView around its
web app; this one stays native and keeps the wire + markdown + graph logic in
pure Kotlin, unit-tested on the JVM.

## Limitations

- The transport is cleartext HTTP with a static pairing code — fine on a home
  Wi-Fi, not on shared networks. TLS and a rotating code are the desktop's
  stated follow-ups.
- Sync is manual (one tap); there is no background watcher by design.
- The vault is app-private; there is no import of an existing on-device vault
  folder yet (it fills from the hub).
- Markdown rendering covers the common Obsidian constructs; tables, embeds,
  callouts, math and mermaid are not rendered yet.

## License

MIT, same as Silica.
