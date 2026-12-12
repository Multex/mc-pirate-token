# Pirate Token

`piratetoken` · Minecraft **1.20.1** · Forge **47.4.28** · MIT · by Multex

Chest loot occasionally contains a **Pirate Token**, triggering a 3-act chest reveal animation right when found. Right-click the token at any time to open the themed treasure shop immediately. Drops and rewards are validated on the server, so packs can hand out strong items without handing out dupes.

> **Español rápido:** las fichas pirata aparecen en cofres; al usarlas abren una tienda dorada donde eliges tu tesoro. La configuración del servidor está en `config/piratetoken-common.toml` y la animación en `config/piratetoken-client.toml`. Hay ejemplos listos en [`docs/examples/`](docs/examples/).

## Features

- **Chest acquisition** — a Forge Global Loot Modifier adds a token to matching chest loot rolls. Drop chance, loot-table allow/block lists, and container-block allow/block lists are all configurable. Tokens can go directly to the opener or into the chest.
- **Native 3-act chest reveal**: no shaders. When a chest drops a token, a client 3-act sequence plays in sync with the original `piratetoken:pirate_token_reveal` sound (6.45 s): (1) expanding golden shockwave rings, then a 3D spinning token rising above the chest and hovering while its spin and glow build up (`0.00–1.60s`), (2) climax slam particle burst on the audio peak, optional vanilla totem pop, and a non-blocking upper-screen medallion + winged golden banner visible even over an open chest GUI (`1.60–5.60s`), and (3) closing whoosh with smooth shrink & fade-out (`5.60–6.45s`). The chest stays closed for `chestOpenDelayTicks = 140` so the reveal finishes before it opens. Right-clicking the token opens the shop directly.
- **Pirate Shop** — dark timber and riveted gold panel. `ALL_ITEMS` offers every registered item that is enabled and not blocklisted, minus spawn eggs when configured; `CONFIGURED_POOL` offers your curated entries with min/max counts. Search matches item name, item id, or `@modid` (multiple terms are ANDed). Supports 1–16 picks per token, including picking the same entry more than once.
- **Server-authoritative claims** — the client sends a session id plus item ids. The server checks the session, pick count, registry/enabled state, blocklist, spawn eggs, and pool membership; only then does it consume exactly one token and hand out server-rolled counts. Sessions are removed atomically *before* validation, so replayed or concurrent claim packets fail.

Test command: `/piratetoken spawnchest [loot_table]` (permission level 2) spawns a chest two blocks in front of you with the given loot table, defaulting to `minecraft:chests/simple_dungeon`.

## Modpack compatibility

### Lootr

Lootr rolls loot per player, and the modifier runs on the loot table Lootr queries, so **each player gets their own roll** and their own chance at a token. `DIRECT_TO_PLAYER` gives the token to the player who opened the chest; `IN_CHEST` puts it into that player's instanced loot.

- No Lootr-specific allowlist entry is needed — the default `"chests/"` path match already covers replayed vanilla and modded chest tables.
- Lootr controls refresh and decay. A refreshed roll goes through the modifier again and can produce a new token; tokens already granted or claimed are never removed by decay.
- Chest minecarts and boats have no block entity at the loot origin, so `blockAllowlist` / `blockBlocklist` are skipped there; loot table filters still apply. If a container is not instanced per player (for example, a vanilla chest minecart), its loot is shared — expect one roll for everyone, with `DIRECT_TO_PLAYER` giving the token to the opener.

### Quark

Quark's variant chests are normal block-entity containers. With the default empty block filters they need no changes, and the `"chests/"` allowlist matches chest loot table paths across namespaces.

If you tighten `blockAllowlist`, add `"#forge:chests"` so Quark's variants (and other modded chests) are not silently excluded. Verify the tag covers the blocks you expect before shipping the pack.

## Configuration

Both files are generated on first launch in the instance's `config/` folder:

| File | Side | Controls |
|---|---|---|
| `config/piratetoken-common.toml` | Server | Drops, delivery, filters, shop mode, pool, session/cooldown |
| `config/piratetoken-client.toml` | Client | Animation and shop UI sound volume |

