#!/usr/bin/env python3
"""Serve the LiquidDroid debug preview through a private, loopback-only session."""

import argparse
import hmac
import json
import math
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import struct
import subprocess
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = Path(__file__).resolve().parent
APP = "dev.liquiddroid.preview"
ADB_HOST = ("127.0.0.1", 5037)
IDS = frozenset("""
    app theme host pane wallpaper wallpaper-layer portable button icon icon-button badge
    switch slider adaptive-slider volume-slider stepper segments material select calendar
    month-year date time date-time timer countdown wheel color-well color toolbar dock
    tab-host scaffold list alert sheet menu menu-item menu-separator native editor swipe
    reorder progress refresh message page-control popover search actions unavailable
""".split())
TOUCH = {"down": 2, "move": 3, "up": 4, "cancel": 5}
STATIC = {
    "/": ("text/html; charset=utf-8", ROOT / "index.html"),
    "/viewer.css": ("text/css; charset=utf-8", ROOT / "viewer.css"),
    "/viewer.mjs": ("text/javascript; charset=utf-8", ROOT / "viewer.mjs"),
    "/showcase.mjs": ("text/javascript; charset=utf-8", ROOT / "showcase.mjs"),
}


class BridgeError(Exception):
    pass


def device_guard(serial, avd):
    match = re.fullmatch(r"emulator-(\d{4})", serial, re.ASCII)
    if not match or not 5556 <= int(match[1]) <= 5682 or int(match[1]) % 2:
        raise BridgeError("Specify a dedicated emulator serial, e.g. emulator-5580. Port 5554 is reserved.")
    if not re.fullmatch(r"LiquidDroid[A-Za-z0-9_-]{1,48}", avd):
        raise BridgeError("Use a dedicated temporary AVD with a name such as LiquidDroidPreview.")


def start_preview(serial, avd, component, key):
    device_guard(serial, avd)
    if component not in IDS:
        raise BridgeError("Unknown component.")
    adb = shutil.which("adb")
    if not adb:
        raise BridgeError("Put the Android SDK platform-tools directory on PATH.")
    env = {k: v for k, v in os.environ.items() if not k.startswith(("ADB_SERVER", "ANDROID_ADB_SERVER"))
           and k != "ANDROID_SERIAL"}

    def command(*args):
        try:
            outcome = subprocess.run(
                [adb, "-H", ADB_HOST[0], "-P", str(ADB_HOST[1]), "-s", serial, *args],
                env=env, stdin=subprocess.DEVNULL, capture_output=True, timeout=12, text=True,
            )
        except (OSError, subprocess.TimeoutExpired):
            raise BridgeError("The selected emulator did not respond to local ADB.") from None
        if outcome.returncode:
            raise BridgeError("Check the selected AVD, its exact name and its local ADB connection.")
        return outcome.stdout.strip()

    # No default device, discovery command, package installation or network transport.
    if command("emu", "avd", "name").splitlines() not in ([avd], [avd, "OK"]):
        raise BridgeError("The selected emulator is not running the named temporary AVD.")
    if not any(command("shell", "getprop", name) == "1" for name in ("ro.kernel.qemu", "ro.boot.qemu")):
        raise BridgeError("The target is not an Android emulator.")
    sdk = command("shell", "getprop", "ro.build.version.sdk")
    if not sdk.isdecimal() or int(sdk) < 31:
        raise BridgeError("The emulator must run Android 12 or newer.")
    result = command("shell", "am", "start", "-W", "-n", APP + "/.PreviewActivity",
                     "-a", "android.intent.action.VIEW", "-d", "liquiddroid-preview://component/" + component,
                     "--es", APP + ".BRIDGE", key)
    if "Status: ok" not in result:
        raise BridgeError("Install the preview debug APK on the dedicated AVD first.")


def exact(stream, size):
    data = bytearray()
    while len(data) < size:
        chunk = stream.recv(size - len(data))
        if not chunk:
            raise BridgeError("The preview disconnected. Restart the local viewer.")
        data.extend(chunk)
    return bytes(data)


def adb_service(stream, name):
    # ADB smart socket framing. Keeping this one connection avoids opening a
    # forwarded TCP port and spawning ADB processes on every pointer move.
    payload = name.encode("ascii")
    stream.sendall(f"{len(payload):04x}".encode("ascii") + payload)
    if exact(stream, 4) != b"OKAY":
        raise BridgeError("The ADB transport or debug app socket is unavailable.")


def connect(serial, key):
    for attempt in range(20):
        stream = socket.create_connection(ADB_HOST, timeout=3)
        try:
            adb_service(stream, "host:transport:" + serial)
            adb_service(stream, "localabstract:liquiddroid-preview-" + key[:16])
            stream.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
            stream.sendall(key.encode("ascii"))
            if exact(stream, 4) != bytes(4):
                raise BridgeError("The app declined the session.")
            return stream
        except (OSError, BridgeError):
            stream.close()
            if attempt == 19:
                raise BridgeError("Check that the preview is the debug build on the dedicated AVD.") from None
            time.sleep(.1)


