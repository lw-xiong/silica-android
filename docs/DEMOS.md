# Demos

All captures are from the debug build on the test phone (1080×2400, 440 dpi),
driven through the debug `am start` extras documented in
[ARCHITECTURE.md](ARCHITECTURE.md) because MIUI blocks adb tap injection.

## Animated tour

![Demo tour](img/demo-tour.gif)

## Empty workspace

The official Silica logo master (`crates/silica/assets/logo.png`), the title
"No note open", a primary **New note** action and a **Browse files** shortcut.

![Empty workspace](img/01-empty.png)

## Reading view — rich blocks

One note exercising everything the reader renders: GFM table (aligned
monospace columns, bold header), `> [!note]` and `> [!warning]` callouts with
coloured bars and titles, `==highlight==`, `#tag`, `![[embed]]` link, and a
`$$ … $$` math block shown as styled monospace TeX source.

![Reading view](img/02-reading.png)

## Live-preview editor

Markers hide on every line except the cursor line; headings scale; links and
tags take the accent; math/fence lines dim; a floating formatting tray sits
above the keyboard.

![Editor](img/03-editing.png)

## Canvas (`.canvas`, JSON Canvas 1.0)

Text, file, link and group cards with preset colours, curved edges with a
label, pan/pinch zoom, double-tap fit, tap a file card to open the note.
"Verify on device and report" is my own to-do card on the demo board.

![Canvas](img/04-canvas.png)

## PDF viewer

`PdfRenderer` pages drawn to bitmaps at screen width, white sheets stacked
with elevation and rounded corners.

![PDF](img/05-pdf.png)

## Graph view

Live force simulation using Silica's desktop constants
(`crates/silica/src/graph/layout.rs`): nodes repel, links pull toward the link
distance, the viewport glides to fit while the layout animates and settles
(~4 s). Drag a node to pin it while neighbours react, release to relax;
pinch zoom, pan, tap to open, double-tap to restart the layout. Node radius
`2.5 + sqrt(degree) * 1.2`, muted nodes, accent focus.

![Graph](img/06-graph.png)

## Files drawer

Vault header, New note, collapsible folders (Notes, Projects, Canvas), active
note in the accent, and the views list: Graph view, Search, Sync & hub,
Command palette, Color scheme.

![Drawer](img/07-drawer.png)

## Quick switcher, command palette, search

| Quick switcher | Command palette | Search |
|---|---|---|
| ![Quick switcher](img/08-switcher.png) | ![Command palette](img/09-palette.png) | ![Search](img/10-search.png) |

## Sync & hub

LAN Direct pairing (address, port, 6-digit code), one-tap sync, result
counters and an activity log. Sync also runs automatically when an edited
note is saved while a hub is configured.

![Sync](img/11-sync.png)

## Color schemes

![Color scheme picker](img/12-schemes.png)

| Moonstone light — reading | Moonstone light — canvas |
|---|---|
| ![Light reading](img/13-light-reading.png) | ![Light canvas](img/14-light-canvas.png) |

Five schemes: Silica (dark, signal red), Obsidian (dark, violet), Moonstone
(light, from desktop Silica's base theme), Magma (warm dark, orange), Pacific
(cool dark, blue).
