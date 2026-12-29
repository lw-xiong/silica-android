# AGENTS.md — silica-android

Operating contract for agents working in this repo. Read it before changing
anything; it encodes decisions measured on a real device and on Obsidian's
shipped Android bundle (md.obsidian 1.15.1, dissected with REA/jadx).

## Documentation

`docs/` holds the human docs: `DEMOS.md` (gallery), `ARCHITECTURE.md`
(modules, data flow, debug extras), `PROTOCOL.md` (wire contract and sync
semantics), `DESIGN.md` (Obsidian dissection, tokens, layout rules),
`docs/img/` (device screenshots + `demo-tour.gif`). Keep them in sync with
behaviour changes; `README.md` is the landing page.

## What this repo is

The Android companion for Silica LAN Direct sync — a native vault client in
Obsidian mobile's shape: tab strip, floating pill navbar, drawer file tree,
reading view, live-preview editor, graph, search, quick switcher, command
palette, sync. One Gradle module (`:app`), Kotlin, zero runtime dependencies
(framework views, `HttpURLConnection`, `org.json`, `MessageDigest`).
Test-only deps: JUnit and JVM `org.json`.

## The wire contract is not ours

`lw-xiong/Silica` → `crates/silica-lan-sync/src/lib.rs` is the source of truth
for every route, header, status code and exclusion. When the app and the hub
disagree, the hub is right. `HubClient.kt` must speak exactly what lib.rs
speaks:

| Route | Contract |
|---|---|
| `GET /v1/ping` | token-checked; returns `{app, version, vault}` |
| `GET /v1/manifest` | `{files: [{path, sha256, size, mtime}]}`; excluded and unsafe paths never appear |
| `GET /v1/file?path=` | 200 bytes / 404 absent / 400 unsafe / 403 excluded |
| `PUT /v1/file?path=&mtime=` | 200 on write; atomic on the hub |
| `DELETE /v1/file?path=` | 200 removed / 404 already gone |

Auth is `X-Silica-Token` on every request, including ping.

## How Obsidian Android does it (dissection, REA)

Source: `md.obsidian` 1.15.1 APK pulled from the phone (`adb shell pm path`,
split APKs), jadx on the dex, `assets/public/{index.html,app.js,app.css}`
(3.4 MB / 595 KB) read directly. REA 7.2.0 CLI is current (`rea --version`);
its Android provider needs a caller-supplied `REA_JADX_MCP_JAR` (not
installed), so jadx was driven directly for dex work.

- **Architecture**: Capacitor WebView (`md.obsidian.MainActivity extends
  com.getcapacitor.m`, `capacitor.config.json` webDir `mobile`) around the
  same web app as desktop. Native layer is only plugins (filesystem, keyboard,
  statusbar, app, preferences, secure-storage, haptics, splash, browser,
  clipboard, device, keep-awake, in-app-review) plus app widgets and Quick
  Settings tiles. CSP `sandbox` header on `_capacitor_file_` responses.
- **Mobile chrome is CSS on the same app**: `is-mobile`/`is-phone` classes,
  `.mobile-navbar` (floating pill, raised), `.mobile-toolbar` (floating pill
  above the keyboard), `.workspace-tab-header` strip, `.workspace-drawer`.
- **Navbar actions, in order** (app.js): back (chevron-left), forward
  (chevron-right), quick switcher (search), new tab (+), tabs (tab-frame
  icon + tab count → mobile tab switcher), menu (hamburger, long-press =
  ribbon menu).
- **Pull down from top** = `mobilePullAction: "command-palette:open"`.
- **Mobile toolbar commands**: undo, redo, insert-wikilink, insert-embed,
  insert-tag, attach-file, set-heading, toggle-bold, toggle-italics,
  toggle-strikethrough, toggle-highlight, toggle-code, toggle-blockquote,
  toggle-comments, insert-link, bullet/numbered list, checklist, indent,
  unindent. Rendered in monospace inside a pill.
- **Editor defaults**: `livePreview: true`, `foldHeading`, `foldIndent`,
  `showLineNumber: false`, `showIndentGuide: true`, `tabSize: 4`,
  `smartIndentList: true`, CodeMirror 6. Live preview = markers hidden on
  lines the cursor is not on.
