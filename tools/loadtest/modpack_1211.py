"""Loads a real NeoForge 1.21.1 server folder with the released MultiForge jar and measures it.

The zones are switched off and on (/multiforge disable, enable) in alternating windows of one
running server, so both see the same mods and the same world.

  MULTIFORGE_TEST_DIR   server folder (libraries, mods, config, eula.txt)
  MULTIFORGE_MOD_JAR    the MultiForge jar to install
  JAVA21_BIN            java executable
  SERVER_XMX            heap, default 8G

usage: python modpack_1211.py [mobs per area] [windows]
"""
import os
import re
import shutil
import statistics
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import zone_bench as zb  # noqa: E402

ARGS = "@libraries/net/neoforged/neoforge/21.1.268/%s_args.txt" % ("win" if os.name == "nt" else "unix")


def tick_ms(rc):
    out = rc.cmd("tick query")
    found = re.search(r"Average time per tick:\s*([\d.,]+)\s*ms", out)
    if not found:
        raise RuntimeError("unexpected tick query output: " + out)
    return float(found.group(1).replace(",", "."))


def main():
    mobs = int(sys.argv[1]) if len(sys.argv) > 1 else 500
    windows = int(sys.argv[2]) if len(sys.argv) > 2 else 8
    mods = os.path.join(ab.TEST_DIR, "mods")
    for name in os.listdir(mods):
        if name.lower().startswith("multiforge"):
            os.remove(os.path.join(mods, name))
    shutil.copy2(ab.MOD_JAR, mods)
    shutil.rmtree(os.path.join(ab.TEST_DIR, "world"), ignore_errors=True)
    ab.write_props()
    ab.JAVA_CMD[:] = [ab.JAVA_BIN, "-Xms2G", "-Xmx" + os.environ.get("SERVER_XMX", "8G"), ARGS, "nogui"]

    log_path = os.path.join(ab.TEST_DIR, "multiforge_pack.log")
    with open(log_path, "w") as log:
        proc = subprocess.Popen(ab.JAVA_CMD, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, boot = ab.wait_for_rcon(proc, timeout=1200)
        print("booted in %.0fs" % boot, flush=True)
        try:
            print(rc.cmd("multiforge status"), flush=True)
            zb.populate(rc, mobs)
            time.sleep(60)
            results = {False: [], True: []}
            for window in range(windows):
                on = window % 4 in (1, 2)
                rc.cmd("multiforge " + ("enable" if on else "disable"))
                time.sleep(25)
                samples = []
                for _ in range(4):
                    time.sleep(5)
                    samples.append(tick_ms(rc))
                results[on].append(statistics.mean(samples))
                entities = rc.cmd("execute if entity @e")
                print("window %d zones=%-5s %.2f ms | %s" % (window + 1, on, results[on][-1], entities.strip()), flush=True)
            rc.cmd("multiforge enable")
            off, on = statistics.median(results[False]), statistics.median(results[True])
            print("MEDIAN off %.2f ms | on %.2f ms | %.2fx" % (off, on, off / on), flush=True)
            print(rc.cmd("multiforge status"), flush=True)
        finally:
            ab.stop_server(proc, rc)
    with open(log_path, errors="replace") as f:
        text = f.read()
    print("zone worker errors: %d | 'no progress' reports: %d | crash reports: %d" % (
        len(re.findall(r"Tick of |Exception in worker", text)), text.count("no progress"),
        len(os.listdir(os.path.join(ab.TEST_DIR, "crash-reports")))
        if os.path.isdir(os.path.join(ab.TEST_DIR, "crash-reports")) else 0))


if __name__ == "__main__":
    main()
