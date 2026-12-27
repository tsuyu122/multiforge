"""Headless 1.18.2 (protocol 758) and 1.20.1 (protocol 763) players, offline mode only.

Both versions share the 1.16.5 login and framing (see bots.py); the packet numbers differ.
"""
import math
import socket
import struct
import threading
import time
import zlib

import bots
from bots import read_varint, text, varint

# Clientbound: disconnect, keep alive, ping, position, health. Serverbound: the answers.
VERSIONS = {
    "1.18.2": dict(protocol=758, kick=0x1A, keep=0x21, ping=0x30, pos=0x38, health=0x52,
                   keep_reply=0x0F, pong=0x1D, move=0x11, move_look=0x12, respawn=0x04),
    "1.20.1": dict(protocol=763, kick=0x1A, keep=0x23, ping=0x32, pos=0x3C, health=0x57,
                   keep_reply=0x12, pong=0x20, move=0x14, move_look=0x15, respawn=0x07),
}


class Bot(bots.Bot):
    def __init__(self, name, version, port=25566):
        super().__init__(name, port)
        self.ids = VERSIONS[version]
        self.handled = {self.ids[k] for k in ("kick", "keep", "ping", "pos", "health")}

    def _read_packet(self):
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
                if self.playing and packet not in self.handled:
                    return packet, b""
                data = zlib.decompress(data)
        packet, pos = read_varint(data, 0)
        return packet, data[pos:]

    def run(self):
        try:
            self.sock = socket.create_connection(("127.0.0.1", self.port), timeout=180)
            self.stream = self.sock.makefile("rb", 1 << 16)
            self._send(0x00, varint(self.ids["protocol"]) + text("127.0.0.1") + struct.pack(">H", self.port) + varint(2))
            # 1.19+ adds an optional account id after the name.
            self._send(0x00, text(self.name_) + (b"\x00" if self.ids["protocol"] >= 760 else b""))
            while True:
                packet, data = self._read_packet()
                if packet == 0x03:
                    self.threshold = read_varint(data, 0)[0]
                elif packet == 0x02:
                    self.playing = True
                    break
                elif packet == 0x04:  # plugin request: not understood
                    self._send(0x02, varint(read_varint(data, 0)[0]) + b"\x00")
                elif packet == 0x00:
                    raise ConnectionError("login refused: " + data.decode("utf-8", "replace"))
            threading.Thread(target=self._walk, daemon=True).start()
            while not self.stopping:
                self._handle(*self._read_packet())
        except Exception as e:
            if not self.stopping:
                self.error = "%s: %s" % (type(e).__name__, e)
            self.joined.set()

    def _handle(self, packet, data):
        ids = self.ids
        if packet == ids["keep"]:
            self._send(ids["keep_reply"], data[:8])
        elif packet == ids["ping"]:
            self._send(ids["pong"], data[:4])
        elif packet == ids["pos"]:
            x, y, z, yaw, pitch, flags = struct.unpack(">dddffB", data[:33])
            teleport, _ = read_varint(data, 33)
            old = self.position or (0.0, 0.0, 0.0)
            x, y, z = [v + (old[i] if flags & (1 << i) else 0.0) for i, v in enumerate((x, y, z))]
            self.position = self.centre = (x, y, z)
            self.teleports += 1
            self._send(0x00, varint(teleport))
            self._send(ids["move_look"], struct.pack(">dddffB", x, y, z, 0.0, 0.0, 1))
            self.joined.set()
        elif packet == ids["health"]:
            if struct.unpack(">f", data[:4])[0] <= 0.0:
                self.deaths += 1
                self._send(ids["respawn"], varint(0))
        elif packet == ids["kick"]:
            raise ConnectionError("kicked: " + data.decode("utf-8", "replace"))

    def _walk(self):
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
                self._send(self.ids["move"], struct.pack(">dddB", x, cy, z, 1))
            except OSError:
                return


def join(count, version, port=25566):
    players = []
    for i in range(count):
        bot = Bot("Bot%02d" % i, version, port)
        bot.start()
        if not bot.joined.wait(150) or bot.error:
            raise RuntimeError("%s could not join: %s" % (bot.name_, bot.error or "timeout"))
        players.append(bot)
        time.sleep(0.2)
    return players
