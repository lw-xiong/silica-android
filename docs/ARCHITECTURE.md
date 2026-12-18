# Architecture

Single Gradle module `:app`, Kotlin, framework views, zero runtime
dependencies. Networking is plain `HttpURLConnection`, JSON is `org.json`,
hashing is `MessageDigest`. Test-only deps: JUnit and JVM `org.json`.

## Module map

```
app/src/main/java/io/lwx/silica/
  SyncEngine.kt     three-way sync; pure Kotlin + java.io (JVM-tested)
  HubClient.kt      LAN Direct protocol v1 over HttpURLConnection
  NoteStore.kt      listing, tree, atomic writes, wikilink resolve, backlinks, search, fuzzy, rename, attachments (pure)
  Markdown.kt       block + inline parser: headings, lists, tasks, tables, callouts, math, code, frontmatter, wikilinks, links, images, embeds, highlights, tags (pure)
  Syntax.kt         live-preview spans over raw text; MARKER hide flags (pure)
  GraphData.kt      link graph + force layout mirroring Silica graph/layout.rs (pure)
  CanvasDoc.kt      JSON Canvas 1.0 parser + preset colours (pure)
  CanvasView.kt     canvas renderer: cards, edges, pan/zoom/tap
  Theme.kt          Palette (mutable tokens loaded from theme attrs) + Schemes list
  NoteRenderer.kt   ParsedDoc -> Spanned (reading typography)
  LiveEditor.kt     LiveEditor EditText + LiveHighlighter + LivePreviewController
  GraphView.kt      Animated graph: per-frame force simulation, drag-to-pin nodes, pinch/pan/tap/restart
  MainActivity.kt   workspace: tabs, pill navbar, drawer, quick switcher, tab switcher,
                    palette, search, note reader/editor, graph, canvas, PDF, sync
app/src/test/java/io/lwx/silica/
  SyncEngineTest.kt  FakeHub on a raw ServerSocket + sync scenario matrix
  VaultViewsTest.kt  Markdown, Syntax, NoteStore, GraphData, CanvasDoc, attachments
```

## Data flow

- **Vault** is app-private: `filesDir/vault` (mirror of the desktop vault) and
  `filesDir/sync-state.json` (last-synced hashes per path).
- **Notes** are read and parsed on demand by `Markdown.parse`; one parser
  feeds the reader (`NoteRenderer`), link extraction (`linkTargets`, graph,
  backlinks), word count and the highlighter rules in `Syntax`.
- **Attachments**: `NoteStore.isAttachment` covers `pdf` and `canvas`.
  `listDocs` = notes + attachments; the drawer and quick switcher list docs.
  `showRead` branches on the extension: `.pdf` → `showPdf` (`PdfRenderer`
  page bitmaps at screen width, rendered on the single-thread executor),
  `.canvas` → `showCanvas` (`CanvasDoc.parse` + `CanvasView`), otherwise
  markdown. The edit/read toggle and editor are disabled for non-markdown
  tabs.
- **Threading**: one `Executors.newSingleThreadExecutor()` for sync, PDF
  rendering, search and graph layout; results posted to the main `Handler`.
- **Lifecycle**: `onPause` saves a dirty editor and, if a hub is configured,
  starts a sync immediately ("sync on save").

## Theming

- `values/attrs.xml` declares `cBg..cScrim`; `values/themes.xml` has
  `Theme.Silica` (default) plus one child style per scheme (`SchemeSilica`,
  `SchemeObsidian`, `SchemeMoonstone`, `SchemeMagma`, `SchemePacific`).
- Layouts and drawables reference `?attr/c*`, never `@color/...`.
- `onCreate`: read prefs → `setTheme(Schemes.byKey(...).style)` →
  `setContentView` → `Palette.load(this)`; `Palette` mirrors the resolved
  attrs into mutable fields for code-drawn views (renderer, highlighter,
  graph, canvas, overlays).
- Picking a scheme persists `scheme`, remembers the open note in `reopen`,
  and calls `recreate()`; the note reopens after the restart.

## Build and test

```sh
./gradlew test            # 40 JVM tests: sync engine, markdown, syntax, notes, graph, canvas, attachments
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk (~1 MB)
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Measured (POCO 21121210G, Android 14)

Release APK 938 KB (debug 1.22 MB); cold start `am start -W` 426–442 ms
(debug build, 3 runs); `dumpsys meminfo` PSS ~82 MB while a note is open
(Java heap ~10 MB, native heap ~7 MB, graphics surface ~44 MB for 1080×2400).
Same-phone Obsidian 1.15.1: 17.0 MB APKs, ~0.93–1.06 s cold start, ~88 MB PSS.

## Debug automation (`BuildConfig.DEBUG` only)

`maybeRunFromIntent` in `MainActivity` calls the same methods the UI calls,
so MIUI's adb input restriction cannot block verification:

```sh
adb shell am start -n io.lwx.silica/.MainActivity --es open "Formatting.md"
adb shell am start -n io.lwx.silica/.MainActivity --es tab graph
adb shell am start -n io.lwx.silica/.MainActivity --es tab search --es query "Home"
adb shell am start -n io.lwx.silica/.MainActivity --ez drawer true
adb shell am start -n io.lwx.silica/.MainActivity --ez drawer true --es collapse "Notes"
adb shell am start -n io.lwx.silica/.MainActivity --ez switcher true
adb shell am start -n io.lwx.silica/.MainActivity --ez palette true
adb shell am start -n io.lwx.silica/.MainActivity --ez tabs true
adb shell am start -n io.lwx.silica/.MainActivity --ez schemes true
adb shell am start -n io.lwx.silica/.MainActivity --es scheme moonstone
adb shell am start -n io.lwx.silica/.MainActivity --es edit "Notes/Daily.md" --es append "TEXT" [--ez dirty true]
adb shell am start -n io.lwx.silica/.MainActivity --es host 127.0.0.1 --es port 8788 --es token 112233 --ez autosync true
```

Pass single-line `--es` values; a newline breaks `am` quoting.

## Device quirks (MIUI/HyperOS V816, Android 14)

- `adb install` fails with `INSTALL_FAILED_USER_RESTRICTED` until Developer
  options → *Install via USB* is on.
- `adb shell input`, `wm size`, `wm density`, and `settings put` are blocked;
  use screenshots and the debug extras. `svc power stayon true` can wake a
  sleeping screen (it intermittently throws WRITE_SETTINGS).
- `run-as io.lwx.silica` works on the debug build.
- `adb reverse tcp:8788 tcp:8788` maps phone localhost to the desktop hub.
