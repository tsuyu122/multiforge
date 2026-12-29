"""Long stress run of the 1.21.1 build on a normal NeoForge server.

Forty players keep moving: onto platforms full of mobs, into land that was never generated, into
the Nether and back. Meanwhile mobs spawn naturally and are summoned, die, explode, and villagers
and raids use the village index. The run fails on any crash, dropped player, worker error or
logged error.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN, SERVER_XMX

usage: python soak_1211.py [--minutes 30] [--players 40]
"""
import argparse
import os
import random
import shutil
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import bots767  # noqa: E402
import modpack_1211 as mp  # noqa: E402
import zone_bench as zb  # noqa: E402

EXTRA = ["villager", "bee", "enderman", "witch", "creeper", "pillager", "wolf", "cat", "horse", "slime"]


def summon_round(rc, rng):
    x, z = rng.choice(zb.CENTRES)
    for _ in range(60):
        rc.cmd("summon minecraft:%s %d 151 %d" % (rng.choice(zb.MOBS + EXTRA), x + rng.randint(-40, 40),
                                                  z + rng.randint(-40, 40)))
    for _ in range(3):
        rc.cmd("summon minecraft:tnt %d 156 %d {fuse:40}" % (x + rng.randint(-30, 30), z + rng.randint(-30, 30)))


def move_player(rc, rng, name):
    roll = rng.random()
    if roll < 0.55:
        x, z = rng.choice(zb.CENTRES)
        rc.cmd("execute in minecraft:overworld run tp %s %d 151 %d" % (name, x + rng.randint(-30, 30),
                                                                      z + rng.randint(-30, 30)))
    elif roll < 0.85:  # land that may never have been generated
        rc.cmd("execute in minecraft:overworld run tp %s %d 200 %d" % (name, rng.randint(-6000, 6000),
                                                                      rng.randint(-6000, 6000)))
    else:
        rc.cmd("execute in minecraft:the_nether run tp %s %d 128 %d" % (name, rng.randint(-400, 400),
                                                                       rng.randint(-400, 400)))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--minutes", type=float, default=30)
    parser.add_argument("--players", type=int, default=40)
    args = parser.parse_args()
    rng = random.Random(1)

    mods = os.path.join(ab.TEST_DIR, "mods")
    shutil.rmtree(mods, ignore_errors=True)
    os.makedirs(mods)
    shutil.copy2(ab.MOD_JAR, mods)
    for folder in ("world", "config", "crash-reports"):
        shutil.rmtree(os.path.join(ab.TEST_DIR, folder), ignore_errors=True)
    ab.write_props()
    ab.JAVA_CMD[:] = [ab.JAVA_BIN, "-Xms2G", "-Xmx" + os.environ.get("SERVER_XMX", "8G"), mp.ARGS, "nogui"]

    log_path = os.path.join(ab.TEST_DIR, "soak.log")
    failure = None
    with open(log_path, "w") as log:
        proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, _ = ab.wait_for_rcon(proc, timeout=600)
        try:
            zb.populate(rc, 250)
            rc.cmd("gamerule doMobSpawning true")
            rc.cmd("gamerule doDaylightCycle true")
            players = bots767.join(args.players)
            for bot in players:
                rc.cmd("gamemode survival " + bot.name_)
                rc.cmd("effect give %s minecraft:resistance 100000 4 true" % bot.name_)
                move_player(rc, rng, bot.name_)
            end = time.time() + args.minutes * 60
            minute = time.time() + 60
            while time.time() < end:
                summon_round(rc, rng)
                for bot in rng.sample(players, 8):
                    move_player(rc, rng, bot.name_)
                if rng.random() < 0.1:
                    rc.cmd("kill @e[type=!minecraft:player,limit=300,sort=random]")
                time.sleep(5)
                if time.time() >= minute:
                    minute += 60
                    print("left %4.1f min | %.1f ms | %s | dropped %d" % (
                        (end - time.time()) / 60, mp.tick_ms(rc), rc.cmd("execute if entity @e").strip(),
                        sum(1 for b in players if b.error)), flush=True)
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
