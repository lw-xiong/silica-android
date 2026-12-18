# Silica for Android

![CI](https://github.com/lw-xiong/silica-android/actions/workflows/ci.yml/badge.svg)

The Android companion for [Silica](https://github.com/lw-xiong/Silica): syncs a
vault folder to the desktop over **LAN Direct** — token-checked plain HTTP on
the local Wi-Fi, no cloud account, no Syncthing.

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
enter address + port + pairing code, **Connect**, then **Sync now**.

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
./gradlew test            # JVM tests: engine + HTTP client against a fake hub
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

JDK 17, Android SDK 34. On a MIUI device, adb install needs Developer options
→ *Install via USB*.

## Design

Black, red, white — the palette Silica's dark theme reads as, with red spent
only on the primary action and problems. One screen, one primary button, no
bottom tabs: a sync companion should be openable in one glance. Everything is
a `ScrollView` of weighted cards, so phone sizes from ~320 dp up to tablets
render the same structure; touch targets are ≥ 48 dp.

## Limitations

- The transport is cleartext HTTP with a static pairing code — fine on a home
  Wi-Fi, not on shared networks. TLS and a rotating code are the desktop's
  stated follow-ups.
- Sync is manual (one tap); there is no background watcher by design.
- The phone vault is app-private; there is no file browser yet — the desktop
  remains the place to read and edit.

## License

MIT, same as Silica.
