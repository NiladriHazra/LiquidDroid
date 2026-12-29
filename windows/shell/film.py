"""Package lossless frames from the native renderer. No desktop input."""
from pathlib import Path
import struct
import sys
import zlib


def chunk(kind, data=b""):
    return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))


def pack(source, destination, observed=False):
    with source.open("rb") as stream, destination.open("wb") as out:
        w, h, fps, *count = map(int, stream.readline().split())
        if observed:
            if fps != 0 or len(count) != 1 or not 8 <= count[0] <= 192:
                raise ValueError("Invalid observed frame count")
            n = count[0]
        else:
            if fps != 60 or count:
                raise ValueError("Invalid sampled frame rate")
            n = 96
        if not (0 < w <= 1024 and 0 < h <= 1024):
            raise ValueError("Invalid native frame geometry")
        out.write(b"\x89PNG\r\n\x1a\n")
        out.write(chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)))
        out.write(chunk(b"acTL", struct.pack(">II", n, 0)))
        rows = []
        distinct = set()
        seq = 0
        for frame in range(n):
            delay, rate = (struct.unpack("<H", stream.read(2))[0], 1000) if observed else (1, fps)
            if not delay:
                raise ValueError("Zero frame delay")
            px = stream.read(w*h*4)
            if len(px) != w*h*4:
                raise ValueError("Truncated native frame")
            distinct.add(zlib.crc32(px))
            rgb = bytearray(w*h*3)
            rgb[0::3], rgb[1::3], rgb[2::3] = px[2::4], px[1::4], px[0::4]
            next_rows = [rgb[i:i+w*3] for i in range(0, len(rgb), w*3)]
            changed = [i for i in range(h) if not rows or next_rows[i] != rows[i]]
            rows = next_rows
            y0, y1 = (min(changed), max(changed)+1) if changed else (0, 1)
            ctrl = struct.pack(">IIIIIHHBB", seq, w, y1-y0, 0, y0, delay, rate, 0, 0)
            out.write(chunk(b"fcTL", ctrl))
            seq += 1
            compressed = zlib.compress(b"".join(b"\0"+row for row in rows[y0:y1]), 3)
            if frame:
                out.write(chunk(b"fdAT", struct.pack(">I", seq) + compressed))
                seq += 1
            else:
                out.write(chunk(b"IDAT", compressed))
        if stream.read(1) or len(distinct) < (8 if observed else 32):
            raise ValueError("Unexpected frame count or insufficient movement")
        out.write(chunk(b"IEND"))
        kind = "observed compositor frames" if observed else f"offscreen frames at {fps} samples/s"
        print(f"{n} {kind}, {len(distinct)} distinct frames")


if __name__ == "__main__":
    pack(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3:] == ['observed'])
