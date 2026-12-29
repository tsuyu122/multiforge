"""Connected players on the 1.18.2 and 1.20.1 builds, on their development server.

The zones are switched off and on (/multiforge disable, enable) in alternating windows of one
running server. A development server is not a release install: the numbers compare the two
modes with each other only.

usage: python players_dev.py 1.20.1 [--players 40] [--mobs 500] [--windows 8]
Needs JAVA_HOME (JDK 21 or 17) for Gradle.
"""
import argparse
import os
import shutil
import statistics
import subprocess
import sys
import time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("version", choices=["1.18.2", "1.20.1"])
    parser.add_argument("--players", type=int, default=40)
    parser.add_argument("--mobs", type=int, default=500, help="mobs per area")
    parser.add_argument("--windows", type=int, default=8)
    args = parser.parse_args()

    project = os.path.join(HERE, "..", "..", "versions", args.version)
    run = os.path.abspath(os.path.join(project, "run"))
    os.environ["MULTIFORGE_TEST_DIR"] = run
    import ab_bench as ab
    import bots_modern
    import zone_bench as zb

    os.makedirs(run, exist_ok=True)
    for folder in ("world", "crash-reports"):
        shutil.rmtree(os.path.join(run, folder), ignore_errors=True)
    ab.write_props()
    log_path = os.path.join(run, "players_dev.log")
    gradlew = os.path.abspath(os.path.join(project, "gradlew.bat" if os.name == "nt" else "gradlew"))
    with open(log_path, "w") as log:
        proc = subprocess.Popen([gradlew, "runServer", "--offline", "--console=plain", "--no-daemon"],
                                cwd=project, stdin=subprocess.DEVNULL, stdout=log, stderr=subprocess.STDOUT)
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
            results = {False: [], True: []}
            rates = {False: [], True: []}
            for window in range(args.windows):
                on = window % 4 in (1, 2)
                rc.cmd("multiforge " + ("enable" if on else "disable"))
                time.sleep(20)
                samples = []
                began, first = time.time(), zb.game_time(rc)
                for _ in range(4):
                    time.sleep(5)
                    samples.append(zb.mean_tick_ms(rc))
                results[on].append(statistics.mean(samples))
                rates[on].append((zb.game_time(rc) - first) / (time.time() - began))
                print("window %d zones=%-5s %.2f ms | real TPS %.2f" % (window + 1, on, results[on][-1], rates[on][-1]),
                      flush=True)
            rc.cmd("multiforge enable")
            off, on = statistics.median(results[False]), statistics.median(results[True])
            print("MEDIAN off %.2f ms | on %.2f ms | %.2fx" % (off, on, off / on), flush=True)
            print("MEDIAN real TPS off %.2f | on %.2f" % (statistics.median(rates[False]),
                                                          statistics.median(rates[True])), flush=True)
            print(rc.cmd("list").split(":")[0].strip())
            print(rc.cmd("execute if entity @e").strip())
            print(rc.cmd("multiforge status").strip())
            print("dropped %d | deaths %d" % (sum(1 for b in players if b.error), sum(b.deaths for b in players)))
            for bot in players:
                if bot.error:
                    print("    %s %s" % (bot.name_, bot.error))
                bot.stop()
        finally:
            ab.stop_server(proc, rc)
    with open(log_path, errors="replace") as f:
        bad = [line.rstrip() for line in f if zb.BAD.search(line)]
    print("bad log lines: %d" % len(bad))
    for line in bad[:6]:
        print("    " + line[:220])


if __name__ == "__main__":
    main()
