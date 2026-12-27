# Compatibility

What has actually been tested, and what has not. "Untested" means nobody has run it, not that it is expected to work.

## How mods are treated (1.16.5, 2.0.0-alpha.1)

- Only entities registered under `minecraft:` can tick on a worker thread. A mod's entities, Create contraptions among them, stay on the server thread.
- A mod's block entities stay on the server thread. Parallel block entities are off by default, and apply only to vanilla ones.
- Events that Forge fires while a vanilla entity ticks (`LivingUpdateEvent` and others) reach mod listeners **on a worker thread**. A listener that assumes the server thread can misbehave. There is no per-mod setting yet to prevent this.

So a mod-heavy world where the lag comes from machines or modded mobs gets **no speedup** from 2.0.0-alpha.1.

## Tested

| What | Result |
| --- | --- |
| 193 mods from a 1.16.5 modpack, Java 8, 2400 vanilla mobs, no players, one short run | Same error lines as stock Forge, no worker errors |

## Not tested

| Mod | Note |
| --- | --- |
| Create (1.16.5) | Not in the tested pack |
| Create Aeronautics | A NeoForge 1.21.1 mod. The 1.21.1 build of MultiForge only parallelizes explosions, so entity ticking is untouched there |
| Any modpack with players connected | The scripted test players disconnect from the modpack server on stock Forge too |
| Long sessions, save and restart under load | |

## Measured and rejected

- Parallel vanilla block entities (hoppers): slower than serial, so off by default.
- Splitting the per-player entity tracking sweep across threads: with 40 players, median tick time 46.4 ms off and 47.5 ms on (four runs each). Not included.

## Why 1.21.1 is not a straight port

Minecraft 1.21.1 keeps entity sections in a `LongAVLTreeSet` that is not thread safe, and its level random source throws when two threads use it. Both have to be handled before entities can tick in parallel there.