- **Dark theme tokens**: base-00 `#1C1C1C`, 05 `#212121`, 10 `#232323`, 20
  `#282828`, 25 `#2E2E2E`, 30 `#333333`, 35 `#3F3F3F`, 40 `#555555`, 50
  `#666666`, 60 `#999999`, 70 `#B3B3B3`, 100 `#DADADA`; text-normal = base-100
  (not pure white), text-muted = base-70, text-faint = base-50; selection =
  accent at 20 %; radius s/m/l = 4/8/12; header 40 px; body 16 px / 1.5;
  p-spacing 1 rem; heading scale 1.618 / 1.462 / 1.318 / 1.188 / 1.076 / 1 em;
  list-spacing 0.075 em.
- **Graph defaults**: `centerStrength 0.518`, `repelStrength 10`,
  `linkStrength 1`, `linkDistance 250`; node = text-muted, focused = accent,
  line = base-35, label = text-normal. Silica's `graph/view.rs`: radius
  `2.5 + sqrt(degree) * 1.2`, label threshold by zoom.
- **Checked tasks** are struck through and muted; **status bar** hidden on
  mobile; **ribbon** becomes the drawer's tab list.

Clean room: the bundle is the reference for *behavior and tokens*, never for
code or assets. Silica's red `#D92D20` replaces Obsidian's purple accent.

## Layout

```
app/src/main/java/io/lwx/silica/
  SyncEngine.kt     three-way sync; pure Kotlin + java.io (JVM-tested)
  HubClient.kt      protocol v1 over HttpURLConnection
  NoteStore.kt      list/tree, atomic writes, resolve, backlinks, search, fuzzy, rename (pure)
  Markdown.kt       block + inline parser for Obsidian markdown (pure)
  Syntax.kt         live-preview spans over raw text, MARKER hide flags (pure)
  GraphData.kt      link graph + force layout mirroring Silica graph/layout.rs (pure)
  CanvasDoc.kt      JSON Canvas 1.0 parser + preset colours (pure, JVM-tested)
  CanvasView.kt     Canvas renderer: cards, edges, pan/zoom/tap (theme-aware)
  Theme.kt          Obsidian dark tokens + heading scale (Palette)
  NoteRenderer.kt   ParsedDoc -> Spanned (reading view typography)
  LiveEditor.kt     LiveEditor EditText + LiveHighlighter + LivePreviewController
  GraphView.kt      Canvas graph: muted nodes, accent focus, labels, pan/zoom/tap
  MainActivity.kt   workspace: tabs, pill navbar, drawer, quick switcher, tab switcher,
                    palette, search pane, note read/edit, graph pane, sync pane
app/src/test/java/io/lwx/silica/
  SyncEngineTest.kt  FakeHub on a raw ServerSocket + sync scenario matrix
  VaultViewsTest.kt  Markdown, Syntax, NoteStore, Graph tests
```

## Commands

```sh
./gradlew test                    # JVM tests (also compile-checks the app)
./gradlew assembleDebug           # APK at app/build/outputs/apk/debug/
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew -p benchmarks jmh       # JMH benchmarks (JDK 21, submodule; see README)
```

`benchmarks/` is a standalone JVM build that compiles the android-free files
of `app/src/main/java` (listed in `benchmarks/build.gradle`); if one of them
gains an `android.*` import, drop it from that list or the benchmarks stop
compiling. CodSpeed runs them in walltime mode on every PR
(`.github/workflows/codspeed.yml`).

Debug-build automation hook (`BuildConfig.DEBUG` guards `maybeRunFromIntent`):
MIUI blocks adb input injection, so navigation and editing are driven from
`am start` extras. It calls the same methods the UI buttons call:

```sh
adb shell am start -n io.lwx.silica/.MainActivity --es open "Notes/Daily.md"
adb shell am start -n io.lwx.silica/.MainActivity --es tab graph
adb shell am start -n io.lwx.silica/.MainActivity --es tab search --es query "Home"
adb shell am start -n io.lwx.silica/.MainActivity --ez drawer true
adb shell am start -n io.lwx.silica/.MainActivity --ez switcher true
adb shell am start -n io.lwx.silica/.MainActivity --ez palette true
adb shell am start -n io.lwx.silica/.MainActivity --ez tabs true
adb shell am start -n io.lwx.silica/.MainActivity --es edit "Notes/Daily.md" --es append "TEXT"
adb shell am start -n io.lwx.silica/.MainActivity --es host 127.0.0.1 --es port 8788 --es token 112233 --ez autosync true
```

Pass single-line `--es` values — a newline breaks `am` quoting.

## Sync semantics — do not weaken these

- Three-way with a persisted base (`sync-state.json`, app-private): a
  deletion propagates only when the other side still matches the base hash.
  Local changed + remote deleted → push (resurrect). Remote changed + local
  deleted → pull. Concurrent edits → local stays at the path, hub's version
  goes to `name.sync-conflict-<yyyyMMdd-HHmmss>-phone.md`, then the local
  version is pushed so both sides converge. Never silently overwrite.
- Downloads are sha256-verified against the manifest before they land; local
  writes are temp-file + rename.
- `isExcluded`/`isSafeRel` are copies of the hub's `is_excluded`/`is_safe_rel`
  (including `.sync-conflict-` handling). If the hub's list changes, change
  both, and say so in the commit.
- A sync-semantics change without a new case in `SyncEngineTest` is not done.

## Graph physics

`GraphLayout` is a live simulation mirroring `crates/silica/src/graph/layout.rs`:
`step()` advances one tick (repulsion `repel*1500/d²`, spring toward
`linkDistance` with `link*0.05`, centering `center*0.002`, `vx=(vx+f*alpha)*0.6`,
speed cap 40, `alpha += -alpha*0.025`, settle at `ALPHA_MIN 0.003`, `reheat()`
to 0.3). `run()` loops `step()` for headless tests. Pinned nodes (`moveNode`)
stay where a finger holds them and still push/pull neighbours; `release()`
unpins and reheats to 0.25. `GraphView` seeds immediately from the spiral and
drives `step()` once per frame with `postOnAnimation` (never a background
thread for the animation), glides the viewport centre/fit toward the live
bounds at 10% per frame, stops when settled, cancels on detach, and reheats on
attach if unsettled. Drag a node to pin, double-tap empty space to reheat and
recentre, tap a node to open. Paints set their colours from `Palette` in
`onDraw` (never cached in init) so light schemes render correctly.

## Rich blocks & attachments

- `Markdown.parse` also yields `TABLE` (rows of plain cells), `CALLOUT`
  (variant + title + body, default title = capitalised variant), `MATH`
  (`$$ … $$` body) and inline `HIGHLIGHT` (`==x==`), `TAG` (`#tag`), `EMBED`
  (`![[target]]`). Callout body lines are contiguous `>` lines; the first line
  is `> [!type] Optional title`.
- `NoteRenderer` aligns tables with monospace padding (cells clipped at 22
  chars), draws callouts with a coloured `▎` bar from `calloutColor(variant)`,
  highlights with `0x55F2C94C`, tags/embeds in the accent, math as monospace
  on `CODE_BG` in the accent. Math is styled TeX source, not typeset.
- `NoteStore.isAttachment` covers `pdf` and `canvas` only — they are listed in
  the drawer and quick switcher via `listDocs` and open in `showPdf` /
  `showCanvas` (branch in `showRead`), with the edit/read toggle hidden for
  non-markdown tabs. Images are deliberately not listed (no image viewer yet).
- PDF pages render with `android.graphics.pdf.PdfRenderer` into bitmaps at
  screen width on the single-thread executor; close the page and renderer in
  finally blocks.
- Canvas: `CanvasDoc.parse` tolerates missing fields (defaults w=250 h=60,
  edges with empty endpoints dropped). `CanvasView` fits bounds on first
  layout, pans with onScroll, zooms with ScaleGestureDetector anchored at the
  focus, double-tap refits, single tap on a `file` node calls `onOpenFile`.

