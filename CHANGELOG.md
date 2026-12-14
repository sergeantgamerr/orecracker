# Changelog

## 1.1.0

- Renamed from Ore Crumbling to Ore Cracker.
- The mod id is now `orecracker`. Your settings carry over: on first start, `config/orecrumbling.toml` is copied to `config/orecracker.toml`, and the old file is left alone.
- Modpacks: the tags are now `orecracker:crumbles`, `orecracker:never_crumbles` and `orecracker:hammers`. Rename any datapack files under `data/orecrumbling/`.
- Servers and players should update together. The id change means a 1.0.0 client and a 1.1.0 server (or the other way round) no longer recognise each other.

## 1.0.0

First release.

- Mining an ore that's part of a vein cracks it instead of breaking it. Once the vein has taken enough cracks, the whole vein crumbles.
- Works with any ore in the `c:ores` or `forge:ores` tags, modded ores included. Stone and deepslate variants of the same ore count as one vein.
- Drops, Fortune, Silk Touch and XP work as if each ore had been mined on its own. Each hit wears your tool once, and the crumble itself is free.
- Sneak to mine a single ore normally.
- Hammers mine normally by default. You can change this in the config.
- Modpacks can add blocks (e.g. modded ores missing the ore tag) or exclude blocks in the config or with tags.
- Crack counts and vein contents show in Jade, WTHIT and The One Probe.
- The server decides everything: crack timing is checked, so modified clients can't speed it up. Players only hear about cracks in chunks they have loaded.
- A crumbling vein never reaches more than 64 blocks from the ore you hit (`maxCrumbleDistance`).
- Cracks aren't saved. They fade 10 minutes after the vein was last hit (`crackTimeoutMinutes`), or when the chunk unloads.
- Problems in the config file are logged as warnings when the server starts.
- On a server, players always use the server's config. The mod never changes an existing config file.
- Versions: Minecraft 1.20.1 (Forge, Fabric) and 1.21.1 (NeoForge, Fabric).
