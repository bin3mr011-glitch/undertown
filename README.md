# Undertown (Fabric, Minecraft 1.21.1)

Every village hides a forgotten second town beneath it.

## Build
Easiest: copy `src/` into the official Fabric example mod template (https://github.com/FabricMC/fabric-example-mod),
set the versions in `gradle.properties` to match this folder's, then run `./gradlew build`.
The jar lands in `build/libs/`. Needs JDK 21.

## What it does
- When a player gets near a village (new or already-explored world), an Undertown is generated beneath it.
- The way in: a closed spruce trapdoor set flush into the ground somewhere in the village, over a ladder shaft.
- Each village gets its own layout (seeded from world seed + village position): a circular hub with a bell,
  4-6 winding tunnels, a block palette picked from the biome (or deepslate), and a random subset of rooms.
- Rooms: Market (always), plus 2-4 of Smith, Mushroom Farmer, Lamplighter, Librarian, Herbalist.
- Secret chamber: one tunnel dead-ends in a plug that matches the wall. Behind it: loot chest + torn note.
  The Mayor hints at its compass direction once you've helped someone.
- Residents are invulnerable, no-AI villagers with custom names, dialogue and custom trades.
  Right-click: quest (or shop once helped). Sneak + right-click: gossip.

## Quests -> upgrades for the village above
| Resident     | Wants                 | Upgrade                                      |
|--------------|-----------------------|----------------------------------------------|
| Smith        | 24 iron ingots        | Iron Watch: 2 iron golems spawn              |
| Farmer       | 16 bone meal          | Bountiful Harvest: crops grow faster         |
| Lamplighter  | 12 glowstone dust     | Lamplit Streets: lanterns on village paths   |
| Librarian    | 12 books              | Fair Prices: Hero of the Village in village  |
| Herbalist    | 8 golden carrots      | Hospice: Regeneration in village             |
Restoring every room present earns the Mayor's gift (24 emeralds + totem).

## Commands (op)
- `/undertown locate` : coordinates of the nearest hatch
- `/undertown tp`     : teleport to the nearest hub

## Tuning (all in UndertownGenerator / QuestManager)
- Quest items/counts: `Role.java`.  Trades: `Role.stock`.  Upgrade text: `Upgrade.java`.
- Tunnel size: `line()` (3x4); room size: `room()` (9x9x6); depth: `minH - 15` in `generate()`.
- Rooms per village: `2 + rnd.nextInt(3)`.

## Notes
- Generation runs on the server tick, only when every chunk within 60 blocks is loaded, one village per player per pass.
- Existing villages in old worlds get an Undertown the first time a player walks near them.
