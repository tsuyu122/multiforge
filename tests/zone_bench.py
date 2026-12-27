"""A/B of stock Forge against MultiForge with crowds of vanilla mobs in four far-apart areas.

Runs alternate (stock, mod, stock, mod, ...) on a fresh copy of the same world. The number
reported is the server's own mean tick time from `forge tps`. Every run's log is scanned for
errors, and a mod run fails if it never ticked anything in parallel.

  MULTIFORGE_TEST_DIR  a Forge 1.16.5 server folder
  JAVA21_BIN           the java executable
  python tests/zone_bench.py [--runs 3] [--mobs 250] [--seconds 30]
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

CENTRES = [(-480, -480), (480, -480), (-480, 480), (480, 480)]
MOBS = ["zombie", "skeleton", "cow", "pig", "sheep", "chicken", "spider", "iron_golem"]
BAD = re.compile(r"/ERROR\]|/FATAL\]|Exception in worker|Watchdog|ConcurrentModification"
                 r"|no progress|multiple threads|Mixin apply failed", re.I)


def start(use_mod):
    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    shutil.rmtree(os.path.join(ab.TEST_DIR, "config"), ignore_errors=True)
    if use_mod:
        shutil.copy2(ab.MOD_JAR, mods)
    log = open(os.path.join(ab.TEST_DIR, "zone_%s.log" % ("mod" if use_mod else "stock")), "w")
    proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
    rc, _ = ab.wait_for_rcon(proc, timeout=240)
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


def mean_tick_ms(rc):
    out = rc.cmd("forge tps")
    found = re.findall(r"Overall\s*:\s*Mean tick time:\s*([\d.,]+)\s*ms", out)
    if not found:
        raise RuntimeError("unexpected forge tps output: " + out)
    return float(found[0].replace(",", "."))


def one_run(use_mod, args):
    ab.reset_world(os.path.join(ab.TEST_DIR, "world_clean"))
    proc, rc, log = start(use_mod)
    status, entities = "", ""
    try:
        populate(rc, args.mobs)
        time.sleep(args.warmup)
        samples = []
        for _ in range(args.seconds // 5):
            time.sleep(5)
            samples.append(mean_tick_ms(rc))
        entities = rc.cmd("forge entity list")
        if os.environ.get("ZONE_BENCH_DEBUG"):
            print(entities[:600])
        if use_mod:
            status = rc.cmd("multiforge status")
    finally:
        ab.stop_server(proc, rc)
        log.close()
    with open(log.name, errors="replace") as f:
        bad = [line.rstrip() for line in f if BAD.search(line)]
    return statistics.mean(samples), bad, status, entities


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--mobs", type=int, default=250, help="mobs per area")
    parser.add_argument("--seconds", type=int, default=30, help="measured seconds per run")
    parser.add_argument("--warmup", type=int, default=45)
    args = parser.parse_args()

    if not os.path.exists(os.path.join(ab.TEST_DIR, "world_clean")):
        ab.prepare_snapshot()
    ab.write_props()

    results = {False: [], True: []}
    failures = []
    for i in range(args.runs):
        for use_mod in (False, True):
            ms, bad, status, entities = one_run(use_mod, args)
            results[use_mod].append(ms)
            name = "multiforge" if use_mod else "stock"
            total = re.search(r"Total:\s*([\d.,]+)", entities)
            print("run %d %-10s mean tick %.2f ms | entities %s | error lines %d"
                  % (i + 1, name, ms, total.group(1) if total else "?", len(bad)), flush=True)
            for line in bad[:10]:
                print("    " + line)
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
