"""Create contraptions turning among crowds of vanilla mobs, on a 1.21.1 pack server that has Create.

Each mechanical bearing turns a slime block with four planks at mob height, so mobs run into moving
contraptions. Contraptions must assemble, survive the run and a restart, and log no errors. With
JFR=1 the run is also recorded, to see whether Create's code ran on a zone worker.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN, SERVER_XMX

usage: python contraption_1211.py [--mobs 250] [--seconds 90]
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import modpack_1211 as mp  # noqa: E402
import zone_bench as zb  # noqa: E402

PER_AREA = 25


def bearings():
    for x, z in zb.CENTRES:
        for i in range(PER_AREA):
            yield x - 32 + (i % 5) * 16, z - 32 + (i // 5) * 16


def count(rc, selector):
    out = rc.cmd("execute if entity %s" % selector)
    found = re.search(r"count: (\d+)", out)
    return int(found.group(1)) if found else 0


def report(rc, label):
    assembled = 0
    for x, z in bearings():
        assembled += "passed" in rc.cmd("execute if block %d 152 %d minecraft:air" % (x, z))
    print("%s: blocks lifted into a contraption at %d of %d bearings | contraption entities %d" % (
        label, assembled, PER_AREA * len(zb.CENTRES), count(rc, "@e[type=create:stationary_contraption]")))
    print("    " + rc.cmd("multiforge status").strip().replace("\n", "\n    "), flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--mobs", type=int, default=250)
    parser.add_argument("--seconds", type=int, default=90)
    args = parser.parse_args()

    mods = os.path.join(ab.TEST_DIR, "mods")
    for name in os.listdir(mods):
        if name.lower().startswith("multiforge"):
            os.remove(os.path.join(mods, name))
    shutil.copy2(ab.MOD_JAR, mods)
    for folder in ("world", "crash-reports"):
        shutil.rmtree(os.path.join(ab.TEST_DIR, folder), ignore_errors=True)
    ab.write_props()
    command = [ab.JAVA_BIN, "-Xms2G", "-Xmx" + os.environ.get("SERVER_XMX", "8G")]
    record = ["-XX:StartFlightRecording=settings=profile,filename=contraption.jfr,dumponexit=true"]

    for start in ("first start", "after restart"):
        log_path = os.path.join(ab.TEST_DIR, "contraption_%s.log" % start.split()[0])
        with open(log_path, "w") as log:
            jfr = record if os.environ.get("JFR") and start == "first start" else []
            proc = subprocess.Popen(command + jfr + [mp.ARGS, "nogui"], cwd=ab.TEST_DIR,
                                    stdout=log, stderr=subprocess.STDOUT)
            rc, _ = ab.wait_for_rcon(proc, timeout=1200)
            try:
                if start == "first start":
                    zb.populate(rc, args.mobs)
                    for x, z in bearings():
                        rc.cmd("setblock %d 152 %d minecraft:slime_block" % (x, z))
                        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                            rc.cmd("setblock %d 152 %d minecraft:oak_planks" % (x + dx, z + dz))
                        rc.cmd("setblock %d 151 %d create:mechanical_bearing[facing=up]" % (x, z))
                        rc.cmd("setblock %d 150 %d create:creative_motor[facing=up]" % (x, z))
                    time.sleep(20)
                    report(rc, start)
                    time.sleep(args.seconds)
                    report(rc, start + ", %d s later" % args.seconds)
                    rc.cmd("save-all flush")
                else:
                    time.sleep(45)
                    report(rc, start)
            finally:
                ab.stop_server(proc, rc)
        with open(log_path, errors="replace") as f:
            text = f.read()
        crashes = os.path.join(ab.TEST_DIR, "crash-reports")
        print("%s: zone worker errors %d | crash reports %d" % (
            start, len(re.findall(r"Tick of |Exception in worker", text)),
            len(os.listdir(crashes)) if os.path.isdir(crashes) else 0), flush=True)


if __name__ == "__main__":
    main()
