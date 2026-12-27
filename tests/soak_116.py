"""The soak of soak_1211.py for the 1.16.5 build on a Forge 36 server.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN

usage: python soak_116.py [--minutes 8] [--players 40]
"""
import argparse
import os
import random
import re
import shutil
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import bots  # noqa: E402
import soak_1211 as soak  # noqa: E402
import zone_bench as zb  # noqa: E402


def game_time(rc):
    return int(re.search(r"(\d+)", rc.cmd("time query gametime")).group(1))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--minutes", type=float, default=8)
    parser.add_argument("--players", type=int, default=40)
    args = parser.parse_args()
    rng = random.Random(1)

    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    if not os.environ.get("STOCK"):  # STOCK=1: the same stress on unmodified Forge
        shutil.copy2(ab.MOD_JAR, mods)
    for folder in ("world", "config", "crash-reports"):
        shutil.rmtree(os.path.join(ab.TEST_DIR, folder), ignore_errors=True)
    ab.write_props()
    if os.environ.get("TRACKING_STEP"):
        os.makedirs(os.path.join(ab.TEST_DIR, "config"), exist_ok=True)
        with open(os.path.join(ab.TEST_DIR, "config", "multiforge.toml"), "w") as config:
            config.write("[zones]\ntrackingStepBlocks = %s\n" % os.environ["TRACKING_STEP"])

    log_path = os.path.join(ab.TEST_DIR, "soak.log")
    failure = None
    with open(log_path, "w") as log:
        proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, _ = ab.wait_for_rcon(proc, timeout=900)
        try:
            zb.populate(rc, 250)
            rc.cmd("gamerule doMobSpawning true")
            rc.cmd("gamerule doDaylightCycle true")
            players = bots.join(args.players)
            for bot in players:
                rc.cmd("gamemode survival " + bot.name_)
                rc.cmd("effect give %s minecraft:resistance 100000 4 true" % bot.name_)
                soak.move_player(rc, rng, bot.name_)
            end = time.time() + args.minutes * 60
            minute = time.time() + 60
            # Ticks per second of wall clock: packet handling runs between ticks, outside "mean tick time".
            began, first = time.time(), game_time(rc)
            while time.time() < end:
                soak.summon_round(rc, rng)
                for bot in rng.sample(players, 8):
                    soak.move_player(rc, rng, bot.name_)
                if rng.random() < 0.1:
                    rc.cmd("kill @e[type=!minecraft:player,limit=300,sort=random]")
                time.sleep(5)
                if time.time() >= minute:
                    minute += 60
                    print("left %4.1f min | %.1f ms | dropped %d" % (
                        (end - time.time()) / 60, zb.mean_tick_ms(rc), sum(1 for b in players if b.error)), flush=True)
            print("real TPS %.2f" % ((game_time(rc) - first) / (time.time() - began)), flush=True)
            if not os.environ.get("STOCK"):
                print(rc.cmd("multiforge status").strip(), flush=True)
            dropped = ["%s %s" % (b.name_, b.error) for b in players if b.error]
            print("dropped %d" % len(dropped))
            for line in dropped[:5]:
                print("    " + line)
            for bot in players:
                bot.stop()
        except Exception as e:
            failure = "%s: %s" % (type(e).__name__, e)
        finally:
            if proc.poll() is None:
                try:
                    ab.stop_server(proc, rc)
                except Exception:
                    proc.kill()
    with open(log_path, errors="replace") as f:
        bad = [line.rstrip() for line in f if zb.BAD.search(line)]
    crashes = os.path.join(ab.TEST_DIR, "crash-reports")
    print("run ended: %s | bad log lines: %d | crash reports: %d" % (
        failure or "normally", len(bad), len(os.listdir(crashes)) if os.path.isdir(crashes) else 0))
    for line in bad[:8]:
        print("    " + line[:250])


if __name__ == "__main__":
    main()
