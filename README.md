# Rug

A no-dependency Paper plugin that spawns Carpet-style **fake players** - real server-side
players without a client - plus a small set of Carpet-inspired rules. Everything lives under
a single `/rug` command hub and an in-game chest GUI.

- **Version:** `v0.2.15-nms-alpha16`
- **Target:** Paper `26.3` (built and tested on build 278), Java `25+`
- **Runtime dependencies:** none. The Paper API is only a `provided` Maven dependency.
- **No** CommandAPI, ProtocolLib, Citizens, or packet libraries are used.

> ⚠️ **Alpha software.** The fake-player backend pokes at Paper/NMS internals via reflection.
> It can break on server updates. Use it on test servers.
> If something gets stuck, run `/rug player purge`.

## Install

1. Build the jar (see below) or grab `Rug-<version>.jar` from your build output.
2. Drop the jar into your server's `plugins/` folder.
3. Start the server on Paper `26.3` (Java 25+).
4. Manage everything with `/rug`. (There is intentionally no `/r` alias — it
   clashes with common reply/PM commands; `/rug` is the only command.)

## Build

```bash
mvn -B package
```

The jar is written to `target/Rug-<version>.jar`. Built jars and the `target/`
folder are git-ignored and are never committed.

CI builds the same way on GitHub Actions (`.github/workflows/build.yml`) using Temurin Java 25.

## Releasing

Releases are automated by `.github/workflows/release.yml`:

1. Push a version tag like `v0.2.15-nms-alpha16` (tags matching `v*`).
2. GitHub Actions builds the plugin and attaches the jar (named `Rug-<tag>.jar`,
   e.g. `Rug-v0.2.15-nms-alpha16.jar`) to a GitHub Release for that tag automatically.
3. Tags containing `alpha`, `beta`, or `rc` are published as **prereleases**; any other `v*` tag is a full release.

```bash
git tag v0.2.15-nms-alpha16
git push origin v0.2.15-nms-alpha16
```

The workflow uses the built-in `GITHUB_TOKEN` and the official `gh release create`, so no third-party
actions or secrets are needed. Normal branch pushes and pull requests never create a release.

## Commands

Everything starts from `/rug`:

| Command | What it does |
| --- | --- |
| `/rug` | Open the chest control GUI (or print help from console) |
| `/rug gui` | Open the chest control GUI |
| `/rug help` | Main help |
| `/rug about` | Version and backend support |
| `/rug players` | List tracked fake players |
| `/rug rules` | List every rule and its current value |
| `/rug rule <name> [value]` | Show or change a rule (e.g. `/rug rule punchKnockback 1.25`) |
| `/rug reload` | Reload `config.yml` |
| `/rug skincheck <name>` | Test skin lookup for a name |
| `/rug purge` | Remove all fake players and any leftovers |

> `/rug menu` still works as a hidden alias of `/rug gui`, but it is no longer
> advertised in tab-completion to keep suggestions clean.

### Fake players

Strict syntax — the first token is always the player name, the second is the action.
Unknown actions show help and **never** spawn anything.