The server's common config is authoritative. The server sends the active selection mode, pick count, blocklist, spawn-egg flag, and pool to the client when the shop opens, so a mismatched client copy does not change rewards.

### `[drop]`

| Key | Default | Notes |
|---|---|---|
| `dropChance` | `1 / 7000` (~`1.43e-4`) | `0.0`–`1.0`. Chance that an already-matching roll adds a token. `0.0` disables drops. |
| `deliveryMode` | `DIRECT_TO_PLAYER` | `DIRECT_TO_PLAYER` or `IN_CHEST`. Direct delivery falls back to chest loot for hoppers, minecarts without a player, dead players, and fake players. |
| `lootTableAllowlist` | `["chests/"]` | Loot table ids that may drop tokens. Empty = all tables. |
| `lootTableBlocklist` | `["minecraft:chests/spawn_bonus_chest"]` | Never drops from these tables. Same matching rules; the blocklist wins. |
| `blockAllowlist` | `[]` | Container blocks, as `mod:block` or `#namespace:tag`. Empty = any block. Only checked when the loot origin has a block entity. |
| `blockBlocklist` | `[]` | Never drops from these containers. Same syntax; wins over the allowlist. |
| `chestOpenDelayTicks` | `140` | `0`–`400`. When a player's click on an unopened loot chest rolls a token, the chest stays closed this long (6.45s reveal + 0.55s pause), then opens by itself. Clicks on it meanwhile are ignored. `0` opens immediately. |

Loot table matching: an entry containing `:` matches a full id or id prefix (`minecraft:chests/`); an entry without `:` matches anywhere in the path (`chests/`). That is why the default survives Lootr and Quark without per-mod entries.

### `[shop]`

| Key | Default | Notes |
|---|---|---|
| `selectionMode` | `ALL_ITEMS` | `ALL_ITEMS` or `CONFIGURED_POOL`. |
| `picksPerToken` | `1` | `1`–`16` picks granted by one token. |
| `allItemsDefaultCount` | `1` | `1`–`64` items per pick in `ALL_ITEMS`, capped by the item's max stack size. |
| `allItemsBlocklist` | 13 ids | Never offered in `ALL_ITEMS`: command/chain/repeating command blocks, barrier, structure block/void, jigsaw, debug stick, light, knowledge book, spawner, end portal frame, `piratetoken:pirate_token`. |
| `blockSpawnEggs` | `true` | Exclude every spawn egg from `ALL_ITEMS`. |
| `configuredPool` | 6 entries | Weighted pool for `CONFIGURED_POOL`; format below. |
| `sessionTimeoutTicks` | `2400` | `200`–`24000` ticks a shop session stays valid (20 ticks = 1 second, so 2 minutes). |
| `useCooldownTicks` | `20` | `0`–`200` ticks of item cooldown after using a token (1 second). |

### `[animation]` (client)

All keys below live under the `animation` section of `config/piratetoken-client.toml`.

| Key | Default | Notes |
|---|---|---|
| `enabled` | `true` | Play the 3-act chest-drop reveal animation. `false` disables the reveal. |
| `durationMultiplier` | `1.0` | `0.25`–`2.5`. Scales the ~7.92 s 3-act reveal visuals (`0.25` ≈ 1.98 s, `2.5` ≈ 19.8 s). The `piratetoken:pirate_token_reveal` sound keeps its own 7.92 s length, so it only lines up with the visuals at `1.0`. |
| `skipToShopDirectly` | `false` | Legacy option kept for compatibility; right-clicking a token always opens the shop directly. |
| `playVanillaTotemPop` | `true` | Show the vanilla totem pop at the chest reveal climax. Only applies when `enabled = true`. |
| `soundVolume` | `0.85` | `0.0`–`1.0`. Scales the reveal sound (`piratetoken:pirate_token_reveal`) and shop UI sounds; server-side token-use and claim sounds play at fixed volume. |

### Pool entry format

`configuredPool` accepts three forms:

