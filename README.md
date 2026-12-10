# entinyflow-videofeed

A TikTok-style vertical video feed for [inugram](https://github.com/teidesu/inugram) / entinyFlow,
delivered as an installable plugin — no app fork required.

Videos are pulled from the local message database across the groups and channels you pick,
shuffled, and dealt without in-session repeats. Filter by duration, file size, orientation and
network; per-source selection; album thumbnail strip; stock-style player chrome.

## Layout

```
src/videofeed/index.ts   plugin entry: manifest + global drawer action
src/assets/feed.dex      compiled Kotlin feed code (built artifact, committed)
dex/src/app/entinyflow/videofeed/
                        Kotlin sources (engine, cell, activity, settings pages)
dex/build.sh            kotlinc -> jar -> d8 pipeline
dex/gen-classpath.py    regenerates dex/classpath.txt for a local entinyFlow checkout
inu.config.ts           @inugram/cli plugin config
```

## How it works

The plugin is a thin TypeScript shim. On first use it calls `inu.jvm.loadDex()` with the bundled
`feed.dex`, then invokes `app.entinyflow.videofeed.FeedPlugin.open(account)` via
`inu.jvm.cls(...).callStatic(...)`. The dex classloader is parented by the app classloader, so the
Kotlin code links directly against `org.telegram.*` classes — the feed is the same code that ships
inside the entinyFlow fork (`src/fork/{helpers,ui}/videofeed` upstream).

Fork-only dependencies were replaced by small shims in the dex:

| fork dep | plugin shim |
| --- | --- |
| `InuPrefs` | `FeedPrefs` (same SharedPreferences API) |
| `InuUtils.generateId` | `FeedIds` |
| `BookmarksHelper` + `inu_bookmarks` table | `FeedBookmarks` (plugin-private sqlite db) |
| `R.string.Inu*` | `S` (en/uk strings resolved at runtime) |
| `SettingsPageActivity` | `FeedSettingsPage` (minimal `UniversalFragment` base) |

## Requirements

- inugram or entinyFlow with the plugin engine (Settings > Plugins)
- grants: `account.read`, `unsafe.jvm` (dangerous — required to load the dex)

## Develop

```bash
pnpm install

# rebuild feed.dex from Kotlin sources — needs a local entinyFlow checkout
# with a built worktree and gradle cache; see dex/gen-classpath.py
pnpm dex

pnpm build     # dist/videofeed.inu.js
pnpm dev       # build dex + hot-reload to a running app (--app com.entinyflow.app)
pnpm push      # one-shot install/update on device
pnpm check     # manifest + typecheck
```

For stock inugram (`desu.inugram`) drop `--app com.entinyflow.app`.

## Notes

- `feed.dex` is committed so `inu build`/`push` work without the Kotlin toolchain; run `pnpm dex`
  after editing `dex/src/**`.
- The dex is compiled against entinyFlow's build outputs — stock inugram may lack fork-added
  members the code touches; test before publishing for upstream.
