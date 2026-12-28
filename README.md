# MultiForge

Server-only Forge/NeoForge mod for servers with many cores and a low clock. Clients don't need it, and it doesn't patch the server jar.

**2.0.0-alpha:** the world is cut into small square zones, and zones that don't touch tick their vanilla mobs, animals, items and projectiles at the same time. It is an alpha: back up your world.

## Supported versions

| Minecraft | Loader | Java | Parallel explosions | Parallel entities and mob AI | Release |
| --- | --- | --- | --- | --- | --- |
| 1.16.5 | Forge 36.2.39+ | 8+ | yes | yes | [2.0.0-alpha.1](https://github.com/tsuyu122/multiforge/releases/tag/v2.0.0-alpha.1) (pre-release) |
| 1.18.2 | Forge 40+ | 17 | yes | yes | [2.0.0-alpha.1](https://github.com/tsuyu122/multiforge/releases/tag/v2.0.0-alpha.1) (pre-release) |
| 1.20.1 | Forge 47+ | 17 | yes | yes | [2.0.0-alpha.1](https://github.com/tsuyu122/multiforge/releases/tag/v2.0.0-alpha.1) (pre-release) |
| 1.21.1 | NeoForge 21.1+ | 21 | yes | yes | [2.0.0-alpha.1](https://github.com/tsuyu122/multiforge/releases/tag/v2.0.0-alpha.1) (pre-release) |

Source of the 1.18+ builds: [`versions/`](versions/).

### 1.18.2, 1.20.1 and 1.21.1

Vanilla mobs, animals, items and projectiles tick in parallel zones. Settings are in `config/multiforge.properties`; `parallelEntities=false` turns it off.

Measured on each loader's game test server (i5-12400F, 12 threads), mobs on four platforms, **no players**, zones switched on and off in alternating windows of the same world. Median tick time, about 2100 to 2400 entities:

| Version | Zones off | Zones on | |
| --- | --- | --- | --- |
| 1.18.2 (two runs) | 24.8 / 23.0 ms | 13.2 / 13.2 ms | 1.7x to 1.9x |
| 1.20.1 (two runs) | 25.4 / 29.3 ms | 11.7 / 13.4 ms | 2.2x |
| 1.21.1 (two runs) | 21.9 / 20.7 ms | 10.1 / 9.8 ms | 2.1x to 2.2x |

These include the check that keeps entities touching a mod's blocks on the server thread (see [Mods](#mods)). Before it, the zones-on times were 11.8 to 12.0 ms (1.18.2), 11.0 to 11.8 ms (1.20.1) and 9.3 ms (1.21.1).

With the zone mixins removed entirely the same scene measured 26.6 ms (1.18.2), 27.9 ms (1.20.1), and 24.6 and 20.3 ms (1.21.1), so the "off" column is a fair stand-in for the unmodified game. On 1.21.1, about 420 entities went from 5.0 to 2.6 ms and about 3800 from 41.6 to 16.7 ms.

Reproduce with `gradlew runGameTestServer -Pload=500` in [`versions/<version>`](versions/) (`-Pload` is mobs per platform; delete `run/world` between runs).

#### With 40 connected players

Bot players spread over the four mob platforms, each build against the unmodified server, two alternating runs each on fresh or identical worlds (i5-12400F). Mean tick time:

| Version | Unmodified | MultiForge | | Entities |
| --- | --- | --- | --- | --- |
| 1.16.5 | 64.8 ms | 45.1 ms | 1.44x | ~2650 |
| 1.21.1 | 55.0 ms | 37.4 ms | 1.47x | ~2200 |

No player dropped and nothing was logged as an error. The gain is smaller than without players because sending the world to them still happens on one thread. Each run measures under a minute. Reproduce with [`tests/players_1211.py`](tests/players_1211.py) and [`tests/zone_bench.py`](tests/zone_bench.py).

On 1.18.2 and 1.20.1 the same 40-player scene ran on each development server, with the zones switched off and on in the same world (median of four windows each, [`tests/players_dev.py`](tests/players_dev.py)). These compare the two modes, not a release install:

| Version | Zones off | Zones on | | Entities |
| --- | --- | --- | --- | --- |
| 1.18.2 | 47.8 ms | 34.3 ms | 1.40x | ~2000 |
| 1.20.1 | 52.3 ms | 35.7 ms | 1.46x | ~2150 |

No player dropped and nothing was logged as an error.

The 40-player numbers above were measured before the mod-block check, and have not been repeated with it on 1.18.2, 1.20.1 and 1.21.1.

#### On a many-core, low-clock server (Xeon E5-2699 v3)

The hardware this mod is meant for: 36 threads, in a Linux container limited to 34 cores and 11 GB, the Minecraft server that normally runs on the machine stopped. Same scene as below (40 bot players, 500 mobs on each of four platforms, 2000 to 2400 entities), bots on the same machine, unmodified server against the jar, alternating runs:

| Version | Unmodified, real TPS | MultiForge, real TPS | Mean tick time |
| --- | --- | --- | --- |
| 1.16.5 (three runs) | 9.3 / 9.7 / 10.3 | 18.2 / 17.1 / 17.9 | 79.1 → 51.1 ms (1.55x) |
| 1.21.1 (two runs) | 9.6 / 9.8 | 20.0 / 20.0 | 56.6 → 37.3 ms (1.52x) |

No player dropped and nothing was logged as an error. On this CPU the 1.16.5 build does **not** quite reach 20 TPS in this scene.

#### Players walking into new land

**Correction (2026-12-28).** The bots used for the earlier exploration runs, here and in "Players exploring new land" below, walked into terrain they had not yet received. A real client waits for it; the bots did not, so the server had to generate it on the spot inside the tick. Those figures overstate the load and should not be read as player behaviour. The bots now wait like a client ([`tests/bots.py`](tests/bots.py)).

With the corrected bots, 40 players, 1.16.5, i5-12400F, six minutes of measurement per run, two alternating runs each:

| Run | Unmodified Forge | MultiForge |
| --- | --- | --- |
| 1 | stopped by the watchdog about 80 s after the first player joined | 16.5 TPS, 558 blocks walked, 6479 chunks saved |
| 2 | 12.0 TPS, 421 blocks walked, 4523 chunks saved | 15.5 TPS, 497 blocks walked, 5476 chunks saved |

MultiForge did better in both pairs, but **40 players exploring at once is still below 20 TPS** on this CPU.

The same test on a Xeon E5-2699 v3 (34 threads available, Linux container), two alternating runs each:

| Run | Unmodified Forge | MultiForge |
| --- | --- | --- |
| 1 | 15.6 TPS, 496 blocks walked, 5566 chunks saved | 19.6 TPS, 906 blocks walked, 12043 chunks saved |
| 2 | 16.0 TPS, 493 blocks walked, 5484 chunks saved | 19.5 TPS, 933 blocks walked, 12326 chunks saved |

So on the Xeon the server with MultiForge stayed close to 20 TPS while players walked almost twice as far into twice as much new terrain. No player dropped and nothing was logged as an error.

The teleporting stress scene described further down (1.16.5, natural spawning off) was too much for this CPU with or without the mod: **both** servers were stopped by the watchdog, MultiForge after about 11 minutes and the unmodified server after about 13 (one run each). At minute 10 MultiForge had averaged 5.7 TPS and the unmodified server 5.1. In that scene players are teleported into new land every few seconds, and most of that work is not parallelized.

#### Released jars on a normal Forge server (1.18.2, 1.20.1)

Forge installer server (1.18.2-40.3.0, 1.20.1-47.4.0), 40 bot players and 500 mobs on each of four platforms, unmodified against the release jar, fresh world each run, i5-12400F ([`tests/players_forge.py`](tests/players_forge.py)):

| Version | Unmodified, real TPS | MultiForge, real TPS |
| --- | --- | --- |
| 1.20.1 (two runs) | 8.6 / 11.0 | 20.0 / 20.1 |
| 1.18.2 (three runs) | 10.5 / 9.5 / 11.9 | 13.5 / 20.2 / 20.0 |

No player dropped and nothing was logged as an error. The first 1.18.2 run with MultiForge was much slower than the others (73 ms per tick against 41 to 44 ms in three later runs) and the cause was not found. The PC was also in normal use, which moves these figures.

#### Real TPS with 40 players (1.16.5)

Ticks actually run per second of wall clock, current 1.16.5 jar, 40 bot players and 500 mobs on each of four platforms, about 2300 to 2500 entities, three alternating runs of 60 seconds each (i5-12400F):

| Server | Real TPS | Mean tick time |
| --- | --- | --- |
| Unmodified Forge | 12.8 / 12.9 / 12.5 | 60.7 / 61.7 / 62.3 ms |
| MultiForge | 20.1 / 20.0 / 20.1 | 44.7 / 46.2 / 45.3 ms |

So in this scene the unmodified server cannot keep 20 TPS and MultiForge does. With 250 mobs per platform both stay at about 20 TPS. Reproduce with `python tests/zone_bench.py --players 40 --mobs 500 --seconds 60`. The bots walk in circles; they do not explore, mine or build.

#### Real TPS with 40 players (1.18.2, 1.20.1, 1.21.1)

The same scene with 500 mobs per platform and about 2200 to 2350 entities:

| Version | Compared | Real TPS without | Real TPS with |
| --- | --- | --- | --- |
| 1.21.1 | unmodified NeoForge server against the jar, two runs each | 10.7 / 10.7 | 20.0 / 20.0 |
| 1.18.2 | development server, zones off against on, medians of four windows | 12.7 | 20.0 |
| 1.20.1 | development server, zones off against on, medians of four windows | 9.6 | 20.0 |

No player dropped and there were no worker errors. In one unmodified run one connection logged a network error. The 1.18.2 and 1.20.1 rows compare the two modes of the development server, not a release install. Reproduce with [`tests/players_1211.py`](tests/players_1211.py) and [`tests/players_dev.py`](tests/players_dev.py).

#### Players exploring new land (1.16.5)

*Measured with the earlier bots, which did not wait for terrain (see the correction above).*

Creative bots starting on a ring and flying outwards at walking speed for three minutes, about 720 blocks each, so the server keeps generating, saving and spawning; no commands during the measurement. Two alternating runs each (i5-12400F):

| Players | Unmodified Forge, real TPS | MultiForge, real TPS | Chunks saved, unmodified / MultiForge |
| --- | --- | --- | --- |
| 10 | 20.0 / 20.0 | 20.0 / 20.0 | not counted |
| 20 | 19.9 / 19.5 | 20.0 / 20.0 | 6681, 6618 / 9008, 8956 |
| 40 | 13.7 / 13.2 | 19.6 / 19.5 | 8844, 8834 / 8638, 8665 |

With 20 players the server with MultiForge generated about a third more terrain over the same paths, and so ends with more animals and mobs. In an earlier attempt at 40 players the unmodified server was stopped by the watchdog; it was not in the two runs above. Reproduce with [`tests/explore_116.py`](tests/explore_116.py).

One run of one hour each with 20 players: unmodified Forge 19.6 TPS, MultiForge 19.8 TPS, so **no real gain** at this load. Neither logged an error or dropped a player.

#### Long stress runs: MultiForge was stopped by the watchdog

The teleporting scene described below was also run for longer. Mobs are summoned faster than they die, so it gets heavier until a server gives up.

| 1.16.5, 40 players, natural spawning on | Result |
| --- | --- |
| MultiForge | **stopped by the watchdog** after about 15 minutes (two runs) |
| Unmodified Forge | still running at 20 and 30 minutes (two runs), about 5 TPS |

The 1.21.1 build was also stopped, after about 23 minutes; unmodified 1.21.1 was not run for comparison.

What the 1.16.5 runs showed: natural spawning runs per tick, so the faster server collected more entities (6800 against 5400 at minute 15). Minecraft 1.16.5 counts accumulated lag towards its 60-second watchdog, and ticks that average more than about 250 ms reach it, although the message says a single tick took 60 seconds. With natural spawning off, so both get the same entities, eight-minute runs gave 8.1 TPS unmodified and 11.3 and 11.3 with MultiForge. That explains the difference in load; it does not make the crash acceptable.

With natural spawning off, one 30-minute run each on the i5: the **unmodified** server was stopped by the watchdog after about 27 minutes, at roughly 5.3 TPS; MultiForge completed the 30 minutes at 7.5 TPS, with more entities by the end (5500; summoning is slower on a slower server). Neither was playable.

#### Stress runs, and where it helps little

#### Stress runs, and where it helps little

Forty bot players that keep teleporting between mob arenas, never-generated land and the Nether, with TNT, villagers and mass mob deaths. On 1.16.5 and 1.21.1, eight minutes each ended with no dropped player, no logged error and no crash ([`tests/soak_116.py`](tests/soak_116.py), [`tests/soak_1211.py`](tests/soak_1211.py)). Eight minutes is not proof of long-term stability.

This scene teleports players into new land every few seconds, far harsher than travelling. In it both servers stay far below 20 TPS. Ticks actually run per second of wall clock on 1.16.5 (four-minute runs, i5-12400F):

| Server | Real TPS | Runs |
| --- | --- | --- |
| Unmodified Forge | 4.9 | 1 |
| MultiForge without the tracking change below | 5.8 | 1 |
| MultiForge | 6.4 and 6.6 | 2 |

So about 1.3x, and not playable either way: most of the work here is not parallelized. A recording of the server thread's waits showed that much of the time goes into chunks loaded synchronously for the test's own `/tp` and `/forceload` commands into new land, far more than players travelling would ask for. (These runs predate the two changes below.)

Two changes came out of that profile:

- **Scheduled ticks by chunk (1.16.5).** Saving or unloading a chunk walked every pending tick of the world; in the profile this was about 16% of the server thread's samples. The pending ticks are now also filed by chunk, and those samples are gone. Real TPS in this scene did **not** measurably change (5.4 / 5.4 off, 5.6 / 5.3 on). `-Dmultiforge.tickIndex.verify=true` compares every answer with the original walk; a test run had no mismatch.
- The mod-block check no longer makes the server thread wait for a chunk.

#### Entity tracking when players move

The game rechecks every entity in the world for each movement packet of each player. A profile of the scene above had this at 24% of the server thread. MultiForge redoes it only after the player has moved 4 blocks, changed chunk or sent 20 packets, which brought it to 6.5%. Entities that move are still updated every tick. An entity standing still at the edge of the tracking range can appear a few blocks later than in vanilla; `trackingStepBlocks=0` restores vanilla behaviour.

The tables above and below are **tick times**. They leave out player packet handling, which runs between ticks, so real TPS under load is lower than the tick time suggests.

#### With a 470-mod pack

The 1.21.1 jar on a normal NeoForge server with All The Mods 10 (470 mods, Create 6.0.10 among them), about 2000 vanilla mobs, no players, zones switched off and on in the same world:

| Run | Zones off | Zones on | |
| --- | --- | --- | --- |
| 1 (first alpha.1 jar) | 90.1 ms | 42.8 ms | 2.11x |
| 2 | 78.3 ms | 33.1 ms | 2.36x |
| 3 (current jar) | 72.2 ms | 32.7 ms | 2.21x |

No zone worker errors. The mods' own machines were not running, so this says nothing about speeding them up. Reproduce with [`tests/modpack_1211.py`](tests/modpack_1211.py).

With Create's depots and millstones on that server, 4800 wheat dropped on 400 depots came out as 396 on the depots and 4404 lying around: 4800 in total, none lost or duplicated, and no Create block code was sampled on a worker thread ([`tests/create_1211.py`](tests/create_1211.py)). With the mod-block check the same scene measured 74.4 ms off and 36.1 ms on (2.06x).

On the same server, 100 Create mechanical bearings turned slime-and-plank contraptions among the mobs for 90 seconds and again after a restart: all 100 stayed assembled, with no worker errors and no crash reports ([`tests/contraption_1211.py`](tests/contraption_1211.py)). Zone workers were running; the only Create code sampled on them was from its handlers for events on vanilla mobs (diving boots, cardboard armour, extendo grip).

**Not tested:** the 1.18.2 and 1.20.1 jars outside the development environment, Create pistons, gantries, elevators and trains, Create Aeronautics, long sessions. Back up your world.

The rest of this page describes the **1.16.5** build.

License: [MIT](LICENSE)

## Benchmarks

2.0.0-alpha.1 against stock Forge `36.2.39` on a Core i5-12400F (12 threads), Windows 11, Java 21, three runs of each, alternating. 20 scripted players and about 2800 entities in four areas. Median of the mean tick time:

| Scene | Stock Forge | MultiForge | |
| --- | --- | --- | --- |
| 600 mobs per area, 20 players | 64.0 ms | 41.4 ms | 1.55x |
| 25 mobs per area, no players | 14.3 ms | 9.9 ms | 1.44x |

In the first scene stock Forge is below 20 TPS and MultiForge holds it. The third run of that scene was slow on both sides (94.4 and 64.5 ms), so expect noise between runs.

With 193 mods from a 1.16.5 modpack (Java 8), one run with 2400 vanilla mobs and no players: 66.4 ms stock, 41.4 ms with the mod (measured with the previous build of the same engine).

The scenes are in [`tests/zone_bench.py`](tests/zone_bench.py). "Players" are scripted bots that join and walk in circles; they do not mine, fight or build.

## What runs in parallel, and what does not

| | |
| --- | --- |
| Vanilla mobs, animals, mob AI, items, XP, arrows, TNT | parallel |
| Explosions | parallel (raymarch and exposure) |
| Hoppers, furnaces and other vanilla block entities | implemented, **off by default**: it was slower than serial in our hopper test |
| Modded entities and machines | server thread, as on stock Forge |
| Vanilla entities touching a mod's block | server thread |
| Players, vehicles, villagers, bosses | server thread |
| Redstone, fluids, scheduled and random ticks | server thread |
| Entity tracking, world generation, saving | server thread / vanilla |

### Mods

A mod's own entities and machines are not moved off the server thread, so they behave as on stock Forge and get no speedup yet. A vanilla entity whose box touches or is about to touch a mod's block also stays on the server thread, because that block's code runs inside the entity's tick. Mods can still react to events fired while vanilla mobs tick on a worker thread, and not every mod is written for that. A 193-mod 1.16.5 pack ran with the same error lines as stock Forge and no worker errors, in a short test without players. **Create was not in that pack and has not been tested. Create Aeronautics (NeoForge 1.21.1) has not been tested either.** Details in [COMPATIBILITY.md](COMPATIBILITY.md).

## How it works

- **Zones (`ZoneGrid`):** squares of `zoneChunks` (3) chunks, coloured in a 2x2 pattern. One colour ticks at a time, so two zones running together are never neighbours.
- **One lock for shared state (`ZoneGuard`):** block changes, adding and removing entities and scheduled ticks take a single world lock. Work that must run on the server thread (loading a chunk, changing dimension) is handed to it while the workers are parked.
- **Only when it pays (`CostEstimate`):** work is split only when its measured cost is above `minParallelMillis`.
- **Explosions, chunk fast path, background threads:** as in 1.10.0.

## Physics mods

With **Create Aeronautics / Sable** or **Valkyrien Skies** installed MultiForge turns itself off and `/multiforge enable` is refused: their entity collision is not safe in parallel (with Sable the server hung). The server then runs as if the mod were not there.

## Install

Put `multiforge-1.16.5-2.0.0-alpha.1.jar` into your Forge `1.16.5` (`36.2.39+`) server's `mods/` folder.

**Java 8:** no extra flags.
```bash
java -Xms4G -Xmx8G -XX:+UseG1GC -jar forge-1.16.5-36.2.39.jar nogui
```

**Java 11 / 17 (G1GC, `Java-Parallel-CPU`):**
```bash
java -Xms4G -Xmx8G -XX:+UseG1GC \
  --add-opens=java.base/java.lang=ALL-UNNAMED \
  --add-opens=java.base/java.util=ALL-UNNAMED \
  --add-opens=java.base/java.util.jar=ALL-UNNAMED \
  --add-opens=java.base/java.util.concurrent=ALL-UNNAMED \
  --add-opens=java.base/java.security=ALL-UNNAMED \
  --add-opens=java.base/java.lang.invoke=ALL-UNNAMED \
  --add-opens=java.base/java.nio=ALL-UNNAMED \
  --add-opens=java.base/java.io=ALL-UNNAMED \
  --add-opens=java.base/java.net=ALL-UNNAMED \
  --add-opens=java.base/sun.nio.ch=ALL-UNNAMED \
  --add-opens=java.base/java.lang.reflect=ALL-UNNAMED \
  --add-exports=java.base/sun.security.util=ALL-UNNAMED \
  -jar forge-1.16.5-36.2.39.jar nogui
```

**Java 21 on Linux x86_64 (ZGC; the native AVX2 library loads too, but only `/multiforge bench` uses it):** add `-XX:+UseZGC -XX:+ZGenerational --enable-preview --enable-native-access=ALL-UNNAMED` (replacing `-XX:+UseG1GC`).

**Pterodactyl:** import [`deploy/pterodactyl/egg-multiforge-1.16.5.json`](deploy/pterodactyl/egg-multiforge-1.16.5.json) or follow [`deploy/pterodactyl/README.md`](deploy/pterodactyl/README.md).

## Config & commands

Config is generated at `config/multiforge.toml` on first start. A file left by 1.x keeps its old values, including `regionParallelEntities = false`; delete it to get the new defaults.

```toml
[entities]
regionParallelEntities = true
parallelMobTicking = true
entityParallelThreshold = 64

[zones]
zoneThreads = 0        # 0 = cores - 1
zoneChunks = 3
minParallelMillis = 2.0

[blockEntities]
parallelBlockEntities = false
blockEntityParallelThreshold = 64
```

Commands:
- `/multiforge status`: backend, TPS, MSPT, counters
- `/multiforge regions`: zones of the last tick
- `/multiforge reload`, `config`, `enable`, `disable`, `reset`, `bench 256`

## Notes

- On Java 21, Mixin `0.8.4` / ASM `9.0` (bundled with Forge 1.16.5) logs `Error loading class: java/lang/AutoCloseable` (class version 65). It's harmless on Java 21 and doesn't show up on Java 11/17.
- The native `.so` is Linux x86_64 only; other platforms fall back to `Java-Parallel-CPU` automatically.

## Build

Requires Linux x86_64, `gcc` with OpenMP, JDK 21, and `curl`. No Mojang or Forge binaries are stored in this repo.

```bash
bash scripts/bootstrap_forge.sh   # downloads Forge 1.16.5-36.2.39 libs to .forge-cache/
bash build.sh                     # builds native .so + dist/multiforge-1.16.5-<VERSION>.jar
bash tests/run_unit_tests.sh      # tests both Java and Panama AVX2 backends
```

Layout: `src/main/java` (Java 8+), `src/main/java21` (Panama FFM), `native/` (C/OpenMP), `scripts/` (bootstrap), `tests/` (unit, A/B, modpack stress), `benchmarks/`, `deploy/` (`systemd` template + `rcon.py`).

See [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md), and [SECURITY.md](SECURITY.md).
