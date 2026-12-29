"""Players walking into new land on 1.16.5: stock Forge against MultiForge, alternating runs.

Creative bots start on a ring around the origin and fly outwards at walking speed, stopping like
a real client while the next chunk has not arrived, above the
terrain, so the server keeps generating, loading, saving and spawning. No teleports or commands
during the measurement.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN

usage: python explore_116.py [--players 40] [--minutes 3] [--runs 2]
"""
import argparse
import math
import os
import shutil
import statistics
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import bots  # noqa: E402
import zone_bench as zb  # noqa: E402


def chunks_saved():
    """Chunks present in the overworld's region files."""
    folder = os.path.join(ab.TEST_DIR, "world", "region")
    total = 0
    for name in os.listdir(folder):
        with open(os.path.join(folder, name), "rb") as f:
            header = f.read(4096)
        total += sum(1 for i in range(0, len(header), 4) if header[i:i + 4] != b"\x00" * 4)
    return total


def one_run(use_mod, args):
    ab.reset_world(os.path.join(ab.TEST_DIR, "world_clean"))
    proc, rc, log = zb.start(use_mod)
    try:
        rc.cmd("difficulty normal")
        rc.cmd("time set midnight")
        rc.cmd("gamerule doDaylightCycle false")
        players = bots.join(args.players, wait_for_chunks=True)
        for i, bot in enumerate(players):
            angle = 2 * math.pi * i / len(players)
            rc.cmd("gamemode creative " + bot.name_)
            rc.cmd("tp %s %d 120 %d" % (bot.name_, 160 * math.cos(angle), 160 * math.sin(angle)))
        time.sleep(30)
        for i, bot in enumerate(players):
            bot.heading = 2 * math.pi * i / len(players)
        start = {b.name_: b.position for b in players}
        samples = []
        began, first = time.time(), zb.game_time(rc)
        for _ in range(int(args.minutes * 6)):
            time.sleep(10)
            samples.append(zb.mean_tick_ms(rc))
        rate = (zb.game_time(rc) - first) / (time.time() - began)
        walked = statistics.median(math.dist(start[b.name_], b.position) for b in players)
        entities = rc.cmd("forge entity list").split("\n")[0].strip()
        status = rc.cmd("multiforge status") if use_mod else ""
        if os.environ.get("EXPLORE_ENTITIES"):
            print(rc.cmd("forge entity list")[:900], flush=True)
        dropped = sum(1 for b in players if b.error)
        print("%-10s real TPS %.2f | mean tick %.1f ms | each bot walked %.0f blocks | dropped %d | %s" % (
            "multiforge" if use_mod else "stock", rate, statistics.mean(samples), walked, dropped,
            entities[:60]), flush=True)
        if status:
            print("    " + status.strip().replace("\n", "\n    "), flush=True)
        for bot in players:
            bot.stop()
    finally:
        try:
            ab.stop_server(proc, rc)
        except Exception:  # already gone, or stuck: the watchdog closes the connection first
            proc.kill()
            proc.wait()
        log.close()
    print("    chunks saved to disk: %d" % chunks_saved(), flush=True)
    with open(log.name, errors="replace") as f:
        print("    bad log lines: %d" % sum(1 for line in f if zb.BAD.search(line)), flush=True)
    return rate


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--players", type=int, default=40)
    parser.add_argument("--minutes", type=float, default=3)
    parser.add_argument("--runs", type=int, default=2)
    args = parser.parse_args()
    if not os.path.isdir(os.path.join(ab.TEST_DIR, "world_clean")):
        ab.prepare_snapshot()
    ab.write_props()
    results = {False: [], True: []}
    for _ in range(args.runs):
        for use_mod in (False, True):
            began = time.time()
            try:
                results[use_mod].append(one_run(use_mod, args))
            except (OSError, EOFError, RuntimeError) as e:
                # A server that dies under the load is a result, counted as no ticks.
                print("%-10s run failed after %.0f s: %s" % (
                    "multiforge" if use_mod else "stock", time.time() - began, e), flush=True)
                results[use_mod].append(0.0)
    print("MEDIAN real TPS stock %.2f | multiforge %.2f" % (
        statistics.median(results[False]), statistics.median(results[True])))


if __name__ == "__main__":
    main()
