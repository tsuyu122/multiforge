"""Create machines next to parallel zones, on a 1.21.1 pack server that has Create.

Wheat is dropped onto depots and millstones turn, among crowds of vanilla mobs. Every wheat on a
depot or still lying around must add up to what was dropped. With JFR=1 the run is also recorded,
to see whether Create's code ran on a zone worker.

  MULTIFORGE_TEST_DIR, MULTIFORGE_MOD_JAR, JAVA21_BIN, SERVER_XMX

usage: python create_1211.py [--mobs 250] [--rounds 3]
"""
import argparse
import os
import re
import shutil
import socket
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ab_bench as ab  # noqa: E402
import modpack_1211 as mp  # noqa: E402
import zone_bench as zb  # noqa: E402

PER_AREA = 100
STACK = 4


def depots():
    for x, z in zb.CENTRES:
        for i in range(PER_AREA):
            yield x - 27 + (i % 10) * 6, z - 27 + (i // 10) * 6


def wheat_on_depot(out):
    """Items the depot holds, whatever slot they are in."""
    total = 0
    for item in re.findall(r"\{[^{}]*\"minecraft:wheat\"[^{}]*\}", out):
        found = re.search(r"\bcount: (\d+)", item)
        total += int(found.group(1)) if found else 1
    return total


def long_command(rc, command):
    """The server splits a long answer into several packets: read them all."""
    rc.cmd(command)
    rc.s.settimeout(2)
    try:
        while rc.s.recv(65536):
            pass
    except socket.timeout:
        pass
    rc.s.settimeout(30)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--mobs", type=int, default=250)
    parser.add_argument("--rounds", type=int, default=3)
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
    if os.environ.get("JFR"):
        command.append("-XX:StartFlightRecording=settings=profile,filename=create.jfr,dumponexit=true")
    command += [mp.ARGS, "nogui"]

    log_path = os.path.join(ab.TEST_DIR, "create.log")
    with open(log_path, "w") as log:
        proc = subprocess.Popen(command, cwd=ab.TEST_DIR, stdout=log, stderr=subprocess.STDOUT)
        rc, _ = ab.wait_for_rcon(proc, timeout=1200)
        try:
            zb.populate(rc, args.mobs)
            for x, z in depots():
                rc.cmd("setblock %d 151 %d create:depot" % (x, z))
                # A powered millstone beside each depot, so kinetic machines are running too.
                rc.cmd("setblock %d 151 %d create:creative_motor[facing=up]" % (x + 2, z))
                print_once(rc.cmd("setblock %d 152 %d create:millstone" % (x + 2, z)))
            time.sleep(15)
            dropped = 0
            for _ in range(args.rounds):
                for x, z in depots():
                    rc.cmd('summon minecraft:item %d.5 153 %d.5 {Item:{id:"minecraft:wheat",count:%d}}' % (x, z, STACK))
                    dropped += STACK
                time.sleep(8)
            time.sleep(15)
            held, sample = 0, ""
            for x, z in depots():
                out = rc.cmd("data get block %d 151 %d" % (x, z))
                sample = sample or out
                held += wheat_on_depot(out)
            rc.cmd("scoreboard objectives add wheat dummy")
            rc.cmd("scoreboard players set total wheat 0")
            long_command(rc, 'execute as @e[type=item,nbt={Item:{id:"minecraft:wheat"}}] store result score @s wheat '
                             "run data get entity @s Item.count")
            long_command(rc, 'execute as @e[type=item,nbt={Item:{id:"minecraft:wheat"}}] run '
                             "scoreboard players operation total wheat += @s wheat")
            total = rc.cmd("scoreboard players get total wheat")
            millstones = 0
            for x, z in depots():
                millstones += "Input" in rc.cmd("data get block %d 152 %d" % (x + 2, z))
            print("depot sample: " + sample[:400])
            print("dropped on depots %d | on depots %d | wheat items lying anywhere: %s" % (dropped, held, total.strip()))
            print("millstones answering: %d of %d" % (millstones, PER_AREA * len(zb.CENTRES)))
            print(rc.cmd("execute if entity @e").strip())
            print(rc.cmd("multiforge status").strip())
        finally:
            ab.stop_server(proc, rc)
    with open(log_path, errors="replace") as f:
        text = f.read()
    crashes = os.path.join(ab.TEST_DIR, "crash-reports")
    print("zone worker errors: %d | offthread warnings: %d | crash reports: %d" % (
        len(re.findall(r"Tick of |Exception in worker", text)), text.count("offthread"),
        len(os.listdir(crashes)) if os.path.isdir(crashes) else 0))


_printed = []


def print_once(line):
    if not _printed:
        _printed.append(line)
        print("first setblock: " + line.strip(), flush=True)


if __name__ == "__main__":
    main()
