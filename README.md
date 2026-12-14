# Ore Cracker

*Formerly Ore Crumbling.*

<img src="shared/assets/orecracker/icon.png" width="96" align="right" alt="Ore Cracker icon">

Crack an ore again and again until the whole vein crumbles. Inspired by HT's [TreeChop](https://github.com/hammertater/treechop).

Mine any ore in a vein and it cracks instead of breaking. Each hit cracks it deeper, and every hit counts towards the whole vein. On the last hit, every ore in the vein crumbles away, rippling out from the one you hit, and the drops gather at the ore you broke.

A vein takes fewer hits than mining every ore, but more than one. By default a 10-ore vein takes 8 hits and a 50-ore vein takes 19, and big veins get cheaper per ore.

## Features

- **Works with every ore.** It uses the `c:ores` and `forge:ores` tags, so modded ores work without setup. Stone and deepslate variants of the same ore count as one vein.
- **Fair drops.** Fortune, Silk Touch, XP, hunger and stats work as if you'd mined each ore yourself.
- **Durability per hit.** Each hit wears your tool once, and the crumble itself is free.
- **Sneak to mine normally.** Holding sneak breaks a single ore the vanilla way.
- **Hammers mine normally** by default (area-mining hammers from other mods). You can change this in the config.
- **Tooltips** in [Jade](https://modrinth.com/mod/jade), [WTHIT](https://modrinth.com/mod/wthit) and [The One Probe](https://www.curseforge.com/minecraft/mc-mods/the-one-probe): cracks so far / cracks needed, and a count of each ore in the vein. Both parts can be toggled in Jade's and WTHIT's plugin settings.
- **Server-authoritative.** The server checks how fast cracks arrive, so a modified client can't crack ores faster than they could really be mined. Claim and protection mods can block both the cracks and the crumble, and a vein never reaches more than 64 blocks (configurable) from the ore you hit.
- **Cracks fade.** They aren't saved: a vein's cracks disappear 10 minutes (configurable) after it was last hit, or once nobody is near enough to keep its chunk loaded.
- **Custom crack textures and crumble animation**, drawn in a vanilla style.

## Downloads

| Minecraft | Loaders |
|-----------|---------|
| 1.21.1    | NeoForge, Fabric |
| 1.20.1    | Forge, Fabric |

The mod is needed on both the server and the client. The Fabric versions need [Fabric API](https://modrinth.com/mod/fabric-api). Jade, WTHIT and The One Probe are optional. The One Probe support is on Forge and NeoForge only.

## Configuration

`config/orecracker.toml` is created the first time a world or server starts. After that the mod only reads it and never changes it. The server's copy applies to everyone connected to it; your own copy only matters in singleplayer and when hosting. Anything in the file the mod can't use (a typo in a setting's name, a value out of range, a block that doesn't exist) is reported as a warning in the server log at startup.

| Option | Default | What it does |
|--------|---------|--------------|
| `crumbling.enabled` | `true` | Master switch. |
| `crumbling.maxVeinSize` | `256` | Largest vein detected and crumbled at once (2 to 4096). |
| `crumbling.maxCrumbleDistance` | `64` | Furthest a crumbling block can be from the ore you hit, in blocks, in a straight line (1 to 4096). Keeps a long chain of ores from reaching across to someone's build. |
| `crumbling.crackTimeoutMinutes` | `10` | Minutes after a vein was last hit before its cracks fade (1 to 1440). Cracks are never saved, so they also fade when the chunk unloads or the server stops. |
| `crumbling.diagonalConnections` | `true` | Ores touching only at an edge or corner count as the same vein. |
| `crumbling.requireCorrectTool` | `true` | Only crack with a suitable tool. Blocks that need a tool to drop anything (ores, stone) need one that can harvest them, e.g. an iron pickaxe or better for diamond ore. Blocks that drop without a tool but have a tool type (dirt, logs, leaves) need one that mines them faster than a bare hand: a shovel for dirt, an axe for logs, shears or a hoe for leaves. Blocks with no tool type, like glass, crack with anything. When `false`, anything cracks, bare hand included. |
| `crumbling.crumbleInCreative` | `false` | Crack ores in creative mode too. |
| `crumbling.gatherDrops` | `true` | Drop the whole vein's items and XP at the ore you broke. |
| `blocks.extraBlocks` | empty | Extra blocks that crumble, e.g. modded ores missing the ore tag: block ids, `#tags`, or wildcards like `*:*_ore` (case doesn't matter, no namespace means `minecraft`). Careful with building blocks like stone or dirt: one hit can crumble up to `maxVeinSize` connected blocks, builds included. |
| `blocks.excludedBlocks` | empty | Blocks that never crumble, even if tagged as ores. Wins over `extraBlocks`. |
| `hammers.hammerItems` | see file | Which items count as hammers: item ids, `#tags`, or wildcards like `*:*hammer*`. |
| `hammers.hammersCrackOres` | `false` | Let hammers crack ores. Hammers already break an area on their own, so turning this on can cause unintended effects. |
| `crackCounting.algorithm` | `LOGARITHMIC` | How many cracks a vein needs: `LOGARITHMIC` (big veins get cheaper per ore) or `LINEAR` (every ore costs the same). See [Crack counting](#crack-counting). |
| `crackCounting.logarithmicA` | `10.0` | `LOGARITHMIC` only. Higher means more cracks (closer to one per ore), lower means big veins crumble sooner. 0.1 to 10000. |
| `crackCounting.linearCracksPerOre` | `1.0` | `LINEAR` only. Cracks per ore in the vein. 0 to 100. |
| `crackCounting.linearBaseCracks` | `0.0` | `LINEAR` only. Cracks added on top, whatever the size. −1000 to 1000. |

### Crack counting

Each hit adds one crack, and hits on any ore in the vein count. The vein crumbles once it has enough:

- `LOGARITHMIC`: cracks needed = 1 + a × ln(1 + (ores − 1) / a)
- `LINEAR`: cracks needed = linearCracksPerOre × ores + linearBaseCracks

The result is rounded up, is at least 1, and is never more than the number of ores, so a vein never takes more hits than mining every ore by hand. A single ore on its own mines normally.

| Settings | 5 ores | 10 ores | 20 ores | 50 ores | 100 ores |
|----------|-------:|--------:|--------:|--------:|---------:|
| `LOGARITHMIC`, a = 3 | 4 | 6 | 7 | 10 | 12 |
| `LOGARITHMIC`, a = 5 | 4 | 7 | 9 | 13 | 17 |
| **`LOGARITHMIC`, a = 10 (default)** | **5** | **8** | **12** | **19** | **25** |
| `LOGARITHMIC`, a = 25 | 5 | 9 | 16 | 29 | 42 |
| `LINEAR`, perOre 1.0, base 0 (same as mining by hand) | 5 | 10 | 20 | 50 | 100 |
| `LINEAR`, perOre 0.5, base 0 (half the hits) | 3 | 5 | 10 | 25 | 50 |
| `LINEAR`, perOre 0.5, base 2 | 5 | 7 | 12 | 27 | 52 |
| `LINEAR`, perOre 0.0, base 3 (any vein in 3 hits) | 3 | 3 | 3 | 3 | 3 |

### Tags for modpacks

The same can be done with tags instead of the config:

- `orecracker:crumbles` (block): extra blocks that should crumble like ores.
- `orecracker:never_crumbles` (block): ores that should always mine normally.
- `orecracker:hammers` (item): extra items to treat as hammers.

## License

[MIT](LICENSE)
