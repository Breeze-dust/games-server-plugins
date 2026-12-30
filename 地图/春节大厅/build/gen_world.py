#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""春节主题小游戏服务器大厅 —— 世界生成脚本 v2（Java 1.21.1，只用原版方块）。

v2：扩大至 144×144；主殿曲顶（举折）；中央八角擂台+巨型灯笼；外圈一圈楼阁民居；
做旧噪点与渐变；删除与主殿中轴不平行的多余道路；天空孔明灯与高空灯串。

用法: python gen_world.py [输出目录]
"""
import io
import gzip
import json
import math
import struct
import sys
import time
import zipfile
import zlib
from pathlib import Path

from nbtlib import tag

HERE = Path(__file__).resolve().parent
WORLD_NAME = "SpringFestivalLobby"

B = {}       # (x,y,z) -> (name, ((k,v),...))
SIGNS = []

EXT0, EXT1 = -72, 71            # 世界范围 144×144（区块 -5..4）
PCX, PCZ = 0, 6                 # 广场 / 擂台中心
PLAZA_X0, PLAZA_X1 = -34, 34
PLAZA_Z0, PLAZA_Z1 = -31, 38
RING_ROAD_IN, RING_ROAD_OUT = 57, 63   # 环廊道
RING_IN, RING_OUT = 64, 70             # 外圈建筑带（内立面 |c|=64，外边界 70）


# ----------------------------------------------------------------------------
# 方块基础
# ----------------------------------------------------------------------------
def full(name):
    return name if ":" in name else "minecraft:" + name


def _norm(props):
    out = []
    for k, v in props.items():
        if isinstance(v, bool):
            v = "true" if v else "false"
        out.append((k, str(v)))
    return tuple(sorted(out))


def put(x, y, z, name, **props):
    B[(int(x), int(y), int(z))] = (full(name), _norm(props))


def erase(x, y, z):
    B.pop((int(x), int(y), int(z)), None)


def block_at(x, y, z):
    e = B.get((int(x), int(y), int(z)))
    return e[0] if e else None


def fill(x0, y0, z0, x1, y1, z1, name, **props):
    for x in range(min(x0, x1), max(x0, x1) + 1):
        for y in range(min(y0, y1), max(y0, y1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                put(x, y, z, name, **props)


def stair(x, y, z, name, facing, half="bottom", shape="straight"):
    put(x, y, z, name, facing=facing, half=half, shape=shape, waterlogged="false")


def slab(x, y, z, name, typ="bottom"):
    put(x, y, z, name, type=typ, waterlogged="false")


def lantern(x, y, z, hanging):
    put(x, y, z, "minecraft:lantern", hanging="true" if hanging else "false", waterlogged="false")


def fence_run(cells, mat="minecraft:crimson_fence", y=None):
    pts = set(cells)
    for (x, yy, z) in pts:
        nb = {}
        for name, (dx, dz) in (("north", (0, -1)), ("south", (0, 1)), ("west", (-1, 0)), ("east", (1, 0))):
            nb[name] = "true" if (x + dx, yy, z + dz) in pts else "false"
        put(x, yy, z, mat, north=nb["north"], east=nb["east"], south=nb["south"], west=nb["west"],
            waterlogged="false")


def h(x, z, salt=0):
    n = (x * 374761393 + z * 668265263 + salt * 1442695041 + 1013904223) & 0xffffffff
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    n = (n ^ (n >> 16)) & 0xffffffff
    return n / 4294967296.0


def sign(x, y, z, lines, color="gold", rotation=None, facing=None, wood="mangrove",
         glow=True, back_lines=None, back_color="black"):
    block = wood + ("_wall_sign" if facing else "_sign")
    props = {"waterlogged": "false"}
    if facing:
        props["facing"] = facing
    else:
        props["rotation"] = str(rotation if rotation is not None else 0)
    put(x, y, z, block, **props)
    SIGNS.append((x, y, z, list(lines), color, glow, list(back_lines) if back_lines else None, back_color))


# ----------------------------------------------------------------------------
# 做旧材质：噪点 + 上下渐变 + 雨痕
# ----------------------------------------------------------------------------
def aged_red(x, y, z, top_y):
    if y <= 67 and h(x // 2, z // 2, 310) < 0.55:
        return "minecraft:red_terracotta"
    n = h(x // 2, y // 2, (z // 2) + 300)
    if n < 0.14:
        return "minecraft:red_terracotta"
    if h(x, z, 333) < 0.05 and y >= top_y - 5:      # 檐下竖向雨痕
        return "minecraft:red_terracotta"
    if h(x, z, 331) < 0.05 and n < 0.35:
        return "minecraft:red_terracotta"
    return "minecraft:red_concrete"


def aged_marble(x, y, z):
    n = h(x, z, 620 + y)
    if n < 0.10:
        return "minecraft:quartz_bricks"
    if n < 0.16:
        return "minecraft:diorite"
    if n < 0.19 or n > 0.94:
        return "minecraft:calcite"
    return "minecraft:smooth_quartz"


def aged_white(x, y, z, top_y):
    if h(x // 2, z // 2, 771) < 0.07 and y < top_y - 1 and h(x, z, 772) < 0.7:   # 竖向水渍
        return "minecraft:light_gray_concrete"
    if y <= 66:
        return "minecraft:light_gray_concrete" if h(x // 2, z // 2, 773) < 0.5 else "minecraft:white_terracotta"
    if y <= 68 and h(x // 2, z // 2, 775) < 0.3:                                  # 墙脚返潮
        return "minecraft:white_terracotta"
    n = h(x // 2, y // 2, (z // 2) + 640)
    if n < 0.10:
        return "minecraft:white_terracotta"
    if n < 0.20:
        return "minecraft:light_gray_concrete"
    if n < 0.30:
        return "minecraft:calcite"
    if n < 0.46:
        return "minecraft:white_concrete"
    return "minecraft:smooth_quartz"


def band_mat(t):
    if t % 4 == 0:
        return "minecraft:gold_block"
    if t % 4 == 2:
        return "minecraft:white_concrete"
    if t % 7 == 1:
        return "minecraft:prismarine_bricks"
    return "minecraft:cyan_concrete"


# 屋顶（殿宇：青蓝琉璃瓦 + 深色瓦垄 + 金脊）
def palace_field(x, z, k, kmax):
    if x % 6 == 0:
        return "minecraft:dark_prismarine"
    r = h(x, z, 700 + k)
    if k >= kmax - 1 and r < 0.45:
        return "minecraft:dark_prismarine"
    if r < 0.12:
        return "minecraft:waxed_weathered_cut_copper"
    return "minecraft:waxed_oxidized_cut_copper"


def palace_stair(x, z, k, kmax, facing):
    rib = (x % 6 == 0) if facing in ("north", "south") else (z % 6 == 0)
    if rib:
        return "minecraft:dark_prismarine_stairs"
    r = h(x, z, 700 + k)
    if k >= kmax - 1 and r < 0.45:
        return "minecraft:dark_prismarine_stairs"
    if r < 0.12:
        return "minecraft:waxed_weathered_cut_copper_stairs"
    return "minecraft:waxed_oxidized_cut_copper_stairs"


# 屋顶（民居：黛瓦 + 苔檐）
def town_field(x, z, k, kmax):
    r = h(x, z, 800 + k)
    if k == 0 and h(x, z, 801) < 0.18:
        return "minecraft:mossy_stone_bricks"
    if r < 0.14:
        return "minecraft:cobbled_deepslate"
    if r < 0.34:
        return "minecraft:deepslate_bricks"
    return "minecraft:deepslate_tiles"


def town_stair(x, z, k, kmax, facing):
    r = h(x, z, 800 + k)
    if k == 0 and h(x, z, 801) < 0.18:
        return "minecraft:mossy_stone_brick_stairs"
    if r < 0.14:
        return "minecraft:cobbled_deepslate_stairs"
    if r < 0.34:
        return "minecraft:deepslate_brick_stairs"
    return "minecraft:deepslate_tile_stairs"


ROOF_STYLES = {
    "palace": (palace_field, palace_stair),
    "town": (town_field, town_stair),
}


def build_curved_roof(x0, x1, z0, z1, eave_y, sched, style, corner_mat="minecraft:gold_block",
                      ridge_mat=None):
    """举折曲面屋顶：按 sched 每层内收量（2=檐口平缓，1=斜坡，0=上部陡直）逐层收分。

    每层边界放朝内楼梯、四角放垂脊块、内部填实块。矩形沿任一轴退化到 1 行即收顶。
    返回 (kmax, 脊线信息)。
    """
    field, stair_fn = ROOF_STYLES[style]
    layers = []
    cur = 0
    k = 0
    while True:
        xa, xb, za, zb = x0 + cur, x1 - cur, z0 + cur, z1 - cur
        if xa > xb or za > zb:
            break
        layers.append((cur, xa, xb, za, zb))
        if za == zb or xa == xb:
            break
        cur += sched[k] if k < len(sched) else sched[-1]
        k += 1
    kmax = len(layers) - 1
    ridge = None
    for k, (inset, xa, xb, za, zb) in enumerate(layers):
        y = eave_y + k
        degenerate = (za == zb) or (xa == xb)
        if degenerate:
            ridge = (xa, xb, za, zb, y)
        for x in range(xa, xb + 1):
            for z in range(za, zb + 1):
                onb = (x in (xa, xb)) or (z in (za, zb))
                corner = (x in (xa, xb)) and (z in (za, zb))
                if degenerate:
                    put(x, y, z, ridge_mat if ridge_mat else field(x, z, k, kmax))
                elif not onb:
                    put(x, y, z, field(x, z, k, kmax))
                elif corner:
                    put(x, y, z, corner_mat)
                else:
                    if z == za:
                        facing = "south"
                    elif z == zb:
                        facing = "north"
                    elif x == xa:
                        facing = "east"
                    else:
                        facing = "west"
                    stair(x, y, z, stair_fn(x, z, k, kmax, facing), facing)
    return kmax, ridge


def eave_corners_up(x0, x1, z0, z1, eave_y, mat="minecraft:gold_block"):
    for cx in (x0, x1):
        for cz in (z0, z1):
            ox = -1 if cx == x0 else 1
            oz = -1 if cz == z0 else 1
            for (dx, dy, dz) in ((ox, 0, 0), (0, 0, oz), (ox, 0, oz),
                                 (ox, 1, oz), (2 * ox, 1, oz), (ox, 1, 2 * oz)):
                put(cx + dx, eave_y + dy, cz + dz, mat)


# ----------------------------------------------------------------------------
# 地面
# ----------------------------------------------------------------------------
TREE_PLANTERS = [(32, -29), (-32, -29), (32, 36), (-32, 36)]


def plaza_paving(x, z):
    dx, dz = x - PCX, z - PCZ
    r = math.hypot(dx, dz)
    if r <= 9.6:
        return "minecraft:polished_andesite"
    if r <= 12.4:
        if (x + z) % 4 == 0:
            return "minecraft:quartz_bricks"
        if h(x, z, 630) < 0.12:
            return "minecraft:diorite"
        return "minecraft:smooth_quartz"
    if r <= 14.4:
        ang = math.degrees(math.atan2(dz, dx)) % 45.0
        if abs(ang - 22.5) < 3.0:
            return "minecraft:gold_block"
        return "minecraft:red_terracotta" if h(x, z, 631) < 0.2 else "minecraft:red_concrete"
    if x <= PLAZA_X0 + 1 or x >= PLAZA_X1 - 1 or z <= PLAZA_Z0 + 1 or z >= PLAZA_Z1 - 1:
        if (x + z) % 9 == 0:
            return "minecraft:chiseled_stone_bricks"
        if h(x, z, 1) < 0.18:
            return "minecraft:mossy_stone_bricks"
        return "minecraft:stone_bricks"
    n = h(x, z, 2)
    if n < 0.48:
        return "minecraft:polished_andesite"
    if n < 0.76:
        return "minecraft:stone_bricks"
    if n < 0.86:
        return "minecraft:andesite"
    if n < 0.93:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:mossy_stone_bricks"


def path_block(x, z):
    n = h(x, z, 3)
    if n < 0.68:
        return "minecraft:stone_bricks"
    if n < 0.82:
        return "minecraft:polished_andesite"
    if n < 0.91:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:mossy_stone_bricks"


def ring_road_block(x, z):
    n = h(x, z, 4)
    if n < 0.52:
        return "minecraft:stone_bricks"
    if n < 0.68:
        return "minecraft:polished_andesite"
    if n < 0.78:
        return "minecraft:andesite"
    if n < 0.89:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:mossy_stone_bricks"


def court_block(x, z):
    if abs(x) == 12 or z in (39, 56):
        if (x + z) % 4 == 0:
            return "minecraft:chiseled_stone_bricks"
        return "minecraft:mossy_stone_bricks" if h(x, z, 5) < 0.15 else "minecraft:stone_bricks"
    return "minecraft:polished_andesite" if h(x, z, 6) < 0.65 else "minecraft:stone_bricks"


def ground_block(x, z):
    ax, az = abs(x), abs(z)
    if max(ax, az) >= RING_IN:
        return "minecraft:stone_bricks"
    if max(ax, az) >= RING_ROAD_IN:
        return ring_road_block(x, z)
    if PLAZA_X0 <= x <= PLAZA_X1 and PLAZA_Z0 <= z <= PLAZA_Z1:
        return plaza_paving(x, z)
    if -12 <= x <= 12 and 39 <= z <= 56:
        return court_block(x, z)
    if -57 <= x <= -35 and 5 <= z <= 7:
        return path_block(x, z)
    if 35 <= x <= 57 and 5 <= z <= 7:
        return path_block(x, z)
    if -57 <= x <= -35 and 29 <= z <= 31:
        return path_block(x, z)
    if -31 <= x <= 31 and -56 <= z <= -32:
        return "minecraft:stone_bricks"
    return "minecraft:grass_block"


def lamp_post(x, z, hgt=3):
    for y in range(65, 65 + hgt):
        put(x, y, z, "minecraft:smooth_quartz" if y > 65 else "minecraft:stone_bricks")
    lantern(x, 65 + hgt, z, hanging=False)


def build_ground():
    for x in range(EXT0, EXT1 + 1):
        for z in range(EXT0, EXT1 + 1):
            put(x, 62, z, "minecraft:stone")
            put(x, 63, z, "minecraft:dirt")
            put(x, 64, z, ground_block(x, z))
    for (tx, tz) in TREE_PLANTERS:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                put(tx + dx, 64, tz + dz, "minecraft:dirt" if dx == 0 and dz == 0 else "minecraft:stone_bricks")
    # 红毯：南北中轴（唯一正对主殿的道路）
    for z in list(range(-30, -3)) + list(range(16, 57)):
        for x in (-1, 0, 1):
            put(x, 65, z, "minecraft:red_carpet")
    # 东西向支路（通往两侧小游戏入口）
    for x in list(range(-57, -9)) + list(range(10, 58)):
        put(x, 65, 6, "minecraft:red_carpet")
    # 西侧模拟经营支路
    for x in range(-57, -34):
        put(x, 65, 30, "minecraft:red_carpet")
    # 出生小广场灯柱
    for (px, pz) in ((-11, 40), (11, 40), (-11, 55), (11, 55)):
        lamp_post(px, pz, 3)
    # 环廊道灯柱（四边）
    for u in (-40, -24, -8, 8, 24, 40):
        lamp_post(u, -60, 3)
        lamp_post(u, 60, 3)
        lamp_post(-60, u, 3)
        lamp_post(60, u, 3)


# ----------------------------------------------------------------------------
# 中央八角擂台 + 巨型灯笼塔
# ----------------------------------------------------------------------------
def build_arena():
    cx, cz = PCX, PCZ
    cells = set()
    for dx in range(-9, 10):
        for dz in range(-9, 10):
            if abs(dx) + abs(dz) <= 13:
                cells.add((dx, dz))
    rail_cells = []
    for (dx, dz) in sorted(cells):
        edge = any((dx + a, dz + b) not in cells for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        x, z = cx + dx, cz + dz
        if edge and ((abs(dx) <= 1 and abs(dz) == 9) or (abs(dz) <= 1 and abs(dx) == 9)):
            if dz == -9:
                facing = "south"
            elif dz == 9:
                facing = "north"
            elif dx == -9:
                facing = "east"
            else:
                facing = "west"
            stair(x, 65, z, "minecraft:quartz_stairs", facing)
            put(x, 65, z, "minecraft:quartz_stairs", facing=facing, half="bottom", shape="straight",
                waterlogged="false")
        elif edge:
            put(x, 65, z, aged_marble(x, 65, z))
            if (abs(dx), abs(dz)) in ((9, 4), (4, 9)):
                put(x, 66, z, "minecraft:smooth_quartz")
                put(x, 67, z, "minecraft:smooth_quartz")
                lantern(x, 68, z, hanging=False)
            else:
                rail_cells.append((x, 66, z))
        else:
            d = max(abs(dx), abs(dz))
            if d <= 4:
                put(x, 65, z, "minecraft:quartz_bricks" if h(x, z, 650) < 0.25 else "minecraft:smooth_quartz")
            else:
                put(x, 65, z, "minecraft:dark_oak_planks" if h(x, z, 652) < 0.12 else "minecraft:spruce_planks")
                if d == 6:
                    put(x, 66, z, "minecraft:red_carpet")
    fence_run(rail_cells, "minecraft:crimson_fence")
    # 须弥座
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(cx + dx, 67, cz + dz, "minecraft:red_terracotta")
            corner = abs(dx) == 1 and abs(dz) == 1
            put(cx + dx, 68, cz + dz, "minecraft:gold_block" if corner else "minecraft:red_concrete")
    # 灯杆
    for y in range(69, 75):
        put(cx, y, cz, "minecraft:red_concrete")
    put(cx, 71, cz, "minecraft:gold_block")
    put(cx, 75, cz, "minecraft:gold_block")
    # 金盖 76 / 82
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(cx + dx, 76, cz + dz, "minecraft:gold_block")
            put(cx + dx, 82, cz + dz, "minecraft:gold_block")
    # 灯身 77..81（5x5x5，切角）
    for y in range(77, 82):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if abs(dx) == 2 and abs(dz) == 2:
                    continue
                if dx == 0 and dz == 0:
                    put(cx, y, cz, "minecraft:shroomlight")
                else:
                    mat = "minecraft:red_stained_glass"
                    if y in (77, 81) and ((abs(dx) == 2 and dz == 0) or (abs(dz) == 2 and dx == 0)):
                        mat = "minecraft:gold_block"
                    put(cx + dx, y, cz + dz, mat)
    for y in range(83, 91):
        put(cx, y, cz, "minecraft:red_concrete")
    put(cx, 91, cz, "minecraft:gold_block")
    put(cx, 92, cz, "minecraft:gold_block")
    lantern(cx, 93, cz, hanging=False)
    # 四角灯柱与灯串
    posts = [(22, -29), (22, 37), (-22, -29), (-22, 37)]
    for (px, pz) in posts:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                put(px + dx, 64, pz + dz,
                    "minecraft:chiseled_stone_bricks" if dx == 0 or dz == 0 else "minecraft:stone_bricks")
        for y in range(65, 86):
            put(px, y, pz, "minecraft:quartz_pillar", axis="y")
        put(px, 86, pz, "minecraft:gold_block")
        lantern(px, 87, pz, hanging=False)
        chain_line(PCX, 91, PCZ, px, 87, pz, sag=2.4, lantern_every=4)


def chain_line(ax, ay, az, bx, by, bz, sag=2.0, lantern_every=4):
    n = max(abs(bx - ax), abs(bz - az))
    seen = set()
    for i in range(1, n):
        t = i / n
        x = round(ax + (bx - ax) * t)
        z = round(az + (bz - az) * t)
        y = round(ay + (by - ay) * t - sag * 4 * t * (1 - t))
        if (x, y, z) in seen:
            continue
        seen.add((x, y, z))
        if (x, y, z) not in B:
            put(x, y, z, "minecraft:chain", axis="y", waterlogged="false")
        if i % lantern_every == lantern_every - 1:
            if (x, y - 1, z) not in B:
                lantern(x, y - 1, z, hanging=True)


# ----------------------------------------------------------------------------
# 主殿「新春阁」（大号 + 举折曲顶）
# ----------------------------------------------------------------------------
TX0, TX1, TZ0, TZ1 = -31, 31, -56, -32       # 台基
HX0, HX1, HZ0, HZ1 = -26, 26, -53, -40       # 墙体
PORCH_Z = -35
HALL_PILLARS = (-26, -17, -9, 9, 17, 26)
HALL_WALL_TOP = 79
HALL_BEAM_Y = 80
HALL_EAVE_Y = 81
HALL_ROOF = (-30, 30, -57, -31)
HALL_ROOF_SCHED = [2, 2, 1, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1, 0]

FU = [
    "..#..#####.",
    ".#...#...#.",
    "##...#...#.",
    ".#...#####.",
    ".#.........",
    ".##.######.",
    ".#..#..#.#.",
    ".#..#..#.#.",
    ".#..######.",
    ".#..#..#.#.",
    ".#..######.",
]


def big_lantern_body(cx, y0, cz):
    for dy in range(3):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if dx == 0 and dz == 0:
                    put(cx, y0 + dy, cz, "minecraft:shroomlight")
                else:
                    put(cx + dx, y0 + dy, cz + dz, "minecraft:red_stained_glass")


def build_hall():
    # 1. 台基（做旧汉白玉）
    for x in range(TX0, TX1 + 1):
        for z in range(TZ0, TZ1 + 1):
            border = x in (TX0, TX1) or z in (TZ0, TZ1)
            if border:
                mat = "minecraft:quartz_bricks" if h(x, z, 660) > 0.2 else "minecraft:diorite"
            elif x % 4 == 0 and z % 4 == 0:
                mat = "minecraft:chiseled_quartz_block"
            else:
                mat = aged_marble(x, 65, z)
            put(x, 65, z, mat)
    for x in range(-5, 6):
        stair(x, 65, -31, "minecraft:quartz_stairs", "north")
    for sx in (-6, 6):
        put(sx, 65, -31, "minecraft:smooth_quartz")
        lantern(sx, 66, -31, hanging=False)

    # 2. 墙体（做旧红墙）
    for x in range(HX0, HX1 + 1):
        for y in range(66, HALL_WALL_TOP + 1):
            put(x, y, HZ0, aged_red(x, y, HZ0, HALL_WALL_TOP))
            put(x, y, HZ1, aged_red(x, y, HZ1, HALL_WALL_TOP))
    for z in range(HZ0, HZ1 + 1):
        for y in range(66, HALL_WALL_TOP + 1):
            put(HX0, y, z, aged_red(HX0, y, z, HALL_WALL_TOP))
            put(HX1, y, z, aged_red(HX1, y, z, HALL_WALL_TOP))

    # 3. 门洞与金门框
    for x in range(-3, 4):
        for y in range(66, 74):
            erase(x, y, HZ1)
    for y in range(66, 74):
        put(-4, y, HZ1, "minecraft:gold_block")
        put(4, y, HZ1, "minecraft:gold_block")
    for x in range(-4, 5):
        put(x, 74, HZ1, "minecraft:gold_block")

    # 4. 前墙 / 侧墙窗户
    for (a, b) in ((-8, -5), (5, 8), (-16, -11), (11, 16), (-24, -20), (20, 24)):
        mid = (a + b) // 2
        for x in range(a, b + 1):
            for y in range(70, 76):
                put(x, y, HZ1, "minecraft:crimson_fence" if x == mid else "minecraft:yellow_stained_glass")
            put(x, 69, HZ1, "minecraft:quartz_block")
    for sx in (HX0, HX1):
        for (a, b) in ((-50, -47), (-45, -42)):
            mid = (a + b) // 2
            for z in range(a, b + 1):
                for y in range(70, 76):
                    put(sx, y, z, "minecraft:crimson_fence" if z == mid else "minecraft:yellow_stained_glass")
                put(sx, 69, z, "minecraft:quartz_block")

    # 5. 后墙金「福」与金框
    for y in range(67, HALL_WALL_TOP + 1):
        for x in range(-7, 8):
            if abs(x) == 7 or y in (67, HALL_WALL_TOP):
                put(x, y, HZ0, "minecraft:gold_block")
    for row, line in enumerate(FU):
        y = 78 - row
        for col, ch in enumerate(line):
            if ch == "#":
                put(col - 5, y, HZ0, "minecraft:gold_block")

    # 6. 廊柱
    for px in HALL_PILLARS:
        put(px, 66, PORCH_Z, "minecraft:smooth_quartz")
        for y in range(67, HALL_WALL_TOP):
            put(px, y, PORCH_Z, "minecraft:red_concrete")
        put(px, HALL_WALL_TOP, PORCH_Z, "minecraft:gold_block")

    # 7. 额枋彩画带 + 天花板（y=80）
    for x in range(HX0, HX1 + 1):
        put(x, HALL_BEAM_Y, HZ0, band_mat(x))
        put(x, HALL_BEAM_Y, HZ1, band_mat(x))
        put(x, HALL_BEAM_Y, PORCH_Z, band_mat(x))
    for z in range(HZ0, HZ1 + 1):
        put(HX0, HALL_BEAM_Y, z, band_mat(z))
        put(HX1, HALL_BEAM_Y, z, band_mat(z))
    for x in range(HX0 + 1, HX1):
        for z in range(HZ0 + 1, PORCH_Z):
            if z == HZ1:
                continue
            put(x, HALL_BEAM_Y, z, "minecraft:spruce_planks")

    # 8. 举折曲顶
    rx0, rx1, rz0, rz1 = HALL_ROOF
    kmax, ridge = build_curved_roof(rx0, rx1, rz0, rz1, HALL_EAVE_Y, HALL_ROOF_SCHED, "palace")
    ra, rb, rza, rzb, ry = ridge
    for x in range(ra, rb + 1):
        put(x, ry + 1, rza, "minecraft:gold_block")
    for sx in (-1, 1):
        for (dx, dy) in ((17, 2), (18, 2), (18, 3), (19, 3)):
            put(sx * dx, ry + dy, rza, "minecraft:gold_block")
    put(0, ry + 2, rza, "minecraft:gold_block")
    put(0, ry + 3, rza, "minecraft:gold_block")
    eave_corners_up(rx0, rx1, rz0, rz1, HALL_EAVE_Y)
    for (cx, cz) in ((rx0, rz0), (rx0, rz1), (rx1, rz0), (rx1, rz1)):
        lantern(cx, HALL_EAVE_Y - 1, cz, hanging=True)
    for lx in (-25, -17, -9, 9, 17, 25):
        lantern(lx, HALL_EAVE_Y - 1, -32, hanging=True)

    # 9. 室内：红毯、条凳、条案、灯笼
    for z in range(-52, -31):
        for x in (-1, 0, 1):
            put(x, 66, z, "minecraft:red_carpet")
    for z in (-51, -50, -49, -46, -45, -44):
        stair(-12, 66, z, "minecraft:dark_oak_stairs", "east")
        stair(12, 66, z, "minecraft:dark_oak_stairs", "west")
    for tx in (-12, 12):
        put(tx, 66, -47, "minecraft:spruce_planks")
        put(tx, 67, -47, "minecraft:potted_cherry_sapling" if tx < 0 else "minecraft:potted_red_tulip")
    put(0, 74, -46, "minecraft:gold_block")
    big_lantern_body(0, 75, -46)
    put(0, 78, -46, "minecraft:gold_block")
    put(0, 79, -46, "minecraft:chain", axis="y", waterlogged="false")
    for lx in (-22, -16, -8, 8, 16, 22):
        put(lx, 79, -46, "minecraft:chain", axis="y", waterlogged="false")
        lantern(lx, 78, -46, hanging=True)

    # 10. 门廊：对联、匾额、大灯笼
    left_lines = ["阖家欢乐", "万事如意", "新春大吉"]
    right_lines = ["福满人间", "五谷丰登", "岁岁平安"]
    for i, y in enumerate((71, 72, 73)):
        sign(-9, y, PORCH_Z + 1, [left_lines[i]], color="gold", facing="south", wood="crimson")
        sign(9, y, PORCH_Z + 1, [right_lines[i]], color="gold", facing="south", wood="crimson")
    for x in range(-2, 3):
        for y in range(75, 78):
            if x in (-2, 2) or y in (75, 77):
                put(x, y, HZ1 + 1, "minecraft:gold_block")
            else:
                put(x, y, HZ1 + 1, "minecraft:crimson_planks")
    sign(0, 76, HZ1 + 2, ["新春阁"], color="gold", facing="south", wood="mangrove")
    for px in (-21, -13, 13, 21):
        put(px, 74, -36, "minecraft:gold_block")
        big_lantern_body(px, 75, -36)
        put(px, 78, -36, "minecraft:gold_block")
        put(px, 79, -36, "minecraft:chain", axis="y", waterlogged="false")


# ----------------------------------------------------------------------------
# 牌坊（Frame：axis='x' 平面 x=p 跨度沿 z；axis='z' 平面 z=p 跨度沿 x）
# ----------------------------------------------------------------------------
class Frame:
    def __init__(self, axis, p, base_s):
        self.axis = axis
        self.p = p
        self.s = base_s

    def xyz(self, u, y, w):
        if self.axis == "x":
            return (self.p + w, y, self.s + u)
        return (self.s + u, y, self.p + w)

    def put(self, u, y, w, name, **props):
        x, yy, z = self.xyz(u, y, w)
        put(x, yy, z, name, **props)

    def stair(self, u, y, w, name, facing):
        x, yy, z = self.xyz(u, y, w)
        stair(x, yy, z, name, facing)

    def dir_w(self, s):
        if self.axis == "x":
            return "east" if s > 0 else "west"
        return "south" if s > 0 else "north"

    def dir_u(self, s):
        if self.axis == "x":
            return "south" if s > 0 else "north"
        return "east" if s > 0 else "west"


def build_gate(axis, p, base_s, name_front, name_back, accent, color_front, color_back, front_w):
    F = Frame(axis, p, base_s)
    for su in (-4, 4):
        F.put(su, 65, 0, "minecraft:smooth_quartz")
        for y in range(66, 76):
            F.put(su, y, 0, "minecraft:red_concrete" if h(su, y, p + 900) > 0.15 else "minecraft:red_terracotta")
        F.put(su, 76, 0, accent)
    for u in range(-5, 6):
        if abs(u) in (0, 4):
            mat = "minecraft:gold_block"
        elif abs(u) == 2:
            mat = "minecraft:white_concrete"
        else:
            mat = "minecraft:cyan_concrete"
        F.put(u, 74, 0, mat)
    for u in range(-2, 3):
        F.put(u, 75, 0, accent if abs(u) == 2 else "minecraft:red_concrete")
    for u in range(-5, 6):
        if abs(u) == 5:
            mat = accent
        elif u == 0:
            mat = "minecraft:gold_block"
        else:
            mat = "minecraft:red_concrete"
        F.put(u, 76, 0, mat)
    fx, fy, fz = F.xyz(0, 75, front_w)
    sign(fx, fy, fz, [name_front], color=color_front, facing=F.dir_w(front_w), wood="mangrove")
    bx, by, bz = F.xyz(0, 75, -front_w)
    sign(bx, by, bz, [name_back], color=color_back, facing=F.dir_w(-front_w), wood="mangrove")
    # 曲顶：13×7，举折 [2,1,1]（檐口平缓、顶部陡）
    layers = [(0, -6, 6, -3, 3), (2, -4, 4, -1, 1), (3, -3, 3, 0, 0)]
    for k, (ins, u0, u1, w0, w1) in enumerate(layers):
        y = 77 + k
        degenerate = (w0 == w1)
        for u in range(u0, u1 + 1):
            for w in range(w0, w1 + 1):
                if degenerate:
                    F.put(u, y, w, "minecraft:dark_prismarine" if u % 4 == 0
                          else "minecraft:waxed_oxidized_cut_copper")
                    continue
                onb = u in (u0, u1) or w in (w0, w1)
                corner = u in (u0, u1) and w in (w0, w1)
                if not onb:
                    F.put(u, y, w, "minecraft:dark_prismarine" if u % 4 == 0
                          else "minecraft:waxed_oxidized_cut_copper")
                elif corner:
                    F.put(u, y, w, "minecraft:gold_block")
                else:
                    if w == w0:
                        facing = F.dir_w(1)
                    elif w == w1:
                        facing = F.dir_w(-1)
                    elif u == u0:
                        facing = F.dir_u(1)
                    else:
                        facing = F.dir_u(-1)
                    rib = (u % 4 == 0) if facing in ("north", "south") or axis == "z" else (w == 0)
                    if axis == "x":
                        rib = (u % 4 == 0) if facing in ("east", "west") else (w == 0)
                    mat = "minecraft:dark_prismarine_stairs" if rib else "minecraft:waxed_oxidized_cut_copper_stairs"
                    F.stair(u, y, w, mat, facing)
    for u in range(-3, 4):
        F.put(u, 80, 0, "minecraft:gold_block")
    for su in (-1, 1):
        for (du, dy) in ((3, 81), (4, 81), (4, 82)):
            F.put(su * du, dy, 0, "minecraft:gold_block")
    for su in (-1, 1):
        for sw in (-1, 1):
            u, w = 6 * su, 3 * sw
            y = 77
            for (du, dy, dw) in ((su, 0, 0), (0, 0, sw), (su, 0, sw),
                                 (su, 1, sw), (2 * su, 1, sw), (su, 1, 2 * sw)):
                F.put(u + du, y + dy, w + dw, "minecraft:gold_block")
    for su in (-3, 3, -5, 5):
        x, y, z = F.xyz(su, 73, 0)
        lantern(x, y, z, hanging=True)


def build_gate_displays():
    # --- 西：方块躲猫猫（x -56..-52, z 0..12）---
    for x in (-54, -53):
        for z in (9, 10):
            for y in (65, 66):
                put(x, y, z, "minecraft:hay_block", axis="y")
    for x in (-55, -54, -53):
        for z in (0, 1):
            for y in (65, 66):
                put(x, y, z, "minecraft:flowering_azalea_leaves" if h(x, z, y) < 0.6 else "minecraft:azalea_leaves",
                    persistent="true", distance="1", waterlogged="false")
    put(-55, 65, 11, "minecraft:barrel", facing="up")
    sign(-55, 65, 3, ["躲好别出声!"], color="green", rotation=12, wood="mangrove")

    # --- 东：小型肉鸽（x 52..56, z 0..12）---
    for z in (1, 11):
        for y in range(65, 70):
            put(54, y, z, "minecraft:cracked_stone_bricks" if y % 2 else "minecraft:stone_bricks")
    for z in range(1, 12):
        put(54, 70, z, "minecraft:mossy_stone_bricks" if z % 2 else "minecraft:stone_bricks")
    for (yy, zz) in ((65, 2), (65, 4), (65, 8), (65, 10), (66, 6)):
        put(55, yy, zz, "minecraft:amethyst_block")
    put(55, 65, 6, "minecraft:amethyst_block")
    put(55, 67, 6, "minecraft:end_rod", facing="up")
    put(56, 65, 3, "minecraft:purple_stained_glass")
    put(52, 65, 9, "minecraft:campfire", facing="south", lit="true", signal_fire="false", waterlogged="false")
    sign(54, 65, 4, ["勇者请进"], color="light_purple", rotation=4, wood="mangrove")

    # --- 西：模拟经营（x -56..-52, z 24..36）---
    for z in (33, 34):
        for x in (-55, -54, -53):
            if x == -54:
                put(x, 64, z, "minecraft:water", level="0")
                erase(x, 65, z)
            else:
                put(x, 64, z, "minecraft:farmland", moisture="7")
                put(x, 65, z, "minecraft:wheat", age="7")
    put(-56, 65, 35, "minecraft:composter", level="4")
    put(-52, 65, 35, "minecraft:barrel", facing="up")
    put(-52, 66, 35, "minecraft:emerald_block")
    sign(-52, 65, 32, ["开业大吉"], color="gold", rotation=12, wood="mangrove")


# ----------------------------------------------------------------------------
# 摊位
# ----------------------------------------------------------------------------
def build_stall(side, c, name, glyph, goods):
    near = 29 * side
    mid = 30 * side
    far = 31 * side
    zs = range(c - 2, c + 3)
    for z in (c - 2, c + 2):
        for x in (near, far):
            for y in (65, 66, 67):
                put(x, y, z, "minecraft:dark_oak_fence")
    for z in zs:
        for y in (65, 66, 67):
            put(far, y, z, "minecraft:spruce_planks" if y < 67 else "minecraft:dark_oak_planks")
        put(near, 65, z, "minecraft:spruce_planks")
        put(near, 66, z, "minecraft:red_carpet")
    for z in zs:
        mat = "minecraft:red_wool" if z % 2 == 0 else "minecraft:white_wool"
        for x in (near, mid, far):
            put(x, 68, z, mat)
        put(mid, 69, z, mat)
    sign(near, 66, c, [name], color="gold", rotation=(4 if side > 0 else 12), wood="mangrove")
    for z, (gname, gprops) in zip((c - 1, c + 1), goods):
        put(near, 66, z, gname, **gprops)
    for z in (c - 1, c + 1):
        lantern(near, 67, z, hanging=True)
    face = "west" if side > 0 else "east"
    sign(far - side, 66, c, [glyph], color="gold", facing=face, wood="crimson")


def build_stalls():
    def rc(n):
        return ("minecraft:red_candle", {"candles": str(n), "lit": "true", "waterlogged": "false"})

    def wc(n):
        return ("minecraft:white_candle", {"candles": str(n), "lit": "true", "waterlogged": "false"})

    def pot(block):
        return (block, {})

    west = [
        (-22, "糖葫芦", "甜", [rc(4), ("minecraft:cake", {})]),
        (-10, "春联", "福", [rc(2), pot("minecraft:potted_red_tulip")]),
        (20, "花灯", "灯", [("minecraft:lantern", {"hanging": "false", "waterlogged": "false"}), rc(3)]),
        (32, "年画", "春", [pot("minecraft:potted_cherry_sapling"), wc(2)]),
    ]
    east = [
        (-22, "年糕", "高", [("minecraft:cake", {}), wc(3)]),
        (-10, "剪纸", "花", [rc(3), pot("minecraft:potted_red_tulip")]),
        (20, "汤圆", "圆", [wc(4), ("minecraft:cake", {})]),
        (32, "饺子", "宝", [("minecraft:cake", {}), rc(1)]),
    ]
    for (c, name, glyph, goods) in west:
        build_stall(-1, c, name, glyph, goods)
    for (c, name, glyph, goods) in east:
        build_stall(1, c, name, glyph, goods)


# ----------------------------------------------------------------------------
# 外圈建筑：环绕一圈的两层民居（白墙黛瓦 + 马头墙）+ 四角角楼 + 四面城楼
# ----------------------------------------------------------------------------
class Side:
    def __init__(self, name):
        self.name = name

    def xy(self, u, y, w):
        if self.name == "N":
            return (u, y, -RING_IN - w)
        if self.name == "S":
            return (u, y, RING_IN + w)
        if self.name == "W":
            return (-RING_IN - w, y, u)
        return (RING_IN + w, y, u)

    def put(self, u, y, w, name, **props):
        x, yy, z = self.xy(u, y, w)
        put(x, yy, z, name, **props)

    def stair(self, u, y, w, name, facing):
        x, yy, z = self.xy(u, y, w)
        stair(x, yy, z, name, facing)

    def rect(self, u0, u1, w0, w1):
        a = self.xy(u0, 0, w0)
        b = self.xy(u1, 0, w1)
        return (min(a[0], b[0]), max(a[0], b[0]), min(a[2], b[2]), max(a[2], b[2]))

    def inward(self):
        return {"N": "south", "S": "north", "W": "east", "E": "west"}[self.name]

    def u_axis(self):
        return "x" if self.name in ("N", "S") else "z"


SHOP_NAMES = ["茶肆", "酒坊", "灯铺", "年货", "客栈", "书斋", "布庄", "糕饼",
              "纸鸢", "爆竹", "糖画", "面馆", "药铺", "戏台", "当铺", "米行"]


def build_ring_module(side, u0, u1, wall_top, eave_y, seed):
    uc = (u0 + u1) // 2
    # 后墙
    for u in range(u0, u1 + 1):
        for y in range(65, wall_top + 1):
            x, yy, z = side.xy(u, y, 6)
            side.put(u, y, 6, "minecraft:stone_bricks" if y == 65
                     else aged_white(x, yy, z, wall_top))
    # 前墙
    for u in range(u0, u1 + 1):
        x, yy, z = side.xy(u, 65, 0)
        side.put(u, 65, 0, "minecraft:mossy_stone_bricks" if h(x, 65, z) < 0.3 else "minecraft:stone_bricks")
        for y in range(66, wall_top + 1):
            xx, y2, zz = side.xy(u, y, 0)
            if y == 70:
                side.put(u, y, 0, "minecraft:dark_oak_planks")
            else:
                side.put(u, y, 0, aged_white(xx, y2, zz, wall_top))
    # 木柱
    for u in (u0, u1):
        for y in range(65, wall_top + 1):
            side.put(u, y, 0, "minecraft:dark_oak_log", axis="y")
    # 门（居中两格）+ 门环 + 门楣
    for u in (uc - 1, uc):
        for y in (66, 67, 68):
            side.put(u, y, 0, "minecraft:dark_oak_planks")
    side.put(uc - 1, 67, 0, "minecraft:gold_block")
    for u in range(uc - 2, uc + 2):
        side.put(u, 69, 0, "minecraft:stripped_dark_oak_log", axis=side.u_axis())
    # 店招（挂在门楣上）
    x, y, z = side.xy(uc, 69, -1)
    sign(x, y, z, [SHOP_NAMES[seed % len(SHOP_NAMES)]], color="gold", facing=side.inward(),
         wood="mangrove")
    # 一层窗（3 宽 × 2 高）
    for (a, b, m) in ((u0 + 1, u0 + 3, u0 + 2), (u1 - 3, u1 - 1, u1 - 2)):
        for u in range(a, b + 1):
            for y in (67, 68):
                side.put(u, y, 0, "minecraft:crimson_fence" if u == m else "minecraft:yellow_stained_glass")
    # 二层窗（3 宽 × 3 高）
    for (a, b, m) in ((u0 + 1, u0 + 3, u0 + 2), (u1 - 3, u1 - 1, u1 - 2)):
        for u in range(a, b + 1):
            for y in (72, 73, 74):
                if y <= wall_top:
                    side.put(u, y, 0, "minecraft:crimson_fence" if u == m else "minecraft:yellow_stained_glass")
    # 腰檐半砖
    for u in range(u0, u1 + 1):
        x, y, z = side.xy(u, 71, -1)
        slab(x, y, z, "minecraft:deepslate_brick_slab", "bottom")
    # 檐下小灯笼
    for u in (u0 + 1, u1 - 1):
        x, y, z = side.xy(u, eave_y - 1, -1)
        if (x, y, z) not in B:
            lantern(x, y, z, hanging=True)
    # 外侧立面窗（w=6）：让外圈从外侧看也有窗与灯
    for (a, b, m) in ((u0 + 1, u0 + 3, u0 + 2), (u1 - 3, u1 - 1, u1 - 2)):
        for u in range(a, b + 1):
            for y in (67, 68):
                side.put(u, y, 6, "minecraft:crimson_fence" if u == m else "minecraft:yellow_stained_glass")
            for y in (72, 73, 74):
                if y <= wall_top:
                    side.put(u, y, 6, "minecraft:crimson_fence" if u == m else "minecraft:yellow_stained_glass")
    for u in (u0 + 1, u1 - 1):
        x, y, z = side.xy(u, eave_y - 1, 7)
        if (x, y, z) not in B:
            lantern(x, y, z, hanging=True)
    # 黛瓦屋顶（举折）
    x0, x1, z0, z1 = side.rect(u0, u1, -1, 7)
    build_curved_roof(x0, x1, z0, z1, eave_y, [2, 1, 1], "town",
                      corner_mat="minecraft:deepslate_tiles", ridge_mat="minecraft:polished_deepslate")


def build_firewall(side, b, H):
    """马头墙：白墙阶梯山墙 + 黛瓦压顶。"""
    for w in range(-1, 8):
        if w in (2, 3, 4):
            top = H
        elif w in (1, 5):
            top = H - 1
        elif w in (0, 6):
            top = H - 2
        else:
            top = H - 3
        for y in range(65, top + 1):
            x, yy, z = side.xy(b, y, w)
            side.put(b, y, w, aged_white(x, yy, z, top))
        side.put(b, top, w, "minecraft:deepslate_tiles")
        x, y, z = side.xy(b, top + 1, w)
        slab(x, y, z, "minecraft:deepslate_brick_slab", "bottom")


def build_ring_row():
    for idx, sname in enumerate(("N", "S", "W", "E")):
        side = Side(sname)
        cursor = -61
        modules = []
        while cursor < 60:
            W = 12 + int(h(cursor, idx, 900) * 4)      # 12..15
            b_next = min(cursor + W, 61)
            if 60 - cursor < 11:
                b_next = 61
            modules.append((cursor + 1, b_next - 1, cursor, b_next))
            cursor = b_next
        info = []
        for mi, (u0, u1, b0, b1) in enumerate(modules):
            h2 = 5 + int(h(u0, idx, 950) * 3)          # 5..7
            wall_top = 71 + h2 - 1
            eave_y = 71 + h2
            build_ring_module(side, u0, u1, wall_top, eave_y, idx * 17 + mi)
            info.append((u0, u1, b0, b1, eave_y))
        for i, (u0, u1, b0, b1, eave_y) in enumerate(info):
            if -61 <= b0 <= 61:
                r1 = info[i - 1][4] if i > 0 else eave_y
                build_firewall(side, b0, max(r1, eave_y) + 3 + 2)


def build_side_tower(side, u_c, half_u, wall_top, tier2_half, tier2_h, name):
    # 台基
    for u in range(u_c - half_u, u_c + half_u + 1):
        for w in range(0, 7):
            x, y, z = side.xy(u, 65, w)
            side.put(u, 65, w, "minecraft:quartz_bricks" if (u + w) % 4 == 0 else aged_marble(x, 65, z))
    # 墙
    for u in range(u_c - half_u, u_c + half_u + 1):
        for w in (0, 6):
            for y in range(66, wall_top + 1):
                x, yy, z = side.xy(u, y, w)
                side.put(u, y, w, aged_red(x, yy, z, wall_top))
    for w in range(0, 7):
        for u in (u_c - half_u, u_c + half_u):
            for y in range(66, wall_top + 1):
                x, yy, z = side.xy(u, y, w)
                side.put(u, y, w, aged_red(x, yy, z, wall_top))
    for u in (u_c - half_u, u_c + half_u):
        for w in (0, 6):
            for y in range(65, wall_top + 1):
                side.put(u, y, w, "minecraft:quartz_pillar", axis="y")
    # 内侧大窗（5 宽 × 4 高）
    wy0 = wall_top - 8
    for u in range(u_c - 2, u_c + 3):
        for y in range(wy0, wy0 + 4):
            side.put(u, y, 0, "minecraft:crimson_fence" if u in (u_c - 2, u_c, u_c + 2)
                     else "minecraft:yellow_stained_glass")
    for u in range(u_c - 2, u_c + 3):
        side.put(u, wy0 - 1, 0, "minecraft:quartz_block")
    # 外侧大窗（w=6）
    for u in range(u_c - 2, u_c + 3):
        for y in range(wy0, wy0 + 4):
            side.put(u, y, 6, "minecraft:crimson_fence" if u in (u_c - 2, u_c, u_c + 2)
                     else "minecraft:yellow_stained_glass")
        side.put(u, wy0 - 1, 6, "minecraft:quartz_block")
    x, y, z = side.xy(u_c, wy0 + 5, -1)
    sign(x, y, z, [name], color="gold", facing=side.inward(), wood="mangrove")
    # 额枋
    by = wall_top + 1
    for u in range(u_c - half_u, u_c + half_u + 1):
        side.put(u, by, 0, band_mat(u))
        side.put(u, by, 6, band_mat(u))
    for w in range(0, 7):
        side.put(u_c - half_u, by, w, band_mat(w))
        side.put(u_c + half_u, by, w, band_mat(w))
    # 檐下灯笼
    for su in (u_c - half_u + 1, u_c + half_u - 1):
        x, y, z = side.xy(su, by, -1)
        lantern(x, y, z, hanging=True)
    # 下层屋顶（举折）
    eave1 = wall_top + 2
    x0, x1, z0, z1 = side.rect(u_c - half_u - 1, u_c + half_u + 1, -1, 7)
    build_curved_roof(x0, x1, z0, z1, eave1, [2, 1, 1], "palace")
    # 上层小楼
    t2y0 = eave1 + 4
    t2top = t2y0 + tier2_h - 1
    for u in range(u_c - tier2_half, u_c + tier2_half + 1):
        for w in range(2, 5):
            border = (u in (u_c - tier2_half, u_c + tier2_half)) or (w in (2, 4))
            if border:
                for y in range(t2y0, t2top + 1):
                    x, yy, z = side.xy(u, y, w)
                    side.put(u, y, w, aged_red(x, yy, z, t2top))
    for u in (u_c - tier2_half, u_c + tier2_half):
        for w in (2, 4):
            for y in range(t2y0, t2top + 1):
                side.put(u, y, w, "minecraft:quartz_pillar", axis="y")
    for u in range(u_c - 1, u_c + 2):
        for y in range(t2y0 + 1, t2y0 + 4):
            side.put(u, y, 2, "minecraft:crimson_fence" if u == u_c else "minecraft:yellow_stained_glass")
    # 上层屋顶
    eave2 = t2top + 1
    x0, x1, z0, z1 = side.rect(u_c - tier2_half - 2, u_c + tier2_half + 2, 1, 5)
    _, ridge = build_curved_roof(x0, x1, z0, z1, eave2, [1, 1], "palace")
    ra, rb, rza, rzb, ry = ridge
    # 宝顶
    fu = (ra + rb) // 2
    fw = (rza + rzb) // 2 if side.name in ("N", "S") else (rza + rzb) // 2
    cx, cz = (fu, (rza + rzb) // 2) if side.name in ("N", "S") else ((rza + rzb) // 2, fu)
    put(cx, ry + 1, cz, "minecraft:gold_block")
    put(cx, ry + 2, cz, "minecraft:gold_block")
    lantern(cx, ry + 3, cz, hanging=False)


def build_corner_tower(cx, cz):
    # 台基 9×9
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 4, cz + 5):
            put(x, 65, z, "minecraft:quartz_bricks" if (x + z) % 4 == 0 else aged_marble(x, 65, z))
    # 墙体环 y 66..78
    for x in range(cx - 4, cx + 5):
        for z in range(cz - 4, cz + 5):
            if abs(x - cx) == 4 or abs(z - cz) == 4:
                for y in range(66, 79):
                    put(x, y, z, aged_red(x, y, z, 78))
    for sx in (-4, 4):
        for sz in (-4, 4):
            for y in range(65, 79):
                put(cx + sx, y, cz + sz, "minecraft:quartz_pillar", axis="y")
    # 四面窗 3×4
    for y in range(70, 74):
        for d in (-1, 0, 1):
            mat = "minecraft:crimson_fence" if d == 0 else "minecraft:yellow_stained_glass"
            put(cx + d, y, cz - 4, mat)
            put(cx + d, y, cz + 4, mat)
            put(cx - 4, y, cz + d, mat)
            put(cx + 4, y, cz + d, mat)
    # 额枋
    for x in range(cx - 4, cx + 5):
        put(x, 79, cz - 4, band_mat(x))
        put(x, 79, cz + 4, band_mat(x))
    for z in range(cz - 3, cz + 4):
        put(cx - 4, 79, z, band_mat(z))
        put(cx + 4, 79, z, band_mat(z))
    # 下层四坡顶 11×11
    build_curved_roof(cx - 5, cx + 5, cz - 5, cz + 5, 80, [2, 1, 1, 1], "palace")
    for (lx, lz) in ((cx, cz - 5), (cx, cz + 5), (cx - 5, cz), (cx + 5, cz)):
        lantern(lx, 79, lz, hanging=True)
    # 上层 5×5 小楼 y 85..90
    for y in range(85, 91):
        for x in range(cx - 2, cx + 3):
            for z in range(cz - 2, cz + 3):
                if abs(x - cx) == 2 or abs(z - cz) == 2:
                    put(x, y, z, aged_red(x, y, z, 90))
    for sx in (-2, 2):
        for sz in (-2, 2):
            for y in range(85, 91):
                put(cx + sx, y, cz + sz, "minecraft:quartz_pillar", axis="y")
    for y in (87, 88):
        for d in (-1, 0, 1):
            mat = "minecraft:crimson_fence" if d == 0 else "minecraft:yellow_stained_glass"
            put(cx + d, y, cz - 2, mat)
            put(cx + d, y, cz + 2, mat)
            put(cx - 2, y, cz + d, mat)
            put(cx + 2, y, cz + d, mat)
    for x in range(cx - 2, cx + 3):
        put(x, 91, cz - 2, band_mat(x))
        put(x, 91, cz + 2, band_mat(x))
    for z in range(cz - 1, cz + 2):
        put(cx - 2, 91, z, band_mat(z))
        put(cx + 2, 91, z, band_mat(z))
    # 上层四坡顶 9×9
    _, ridge = build_curved_roof(cx - 4, cx + 4, cz - 4, cz + 4, 92, [2, 1, 1], "palace")
    rx = (ridge[0] + ridge[1]) // 2
    rz = (ridge[2] + ridge[3]) // 2
    put(rx, 96, rz, "minecraft:gold_block")
    put(rx, 97, rz, "minecraft:gold_block")
    lantern(rx, 98, rz, hanging=False)


def build_ring():
    build_ring_row()
    # 四面城楼
    build_side_tower(Side("S"), 0, 7, 78, 2, 5, "祈福楼")
    build_side_tower(Side("W"), 0, 7, 78, 2, 5, "望灯楼")
    build_side_tower(Side("E"), 0, 7, 78, 2, 5, "迎春楼")
    build_side_tower(Side("N"), 0, 12, 82, 5, 7, "钟鼓楼")
    # 四角角楼
    for sx in (-66, 66):
        for sz in (-66, 66):
            build_corner_tower(sx, sz)


# ----------------------------------------------------------------------------
# 园林：樱花树、水池、凉亭、花草
# ----------------------------------------------------------------------------
def build_tree(x, z, y0, height, radius):
    for i in range(height):
        put(x, y0 + i, z, "minecraft:cherry_log", axis="y")
    top_y = y0 + height
    dirs = [(-1, 0), (1, 0), (0, -1), (0, 1)]
    start = 0 if h(x, z, 41) < 0.5 else 1
    for idx in range(start, start + 2):
        dx, dz = dirs[idx % 4]
        bx, bz = x + dx, z + dz
        put(bx, top_y - 2, bz, "minecraft:cherry_log", axis="y")
        put(bx + dx, top_y - 1, bz + dz, "minecraft:cherry_log", axis="y")
    cy = top_y + 1
    rx = radius
    ry = max(2, radius - 1)
    for dy in range(-ry, ry + 1):
        for dx in range(-rx, rx + 1):
            for dz in range(-rx, rx + 1):
                val = (dx / rx) ** 2 + (dy / ry) ** 2 + (dz / rx) ** 2
                if val <= 1.0 + (h(x + dx * 7 + dy, z + dz * 11 + dy, 42) - 0.5) * 0.35:
                    px, py, pz = x + dx, cy + dy, z + dz
                    cur = block_at(px, py, pz)
                    if cur is not None and cur not in ("minecraft:cherry_log", "minecraft:cherry_leaves"):
                        continue
                    if dy == ry and h(px, pz, 43) < 0.3:
                        continue
                    put(px, py, pz, "minecraft:cherry_leaves", persistent="true", distance="1",
                        waterlogged="false")


GARDEN_TREES = [
    # 西侧
    (-38, 14, 5, 4), (-50, 16, 4, 3), (-50, 39, 5, 4), (-36, 38, 4, 3),
    (-38, 54, 5, 4), (-52, 54, 4, 3),
    # 东侧（水池周边）
    (40, 13, 4, 3), (51, 14, 5, 4), (38, 35, 4, 3), (52, 35, 5, 4),
    (48, 47, 4, 3), (38, 51, 5, 4),
    # 北侧（主殿两翼）
    (-38, -38, 5, 4), (-49, -47, 4, 3), (-37, -52, 4, 3),
    (38, -38, 5, 4), (49, -47, 4, 3), (37, -52, 4, 3),
    # 南侧花园
    (18, 44, 4, 3), (29, 45, 5, 4), (16, 54, 3, 3), (30, 54, 4, 3),
    (-18, 45, 4, 3), (-29, 46, 5, 4), (-16, 54, 3, 3), (-29, 54, 4, 3),
]


def build_pond():
    cx, cz = 45, 22
    for x in range(35, 57):
        for z in range(13, 32):
            e = ((x - cx) / 7.0) ** 2 + ((z - cz) / 4.6) ** 2 + (h(x, z, 9) - 0.5) * 0.4
            if e <= 1.0:
                put(x, 64, z, "minecraft:water", level="0")
                if e <= 0.5:
                    put(x, 63, z, "minecraft:water", level="0")
            elif e <= 1.3:
                n = h(x, z, 10)
                if n < 0.4:
                    put(x, 64, z, "minecraft:sand")
                elif n < 0.6:
                    put(x, 64, z, "minecraft:gravel")
                elif n < 0.78:
                    put(x, 64, z, "minecraft:clay")
                elif n < 0.92:
                    put(x, 64, z, "minecraft:mossy_cobblestone")
    for x in range(38, 53):
        for z in range(17, 28):
            if block_at(x, 64, z) == "minecraft:water" and block_at(x, 65, z) is None and h(x, z, 11) < 0.15:
                put(x, 65, z, "minecraft:lily_pad")


def build_pavilion():
    cx, cz = -45, 45
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 3, cz + 4):
            border = x in (cx - 3, cx + 3) or z in (cz - 3, cz + 3)
            put(x, 65, z, "minecraft:quartz_bricks" if border and h(x, z, 670) > 0.3 else aged_marble(x, 65, z))
    stair(cx, 65, cz - 4, "minecraft:quartz_stairs", "north")
    stair(cx, 65, cz + 4, "minecraft:quartz_stairs", "south")
    stair(cx - 4, 65, cz, "minecraft:quartz_stairs", "east")
    stair(cx + 4, 65, cz, "minecraft:quartz_stairs", "west")
    for sx in (cx - 3, cx + 3):
        for sz in (cz - 3, cz + 3):
            put(sx, 66, sz, "minecraft:smooth_quartz")
            for y in range(67, 73):
                put(sx, y, sz, "minecraft:red_concrete")
    for t in range(cx - 3, cx + 4):
        put(t, 73, cz - 3, band_mat(t - cx))
        put(t, 73, cz + 3, band_mat(t - cx))
    for t in range(cz - 2, cz + 3):
        put(cx - 3, 73, t, band_mat(t - cz))
        put(cx + 3, 73, t, band_mat(t - cz))
    _, ridge = build_curved_roof(cx - 4, cx + 4, cz - 4, cz + 4, 74, [2, 1, 1], "palace")
    put(cx, 78, cz, "minecraft:gold_block")
    lantern(cx, 79, cz, hanging=False)
    put(cx, 69, cz, "minecraft:chain", axis="y", waterlogged="false")
    lantern(cx, 68, cz, hanging=True)
    put(cx, 66, cz, "minecraft:spruce_planks")
    put(cx, 67, cz, "minecraft:potted_cherry_sapling")
    stair(cx, 66, cz - 2, "minecraft:dark_oak_stairs", "north")
    stair(cx, 66, cz + 2, "minecraft:dark_oak_stairs", "south")
    stair(cx - 2, 66, cz, "minecraft:dark_oak_stairs", "west")
    stair(cx + 2, 66, cz, "minecraft:dark_oak_stairs", "east")


def build_trees():
    for (x, z) in TREE_PLANTERS:
        build_tree(x, z, 65, 4, 3)
    for (x, z, hgt, r) in GARDEN_TREES:
        build_tree(x, z, 65, hgt, r)


def scatter_flora():
    for x in range(EXT0, EXT1 + 1):
        for z in range(EXT0, EXT1 + 1):
            if max(abs(x), abs(z)) >= RING_ROAD_IN - 1:
                continue
            if block_at(x, 64, z) != "minecraft:grass_block":
                continue
            if block_at(x, 65, z) is not None or block_at(x, 66, z) is not None:
                continue
            n = h(x, z, 20)
            if 0.050 <= n < 0.085:
                put(x, 65, z, "minecraft:pink_petals",
                    facing=("north", "east", "south", "west")[int(h(x, z, 21) * 4) % 4],
                    flower_amount=str(1 + int(h(x, z, 22) * 4) % 4))
            elif 0.085 <= n < 0.135:
                put(x, 65, z, "minecraft:short_grass")
            elif 0.135 <= n < 0.155:
                put(x, 65, z, "minecraft:pink_tulip")
    for (tx, tz) in TREE_PLANTERS + [(x, z) for (x, z, _, _) in GARDEN_TREES]:
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                x, z = tx + dx, tz + dz
                if dx * dx + dz * dz > 16:
                    continue
                surf = block_at(x, 64, z)
                if surf is None or surf == "minecraft:grass_block" or surf == "minecraft:water":
                    continue
                if block_at(x, 65, z) is not None or block_at(x, 66, z) is not None:
                    continue
                if h(x, z, 23) < 0.30:
                    put(x, 65, z, "minecraft:pink_petals", facing="north",
                        flower_amount=str(1 + int(h(x, z, 24) * 4) % 4))


# ----------------------------------------------------------------------------
# 天空花灯：孔明灯、小灯笼、高空灯串
# ----------------------------------------------------------------------------
BIG_SKY_LANTERNS = [
    (14, 101, -8, "minecraft:yellow_stained_glass"),
    (-18, 105, -18, "minecraft:orange_stained_glass"),
    (20, 109, 12, "minecraft:red_stained_glass"),
    (-14, 115, 2, "minecraft:yellow_stained_glass"),
    (6, 120, -26, "minecraft:orange_stained_glass"),
    (-24, 103, 20, "minecraft:yellow_stained_glass"),
    (28, 106, 30, "minecraft:orange_stained_glass"),
    (0, 114, 26, "minecraft:yellow_stained_glass"),
    (38, 112, -20, "minecraft:red_stained_glass"),
    (-38, 110, 16, "minecraft:orange_stained_glass"),
    (-8, 126, 12, "minecraft:yellow_stained_glass"),
    (46, 108, 46, "minecraft:yellow_stained_glass"),
    (-46, 110, 46, "minecraft:orange_stained_glass"),
    (44, 116, -44, "minecraft:red_stained_glass"),
    (-44, 117, -44, "minecraft:yellow_stained_glass"),
    (0, 134, 6, "minecraft:yellow_stained_glass"),
]
SKY_TINY_LANTERNS = [
    (-4, 97, 18), (10, 96, -4), (-10, 99, -20), (14, 100, 16), (-16, 106, 8),
    (6, 110, -12), (24, 98, 4), (-24, 99, -8), (18, 104, -24), (-26, 105, 24),
    (8, 118, 26), (-4, 122, -6), (34, 97, 6), (-34, 98, -34), (26, 116, -32),
    (-28, 102, 38), (42, 114, 12), (-42, 116, -8), (0, 124, -40), (12, 128, 2),
    (-18, 112, 40), (50, 102, -10), (-50, 104, 20), (30, 124, 46),
]


def build_sky_lantern(cx, y0, cz, mat):
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            if dx == 0 and dz == 0:
                put(cx, y0, cz, "minecraft:shroomlight")
            elif abs(dx) == 1 and abs(dz) == 1:
                put(cx + dx, y0, cz + dz, "minecraft:gold_block")
            else:
                put(cx + dx, y0, cz + dz, "minecraft:red_concrete")
    for y in (y0 + 1, y0 + 2):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if dx == 0 and dz == 0:
                    put(cx, y, cz, "minecraft:shroomlight")
                else:
                    put(cx + dx, y, cz + dz, mat)
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            if dx == 0 and dz == 0:
                put(cx, y0 + 3, cz, "minecraft:shroomlight")
            elif dx == 0 or dz == 0:
                put(cx + dx, y0 + 3, cz + dz, mat)
    put(cx, y0 + 4, cz, "minecraft:gold_block")


def build_sky_lanterns():
    for (x, y0, z, mat) in BIG_SKY_LANTERNS:
        build_sky_lantern(x, y0, z, mat)
    for (x, y, z) in SKY_TINY_LANTERNS:
        if (x, y, z) not in B:
            lantern(x, y, z, hanging=False)
    for sx in (-1, 1):
        for sz in (-1, 1):
            chain_line(PCX, 91, PCZ, sx * 66, 98, sz * 66, sag=4.5, lantern_every=6)


# ----------------------------------------------------------------------------
# 组装
# ----------------------------------------------------------------------------
def build_all():
    B.clear()
    SIGNS.clear()
    build_ground()
    build_hall()
    build_arena()
    build_gate("x", -46, 6, "方块躲猫猫", "躲好别出声", "minecraft:emerald_block", "green", "green", +1)
    build_gate("x", 46, 6, "小型肉鸽", "勇者请进", "minecraft:amethyst_block", "light_purple", "light_purple", -1)
    build_gate("x", -46, 30, "模拟经营", "开业大吉", "minecraft:emerald_block", "gold", "gold", +1)
    build_gate("z", 48, 0, "新春大吉", "小游戏大厅", "minecraft:gold_block", "gold", "yellow", -1)
    build_gate_displays()
    build_ring()
    build_stalls()
    build_pond()
    build_pavilion()
    build_trees()
    build_sky_lanterns()
    scatter_flora()
    return B, SIGNS


# ----------------------------------------------------------------------------
# NBT / 区域文件写出
# ----------------------------------------------------------------------------
def props_to_compound(props):
    return tag.Compound({k: tag.String(v) for k, v in props})


def pack_compact(values, bits):
    per = 64 // bits
    longs = [0] * ((len(values) + per - 1) // per)
    mask = (1 << bits) - 1
    for i, v in enumerate(values):
        li, off = divmod(i, per)
        longs[li] |= (v & mask) << (off * bits)
    return [v - (1 << 64) if v >= (1 << 63) else v for v in longs]


def pack_heightmap(heights):
    longs = []
    for i in range(0, 256, 7):
        val = 0
        for j in range(7):
            idx = i + j
            v = heights[idx] if idx < 256 else 0
            val |= (v & 0x1FF) << (j * 9)
        if val >= (1 << 63):
            val -= 1 << 64
        longs.append(val)
    while len(longs) < 37:
        longs.append(0)
    return tag.LongArray(longs)


def make_sign_be(x, y, z, front_lines, color, glow, back_lines, back_color):
    def msgs(lines):
        out = []
        for i in range(4):
            txt = lines[i] if lines and i < len(lines) else ""
            out.append(tag.String(json.dumps({"text": txt}, ensure_ascii=False)))
        return tag.List[tag.String](out)

    return tag.Compound({
        "id": tag.String("minecraft:sign"),
        "x": tag.Int(x), "y": tag.Int(y), "z": tag.Int(z),
        "is_waxed": tag.Byte(0),
        "front_text": tag.Compound({
            "messages": msgs(front_lines),
            "color": tag.String(color),
            "has_glowing_text": tag.Byte(1 if glow else 0),
        }),
        "back_text": tag.Compound({
            "messages": msgs(back_lines or []),
            "color": tag.String(back_color),
            "has_glowing_text": tag.Byte(0),
        }),
    })


def build_chunk_nbt(cx, cz, signs_by_chunk, tops):
    sec_blocks = {}
    for (x, y, z), (name, props) in B.items():
        if (x >> 4) != cx or (z >> 4) != cz:
            continue
        sy = y >> 4
        sec_blocks.setdefault(sy, {})[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)] = (name, props)

    sections = []
    for sy in range(-4, 20):
        blocks = sec_blocks.get(sy)
        if not blocks:
            sections.append(tag.Compound({
                "Y": tag.Byte(sy),
                "block_states": tag.Compound({"palette": tag.List[tag.Compound]([tag.Compound({
                    "Name": tag.String("minecraft:air")})])}),
                "biomes": tag.Compound({"palette": tag.List[tag.String]([tag.String("minecraft:plains")])}),
            }))
            continue
        palette = [("minecraft:air", ())]
        pidx = {("minecraft:air", ()): 0}
        grid = [0] * 4096
        for idx, key in blocks.items():
            i = pidx.get(key)
            if i is None:
                i = len(palette)
                pidx[key] = i
                palette.append(key)
            grid[idx] = i
        pal_list = []
        for name, props in palette:
            comp = tag.Compound({"Name": tag.String(name)})
            if props:
                comp["Properties"] = props_to_compound(props)
            pal_list.append(comp)
        bs = tag.Compound({"palette": tag.List[tag.Compound](pal_list)})
        if len(palette) > 1:
            bits = max(4, (len(palette) - 1).bit_length())
            bs["data"] = tag.LongArray(pack_compact(grid, bits))
        sections.append(tag.Compound({
            "Y": tag.Byte(sy),
            "block_states": bs,
            "biomes": tag.Compound({"palette": tag.List[tag.String]([tag.String("minecraft:plains")])}),
        }))

    hs = [0] * 256
    for lx in range(16):
        for lz in range(16):
            x, z = (cx << 4) + lx, (cz << 4) + lz
            top = tops.get((x, z), None)
            if top is None:
                continue
            hs[lz * 16 + lx] = top + 1 + 64
    heightmaps = tag.Compound({
        "MOTION_BLOCKING": pack_heightmap(list(hs)),
        "MOTION_BLOCKING_NO_LEAVES": pack_heightmap(list(hs)),
        "OCEAN_FLOOR": pack_heightmap(list(hs)),
        "WORLD_SURFACE": pack_heightmap(list(hs)),
    })

    return tag.Compound({
        "DataVersion": tag.Int(3955),
        "xPos": tag.Int(cx),
        "zPos": tag.Int(cz),
        "yPos": tag.Int(-4),
        "Status": tag.String("minecraft:full"),
        "LastUpdate": tag.Long(0),
        "InhabitedTime": tag.Long(0),
        "sections": tag.List[tag.Compound](sections),
        "block_entities": tag.List[tag.Compound](signs_by_chunk.get((cx, cz), [])),
        "block_ticks": tag.List[tag.Compound]([]),
        "fluid_ticks": tag.List[tag.Compound]([]),
        "PostProcessing": tag.List[tag.List[tag.Short]]([tag.List[tag.Short]([]) for _ in range(24)]),
        "structures": tag.Compound({"starts": tag.Compound({}), "References": tag.Compound({})}),
        "Heightmaps": heightmaps,
        "isLightOn": tag.Byte(0),
    })


def serialize_root(root_tag):
    import nbtlib
    f = nbtlib.File(root_tag)
    buf = io.BytesIO()
    f.write(buf)
    return buf.getvalue()


def make_level_dat(spawn=(0, 65, 52), name="新春灯会大厅"):
    dims = tag.Compound({
        "minecraft:overworld": tag.Compound({
            "type": tag.String("minecraft:overworld"),
            "generator": tag.Compound({
                "type": tag.String("minecraft:flat"),
                "settings": tag.Compound({
                    "biome": tag.String("minecraft:plains"),
                    "features": tag.Byte(0),
                    "lakes": tag.Byte(0),
                    "layers": tag.List[tag.Compound]([]),
                }),
            }),
        }),
        "minecraft:the_nether": tag.Compound({
            "type": tag.String("minecraft:the_nether"),
            "generator": tag.Compound({
                "type": tag.String("minecraft:noise"),
                "settings": tag.String("minecraft:nether"),
                "biome_source": tag.Compound({"type": tag.String("minecraft:multi_noise"),
                                              "preset": tag.String("minecraft:nether")}),
            }),
        }),
        "minecraft:the_end": tag.Compound({
            "type": tag.String("minecraft:the_end"),
            "generator": tag.Compound({
                "type": tag.String("minecraft:noise"),
                "settings": tag.String("minecraft:end"),
                "biome_source": tag.Compound({"type": tag.String("minecraft:the_end")}),
            }),
        }),
    })
    gamerules = tag.Compound({
        "doDaylightCycle": tag.String("false"),
        "doWeatherCycle": tag.String("false"),
        "doMobSpawning": tag.String("false"),
        "doFireTick": tag.String("false"),
        "mobGriefing": tag.String("false"),
        "keepInventory": tag.String("true"),
        "randomTickSpeed": tag.String("0"),
        "announceAdvancements": tag.String("false"),
    })
    data = tag.Compound({
        "DataVersion": tag.Int(3955),
        "version": tag.Int(19133),
        "LevelName": tag.String(name),
        "GameType": tag.Int(0),
        "Difficulty": tag.Byte(0),
        "DifficultyLocked": tag.Byte(0),
        "Hardcore": tag.Byte(0),
        "allowCommands": tag.Byte(1),
        "initialized": tag.Byte(1),
        "SpawnX": tag.Int(spawn[0]),
        "SpawnY": tag.Int(spawn[1]),
        "SpawnZ": tag.Int(spawn[2]),
        "SpawnAngle": tag.Float(180.0),
        "Time": tag.Long(6000),
        "DayTime": tag.Long(6000),
        "LastPlayed": tag.Long(0),
        "clearWeatherTime": tag.Int(0),
        "rainTime": tag.Int(0),
        "raining": tag.Byte(0),
        "thunderTime": tag.Int(0),
        "thundering": tag.Byte(0),
        "GameRules": gamerules,
        "DataPacks": tag.Compound({
            "Enabled": tag.List[tag.String]([tag.String("vanilla")]),
            "Disabled": tag.List[tag.String]([]),
        }),
        "enabled_features": tag.List[tag.String]([tag.String("minecraft:vanilla")]),
        "WorldGenSettings": tag.Compound({
            "seed": tag.Long(20270101),
            "generate_features": tag.Byte(0),
            "bonus_chest": tag.Byte(0),
            "dimensions": dims,
        }),
        "WasModded": tag.Byte(0),
        "ServerBrands": tag.List[tag.String]([tag.String("vanilla")]),
    })
    return tag.Compound({"Data": data})


def write_region(path, chunks):
    locs = [None] * 1024
    stamps = [0] * 1024
    now = int(time.time())
    body = bytearray()
    sector = 2
    for (cx, cz), raw in chunks:
        comp = zlib.compress(raw, 6)
        payload = struct.pack(">I", len(comp) + 1) + b"\x02" + comp
        pad = (-len(payload)) % 4096
        payload += b"\x00" * pad
        cnt = len(payload) // 4096
        idx = (cx & 31) + ((cz & 31) << 5)
        locs[idx] = (sector, cnt)
        stamps[idx] = now
        body += payload
        sector += cnt
    header = bytearray(8192)
    for i, loc in enumerate(locs):
        if loc:
            off, cnt = loc
            header[i * 4:i * 4 + 4] = off.to_bytes(3, "big") + bytes([cnt])
    for i, ts in enumerate(stamps):
        header[4096 + i * 4:4096 + i * 4 + 4] = ts.to_bytes(4, "big")
    path.write_bytes(bytes(header) + bytes(body))


def write_world(out_dir, make_zip=True):
    out_dir = Path(out_dir)
    world = out_dir / WORLD_NAME
    (world / "region").mkdir(parents=True, exist_ok=True)
    NON_TOP = ("minecraft:water", "minecraft:red_carpet", "minecraft:pink_petals", "minecraft:lily_pad",
               "minecraft:wheat", "minecraft:short_grass", "minecraft:pink_tulip", "minecraft:chain",
               "minecraft:lantern", "minecraft:red_candle", "minecraft:white_candle",
               "minecraft:end_rod", "minecraft:campfire")
    tops = {}
    for (x, y, z), (name, props) in B.items():
        if name in NON_TOP:
            continue
        if props and any(k in ("facing", "rotation") for k, v in props) and name.endswith("_sign"):
            continue
        cur = tops.get((x, z))
        if cur is None or y > cur:
            tops[(x, z)] = y
    signs_by_chunk = {}
    for (x, y, z, fl, color, glow, bl, bc) in SIGNS:
        be = make_sign_be(x, y, z, fl, color, glow, bl, bc)
        signs_by_chunk.setdefault((x >> 4, z >> 4), []).append(be)
    chunks_by_region = {}
    for cx in range(-5, 5):
        for cz in range(-5, 5):
            root = build_chunk_nbt(cx, cz, signs_by_chunk, tops)
            raw = serialize_root(root)
            rx, rz = cx >> 5, cz >> 5
            chunks_by_region.setdefault((rx, rz), []).append(((cx, cz), raw))
    for (rx, rz), chunks in chunks_by_region.items():
        write_region(world / "region" / f"r.{rx}.{rz}.mca", chunks)
    (world / "level.dat").write_bytes(gzip.compress(serialize_root(make_level_dat()), mtime=0))
    (world / "level.dat_old").write_bytes((world / "level.dat").read_bytes())
    zip_path = out_dir / f"{WORLD_NAME}.zip"
    if make_zip:
        if zip_path.exists():
            zip_path.unlink()
        with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
            for p in sorted(world.rglob("*")):
                if p.is_file():
                    z.write(p, f"{WORLD_NAME}/{p.relative_to(world).as_posix()}")
    return world, zip_path


if __name__ == "__main__":
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / "out"
    build_all()
    print("blocks:", len(B), "signs:", len(SIGNS))
    world, zp = write_world(out)
    print("world:", world)
    if zp.exists():
        print("zip:", zp, zp.stat().st_size, "bytes")
