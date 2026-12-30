#!/usr/bin/env python3
# Copyright (c) 2026 Retro-reing <retro@nextwired.com>
"""
Generate a zlib-compressed BIZ UDGothic font overlay for NEC PC-8801 (QUASI88 | Re).

Uses the exact same rasterization settings as X68K | Re and NP2 KAI | Re:
  - Pillow FreeType grayscale antialiasing with threshold 120 for 16x16 Kanji;
    crisp 1bpp for 8x8 ANK
  - Horizontal centering via getbbox(..., anchor="ls") and centered vertical baseline
  - Font sizes: 8x8 -> 8px, 16x16 -> 15px

Output format (pc88_bizud_font.zbin):
  - 32-byte header:
      b"PC88UD01" (8 bytes)
      uint32_le(ank_size = 2048)          # 256 * 8 bytes
      uint32_le(kanji1_size = 131072)     # 65536 * 2 bytes
      uint32_le(kanji2_size = 131072)     # 65536 * 2 bytes
      uint32_le(ank_mask_size = 32)       # 1 bit per 8-byte ANK char
      uint32_le(kanji1_mask_size = 512)   # 1 bit per 32-byte (16-word) Kanji slot
      uint32_le(kanji2_mask_size = 512)   # 1 bit per 32-byte (16-word) Kanji slot
  - zlib stream (level 9) containing:
      ank_buf (2048) + kanji1_buf (131072) + kanji2_buf (131072)
      + ank_mask (32) + kanji1_mask (512) + kanji2_mask (512)
"""

from __future__ import annotations

import argparse
import os
import struct
import zlib
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

DEFAULT_FONT_PATH = r"C:\Windows\Fonts\BIZ-UDGothicR.ttc"
SCRIPT_DIR = Path(__file__).resolve().parent
ROOT_DIR = SCRIPT_DIR.parent
DEFAULT_OUT_PATH = (
    ROOT_DIR / "android" / "app" / "src" / "main" / "assets" / "fonts" / "pc88_bizud_font.zbin"
)

ANK_SIZE = 256 * 8           # 2048 bytes
KANJI_SIZE = 65536 * 2       # 131072 bytes each
ANK_MASK_SIZE = 256 // 8     # 32 bytes
KANJI_MASK_SIZE = 4096 // 8  # 512 bytes (1 bit per 16-word / 32-byte slot)


def jis2sjis(jis: int) -> int:
    low = jis & 0x7F
    high = (jis >> 8) & 0x7F
    low += ((high & 1) - 1) & 0x5E
    if low >= 0x60:
        low += 1
    high += 0x121
    low += 0x1F
    high >>= 1
    high ^= 0x20
    return ((high & 0xFF) << 8) | (low & 0xFF)


def decode_ank(code: int) -> str | None:
    if 0x20 <= code <= 0x7E:
        if code == 0x5C:
            return "\u00a5"  # Yen sign
        if code == 0x7E:
            return "\u203e"  # Overline
        return chr(code)
    if 0xA1 <= code <= 0xDF:
        try:
            return bytes([code]).decode("cp932")
        except UnicodeDecodeError:
            return None
    return None


def decode_jis(jis: int) -> str | None:
    sjis = jis2sjis(jis)
    b = bytes([(sjis >> 8) & 0xFF, sjis & 0xFF])
    try:
        ch = b.decode("cp932")
        if len(ch) == 1:
            return ch
    except UnicodeDecodeError:
        pass
    h = (jis >> 8) & 0x7F
    l = jis & 0x7F
    try:
        ch = bytes([0x80 | h, 0x80 | l]).decode("euc_jp")
        if len(ch) == 1:
            return ch
    except UnicodeDecodeError:
        pass
    return None


