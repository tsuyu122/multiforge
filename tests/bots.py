"""Headless Minecraft 1.16.5 (protocol 754) players for load tests, offline mode only.

A bot logs in like a vanilla client, answers keep-alives and teleports, walks in a circle
around wherever the server puts it and respawns if it dies. It ignores world data.
"""
import math
import socket
import struct
import threading
import time
import zlib

PROTOCOL = 754
HANDLED = {0x19, 0x1F, 0x34, 0x49}


def varint(value):
    out = bytearray()
    value &= 0xFFFFFFFF
    while True:
        byte = value & 0x7F
        value >>= 7
        out.append(byte | (0x80 if value else 0))
        if not value:
            return bytes(out)


def read_varint(data, pos):
    result = shift = 0
    while True:
        byte = data[pos]
        pos += 1
        result |= (byte & 0x7F) << shift
        if not byte & 0x80:
            return result, pos
        shift += 7


def text(value):
    raw = value.encode("utf-8")
    return varint(len(raw)) + raw


class Bot(threading.Thread):
    def __init__(self, name, port=25566, radius=12.0):
        super().__init__(daemon=True)
        self.name_ = name
        self.port = port
        self.radius = radius
        self.threshold = -1
        self.playing = False
        self.position = None
        self.joined = threading.Event()
        self.stopping = False
        self.error = None
        self.deaths = 0
        self.teleports = 0
        self._send_lock = threading.Lock()

    def _recv(self, count):
        buf = self.stream.read(count)
        if len(buf) < count:
            raise EOFError("server closed the connection")
        return buf

    def _read_packet(self):
        """Returns (id, payload); the payload of a packet no bot handles is left compressed."""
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
                # Inflate only enough to see the id: chunk data is most of the traffic.
                packet, _ = read_varint(zlib.decompressobj().decompress(data, 8), 0)
                if self.playing and packet not in HANDLED:
                    return packet, b""
                data = zlib.decompress(data)
        packet, pos = read_varint(data, 0)
        return packet, data[pos:]

    def _send(self, packet, payload=b""):
        data = varint(packet) + payload
        if self.threshold >= 0:
            if len(data) >= self.threshold:
                data = varint(len(data)) + zlib.compress(data)
            else:
                data = varint(0) + data
        with self._send_lock:
            self.sock.sendall(varint(len(data)) + data)

    def run(self):
        try:
            self.sock = socket.create_connection(("127.0.0.1", self.port), timeout=60)
            self.stream = self.sock.makefile("rb", 1 << 16)
            self._send(0x00, varint(PROTOCOL) + text("127.0.0.1") + struct.pack(">H", self.port) + varint(2))
            self._send(0x00, text(self.name_))
            while True:
                packet, data = self._read_packet()
                if packet == 0x03:
                    self.threshold = read_varint(data, 0)[0]
                elif packet == 0x02:
                    self.playing = True
                    break
                elif packet == 0x04:
                    # Forge asks for mod channels; a vanilla client answers "not understood".
                    message = read_varint(data, 0)[0]
                    self._send(0x02, varint(message) + b"\x00")
                elif packet == 0x00:
                    raise ConnectionError("login refused: " + data.decode("utf-8", "replace"))
            walker = threading.Thread(target=self._walk, daemon=True)
            walker.start()
            while not self.stopping:
                self._handle(*self._read_packet())
        except Exception as e:
            if not self.stopping:
                self.error = "%s: %s" % (type(e).__name__, e)
            self.joined.set()

    def _handle(self, packet, data):
        if packet == 0x1F:  # keep alive
            self._send(0x10, data[:8])
        elif packet == 0x34:  # player position and look
            x, y, z, yaw, pitch, flags = struct.unpack(">dddffB", data[:33])
            teleport, _ = read_varint(data, 33)
            old = self.position or (0.0, 0.0, 0.0)
            x, y, z = [v + (old[i] if flags & (1 << i) else 0.0) for i, v in enumerate((x, y, z))]
            self.position = (x, y, z)
            self.centre = (x, y, z)
            self.teleports += 1
            self._send(0x00, varint(teleport))
            self._send(0x13, struct.pack(">dddffB", x, y, z, 0.0, 0.0, 1))
            self.joined.set()
        elif packet == 0x49:  # update health
            if struct.unpack(">f", data[:4])[0] <= 0.0:
                self.deaths += 1
                self._send(0x04, varint(0))
        elif packet == 0x19:  # disconnect
            raise ConnectionError("kicked: " + data.decode("utf-8", "replace"))

    def _walk(self):
        angle = 0.0
        while not self.stopping:
            time.sleep(0.05)
            if self.position is None:
                continue
            cx, cy, cz = self.centre
            # About walking speed, 4 blocks a second.
            angle += 0.2 / self.radius
            x = cx + self.radius * (math.cos(angle) - 1.0)
            z = cz + self.radius * math.sin(angle)
            self.position = (x, cy, z)
            try:
                self._send(0x12, struct.pack(">dddB", x, cy, z, 1))
            except OSError:
                return

    def stop(self):
        self.stopping = True
        try:
            self.sock.shutdown(socket.SHUT_RDWR)
            self.sock.close()
        except OSError:
            pass


def join(count, port=25566, prefix="Bot"):
    bots = []
    for i in range(count):
        bot = Bot("%s%02d" % (prefix, i), port)
        bot.start()
        if not bot.joined.wait(30) or bot.error:
            raise RuntimeError("%s could not join: %s" % (bot.name_, bot.error or "timeout"))
        bots.append(bot)
        time.sleep(0.2)
    return bots
