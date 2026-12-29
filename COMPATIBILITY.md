# Compatibility

What has actually been tested, and what has not. "Untested" means nobody has run it, not that it is expected to work.

## How mods are treated (1.16.5, 2.0.0 alpha)

- Only entities registered under `minecraft:` can tick on a worker thread. A mod's entities, Create contraptions among them, stay on the server thread.
- A vanilla entity touching, or about to touch, a mod's block stays on the server thread, so the block's code is not called from a worker. A vanilla entity pushing or hitting a **mod entity** can still run that mod's code on a worker.
- A mod's block entities stay on the server thread. Parallel block entities are off by default, and apply only to vanilla ones.
- Events that Forge fires while a vanilla entity ticks (`LivingUpdateEvent` and others) reach mod listeners **on a worker thread**. A listener that assumes the server thread can misbehave. There is no per-mod setting yet to prevent this.

So a mod-heavy world where the lag comes from machines or modded mobs gets **no speedup** from the 2.0.0 alpha.

## Tested

| What | Result |
| --- | --- |
| 193 mods from a 1.16.5 modpack, Java 8, 2400 vanilla mobs, no players, one short run | Same error lines as stock Forge, no worker errors |
| Create 6.0.10 depots and millstones, All The Mods 10, NeoForge 1.21.1, no players | 4800 items in, 4800 accounted for; no Create block code on workers; no errors. One scene, short run |
| Create 6.0.10 mechanical bearings, All The Mods 10, NeoForge 1.21.1, no players | 100 contraptions turning among mobs for 90 s and after a restart: all still assembled, no worker errors, no crash reports |

## Not tested

| Mod | Note |
| --- | --- |
| Create (1.16.5) | Not in the tested pack |
| Create pistons, gantries, elevators, trains | No test |
| Create Aeronautics (1.21.1) | **MultiForge turns itself off.** With Aeronautics 1.3.3, Sable 2.0.7 and Create 6.0.10, cows on and around 96 physics bodies hung a server with the zones on: a worker looped inside Sable's collision code while the others waited. With the zones off (the guard) the same test ran to the end |
| 1.18.2 and 1.20.1 with other mods | The release jars were run on a normal Forge server with 40 bot players and no other mod (see [BENCHMARKS](docs/BENCHMARKS.md#released-jars-on-a-normal-forge-server-1182-1201)) |
| Any modpack with players connected | The scripted test players disconnect from the modpack server on stock Forge too |
| Long sessions | **Not proven stable.** In a one-hour stress run with mobs piling up, MultiForge was stopped by the watchdog on 1.16.5 (about 15 minutes, twice; unmodified Forge survived the same) and on 1.21.1 (about 23 minutes, no comparison). See [BENCHMARKS](docs/BENCHMARKS.md#long-stress-runs-multiforge-was-stopped-by-the-watchdog) |
| Save and restart under load | |

## Valkyrien Skies pack (1.20.1)

Valkyrien Skies 2.3.0-beta.5, Eureka 1.5.1-beta.3, Create 0.5.1.j and Clockwork 0.1.2 on Forge 47.4.0: the server boots with and without MultiForge. **MultiForge now turns itself off when Valkyrien Skies is installed**: it changes entity collision like Sable does (see Create Aeronautics above), and ships could not be assembled without a player to check whether it is safe on workers. So the mod gives no speed-up with this pack. (Before the guard, 2000 vanilla mobs and no ships ran in the zones without errors.)

Valkyrien Skies 2.4.x needs Create 6 and Clockwork 0.1.2 (the version on Modrinth) needs Create 0.5.1, so those two cannot be installed together, with or without MultiForge.

## Measured and rejected

- Parallel vanilla block entities (hoppers): slower than serial, so off by default.
- Splitting the per-player entity tracking sweep across threads: with 40 players, median tick time 46.4 ms off and 47.5 ms on (four runs each). Not included.

## 1.18.2, 1.20.1 and 1.21.1 zone engine

Tested on the game test server with vanilla mobs and no players, and on 1.21.1 also on a server with the 470 mods of All The Mods 10 (Create included), with no errors in the zone workers. A death is handled on the server thread, because mods' death handlers expect it: in that pack EvilCraft spawned an entity from a worker before this was fixed. The same rules as above apply: only `minecraft:` entities leave the server thread, and event listeners of other mods can be called on a worker thread. Block entities are not parallelized.
