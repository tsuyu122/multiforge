"""Headless Minecraft 1.21.1 (protocol 767) players for load tests, offline mode only.

A bot logs in like a vanilla client, goes through the configuration phase, answers keep-alives,
pings and teleports, acknowledges chunk batches and walks in a circle around wherever the server
puts it. It ignores world data.
"""
import struct
import time
import zlib

import bots
from bots import read_varint, text, varint

PROTOCOL = 767
HANDLED = {0x0C, 0x1D, 0x26, 0x35, 0x40, 0x5D}


class Bot(bots.Bot):
    def _read_packet(self):
        """Returns (id, payload); the payload of a play packet no bot handles is left compressed."""
        length = shift = 0
        while True:
            byte = self._recv(1)[0]
            length |= (byte & 0x7F) << shift
            if not byte & 0x80:
                break
            shift += 7
        data = self._recv(length)
        if self.threshold >= 0:
            size, pos = read_varint(data, 0)
            data = data[pos:]
            if size:
                packet, _ = read_varint(zlib.decompressobj().decompress(data, 8), 0)
                if self.playing and packet not in HANDLED:
                    return packet, b""
                data = zlib.decompress(data)
        packet, pos = read_varint(data, 0)
        return packet, data[pos:]

    def _configure(self):
        self._send(0x00, text("en_us") + struct.pack(">b", 8) + varint(0) + b"\x01\x7f" + varint(1) + b"\x00\x01")
        while True:
            packet, data = self._read_packet()
            if packet == 0x0E:  # known packs: claim none, so the server sends every registry
                self._send(0x07, varint(0))
            elif packet == 0x04:  # keep alive
                self._send(0x04, data[:8])
            elif packet == 0x05:  # ping
                self._send(0x05, data[:4])
            elif packet == 0x02:
                raise ConnectionError("configuration refused: " + data.decode("utf-8", "replace"))
            elif packet == 0x03:  # finish
                self._send(0x03)
                return

    def run(self):
        import socket
        import threading
        try:
            self.sock = socket.create_connection(("127.0.0.1", self.port), timeout=180)
            self.stream = self.sock.makefile("rb", 1 << 16)
            self._send(0x00, varint(PROTOCOL) + text("127.0.0.1") + struct.pack(">H", self.port) + varint(2))
            self._send(0x00, text(self.name_) + bytes(16))
            while True:
                packet, data = self._read_packet()
                if packet == 0x03:
                    self.threshold = read_varint(data, 0)[0]
                elif packet == 0x02:
                    break
                elif packet == 0x04:  # plugin request: not understood
                    self._send(0x02, varint(read_varint(data, 0)[0]) + b"\x00")
                elif packet == 0x00:
                    raise ConnectionError("login refused: " + data.decode("utf-8", "replace"))
            self._send(0x03)  # login acknowledged
            self._configure()
            self.playing = True
            threading.Thread(target=self._walk, daemon=True).start()
            while not self.stopping:
                self._handle(*self._read_packet())
        except Exception as e:
            if not self.stopping:
                self.error = "%s: %s" % (type(e).__name__, e)
            self.joined.set()

    def _handle(self, packet, data):
        if packet == 0x26:  # keep alive
            self._send(0x18, data[:8])
        elif packet == 0x35:  # ping
            self._send(0x27, data[:4])
        elif packet == 0x0C:  # chunk batch finished: ask for this many chunks a tick
            self._send(0x08, struct.pack(">f", 9.0))
        elif packet == 0x40:  # synchronize position
            x, y, z, yaw, pitch, flags = struct.unpack(">dddffB", data[:33])
            teleport, _ = read_varint(data, 33)
            old = self.position or (0.0, 0.0, 0.0)
            x, y, z = [v + (old[i] if flags & (1 << i) else 0.0) for i, v in enumerate((x, y, z))]
            self.position = self.centre = (x, y, z)
            self.teleports += 1
            self._send(0x00, varint(teleport))
            self._send(0x1B, struct.pack(">dddffB", x, y, z, 0.0, 0.0, 1))
            self.joined.set()
        elif packet == 0x5D:  # set health
            if struct.unpack(">f", data[:4])[0] <= 0.0:
                self.deaths += 1
                self._send(0x09, varint(0))
        elif packet == 0x1D:  # disconnect
            raise ConnectionError("kicked: " + data.decode("utf-8", "replace"))

    def _walk(self):
        import math
        angle = 0.0
        while not self.stopping:
            time.sleep(0.05)
            if self.position is None:
                continue
            cx, cy, cz = self.centre
            angle += 0.2 / self.radius
            x = cx + self.radius * (math.cos(angle) - 1.0)
            z = cz + self.radius * math.sin(angle)
            self.position = (x, cy, z)
            try:
                self._send(0x1A, struct.pack(">dddB", x, cy, z, 1))
            except OSError:
                return


def join(count, port=25566, prefix="Bot"):
    players = []
    for i in range(count):
        bot = Bot("%s%02d" % (prefix, i), port)
        bot.start()
        if not bot.joined.wait(150) or bot.error:
            raise RuntimeError("%s could not join: %s" % (bot.name_, bot.error or "timeout"))
        players.append(bot)
        time.sleep(0.2)
    return players