def encode(request):
    """A closed protocol. No browser value ever becomes an ADB or shell argument."""
    if not isinstance(request, dict) or not isinstance(request.get("action"), str):
        raise ValueError
    action = request["action"]
    if action == "frame" and len(request) == 1:
        return b"\x01"
    if action == "open" and set(request) == {"action", "id"}:
        key = request["id"]
        if isinstance(key, str) and key in IDS:
            return struct.pack(">BH", 6, len(key)) + key.encode("ascii")
    if action in TOUCH and set(request) == {"action", "x", "y"}:
        point = request["x"], request["y"]
        if all(type(v) in (int, float) and 0 <= v <= 1 and math.isfinite(v) for v in point):
            return struct.pack(">Bff", TOUCH[action], *point)
    raise ValueError


class Session:
    def __init__(self, connection):
        self.stream = connection
        self.lock = threading.Lock()
        self.closed = False

    def send(self, packet):
        with self.lock:
            if self.closed:
                raise BridgeError("Session closed.")
            try:
                self.stream.sendall(packet)
                size = struct.unpack(">i", exact(self.stream, 4))[0]
                if size == -1:
                    return None
                if not 0 <= size <= 2_000_000 or (packet != b"\x01" and size):
                    raise BridgeError("Invalid frame.")
                return exact(self.stream, size)
            except (OSError, BridgeError):
                self.stream.close()
                self.closed = True
                raise BridgeError("Session disconnected.") from None

    def close(self):
        with self.lock:
            if not self.closed:
                self.closed = True
                try:
                    self.stream.sendall(b"\x07")
                except OSError:
                    pass
                self.stream.close()

class Viewer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, session, component):
        self.session = session
        self.token = secrets.token_hex(32)
        self.component = component
        self.assets = {path: (kind, file.read_bytes()) for path, (kind, file) in STATIC.items()}
        super().__init__(("127.0.0.1", 0), Request)
        self.host = "127.0.0.1:" + str(self.server_port)
        self.origin = "http://" + self.host


class Request(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def setup(self):
        super().setup()
        self.connection.settimeout(8)
        self.connection.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)

    def log_message(self, *_args):
        pass  # Never log session headers, frames or touch coordinates.

    def reply(self, status, data=b"", kind="text/plain"):
        self.send_response(status)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("Cross-Origin-Resource-Policy", "same-origin")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; "
                         "img-src 'self' blob:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        if status >= 400:
            self.close_connection = True
            self.send_header("Connection", "close")
        self.end_headers()
        if data:
            self.wfile.write(data)

    def local(self):
        return (self.client_address[0] == "127.0.0.1" and self.headers.get_all("Host") == [self.server.host]
                and "Transfer-Encoding" not in self.headers)

    def do_GET(self):
        if not self.local() or "Content-Length" in self.headers:
            return self.reply(403)
        if self.path == "/favicon.ico":
            return self.reply(204)
        if self.path not in self.server.assets:
            return self.reply(404)
        kind, data = self.server.assets[self.path]
        self.reply(200, data, kind)

    def do_POST(self):
        token = self.headers.get("X-Preview-Key", "")
        if (not self.local() or self.path != "/session"
                or self.headers.get_all("Origin") != [self.server.origin]
                or self.headers.get("Sec-Fetch-Site", "same-origin") != "same-origin"
                or self.headers.get("Content-Type") != "application/json"
                or not token.isascii() or not hmac.compare_digest(token, self.server.token)):
            return self.reply(403)
        lengths = self.headers.get_all("Content-Length", [])
        if len(lengths) != 1 or not re.fullmatch(r"[0-9]{1,3}", lengths[0]) or int(lengths[0]) > 256:
            return self.reply(400)
        try:
            body = json.loads(self.rfile.read(int(lengths[0])))
            if body == {"action": "selected"}:
                return self.reply(200, self.server.component.encode("ascii"))
            packet = encode(body)
        except (ValueError, UnicodeError, RecursionError):
            return self.reply(400)
        try:
            frame = self.server.session.send(packet)
        except BridgeError:
            return self.reply(503)
        if frame is None:
            return self.reply(409)
        if packet[0] == 6:
            self.server.component = body["id"]
        if frame:
            return self.reply(200, frame, "image/jpeg")
        self.reply(204)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Dedicated temporary emulator, e.g. emulator-5580")
    parser.add_argument("--avd", required=True, help="Exact name of that AVD, e.g. LiquidDroidPreview")
    parser.add_argument("--component", choices=sorted(IDS), default="dock")
    args = parser.parse_args()
    key = secrets.token_hex(32)
    start_preview(args.serial, args.avd, args.component, key)
    session = Session(connect(args.serial, key))
    try:
        with Viewer(session, args.component) as server:
            print("Open this private URL on this computer. Keep the URL private and stop with Ctrl+C.", flush=True)
            print(server.origin + "/#" + server.token, flush=True)
            server.serve_forever()
    finally:
        session.close()


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
    except (BridgeError, OSError) as error:
        sys.exit(str(error))
