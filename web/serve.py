"""Local-only development server. Run next to the built site directory."""
from argparse import ArgumentParser
from functools import partial
from hashlib import sha256
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit
import errno
import os
import http.client
import webbrowser


def folder_id(directory):
    """Identify the served folder without exposing the local path in a header."""
    return sha256(os.fsencode(Path(directory).resolve())).hexdigest()


def encodings(header):
    """Order supported encodings by q-value with Brotli first on ties."""
    weights = {}
    for part in header.lower().split(","):
        coding, _, options = part.strip().partition(";")
        key, _, value = options.strip().partition("=")
        try:
            weights[coding.strip()] = float(value) if key.strip() == "q" else 1
        except ValueError:
            continue
    def q(name):
        return weights.get(name, weights.get("*", 0))
    return [key for key in sorted(("br", "gzip"), key=q, reverse=True) if 0 < q(key) <= 1]


class Handler(SimpleHTTPRequestHandler):
    extensions_map = {**SimpleHTTPRequestHandler.extensions_map, ".wasm": "application/wasm", ".js": "text/javascript"}

    def send_head(self):
        path = Path(self.translate_path(self.path))
        if path.suffix == ".wasm" and path.is_file():
            for coding in encodings(self.headers.get("Accept-Encoding", "")):
                ext = ".br" if coding == "br" else ".gz"
                compressed = path.with_suffix(".wasm" + ext)
                if not compressed.is_file() or compressed.stat().st_mtime < path.stat().st_mtime:
                    continue
                etag = f'"{coding}-{compressed.stat().st_mtime_ns:x}-{compressed.stat().st_size:x}"'
                if etag in self.headers.get("If-None-Match", "").split(", "):
                    self.send_response(304)
                    self.send_header("ETag", etag)
                    self.end_headers()
                    return None
                file = compressed.open("rb")
                stat = os.fstat(file.fileno())
                self.send_response(200)
                self.send_header("Content-Type", "application/wasm")
                self.send_header("Content-Length", str(stat.st_size))
                self.send_header("Content-Encoding", coding)
                self.send_header("ETag", etag)
                self.send_header("Last-Modified", self.date_time_string(stat.st_mtime))
                self.end_headers()
                return file
        return super().send_head()

    def end_headers(self):
        self.send_header("X-LiquidDroid-Studio", "1")
        path = urlsplit(self.path).path
        if path == "/index.html":
            self.send_header("X-LiquidDroid-Folder", folder_id(self.directory))
        if path.endswith(".wasm"):
            self.send_header("Vary", "Accept-Encoding")
        self.send_header("Cache-Control", "no-cache")
        self.send_header("X-Content-Type-Options", "nosniff")
        super().end_headers()


if __name__ == "__main__":
    default = Path(__file__).resolve().parent
    args = ArgumentParser(description=__doc__)
    args.add_argument("--port", default=4521, type=int)
    args.add_argument("--open", action="store_true", help="Open the preview or reuse a running server for this folder")
    options = args.parse_args()
    root = default / "build" / "site" if (default / "build.mjs").exists() else default / "site"
    if not (root / "liquiddroid" / "rune_bg.wasm").is_file():
        args.error("Build the site before starting the server")
    if not 0 <= options.port <= 65535:
        args.error("Use a port in the range 0–65535")
    def start(port):
        return ThreadingHTTPServer(("127.0.0.1", port), partial(Handler, directory=str(root)))
    try:
        server = start(options.port)
    except OSError as error:
        if error.errno != errno.EADDRINUSE or not options.open:
            raise
        # Extracted builds can have identical HTML but different JS or Wasm.
        existing = http.client.HTTPConnection("127.0.0.1", options.port, timeout=1)
        try:
            existing.request("HEAD", "/index.html")
            response = existing.getresponse()
            if (response.status == 200 and response.getheader("X-LiquidDroid-Studio") == "1"
                    and response.getheader("X-LiquidDroid-Folder") == folder_id(root)):
                webbrowser.open(f"http://127.0.0.1:{options.port}/")
                raise SystemExit(0)
        except (OSError, http.client.HTTPException):
            pass
        finally:
            existing.close()
        server = start(0)
    with server as http:
        address = f"http://127.0.0.1:{http.server_port}/"
        print(f"LiquidDroid   {address}", flush=True)
        if options.open:
            print("Keep this window open while previewing. Press Control-C to stop.", flush=True)
            webbrowser.open(address)
        try:
            http.serve_forever()
        except KeyboardInterrupt:
            pass
