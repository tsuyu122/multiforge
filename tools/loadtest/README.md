# Load tests

Scripts behind the measurements in [docs/BENCHMARKS.md](../../docs/BENCHMARKS.md). They are not part of the unit tests and CI does not run them: each one needs a real server folder, an accepted `eula.txt` and, mostly, many minutes.

Run them from the repository root, for example:

```bash
MULTIFORGE_TEST_DIR=/path/to/forge-server JAVA21_BIN=java python tools/loadtest/zone_bench.py --players 40 --mobs 500 --seconds 60
```

| Script | What it does | Server |
| --- | --- | --- |
| `zone_bench.py` | Stock against MultiForge, crowds of mobs, optional players | Forge 1.16.5 |
| `explore_116.py` | Players walking into new land | Forge 1.16.5 |
| `soak_116.py` | Long stress run with teleporting players | Forge 1.16.5 |
| `modpack_stress.py` | Stress run with a staged modpack | Forge 1.16.5 |
| `players_dev.py` | Zones off against on with players | 1.18.2 / 1.20.1 development server (Gradle) |
| `players_forge.py` | Stock against the release jar with players | Forge 1.18.2 / 1.20.1 |
| `players_1211.py` | Stock against MultiForge with players | NeoForge 1.21.1 |
| `soak_1211.py` | Long stress run | NeoForge 1.21.1 |
| `modpack_1211.py` | Zones off against on with a large pack | NeoForge 1.21.1 |
| `create_1211.py` | Create depots and millstones among mobs | NeoForge 1.21.1 with Create |
| `contraption_1211.py` | Create bearing contraptions among mobs | NeoForge 1.21.1 with Create |

Helpers: `ab_bench.py` (server start and RCON, and its own chunk and entity benchmark), `bots.py` (protocol 754), `bots767.py` (1.21.1), `bots_modern.py` (1.18.2 and 1.20.1).

Common environment variables: `MULTIFORGE_TEST_DIR`, `MULTIFORGE_MOD_JAR`, `JAVA21_BIN`, `SERVER_XMX`, `RCON_PORT`, `RCON_PASSWORD`. The header of each script lists its own.

The servers must run in offline mode on a machine only you can reach: the bots cannot authenticate.