## Editor / reader rules

- One parser: `Markdown.parse` feeds the reading view, link extraction,
  backlinks and the live-preview highlighter (`Syntax` shares the rules).
- `Syntax.MARKER` spans hide on every line except the cursor line; bullet,
  numbered and task markers (`hide = false`) stay visible. If a marker type is
  added, decide its `hide` flag and cover it in `SyntaxTest`.
- Reading typography: h1..h6 use `Palette.HEADING_SCALE` bold; checked tasks
  are struck through + muted; code is monospace on `#2E2E2E`; links accent red.

## Empty workspace

`drawable-nodpi/ic_silica_logo.png` is the official Silica logo master
(`lw-xiong/Silica` → `crates/silica/assets/logo.png`, quartz crystal in dark
ore with orange fissures), shown untinted above "No note open". Never redraw
the mark by hand.

## Color schemes

Themes are Android theme attributes: `values/attrs.xml` declares `cBg..cScrim`,
`values/themes.xml` defines `Theme.Silica` (default Silica red) and one style
per scheme (`SchemeSilica`, `SchemeObsidian`, `SchemeMoonstone`, `SchemeMagma`,
`SchemePacific`). Layouts and drawables reference `?attr/c*` — never
`@color/...` — so a scheme is just a style. `Schemes.ALL` in `Theme.kt` holds
key, name, subtitle, style and picker swatch colours; `Palette.load(this)`
mirrors the resolved attrs into the mutable `Palette` fields for code-drawn
views. `MainActivity.onCreate` calls `setTheme(Schemes.byKey(prefs["scheme"]).style)`
before `setContentView`, and `selectScheme` persists the key, remembers the
open note in `reopen`, and calls `recreate()`. Adding a scheme = new style +
one `Scheme` entry; test with `--es scheme <key>` and check both a dark and
the light theme screens.

On pause, a dirty editor is saved and, if a hub is configured, synced
automatically — sync on save is the product's main differentiator (free LAN
sync, no account), so do not gate it behind a tap.

## Theme tokens (do not drift)

Obsidian dark tokens in `colors.xml` / `Palette`: bg `#1C1C1C`, surface
`#282828`, surface_alt `#2E2E2E`, border `#333333`/`#3F3F3F`, fg `#DADADA`,
muted `#B3B3B3`, faint `#666666`, accent red `#D92D20` (pressed `#B42318`).
No purple, no gradients, no glassmorphism. Red is spent on the active tab,
links, the primary action, and problems.

Surface rules: one radius family (rows/inner 8, cards & buttons 12, inputs 10,
sheets 16, pills 28), concentric nesting; elevation carries depth for floating
chrome (navbar 10dp, mode toggle 6dp, tray 8dp, drawer/sheets 16dp) and ripples
(`bg_row`, `bg_nav_action`, `bg_btn_*`) carry touch feedback — never a second
colour for pressed state. Drawer rebuilds its tree rows in place on folder
toggle (`fillRows`), never reopen the overlay. Section labels are muted 11sp
`CONNECTION`/`SYNC`/`ACTIVITY` kickers, not red.

## Device quirks (measured on MIUI/HyperOS V816, Android 14)

- `adb install` fails with `INSTALL_FAILED_USER_RESTRICTED` until Developer
  options → *Install via USB* is on.
- `adb shell input`, `wm size`, `wm density`, `settings put global/system`
  throw `SecurityException` — layout testing happens through screenshots and
  `cmd window user-rotation` (landscape), not forced sizes.
- `svc power stayon true` wakes a sleeping screen (input keyevent is blocked).
- `run-as io.lwx.silica` works (debug build): read/write the app vault and
  prefs from a script.
- `adb reverse tcp:<port> tcp:<port>` maps the phone's localhost to the PC's
  hub — the repeatable way to test without depending on Wi-Fi.
- The phone is unplugged often; `adb devices` empty means physically gone.

## Definition of done

`./gradlew test` green, `assembleDebug` green, and any behavior change proven
on the device (install, screenshot, and the relevant scenario exercised) before
it is called done.
