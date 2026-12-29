"""A/B of stock Forge against MultiForge with crowds of vanilla mobs in four far-apart areas.

Runs alternate (stock, mod, stock, mod, ...) on a fresh copy of the same world. The number
reported is the server's own mean tick time from `forge tps`. Every run's log is scanned for
errors, and a mod run fails if it never ticked anything in parallel.

With --machines N each area also gets N columns of chest, two hoppers and chest, moving 64
items each. At the end of a run every item is counted; one lost or duplicated item fails it.

  MULTIFORGE_TEST_DIR  a Forge 1.16.5 server folder
  JAVA21_BIN           the java executable
  JAVA8_BIN            run the server on this Java 8 instead
  REUSE_WORLD          keep the existing world_clean instead of generating it again
  MODPACK_MODS         optional folder of mods installed on both sides
  python tools/loadtest/zone_bench.py [--runs 3] [--mobs 250] [--seconds 30]
"""
import argparse
import os
import re
import shutil
import statistics
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import bots  # noqa: E402

if os.environ.get("JAVA8_BIN"):
    # Most 1.16.5 modpacks only start on Java 8, which takes none of the Java 21 flags.
    ab.JAVA_CMD[:] = [os.environ["JAVA8_BIN"], "-Xms2G", "-Xmx" + os.environ.get("SERVER_XMX", "6G"),
                      "-jar", "forge-1.16.5-36.2.39.jar", "nogui"]

CENTRES = [(-480, -480), (480, -480), (-480, 480), (480, 480)]
MOBS = ["zombie", "skeleton", "cow", "pig", "sheep", "chicken", "spider", "iron_golem"]
BAD = re.compile(r"/ERROR\]|/FATAL\]|Exception in worker|Watchdog|ConcurrentModification"
                 r"|no progress|multiple threads|Mixin apply failed", re.I)


def start(use_mod):
    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    pack = os.environ.get("MODPACK_MODS")
    if pack:
        # Both sides of the A/B get the same mods.
        shutil.copytree(pack, mods)
    else:
        os.makedirs(mods)
    shutil.rmtree(os.path.join(ab.TEST_DIR, "config"), ignore_errors=True)
    if use_mod:
        shutil.copy2(ab.MOD_JAR, mods)
    log = open(os.path.join(ab.TEST_DIR, "zone_%s.log" % ("mod" if use_mod else "stock")), "w")
    proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
    rc, _ = ab.wait_for_rcon(proc, timeout=600)
    return proc, rc, log


