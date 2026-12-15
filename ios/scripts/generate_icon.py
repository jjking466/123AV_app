#!/usr/bin/env python3
"""生成 App 图标占位图（纯标准库写 PNG，无第三方依赖）。

粉色底 + 白色播放三角，1024x1024。二进制不入库，CI 构建前运行本脚本生成。
"""
import struct
import zlib
from pathlib import Path

SIZE = 1024
BG = (231, 84, 128)      # #E75480
FG = (255, 255, 255)


def in_triangle(x: int, y: int) -> bool:
    """播放三角：顶点 (400,300) (400,724) (760,512)。"""
    x0, y0 = 400, 300
    x1, y1 = 400, 724
    x2, y2 = 760, 512
    if x < x0 or x > x2:
        return False
    t = (x - x0) / (x2 - x0)
    top = y0 + (y2 - y0) * t
    bottom = y1 + (y2 - y1) * t
    return top <= y <= bottom


def chunk(tag: bytes, data: bytes) -> bytes:
    return (struct.pack(">I", len(data)) + tag + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))


def main() -> None:
    rows = []
    for y in range(SIZE):
        row = bytearray([0])  # filter type 0
        for x in range(SIZE):
            row += bytes(FG if in_triangle(x, y) else BG)
        rows.append(bytes(row))
    raw = b"".join(rows)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")

    out = (Path(__file__).resolve().parent.parent
           / "123AV" / "Assets.xcassets" / "AppIcon.appiconset" / "icon-1024.png")
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(png)
    print(f"wrote {out} ({len(png)} bytes)")


if __name__ == "__main__":
    main()
