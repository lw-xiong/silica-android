# AGENTS.md — silica-android

Operating contract for agents working in this repo. Read it before changing
anything; it encodes decisions that were measured on a real device.

## What this repo is

The Android companion for Silica LAN Direct sync. One Gradle module (`:app`),
Kotlin, zero runtime dependencies (framework views, `HttpURLConnection`,
`org.json`, `java.security.MessageDigest`). Test-only dependency: JUnit and a
JVM `org.json`.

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

## Layout

```
app/src/main/java/io/lwx/silica/
  SyncEngine.kt    three-way sync; pure Kotlin + java.io — no Android imports,
                   so the whole engine tests on the JVM
  HubClient.kt     protocol v1 over HttpURLConnection
  NoteStore.kt     note listing, atomic writes, wikilink resolution, backlinks (pure Kotlin)
  Markdown.kt      Obsidian-flavoured markdown -> HTML + link extraction (pure Kotlin)
  GraphData.kt     link graph + force layout mirroring Silica's graph/layout.rs (pure Kotlin)
  GraphView.kt     Canvas renderer for the graph: pan, pinch zoom, tap node
  MainActivity.kt  tabs Notes / Graph / Sync, framework views, Executors + Handler
  NoteActivity.kt  reading view: rendered markdown, tappable wikilinks, backlinks, Edit
  EditorActivity.kt source editor with insert toolbar, autosave on pause/back
app/src/test/java/io/lwx/silica/
  SyncEngineTest.kt  FakeHub on a raw ServerSocket + the full sync scenario matrix
  VaultViewsTest.kt  Markdown, NoteStore, GraphData/GraphLayout tests
```

## Commands

```sh
./gradlew test                    # JVM tests (also compile-checks the app)
./gradlew assembleDebug           # APK at app/build/outputs/apk/debug/
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.lwx.silica/.MainActivity \
  --es host 127.0.0.1 --es port 8788 --es token 112233 --ez autosync true
```

The `am start` extras are a **debug-build-only** hook (`BuildConfig.DEBUG`
guards `maybeRunFromIntent`): MIUI blocks adb input injection, so this is how
connect/sync and navigation are driven end-to-end from a script. It runs the
same `doConnect()`/`doSync()` the buttons run, and can open a tab or a note:

```sh
adb shell am start -n io.lwx.silica/.MainActivity --es tab graph
adb shell am start -n io.lwx.silica/.MainActivity --es open "Notes/Daily.md"
adb shell am start -n io.lwx.silica/.MainActivity --es edit "Notes/Daily.md" --es append "TEXT"
```

`--es append` appends text in the editor and saves (exercises the save path).
Pass single-line values — a newline in an `--es` argument breaks `am` quoting.

Obsidian's Android app (md.obsidian, Capacitor WebView + CodeMirror + web
graph) is the reference for feature shape: bottom nav, mobile insert toolbar,
tappable wikilinks, graph tap-to-open. Do not copy its bundle — clean-room
from Silica's spec and the app's own tests.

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

## Theme tokens (do not drift)

bg `#0A0A0A` · surface `#141414` · pressed `#1F1F1F` · border `#262626`/`#3A3A3A`
· text `#FFFFFF` · muted `#A3A3A3` · hint `#6B6B6B` · red `#D92D20`
(pressed `#B42318`, disabled `#7A1E16`). No purple, no gradients, no
glassmorphism. Red is spent on the primary button, section kickers, and
problems only. Framework `Theme.Material.NoActionBar`, one Activity.

## Device quirks (measured on MIUI/HyperOS V816, Android 14)

- `adb install` fails with `INSTALL_FAILED_USER_RESTRICTED` until Developer
  options → *Install via USB* is on.
- `adb shell input`, `wm size`, `wm density`, `settings put global/system`
  throw `SecurityException` — layout testing happens through screenshots and
  `cmd window user-rotation` (landscape), not forced sizes.
- `run-as io.lwx.silica` works (debug build): read/write the app vault and
  prefs from a script.
- `adb reverse tcp:<port> tcp:<port>` maps the phone's localhost to the PC's
  hub — the repeatable way to test without depending on Wi-Fi.

## Definition of done

`./gradlew test` green, `assembleDebug` green, and any behavior change proven
on the device (install, screenshot, and the sync scenario exercised against a
real `silica-lan-sync` hub) before it is called done.
