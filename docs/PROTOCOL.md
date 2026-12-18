# LAN Direct protocol and sync model

The source of truth is `lw-xiong/Silica` → `crates/silica-lan-sync/src/lib.rs`.
When the app and the hub disagree, the hub is right.

## HTTP surface (protocol v1)

| Route | Contract |
|---|---|
| `GET /v1/ping` | token-checked; returns `{app, version, vault}` |
| `GET /v1/manifest` | `{files: [{path, sha256, size, mtime}]}`; excluded and unsafe paths never appear |
| `GET /v1/file?path=` | 200 bytes / 404 absent / 400 unsafe / 403 excluded |
| `PUT /v1/file?path=&mtime=` | 200 on write; atomic on the hub |
| `DELETE /v1/file?path=` | 200 removed / 404 already gone |

Auth is `X-Silica-Token` on every request, including ping.

## Three-way sync

Every sync compares the hub manifest, the local vault, and the persisted
last-synced hashes (`sync-state.json`, app-private):

- A deletion propagates only when the other side still matches the base hash.
- Local changed + remote deleted → push (resurrect).
- Remote changed + local deleted → pull.
- Concurrent edits → local stays at the path, the hub's version goes to
  `name.sync-conflict-<yyyyMMdd-HHmmss>-phone.md`, then the local version is
  pushed so both sides converge. Never silently overwrite.
- Downloads are sha256-verified against the manifest before landing; local
  writes are temp-file + rename; downloads use temp-file + rename with mtime.
- Exclusions mirror the hub's `is_excluded`: `.obsidian/workspace.json`,
  `.obsidian/.silica-versions/*`, `.obsidian/.silica-lan-state*`,
  `.obsidian/.silica-flashcards.json`, `.obsidian/lan-sync.json`, `.stfolder/*`,
  `.stignore`, `.trash/*`, and any `.sync-conflict-` path. Unsafe paths
  (absolute, `..`, NUL) are rejected by `isSafeRel`.

A sync-semantics change without a new case in `SyncEngineTest` is not done.

## Tested scenarios (SyncEngineTest, FakeHub over a raw ServerSocket)

Initial pull, push after local edit, pull after remote edit, no-op repeat,
conflict copy + convergence, local delete propagates, remote delete
propagates, local-edit-vs-remote-delete resurrection, remote-edit-vs-local-
delete pull, excluded paths never move, unsafe paths rejected, sha256
mismatch rejected, and binary attachments (`.pdf`, `.canvas`) round-trip.

## Desktop side

Run the hub from the Silica checkout:

```sh
cargo run -p silica-lan-sync -- /path/to/vault --port 8788
# or alongside the app
silica /path/to/vault --lan-sync
```

The hub prints the LAN address, port and a 6-digit pairing code. In the app:
drawer → **Sync & hub**, enter address + port + code, **Connect**, then
**Sync now** (or leave it to sync on save).
