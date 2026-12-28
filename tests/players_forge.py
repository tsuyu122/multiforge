"""Connected players on a normal Forge 1.18.2 or 1.20.1 server: stock against the released jar.

Alternating runs, fresh world each. The server folder holds what the Forge installer produced.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN

usage: python players_forge.py 1.20.1 47.4.0 [--players 40] [--mobs 500] [--runs 2]
"""
import argparse
import os
import shutil
import statistics
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import bots_modern  # noqa: E402
import zone_bench as zb  # noqa: E402


def one_run(use_mod, args):
    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    if use_mod:
        shutil.copy2(ab.MOD_JAR, mods)
    for folder in ("world", "config", "crash-reports"):
        shutil.rmtree(os.path.join(ab.TEST_DIR, folder), ignore_errors=True)
    name = "multiforge" if use_mod else "stock"
    log_path = os.path.join(ab.TEST_DIR, "players_%s.log" % name)
    with open(log_path, "w") as log:
        proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, _ = ab.wait_for_rcon(proc, timeout=900)
        try:
            zb.populate(rc, args.mobs)
            players = bots_modern.join(args.players, args.version)
            for i, bot in enumerate(players):
                x, z = zb.CENTRES[i % len(zb.CENTRES)]
                rc.cmd("gamemode survival " + bot.name_)
                rc.cmd("effect give %s minecraft:resistance 100000 4 true" % bot.name_)
                rc.cmd("tp %s %d 151 %d" % (bot.name_, x - 30 + (i // 4) % 7 * 9, z - 30 + (i // 28) * 9))
            time.sleep(60)
            samples = []
            # Ticks per second of wall clock: packet handling runs between ticks, outside the tick time.
            began, first = time.time(), zb.game_time(rc)
            for _ in range(12):
                time.sleep(5)
                samples.append(zb.mean_tick_ms(rc))
            rate = (zb.game_time(rc) - first) / (time.time() - began)
            entities = rc.cmd("execute if entity @e").strip()
            listed = rc.cmd("list").split(":")[0].strip()
            status = rc.cmd("multiforge status").strip() if use_mod else ""
            dropped = ["%s %s" % (b.name_, b.error) for b in players if b.error]
            print("%-10s real TPS %.2f | tick %.2f ms | %s | %s | dropped %d" % (
                name, rate, statistics.mean(samples), entities, listed, len(dropped)), flush=True)
            for line in dropped[:3]:
                print("    " + line)
            if status:
                print("    " + status, flush=True)
            for bot in players:
                bot.stop()
        finally:
            ab.stop_server(proc, rc)
    with open(log_path, errors="replace") as f:
        bad = [line.rstrip() for line in f if zb.BAD.search(line)]
    print("    bad log lines: %d" % len(bad), flush=True)
    for line in bad[:4]:
        print("    " + line[:220])
    return rate


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("version", choices=["1.18.2", "1.20.1"])
    parser.add_argument("forge")
    parser.add_argument("--players", type=int, default=40)
    parser.add_argument("--mobs", type=int, default=500, help="mobs per area")
    parser.add_argument("--runs", type=int, default=2)
    args = parser.parse_args()
    ab.write_props()
    ab.JAVA_CMD[:] = [ab.JAVA_BIN, "-Xms2G", "-Xmx4G",
                      "@libraries/net/minecraftforge/forge/%s-%s/%s_args.txt" % (
                          args.version, args.forge, "win" if os.name == "nt" else "unix"), "nogui"]
    results = {False: [], True: []}
    for _ in range(args.runs):
        for use_mod in (False, True):
            results[use_mod].append(one_run(use_mod, args))
    print("MEDIAN real TPS stock %.2f | multiforge %.2f" % (
        statistics.median(results[False]), statistics.median(results[True])))


if __name__ == "__main__":
    main()