def render_glyph_1bit(
    ch: str,
    width: int,
    height: int,
    font: ImageFont.FreeTypeFont,
    baseline_y: int,
    threshold: int,
    allow_blank: bool = False,
) -> bytes | None:
    try:
        bbox = font.getbbox(ch, anchor="ls")
    except Exception:
        bbox = None

    row_bytes = (width + 7) // 8
    if bbox is None:
        return b"\x00" * (row_bytes * height) if allow_blank else None

    gw = bbox[2] - bbox[0]
    gh = bbox[3] - bbox[1]
    if gw <= 0 or gh <= 0:
        return b"\x00" * (row_bytes * height) if allow_blank else None

    draw_x = -bbox[0] if gw >= width else (width - gw) // 2 - bbox[0]
    draw_y = baseline_y
    if draw_y + bbox[1] < 0:
        draw_y = -bbox[1]
    if draw_y + bbox[3] > height:
        draw_y = height - bbox[3]

    if height <= 8:
        img = Image.new("1", (width, height), 0)
        draw = ImageDraw.Draw(img)
        draw.text((draw_x, draw_y), ch, font=font, fill=1, anchor="ls")
        px = img.load()
        out = bytearray(row_bytes * height)
        any_on = False
        for y in range(height):
            for x in range(width):
                if px[x, y]:
                    out[y * row_bytes + (x >> 3)] |= 0x80 >> (x & 7)
                    any_on = True
    else:
        img = Image.new("L", (width, height), 0)
        draw = ImageDraw.Draw(img)
        draw.text((draw_x, draw_y), ch, font=font, fill=255, anchor="ls")
        px = img.load()
        grid = [[px[x, y] for x in range(width)] for y in range(height)]
        out = bytearray(row_bytes * height)
        any_on = False
        max_val = 0
        hi = threshold
        lo = 88
        for y in range(height):
            for x in range(width):
                v = grid[y][x]
                if v > max_val:
                    max_val = v
                on = False
                if v >= hi:
                    on = True
                elif v >= lo:
                    l = grid[y][x - 1] if x > 0 else 0
                    r = grid[y][x + 1] if x < width - 1 else 0
                    u = grid[y - 1][x] if y > 0 else 0
                    d = grid[y + 1][x] if y < height - 1 else 0
                    h_peak = (
                        (v >= l and v > r)
                        or (v > l and v >= r)
                        or (v == l and v > r and (x < 2 or grid[y][x - 2] < v))
                    )
                    v_peak = (
                        (v >= u and v > d)
                        or (v > u and v >= d)
                        or (v == u and v > d and (y < 2 or grid[y - 2][x] < v))
                    )
                    if (h_peak and l < hi and r < hi) or (v_peak and u < hi and d < hi):
                        on = True
                if on:
                    out[y * row_bytes + (x >> 3)] |= 0x80 >> (x & 7)
                    any_on = True
        if not any_on and not allow_blank and max_val > 0:
            fb_thresh = max(16, max_val // 2)
            for y in range(height):
                for x in range(width):
                    if grid[y][x] >= fb_thresh:
                        out[y * row_bytes + (x >> 3)] |= 0x80 >> (x & 7)
                        any_on = True

    if not any_on and not allow_blank:
        return None
    return bytes(out)


def is_valid_pc88_non_kanji(code: int) -> bool:
    return (
        (0x2121 <= code <= 0x217E)
        or (0x2221 <= code <= 0x222E)
        or (0x2330 <= code <= 0x2339)
        or (0x2341 <= code <= 0x235A)
        or (0x2361 <= code <= 0x237A)
        or (0x2421 <= code <= 0x2473)
        or (0x2521 <= code <= 0x2576)
        or (0x2621 <= code <= 0x2638)
        or (0x2641 <= code <= 0x2658)
        or (0x2721 <= code <= 0x2741)
        or (0x2751 <= code <= 0x2771)
    )


def pc88_kanji_addr(code: int) -> tuple[int, int] | None:
    """Return (bank: 0=KANJI1 / 1=KANJI2, base_word) matching QUASI88 q8tk-glib.c."""
    if is_valid_pc88_non_kanji(code):
        addr = ((code & 0x0060) << 7) | ((code & 0x0700) << 1) | ((code & 0x001F) << 4)
        return (0, addr)
    if 0x3021 <= code <= 0x4F53:
        addr = ((code & 0x0060) << 9) | ((code & 0x1F00) << 1) | ((code & 0x001F) << 4)
        return (0, addr)
    if 0x5021 <= code <= 0x6F7E:
        addr = (
            ((code & 0x0060) << 9)
            | ((code & 0x0F00) << 1)
            | ((code & 0x001F) << 4)
            | (code & 0x2000)
        )
        return (1, addr)
    if 0x7021 <= code <= 0x737E:
        addr = ((code & 0x0060) << 7) | ((code & 0x0700) << 1) | ((code & 0x001F) << 4)
        return (1, addr)
    return None


def write_kanji(
    kanji_buf: bytearray,
    mask_buf: bytearray,
    base_word: int,
    glyph_32: bytes,
    set_mask: bool = True,
) -> None:
    if base_word + 16 > 65536:
        return
    for row in range(16):
        kanji_buf[(base_word + row) * 2 + 0] = glyph_32[row * 2 + 0]
        kanji_buf[(base_word + row) * 2 + 1] = glyph_32[row * 2 + 1]
    if set_mask:
        slot = base_word >> 4  # 0..4095
        mask_buf[slot >> 3] |= 1 << (slot & 7)


def print_ank_sample(buf: bytearray, code: int, label: str) -> None:
    print(f"--- ANK 8x8 0x{code:02X} ({label}) ---")
    off = code * 8
    for y in range(8):
        b = buf[off + y]
        print("".join("#" if (b & (0x80 >> x)) else "." for x in range(8)))


def print_jis_sample(kanji1: bytearray, code: int, label: str) -> None:
    info = pc88_kanji_addr(code)
    if info is None:
        return
    _, base_word = info
    print(f"--- JIS 16x16 0x{code:04X} ({label}) word=0x{base_word:04X} ---")
    for y in range(16):
        word = (kanji1[(base_word + y) * 2] << 8) | kanji1[(base_word + y) * 2 + 1]
        print("".join("#" if (word & (0x8000 >> x)) else "." for x in range(16)))


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate PC-88 BIZ UDGothic font overlay.")
    parser.add_argument("--ttf", type=Path, default=Path(DEFAULT_FONT_PATH))
    parser.add_argument("--index", type=int, default=0)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT_PATH)
    args = parser.parse_args()

    if not os.path.exists(args.ttf):
        raise FileNotFoundError(f"Font not found: {args.ttf}")

    def center_baseline(cell_h: int, f: ImageFont.FreeTypeFont) -> int:
        ascent, descent = f.getmetrics()
        return (cell_h - (ascent + descent)) // 2 + ascent

    f_8x8 = ImageFont.truetype(str(args.ttf), size=8, index=args.index)
    f_16x16 = ImageFont.truetype(str(args.ttf), size=15, index=args.index)
    base_8x8 = center_baseline(8, f_8x8)
    base_16x16 = center_baseline(16, f_16x16)
    print(f"Loaded font: {f_16x16.getname()} (index={args.index})")

    ank_buf = bytearray(ANK_SIZE)
    kanji1_buf = bytearray(KANJI_SIZE)
    kanji2_buf = bytearray(KANJI_SIZE)
    ank_mask = bytearray(ANK_MASK_SIZE)
    kanji1_mask = bytearray(KANJI_MASK_SIZE)
    kanji2_mask = bytearray(KANJI_MASK_SIZE)

    # 1. ANK 8x8 (0x20..0x7E and 0xA1..0xDF; keep control/semigraphics unmasked)
    ank_count = 0
    for code in list(range(0x20, 0x7F)) + list(range(0xA1, 0xE0)):
        ch = decode_ank(code)
        if ch is None:
            continue
        g8 = render_glyph_1bit(ch, 8, 8, f_8x8, base_8x8, 138, allow_blank=(code == 0x20))
        if g8 is not None:
            ank_buf[code * 8 : code * 8 + 8] = g8
            ank_mask[code >> 3] |= 1 << (code & 7)
            ank_count += 1

    # 2. JIS Non-Kanji, Level 1 (KANJI1), and Level 2 (KANJI2)
    k1_count = 0
    k2_count = 0
    for h in range(0x21, 0x74):
        for l in range(0x21, 0x7F):
            code = (h << 8) | l
            info = pc88_kanji_addr(code)
            if info is None:
                continue
            ch = decode_jis(code)
            if ch is None:
                continue
            g16 = render_glyph_1bit(ch, 16, 16, f_16x16, base_16x16, 150, allow_blank=(code == 0x2121))
            if g16 is None:
                continue
            bank, base_word = info
            if bank == 0:
                write_kanji(kanji1_buf, kanji1_mask, base_word, g16, set_mask=True)
                k1_count += 1
            else:
                write_kanji(kanji2_buf, kanji2_mask, base_word, g16, set_mask=True)
                k2_count += 1

    # Ku 8 (0x2821..0x2840) box-drawing fallback into KANJI1 (unmasked so real KANJI1 wins)
    ku8_count = 0
    for l in range(0x21, 0x41):
        code = 0x2800 | l
        ch = decode_jis(code)
        if ch is None:
            continue
        g16 = render_glyph_1bit(ch, 16, 16, f_16x16, base_16x16, 150, allow_blank=False)
        if g16 is None:
            continue
        addr = ((code & 0x0060) << 7) | ((code & 0x0700) << 1) | ((code & 0x001F) << 4)
        # Note: 0x28xx overlaps 0x20xx in standard PC-88 formula only if unmasked; skip if slot already occupied
        if any(kanji1_buf[(addr + r) * 2] or kanji1_buf[(addr + r) * 2 + 1] for r in range(16)):
            continue
        write_kanji(kanji1_buf, kanji1_mask, addr, g16, set_mask=False)
        ku8_count += 1

    # Also mirror ANK 8x8 ASCII/Kana into KANJI1 half-width region? (PC-88 BASIC reads FONT.ROM for ANK)
    # Keep exact PC-88 hardware separation: ANK -> font_mem, Kanji -> kanji_rom[0..1].

    payload = bytes(ank_buf) + bytes(kanji1_buf) + bytes(kanji2_buf) + bytes(ank_mask) + bytes(kanji1_mask) + bytes(kanji2_mask)
    compressed = zlib.compress(payload, level=9)
    header = b"PC88UD01" + struct.pack(
        "<IIIIII",
        ANK_SIZE,
        KANJI_SIZE,
        KANJI_SIZE,
        ANK_MASK_SIZE,
        KANJI_MASK_SIZE,
        KANJI_MASK_SIZE,
    )

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_bytes(header + compressed)

    print(f"ANK 8x8 masked: {ank_count}")
    print(f"KANJI1 masked: {k1_count}, KANJI2 masked: {k2_count}, Ku8 fallback: {ku8_count}")
    print(f"Wrote {args.out} ({len(header) + len(compressed):,} bytes compressed, {len(payload):,} bytes raw)")

    print_ank_sample(ank_buf, ord("A"), "A")
    print_ank_sample(ank_buf, ord("0"), "0")
    print_ank_sample(ank_buf, 0xB1, "ｱ")
    print_jis_sample(kanji1_buf, 0x2422, "あ")
    print_jis_sample(kanji1_buf, 0x3441, "漢")


if __name__ == "__main__":
    main()
