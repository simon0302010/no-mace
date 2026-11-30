<img src="src/main/resources/assets/no-mace/icon.png" width="128" alt="No Mace logo">

# No Mace

A server-side Fabric mod for **Minecraft 26.3** that removes the Mace from the game, in every dimension.

## Features

- **No crafting:** the Mace recipe (and the advancement that unlocks it) is never loaded.
- **Maces are removed everywhere:** player inventories, the cursor, open containers, ender chests, dropped items, item frames, mob equipment, storage minecarts/boats and block containers (chests, barrels, hoppers, ...) when their chunk loads.
- **Nested items too:** Maces inside shulker boxes and bundles are removed; everything else inside stays.
- **No attacks:** attacking or using a Mace is blocked, even if one was just obtained via creative mode or `/give`.
- Every removal is written to the server log.

## Installation

Put the jar into the server's `mods` folder together with [Fabric API](https://modrinth.com/mod/fabric-api).
Clients don't need the mod; vanilla clients can join.

Requirements: Minecraft 26.3, Fabric Loader ≥ 0.20.1, Fabric API, Java 25.

## Notes

- The Heavy Core can still be obtained, but has no use any more.
- The "Over-Overkill" advancement can no longer be earned.

## Building

```sh
./gradlew build
```

The jar ends up in `build/libs/`.

## License

[MIT](LICENSE)