def populate(rc, per_area):
    for rule in ("doMobSpawning false", "doWeatherCycle false", "doDaylightCycle false",
                 "mobGriefing true", "maxEntityCramming 0"):
        rc.cmd("gamerule " + rule)
    rc.cmd("difficulty normal")
    rc.cmd("time set midnight")
    for x, z in CENTRES:
        rc.cmd("forceload add %d %d %d %d" % (x - 64, z - 64, x + 63, z + 63))
    time.sleep(5)
    for x, z in CENTRES:
        # A flat walled platform, so every run walks and path-finds over identical ground.
        rc.cmd("fill %d 150 %d %d 150 %d minecraft:stone" % (x - 48, z - 48, x + 47, z + 47))
        rc.cmd("fill %d 151 %d %d 153 %d minecraft:glass outline" % (x - 48, z - 48, x + 47, z + 47))
        rc.cmd("fill %d 151 %d %d 153 %d minecraft:air" % (x - 47, z - 47, x + 46, z + 46))
        for i in range(per_area):
            rc.cmd("summon minecraft:%s %d 151 %d {PersistenceRequired:1b}"
                   % (MOBS[i % len(MOBS)], x - 40 + (i % 20) * 4, z - 40 + (i // 20) % 20 * 4))


def columns(per_area):
    for x, z in CENTRES:
        for i in range(per_area):
            yield x - 46 + (i % 31) * 3, z - 46 + (i // 31) * 3


def build_machines(rc, per_area):
    for x, z in columns(per_area):
        rc.cmd("setblock %d 170 %d minecraft:chest" % (x, z))
        rc.cmd("setblock %d 171 %d minecraft:hopper" % (x, z))
        rc.cmd("setblock %d 172 %d minecraft:hopper" % (x, z))
        rc.cmd('setblock %d 173 %d minecraft:chest{Items:[{Slot:0b,id:"minecraft:cobblestone",Count:64b}]}'
               % (x, z))


def count_items(rc, per_area):
    total = 0
    for x, z in columns(per_area):
        # Top to bottom is the way items travel, so an item moving meanwhile is not counted twice.
        for y in (173, 172, 171, 170):
            out = rc.cmd("data get block %d %d %d Items" % (x, y, z))
            if "block data" not in out:
                raise RuntimeError("cannot read container: " + out)
            total += sum(int(n) for n in re.findall(r"Count: (\d+)b", out))
    return total


def join_players(rc, count):
    """Spreads the players over the four platforms, where mobs can reach and attack them."""
    players = bots.join(count, forge=bool(os.environ.get("MODPACK_MODS")))
    for i, bot in enumerate(players):
        x, z = CENTRES[i % len(CENTRES)]
        rc.cmd("gamemode survival " + bot.name_)
        rc.cmd("effect give %s minecraft:resistance 100000 4 true" % bot.name_)
        rc.cmd("tp %s %d 151 %d" % (bot.name_, x - 30 + (i // 4) % 7 * 9, z - 30 + (i // 28) * 9))
    if players:
        time.sleep(10)
    return players


def mean_tick_ms(rc):
    out = rc.cmd("forge tps")
    found = re.findall(r"Overall\s*:\s*Mean tick time:\s*([\d.,]+)\s*ms", out)
    if not found:
        raise RuntimeError("unexpected forge tps output: " + out)
    return float(found[0].replace(",", "."))


def game_time(rc):
    return int(re.search(r"(\d+)", rc.cmd("time query gametime")).group(1))


def one_run(use_mod, args):
    ab.reset_world(os.path.join(ab.TEST_DIR, "world_clean"))
    proc, rc, log = start(use_mod)
    status, entities, items = "", "", None
    try:
        populate(rc, args.mobs)
        build_machines(rc, args.machines)
        players = join_players(rc, args.players)
        time.sleep(args.warmup)
        samples = []
        # Ticks per second of wall clock: packet handling runs between ticks, outside "mean tick time".
        began, first = time.time(), game_time(rc)
        for _ in range(args.seconds // 5):
            time.sleep(5)
            samples.append(mean_tick_ms(rc))
        print("    real TPS %.2f" % ((game_time(rc) - first) / (time.time() - began)), flush=True)
        entities = rc.cmd("forge entity list")
        if os.environ.get("ZONE_BENCH_DEBUG"):
            print(entities[:600])
        if use_mod:
            status = rc.cmd("multiforge status")
        for bot in players:
            if bot.error:
                raise RuntimeError("%s dropped: %s" % (bot.name_, bot.error))
        if players:
            listed = rc.cmd("list")
            print("    players: %s | deaths %d" % (listed.split(":")[0].strip(), sum(b.deaths for b in players)))
            for bot in players:
                bot.stop()
        if args.machines:
            # Freeze the hoppers so that the count is a snapshot.
            for x, z in columns(args.machines):
                for y in (171, 172):
                    rc.cmd("data merge block %d %d %d {TransferCooldown:100000}" % (x, y, z))
            items = count_items(rc, args.machines)
    finally:
        ab.stop_server(proc, rc)
        log.close()
    with open(log.name, errors="replace") as f:
        bad = [line.rstrip() for line in f if BAD.search(line)]
    return statistics.mean(samples), bad, status, entities, items


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--mobs", type=int, default=250, help="mobs per area")
    parser.add_argument("--machines", type=int, default=0, help="hopper columns per area")
    parser.add_argument("--players", type=int, default=0, help="bot players spread over the areas")
    parser.add_argument("--seconds", type=int, default=30, help="measured seconds per run")
    parser.add_argument("--warmup", type=int, default=45)
    args = parser.parse_args()

    if not os.path.exists(os.path.join(ab.TEST_DIR, "world_clean")):
        if not (os.environ.get("REUSE_WORLD") and os.path.isdir(os.path.join(ab.TEST_DIR, "world_clean"))):
            ab.prepare_snapshot()
    ab.write_props()

    results = {False: [], True: []}
    failures = []
    for i in range(args.runs):
        for use_mod in (False, True):
            ms, bad, status, entities, items = one_run(use_mod, args)
            results[use_mod].append(ms)
            name = "multiforge" if use_mod else "stock"
            total = re.search(r"Total:\s*([\d.,]+)", entities)
            print("run %d %-10s mean tick %.2f ms | entities %s | error lines %d"
                  % (i + 1, name, ms, total.group(1) if total else "?", len(bad)), flush=True)
            for line in bad[:10]:
                print("    " + line)
            if args.machines:
                expected = 64 * args.machines * len(CENTRES)
                print("    items in containers: %d of %d" % (items, expected))
                if items != expected:
                    failures.append("run %d %s: %d items instead of %d" % (i + 1, name, items, expected))
            if use_mod:
                print("    " + status.strip(), flush=True)
                if "ParallelEntities=0 " in status:
                    failures.append("run %d never ticked in parallel" % (i + 1))
                if bad:
                    failures.append("run %d logged errors" % (i + 1))

    stock = statistics.median(results[False])
    mod = statistics.median(results[True])
    print("MEDIAN stock %.2f ms | multiforge %.2f ms | speedup %.2fx" % (stock, mod, stock / mod))
    if failures:
        sys.exit("FAILED: " + "; ".join(failures))


if __name__ == "__main__":
    main()
