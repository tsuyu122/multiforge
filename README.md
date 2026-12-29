# MultiForge

Server-only Forge/NeoForge mod that spreads part of the server tick over several cores, for servers with many cores and a low clock. Clients don't need it, and it doesn't patch the server jar.

## Status

**2.0.0-alpha.2, a pre-release. Back up your world.**

The world is cut into small square zones, and zones that don't touch tick their vanilla mobs, animals, items and projectiles at the same time. Modded entities and machines stay on the server thread. Long sessions under growing load are not stable (see [Limitations](#limitations)). The last stable release is 1.10.0, which parallelizes explosions and leaves parallel entities off by default.

## Supported versions

| Minecraft | Loader | Java | Parallel explosions | Parallel entities and mob AI |
| --- | --- | --- | --- | --- |
| 1.16.5 | Forge 36.2.39+ | 8+ | yes | yes |
| 1.18.2 | Forge 40+ | 17 | yes | yes |
| 1.20.1 | Forge 47+ | 17 | yes | yes |
| 1.21.1 | NeoForge 21.1+ | 21 | yes | yes |

Source of the 1.18+ builds: [`versions/`](versions/). Downloads: [releases](https://github.com/tsuyu122/multiforge/releases).

## Results

40 connected bot players, 500 mobs on each of four platforms, about 2000 to 2500 entities. Ticks actually run per second (20 is full speed), one value per run:

| Version | Machine | Unmodified server | With MultiForge |
| --- | --- | --- | --- |
| 1.16.5 | i5-12400F | 12.8 / 12.9 / 12.5 | 20.1 / 20.0 / 20.1 |
| 1.16.5 | Xeon E5-2699 v3 | 9.3 / 9.7 / 10.3 | 18.2 / 17.1 / 17.9 |
| 1.18.2 | i5-12400F | 10.5 / 9.5 / 11.9 | 13.5 / 20.2 / 20.0 |
| 1.20.1 | i5-12400F | 8.6 / 11.0 | 20.0 / 20.1 |
| 1.21.1 | i5-12400F | 10.7 / 10.7 | 20.0 / 20.0 |
| 1.21.1 | Xeon E5-2699 v3 | 9.6 / 9.8 | 20.0 / 20.0 |

This is a favourable scene: many vanilla mobs in loaded areas, bots that only walk in circles. A world whose lag comes from machines, modded mobs, redstone or world generation gains little or nothing. All runs, including the unfavourable ones, are in [docs/BENCHMARKS.md](docs/BENCHMARKS.md).

## Install

Put the jar for your version (`multiforge-<minecraft version>-<mod version>.jar`) into the server's `mods/` folder.

The 1.18.2, 1.20.1 and 1.21.1 builds need no extra flags. For 1.16.5:

**Java 8:** no extra flags.

```bash
java -Xms4G -Xmx8G -XX:+UseG1GC -jar forge-1.16.5-36.2.39.jar nogui
```

**Java 11 / 17** (Forge 1.16.5 needs the module flags):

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

**Java 21:** replace `-XX:+UseG1GC` with `-XX:+UseZGC -XX:+ZGenerational --enable-preview --enable-native-access=ALL-UNNAMED` if you want ZGC. On Linux x86_64 the native AVX2 library then loads too, but only `/multiforge bench` uses it.

On Java 21, the Mixin 0.8.4 / ASM 9.0 bundled with Forge 1.16.5 logs `Error loading class: java/lang/AutoCloseable` (class version 65). It is harmless there and does not appear on Java 11 or 17. The native `.so` is Linux x86_64 only; other platforms use the Java backend.

**Pterodactyl:** import [`deploy/pterodactyl/egg-multiforge-1.16.5.json`](deploy/pterodactyl/egg-multiforge-1.16.5.json) or follow [`deploy/pterodactyl/README.md`](deploy/pterodactyl/README.md).

## Configuration and commands

### 1.16.5

`config/multiforge.toml` is created on first start. A file left by 1.x keeps its old values, including `regionParallelEntities = false`; delete it to get the new defaults.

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

Commands: `/multiforge status` (backend, TPS, MSPT, counters), `regions` (zones of the last tick), `reload`, `config`, `enable`, `disable`, `reset`, `bench 256`.

### 1.18.2, 1.20.1 and 1.21.1

Settings are in `config/multiforge.properties`; `parallelEntities=false` turns the zones off.

Commands: `/multiforge status`, `config` (settings in effect), `reload`, `enable`, `disable`, `reset`, `bench [radius]`.

## What runs in parallel

| | |
| --- | --- |
| Vanilla mobs, animals, mob AI, items, XP, arrows, TNT | parallel |
| Explosions | parallel (raymarch and exposure) |
| Hoppers, furnaces and other vanilla block entities | 1.16.5 only, **off by default**: slower than serial in our hopper test |
| Modded entities and machines | server thread, as on stock Forge |
| Vanilla entities touching a mod's block | server thread |
| Players, vehicles, villagers, bosses | server thread |
| Redstone, fluids, scheduled and random ticks | server thread |
| Entity tracking, world generation, saving | server thread / vanilla |

### Mods

A mod's own entities and machines are not moved off the server thread, so they behave as on stock Forge and get no speedup. A vanilla entity whose box touches or is about to touch a mod's block also stays on the server thread, because that block's code runs inside the entity's tick. Mods can still react to events fired while vanilla mobs tick on a worker thread, and not every mod is written for that. Details of what was tested are in [COMPATIBILITY.md](COMPATIBILITY.md).

With **Create Aeronautics / Sable** or **Valkyrien Skies** installed, MultiForge turns itself off and `/multiforge enable` is refused: their entity collision is not safe in parallel (with Sable the server hung).

### How it works

- **Zones (`ZoneGrid`):** squares of `zoneChunks` (3) chunks, coloured in a 2x2 pattern. One colour ticks at a time, so two zones running together are never neighbours.
- **One lock for shared state (`ZoneGuard`):** block changes, adding and removing entities and scheduled ticks take a single world lock. Work that must run on the server thread (loading a chunk, changing dimension) is handed to it while the workers are parked.
- **Only when it pays (`CostEstimate`):** work is split only when its measured cost is above `minParallelMillis`.
- **Entity tracking:** a player's view of the entities is redone after moving a few blocks instead of on every movement packet; `trackingStepBlocks=0` restores vanilla behaviour.

## Limitations

- **The server can be stopped by the watchdog.** With 40 players and mobs summoned faster than they die, MultiForge was stopped after about 15 minutes on 1.16.5 (two runs) while unmodified Forge kept running at about 5 TPS; the 1.21.1 build was stopped after about 23 minutes. The faster server spawns and collects more entities. ([details](docs/BENCHMARKS.md#long-stress-runs-multiforge-was-stopped-by-the-watchdog))
- **Exploration can stay below 20 TPS.** With 40 players walking into new land on the i5, MultiForge ran at 16.5 and 15.5 TPS. World generation and saving are not parallelized. ([details](docs/BENCHMARKS.md#players-walking-into-new-land))
- At 20 players no real gain was measured in a one-hour run: 19.6 TPS unmodified, 19.8 with MultiForge (a run made with older bots).
- Mods' entities, machines and event handlers are not parallelized and may not expect worker threads.
- Not tested: Create pistons, gantries, elevators and trains, Create on 1.16.5, long sessions, saving and restarting under load.

## Development

The 1.16.5 build needs Linux x86_64, `gcc` with OpenMP, JDK 21 and `curl`. No Mojang or Forge binaries are stored in this repo.

```bash
bash scripts/bootstrap_forge.sh   # downloads Forge 1.16.5-36.2.39 libs to .forge-cache/
bash build.sh                     # builds native .so + dist/multiforge-1.16.5-<VERSION>.jar
bash tests/run_unit_tests.sh      # core unit tests, Java and Panama AVX2 backends
bash tests/run_mixin_audit.sh     # applies the mixins through Forge's class loader
```

The other versions are Gradle projects: `cd versions/1.20.1 && ./gradlew build runGameTestServer`.

Layout: `src/main/java` (core and 1.16.5, Java 8+), `src/main/java21` (Panama FFM), `native/` (C/OpenMP), `versions/` (1.18+), `scripts/`, `tests/`, [`tools/loadtest/`](tools/loadtest/), `benchmarks/`, `deploy/` (`systemd` template and `rcon.py`).

See [CHANGELOG.md](CHANGELOG.md), [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE)
