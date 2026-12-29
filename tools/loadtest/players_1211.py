"""A/B of stock NeoForge 1.21.1 against MultiForge with connected players and crowds of mobs.

Runs alternate (stock, mod, ...), each on a new world. The server folder needs only the NeoForge
libraries and eula.txt; its mods folder is emptied.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN, SERVER_XMX

usage: python players_1211.py [--players 40] [--mobs 500] [--runs 2]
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
import bots767  # noqa: E402
import modpack_1211 as mp  # noqa: E402
import zone_bench as zb  # noqa: E402


def one_run(use_mod, args):
    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    if use_mod:
        shutil.copy2(ab.MOD_JAR, mods)
    for folder in ("world", "config", "crash-reports"):
        shutil.rmtree(os.path.join(ab.TEST_DIR, folder), ignore_errors=True)
    log_path = os.path.join(ab.TEST_DIR, "players_%s.log" % ("mod" if use_mod else "stock"))
    with open(log_path, "w") as log:
        proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, _ = ab.wait_for_rcon(proc, timeout=600)
        try:
            zb.populate(rc, args.mobs)
            players = bots767.join(args.players)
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
                samples.append(mp.tick_ms(rc))
            print("    real TPS %.2f" % ((zb.game_time(rc) - first) / (time.time() - began)), flush=True)
            entities = rc.cmd("execute if entity @e").strip()
            listed = rc.cmd("list").split(":")[0].strip()
            status = rc.cmd("multiforge status") if use_mod else ""
            dropped = ["%s %s" % (b.name_, b.error) for b in players if b.error]
            print("%-10s %.2f ms | %s | %s | deaths %d | dropped %d" % (
                "multiforge" if use_mod else "stock", statistics.mean(samples), entities, listed,
                sum(b.deaths for b in players), len(dropped)), flush=True)
            for line in dropped[:5]:
                print("    " + line)
            if status:
                print("    " + status.strip(), flush=True)
            for bot in players:
                bot.stop()
        finally:
            ab.stop_server(proc, rc)
    with open(log_path, errors="replace") as f:
        bad = [line.rstrip() for line in f if zb.BAD.search(line)]
    print("    bad log lines: %d" % len(bad), flush=True)
    for line in bad[:5]:
        print("    " + line[:220])
    return statistics.mean(samples)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--players", type=int, default=40)
    parser.add_argument("--mobs", type=int, default=500, help="mobs per area")
    parser.add_argument("--runs", type=int, default=2)
    args = parser.parse_args()
    ab.write_props()
    ab.JAVA_CMD[:] = [ab.JAVA_BIN, "-Xms2G", "-Xmx" + os.environ.get("SERVER_XMX", "6G"), mp.ARGS, "nogui"]
    results = {False: [], True: []}
    for _ in range(args.runs):
        for use_mod in (False, True):
            results[use_mod].append(one_run(use_mod, args))
    stock, mod = statistics.median(results[False]), statistics.median(results[True])
    print("MEDIAN stock %.2f ms | multiforge %.2f ms | speedup %.2fx" % (stock, mod, stock / mod))


if __name__ == "__main__":
    main()