| Command | What it does |
| --- | --- |
| `/rug player <name> spawn [skinName]` | Spawn a fake player (optionally with another player's skin) |
| `/rug player <name> kill` | Kill it: vanilla death message, item drops, then it leaves |
| `/rug player <name> remove` | Make it leave without dropping anything |
| `/rug player <name> hand` | Re-send its held item and armor to viewers |
| `/rug player <name> status` | Show where it is, health, food, backend, and skin |
| `/rug player <name> inventory` | Open an editor for its main inventory, hotbar, armor, and off-hand (no item duplication) |
| `/rug player <name> skin <skinName>` | Change its skin on the spot; it keeps its place and items |
| `/rug player <name> tp` / `teleport` | Teleport it to you (with a woosh effect) |
| `/rug player removeall` | Remove all tracked fake players |
| `/rug player purge` | Same, plus anything Rug lost track of |

Spawn output is concise by default — one line per spawn. Set
`/rug rule verboseMessages true` for extra backend/skin detail.

Spawning a name that is already alive does **not** create a duplicate: Rug
teleports the existing fake to you instead (`Moved <name> to you.`).

Fake players run the same player code on the server as everyone else, so the vanilla
rules simply apply: gravity and fall damage, knockback, armor, potion effects, hunger and
healing, item pickup, and totems in either hand. When one dies you get the vanilla death
message for the actual cause, its items drop once, and it leaves the server
(`<name> left the game`). `/kill` and `/kick` work on them too.

Bots never save player data to disk, don't stop others from skipping the night, don't
announce advancements, and all leave when the server stops. If a real player logs in with
a bot's name, the bot makes room.

Example:

```
/rug player TestBot spawn
/rug player RugBot spawn
/rug player TestBot kill
```

Tab-completion suggests generic bot names such as `RugBot`, `TestBot`, `BuilderBot`,
and `MinerBot`.

Minecraft names are capped at 16 characters. If you ask for a longer name, Rug tells you
the truncated name it actually spawned, and commands/tab-completion resolve that real name.

## GUI

`/rug` (or `/rug gui`) opens a chest control panel:

- **Fake Players** – clickable player heads (with pages), one per fake, showing its
  backend, skin, and location. Click a head for its **detail page**: Kill, Remove,
  Refresh hand, Open inventory, Teleport to it, and Bring it here.
- **Rules** – click a rule to flip it or cycle its presets; `deathAlertSound` opens a
  **death-sound picker** with ~20 sounds (wither is the default) and a preview.
- **Skin Tools** – check your own skin and cycle the skin layers.
- **Cleanup** – remove all fake players, or purge leftovers as well.
- **Help** – prints the command list in chat.

The inventory editor is a **live view** of the bot's main inventory, hotbar, armor, and
off-hand. Changes apply as you make them, and anything the bot picks up shows up right
away, also when two people have it open. Armor slots only accept the matching armor piece,
the off-hand takes a full stack of anything, and shift-clicking armor equips it. The editor
closes by itself when the bot dies or leaves. All chat commands still work, so technical
users can skip the GUI entirely.

## Permissions

All default to server operators.

| Permission | Allows |
| --- | --- |
| `rug.use` | `/rug`, help, lists, and looking through the menus |
| `rug.player` | Spawning, moving, editing, killing, and removing fake players |
| `rug.admin` | Changing rules and `/rug reload` |
| `rug.*` | Everything above |

## Rules

Rules live in `config.yml` under `rules:` and are edited with `/rug rule <name> <value>`
or the Rules GUI page. Invalid values are refused with a hint. Highlights:

- `playerBackend` – `auto` (real player, or the visual backend if unsupported), `nms`, or `visual`
- `verboseMessages` – `false` (clean, one-line spawns) or `true` (extra detail)
- `keepInventory` – `false` drops a fake's items on death (default); `true` drops nothing and
  gives them back on its next spawn
- `punchKnockback` – how hard hits push a fake player: `0.55` is vanilla, `1.1` is twice as
  hard, `0` disables it (maximum `10`)
- `skinLayers` – `all`, `none`, or a comma list like `cape,jacket,sleeves,pants,hat`
- `broadcastDeaths` / `sendQuitMessage` – fake death/leave chat lines
- `deathAlertSound` – death sound key (see the GUI picker); `summonAlertSound` for visual spawns
- `allowDuplicateOnlineNames` – allow risky duplicate names with real online players

## Skins and capes

- `/rug player <name> skin <skinName>` and `/rug skincheck <name>` find the real
  skin (online player first, then Mojang) and apply it to
  the fake player and the visual-backend head.
- Lookups run in the background: a new bot appears at once and puts its skin on a moment later.
- **Capes are not arbitrary.** Rug cannot grant official Minecraft capes that a
  profile does not already own. If the source profile's texture includes a cape,
  it is copied along with the skin and shown where the client renders it
  (controlled by `skinLayers`, which includes `cape`). There is no way to attach a
  cape a player does not have without custom resource packs or client mods, so Rug
  does not pretend to.

## Project structure

Everything is under `src/main/java/com/dawsoncodes/rug/`:

```text
Rug.java        plugin lifecycle: wires managers, command, listeners, tasks
command/        /rug parsing, permissions, tab completion, help text
fakeplayer/     registry, spawn/remove/kill/teleport, death and leaving,
                per-tick driver and knockback rule, held item, tags
nms/            all access to server internals: joining, ticking, and
                disconnecting a clientless player, and its fake connection
gui/            chest GUI pages, the live inventory editor, item builders
rules/          rule definitions, validation, config persistence
skin/           skin lookup + cache, skin layers, head textures
util/           text, names, items, sounds, scheduler helpers
```

Approximate Java LOC:

- `Rug.java`: ~150
- `command/`: ~350
- `fakeplayer/`: ~950
- `nms/`: ~410
- `gui/`: ~610
- `rules/`: ~150
- `skin/`: ~230
- `util/`: ~230
- Total Java LOC: ~3,080 (27 files)

Refresh the count any time with:

```bash
find src/main/java -name "*.java" -print0 | xargs -0 wc -l
```

## Known limitations

- Rug uses server internals that can change in any Minecraft update. If they don't match, it
  logs one warning at startup and uses the visual backend (an armor stand with a hidden
  hitbox), which has no inventory, armor, or totems.
- Bots don't walk, look around, or use items on their own.
- A bot in the driver's seat of a boat or on a saddled horse doesn't steer it.
- Mojang limits skin lookups. Rug caches results and tells you when to try again.
- Items held back by `keepInventory` are only remembered until the server restarts.

---

© 2026 DawsonCodes. Released under the MIT License (see `LICENSE`).
