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
CHUNK_DATA = 0x20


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


def read_text(data, pos):
    length, pos = read_varint(data, pos)
    return data[pos:pos + length].decode("utf-8"), pos + length


def fml_reply(data):
    """Answers Forge's login handshake (FML2) the way a client with identical mods would.

    Returns the plugin response body, or None for a message outside the login wrapper.
    """
    channel, pos = read_text(data, 0)
    if channel != "fml:loginwrapper":
        return None
    target, pos = read_text(data, pos)
    _, pos = read_varint(data, pos)  # payload length
    # A mod's own login message is answered with Forge's acknowledgement as well: the server
    # only needs the message's number back to stop waiting for it.
    kind = data[pos] if target == "fml:handshake" else None
    pos += 1
    if kind == 1:  # server mod list: mods, channels with versions, registry names
        count, pos = read_varint(data, pos)
        mods = []
        for _ in range(count):
            name, pos = read_text(data, pos)
            mods.append(name)
        count, pos = read_varint(data, pos)
        channels = []
        for _ in range(count):
            name, pos = read_text(data, pos)
            version, pos = read_text(data, pos)
            channels.append((name, version))
        reply = bytearray([2]) + varint(len(mods))
        for name in mods:
            reply += text(name)
        reply += varint(len(channels))
        for name, version in channels:
            reply += text(name) + text(version)
        reply += varint(0)  # no registry markers: the client has nothing cached
    else:  # registry and config data: acknowledge
        reply = bytearray([99])
    return text("fml:handshake") + varint(len(reply)) + bytes(reply)


class Bot(threading.Thread):
    def __init__(self, name, port=25566, radius=12.0, forge=False):
        super().__init__(daemon=True)
        self.name_ = name
        self.port = port
        self.radius = radius
        self.forge = forge
        self.threshold = -1
        self.playing = False
        self.position = None
        self.joined = threading.Event()
        self.stopping = False
        self.heading = None  # radians: walk straight that way instead of in a circle
        self.error = None
        self.deaths = 0
        self.teleports = 0
        # A real client does not move inside a chunk it has not received; with this set, neither does the bot.
        self.wait_for_chunks = False
        self.chunks = set()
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
                head = zlib.decompressobj().decompress(data, 16)
                packet, at = read_varint(head, 0)
                if packet == CHUNK_DATA and self.wait_for_chunks:
                    self.chunks.add(struct.unpack_from(">ii", head, at))
                if self.playing and packet not in HANDLED:
                    return packet, b""
                data = zlib.decompress(data)
        packet, pos = read_varint(data, 0)
        if packet == CHUNK_DATA and self.wait_for_chunks:
            self.chunks.add(struct.unpack_from(">ii", data, pos))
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
            self.sock = socket.create_connection(("127.0.0.1", self.port), timeout=180)
            self.stream = self.sock.makefile("rb", 1 << 16)
            self._send(0x00, varint(PROTOCOL) + text("127.0.0.1\0FML2\0" if self.forge else "127.0.0.1") + struct.pack(">H", self.port) + varint(2))
            self._send(0x00, text(self.name_))
            while True:
                packet, data = self._read_packet()
                if packet == 0x03:
                    self.threshold = read_varint(data, 0)[0]
                elif packet == 0x02:
                    self.playing = True
                    break
                elif packet == 0x04:
                    message, pos = read_varint(data, 0)
                    reply = fml_reply(data[pos:]) if self.forge else None
                    self._send(0x02, varint(message) + (b"\x00" if reply is None else b"\x01" + reply))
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
            if self.heading is None:
                angle += 0.2 / self.radius
                x = cx + self.radius * (math.cos(angle) - 1.0)
                z = cz + self.radius * math.sin(angle)
            else:
                x = self.position[0] + 0.2 * math.cos(self.heading)
                z = self.position[2] + 0.2 * math.sin(self.heading)
            if self.wait_for_chunks and (math.floor(x) >> 4, math.floor(z) >> 4) not in self.chunks:
                continue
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


def join(count, port=25566, prefix="Bot", forge=False, wait_for_chunks=False):
    bots = []
    for i in range(count):
        bot = Bot("%s%02d" % (prefix, i), port, forge=forge)
        bot.wait_for_chunks = wait_for_chunks
        bot.start()
        if not bot.joined.wait(150) or bot.error:
            raise RuntimeError("%s could not join: %s" % (bot.name_, bot.error or "timeout"))
        bots.append(bot)
        time.sleep(0.2)
    return bots