```toml
configuredPool = [
    "minecraft:diamond|2|6|10",   # item_id|min|max|weight
    "minecraft:emerald|5",        # item_id|count
    "minecraft:name_tag",         # item_id (count 1)
]
```

- Counts are inclusive and must stay within `1`–`64`; if `min > max` they are swapped automatically.
- Weights are `1`–`10000`. Ids are lowercase; a missing namespace defaults to `minecraft`.
- Malformed lines and unknown items are skipped with a `[piratetoken-common.toml]` warning in the log.
- **Weight caveat (0.2.0):** weights are parsed, validated, and stored, but the shop lets the player choose freely, so they do not bias selection. Only `min`/`max` affect the reward count.
- If nothing valid remains, the built-in fallback pool is used.

### Safe fallbacks

- Before the common config finishes loading, drops are treated as `0.0` — no tokens until the config is live.
- An **empty** `lootTableAllowlist` allows every loot table; it does not disable drops. Use `dropChance = 0.0` to disable drops.
- Unknown items and malformed pool lines are skipped; an all-invalid pool falls back to diamond `2–6` (weight 10), gold ingot `6–16` (weight 15), and emerald `4–10` (weight 12).
- Invalid block-filter entries are skipped with a warning; unknown block ids simply never match.
- A `blockAllowlist` is exact: anything not listed (or tagged) is silently excluded. Test it in-game before shipping.
- Bad claims are rejected with a red action-bar message and no reward: expired session, too many/few picks, unregistered or disabled item, blocklisted item, spawn egg, or an item outside the pool. The session is spent first, so the player must use the token again.
- If the token is gone at claim time, the claim fails with "You no longer hold a Pirate Token."

## Ready-to-use examples

- [`docs/examples/piratetoken-common-curated-pool.toml`](docs/examples/piratetoken-common-curated-pool.toml) — modpack setup: `CONFIGURED_POOL`, 2 picks, `IN_CHEST`, Lootr/Quark-safe filters, curated treasure.
- [`docs/examples/piratetoken-client-fast.toml`](docs/examples/piratetoken-client-fast.toml) — short, quiet reveal animation.

Copy an example's contents over the generated `config/piratetoken-common.toml` or `config/piratetoken-client.toml` (the example filenames are not loaded automatically), or copy the values into the existing file.

## Building from source

Requires JDK 17; the Gradle toolchain targets Java 17. Point `JAVA_HOME` at a JDK 17 install if your default JDK differs:

```bash
JAVA_HOME=/path/to/jdk-17 ./gradlew clean check build
```

The mod jar is written to `build/libs/piratetoken-0.2.0.jar`. `./gradlew check` runs the unit tests, and `./gradlew runClient` / `./gradlew runServer` launch a development instance.

## Notes for pack authors

- There is no crafting recipe in 0.2.0: tokens come from chest loot or the creative **Tools & Utilities** tab.
- Tokens are epic rarity, foil, and stack to 16.
- For a short pack, `0.10`–`0.15` drop chance with a curated pool feels better than the ultra-rare default over a huge `ALL_ITEMS` list.
- `picksPerToken = 2` plus a small pool makes each token feel like a choice rather than a slot machine.
- Use `IN_CHEST` if you want tokens to be shareable/lootable; use `DIRECT_TO_PLAYER` if you want them bound to the opener and immune to chest theft.

## Español rápido

- Las fichas salen de cofres según `dropChance` (por defecto 1 de cada 7000).
- `selectionMode = "CONFIGURED_POOL"` + `picksPerToken = 2` = tienda curada con dos elecciones.
- `deliveryMode = "IN_CHEST"` deja la ficha en el cofre; `DIRECT_TO_PLAYER` se la da al jugador que lo abre.
- `lootTableAllowlist = ["chests/"]` cubre cofres de vanilla, mods, Lootr y Quark.
- La animación y el volumen de la interfaz se ajustan en `config/piratetoken-client.toml`.
- Ejemplos listos para copiar en `docs/examples/`.
- Compilar: `JAVA_HOME=/ruta/al/jdk-17 ./gradlew clean check build`.

## License

MIT.
