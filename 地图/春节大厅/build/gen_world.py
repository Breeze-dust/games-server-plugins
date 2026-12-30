#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""春节主题小游戏服务器大厅 —— 世界生成脚本（Java 1.21.1，只用原版方块）。

用法: python gen_world.py [输出目录]
生成 <输出目录>/SpringFestivalLobby/{level.dat, region/*.mca} 并打包为 ZIP。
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

# ----------------------------------------------------------------------------
# 方块存储
# ----------------------------------------------------------------------------
B = {}       # (x,y,z) -> (name, ((k,v),...))
SIGNS = []   # 牌子方块实体记录 (x,y,z, front_lines, color, glow, back_lines)

PLAZA_X0, PLAZA_X1 = -26, 26
PLAZA_Z0, PLAZA_Z1 = -25, 30
PCX, PCZ = 0, 4          # 广场中心（灯笼塔）
WALL = 45                # 围墙所在坐标 |x|=45 或 |z|=45
GROUND = 64              # 地表方块所在 y，站立面 y=65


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


def h(x, z, salt=0):
    n = (x * 374761393 + z * 668265263 + salt * 1442695041 + 1013904223) & 0xffffffff
    n = ((n ^ (n >> 13)) * 1274126177) & 0xffffffff
    n = (n ^ (n >> 16)) & 0xffffffff
    return n / 4294967296.0


def sign(x, y, z, lines, color="gold", rotation=None, facing=None, wood="mangrove",
         glow=True, back_lines=None, back_color="black"):
    """立式牌 (rotation 0南4西8北12东) 或墙牌 (facing=朝外方向)。"""
    block = wood + ("_wall_sign" if facing else "_sign")
    props = {"waterlogged": "false"}
    if facing:
        props["facing"] = facing
    else:
        props["rotation"] = str(rotation if rotation is not None else 0)
    put(x, y, z, block, **props)
    SIGNS.append((x, y, z, list(lines), color, glow, list(back_lines) if back_lines else None, back_color))


# ----------------------------------------------------------------------------
# 地面
# ----------------------------------------------------------------------------
TREE_PLANTERS = [(22, -21), (-22, -21), (22, 27), (-22, 27)]


def plaza_paving(x, z):
    dx, dz = x - PCX, z - PCZ
    r = math.hypot(dx, dz)
    if r <= 5.4:
        return "minecraft:polished_andesite"
    if r <= 7.8:
        if (x + z) % 4 == 0:
            return "minecraft:quartz_bricks"
        return "minecraft:smooth_quartz"
    if r <= 9.8:
        ang = math.degrees(math.atan2(dz, dx)) % 45.0
        if abs(ang - 22.5) < 3.5:
            return "minecraft:gold_block"
        return "minecraft:red_concrete"
    if x <= PLAZA_X0 + 1 or x >= PLAZA_X1 - 1 or z <= PLAZA_Z0 + 1 or z >= PLAZA_Z1 - 1:
        if (x + z) % 9 == 0:
            return "minecraft:chiseled_stone_bricks"
        if h(x, z, 1) < 0.15:
            return "minecraft:mossy_stone_bricks"
        return "minecraft:stone_bricks"
    n = h(x, z, 2)
    if n < 0.52:
        return "minecraft:polished_andesite"
    if n < 0.80:
        return "minecraft:stone_bricks"
    if n < 0.90:
        return "minecraft:andesite"
    if n < 0.95:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:mossy_stone_bricks"


def path_block(x, z):
    n = h(x, z, 3)
    if n < 0.72:
        return "minecraft:stone_bricks"
    if n < 0.86:
        return "minecraft:polished_andesite"
    if n < 0.94:
        return "minecraft:cracked_stone_bricks"
    return "minecraft:mossy_stone_bricks"


def spawn_block(x, z):
    if abs(x) == 6 or z in (39, 44):
        if (x + z) % 4 == 0:
            return "minecraft:chiseled_stone_bricks"
        return "minecraft:stone_bricks"
    return "minecraft:polished_andesite"


def ground_block(x, z):
    if abs(x) >= WALL or abs(z) >= WALL:
        return "minecraft:grass_block"
    if PLAZA_X0 <= x <= PLAZA_X1 and PLAZA_Z0 <= z <= PLAZA_Z1:
        return plaza_paving(x, z)
    if -44 <= x <= -27 and 2 <= z <= 6:
        return path_block(x, z)
    if 27 <= x <= 44 and 2 <= z <= 6:
        return path_block(x, z)
    if 20 <= x <= 24 and 31 <= z <= 44:
        return path_block(x, z)
    if -2 <= x <= 2 and 31 <= z <= 44:
        return path_block(x, z)
    if -6 <= x <= 6 and 39 <= z <= 44:
        return spawn_block(x, z)
    if -26 <= x <= 26 and -46 <= z <= -24:
        return "minecraft:stone_bricks"
    return "minecraft:grass_block"


def build_ground():
    for x in range(-48, 48):
        for z in range(-48, 48):
            put(x, 60, z, "minecraft:stone")
            put(x, 61, z, "minecraft:stone")
            put(x, 62, z, "minecraft:stone")
            put(x, 63, z, "minecraft:dirt")
            put(x, 64, z, ground_block(x, z))
    # 广场树池：与地面齐平，中心泥土、外圈石砖
    for (tx, tz) in TREE_PLANTERS:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if dx == 0 and dz == 0:
                    put(tx, 64, tz, "minecraft:dirt")
                else:
                    put(tx + dx, 64, tz + dz, "minecraft:stone_bricks")
    # 红毯中轴与支路（铺在地表之上 y=65）
    for z in range(-22, 45):
        for x in (-1, 0, 1):
            if math.hypot(x - PCX, z - PCZ) <= 9.9:
                continue
            if block_at(x, 64, z) is None:
                continue
            if z <= -23 or z >= 45:
                continue
            put(x, 65, z, "minecraft:red_carpet")
    for x in list(range(-44, -10)) + list(range(11, 45)):
        if abs(x) >= 45:
            continue
        if math.hypot(x - PCX, 4 - PCZ) <= 9.9:
            continue
        if block_at(x, 64, 4) in ("minecraft:water",):
            continue
        put(x, 65, 4, "minecraft:red_carpet")
    for z in range(31, 45):
        if 20 <= z <= 44:
            put(22, 65, z, "minecraft:red_carpet")
    # 出生点红毯十字
    for x in range(-5, 6):
        put(x, 65, 42, "minecraft:red_carpet")
    for z in range(40, 45):
        put(0, 65, z, "minecraft:red_carpet")
    # 出生点灯柱
    for (px, pz) in ((-6, 40), (6, 40), (-6, 43), (6, 43)):
        for y in (65, 66, 67):
            put(px, y, pz, "minecraft:smooth_quartz")
        lantern(px, 68, pz, hanging=False)


# ----------------------------------------------------------------------------
# 围墙与角楼
# ----------------------------------------------------------------------------
def build_perimeter():
    for t in range(-45, 46):
        for (x, z) in ((t, -45), (t, 45), (-45, t), (45, t)):
            if -45 <= x <= 45 and -45 <= z <= 45:
                put_wall_cell(x, z, t)
    for sx in (-1, 1):
        for sz in (-1, 1):
            build_corner_tower(45 * sx, 45 * sz)


def put_wall_cell(x, z, t):
    put(x, 65, z, "minecraft:red_terracotta")
    for y in (66, 67):
        put(x, y, z, "minecraft:red_terracotta" if h(x, z, y) < 0.18 else "minecraft:red_concrete")
    put(x, 68, z, "minecraft:red_concrete")
    if t % 8 == 0:
        put(x, 69, z, "minecraft:gold_block")
    else:
        put(x, 69, z, "minecraft:waxed_oxidized_cut_copper")
    slab(x, 70, z, "minecraft:waxed_oxidized_cut_copper_slab", "bottom")


def build_corner_tower(cx, cz):
    # 清出 5x5 空间
    for x in range(cx - 2, cx + 3):
        for z in range(cz - 2, cz + 3):
            for y in range(65, 82):
                erase(x, y, z)
    # 塔身
    for x in range(cx - 2, cx + 3):
        for z in range(cz - 2, cz + 3):
            if x in (cx - 2, cx + 2) or z in (cz - 2, cz + 2):
                for y in range(65, 74):
                    put(x, y, z, "minecraft:red_terracotta" if y == 65 else "minecraft:red_concrete")
    # 窗
    for y in (69, 70, 71):
        put(cx - 2, y, cz, "minecraft:yellow_stained_glass")
        put(cx + 2, y, cz, "minecraft:yellow_stained_glass")
        put(cx, y, cz - 2, "minecraft:yellow_stained_glass")
        put(cx, y, cz + 2, "minecraft:yellow_stained_glass")
    # 檐带 + 小攒尖顶
    for x in range(cx - 2, cx + 3):
        for z in range(cz - 2, cz + 3):
            if x in (cx - 2, cx + 2) or z in (cz - 2, cz + 2):
                put(x, 74, z, "minecraft:gold_block" if abs(x - cx) == 2 and abs(z - cz) == 2
                    else "minecraft:waxed_oxidized_cut_copper")
            else:
                put(x, 74, z, "minecraft:waxed_oxidized_cut_copper")
    for k, y in ((0, 75), (1, 76)):
        r = 2 - k
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                corner = abs(x - cx) == r and abs(z - cz) == r
                if corner and r > 0:
                    put(x, y, z, "minecraft:gold_block")
                elif r == 0:
                    put(x, y, z, "minecraft:gold_block")
                elif x in (cx - r, cx + r):
                    stair(x, y, z, "minecraft:waxed_oxidized_cut_copper_stairs",
                          "east" if x < cx else "west")
                elif z in (cz - r, cz + r):
                    stair(x, y, z, "minecraft:waxed_oxidized_cut_copper_stairs",
                          "south" if z < cz else "north")
                else:
                    put(x, y, z, "minecraft:waxed_oxidized_cut_copper")
    put(cx, 77, cz, "minecraft:gold_block")
    lantern(cx, 78, cz, hanging=False)


# ----------------------------------------------------------------------------
# 主殿「新春阁」
# ----------------------------------------------------------------------------
TX0, TX1, TZ0, TZ1 = -26, 26, -46, -24       # 汉白玉台基（y=65）
HX0, HX1, HZ0, HZ1 = -21, 21, -43, -31       # 墙体范围
PORCH_Z = -26
ROOF_X0, ROOF_X1, ROOF_Z0, ROOF_Z1 = -24, 24, -46, -24
ROOF_EAVE_Y = 79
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


def roof_full_mat(x, z):
    return "minecraft:dark_prismarine" if x % 6 == 0 else "minecraft:waxed_oxidized_cut_copper"


def roof_stair_mat(coord):
    return "minecraft:dark_prismarine_stairs" if coord % 6 == 0 else "minecraft:waxed_oxidized_cut_copper_stairs"


def band_mat(t):
    if t % 4 == 0:
        return "minecraft:gold_block"
    if t % 4 == 2:
        return "minecraft:white_concrete"
    return "minecraft:cyan_concrete"


def build_hall():
    # 1. 台基
    for x in range(TX0, TX1 + 1):
        for z in range(TZ0, TZ1 + 1):
            border = x in (TX0, TX1) or z in (TZ0, TZ1)
            if border:
                mat = "minecraft:quartz_bricks"
            elif x % 4 == 0 and z % 4 == 0:
                mat = "minecraft:chiseled_quartz_block"
            else:
                mat = "minecraft:smooth_quartz"
            put(x, 65, z, mat)
    # 台阶（居中 9 宽）、两侧望柱
    for x in range(-4, 5):
        stair(x, 65, -23, "minecraft:quartz_stairs", "north")
    for sx in (-5, 5):
        put(sx, 65, -23, "minecraft:smooth_quartz")
        lantern(sx, 66, -23, hanging=False)

    # 2. 墙体
    def wall_mat(x, y, z):
        if y == 66:
            return "minecraft:red_terracotta"
        n = h(x, z, y + 30)
        if y == 67:
            return "minecraft:red_terracotta" if n < 0.45 else "minecraft:red_concrete"
        return "minecraft:red_terracotta" if n < 0.07 else "minecraft:red_concrete"

    for x in range(HX0, HX1 + 1):
        for y in range(66, 78):
            put(x, y, HZ0, wall_mat(x, y, HZ0))
            put(x, y, HZ1, wall_mat(x, y, HZ1))
    for z in range(HZ0, HZ1 + 1):
        for y in range(66, 78):
            put(HX0, y, z, wall_mat(HX0, y, z))
            put(HX1, y, z, wall_mat(HX1, y, z))

    # 3. 门洞与门框
    for x in range(-2, 3):
        for y in range(66, 72):
            erase(x, y, HZ1)
    for y in range(66, 72):
        put(-3, y, HZ1, "minecraft:gold_block")
        put(3, y, HZ1, "minecraft:gold_block")
    for x in range(-3, 4):
        put(x, 72, HZ1, "minecraft:gold_block")

    # 4. 前墙与侧墙窗户
    for (a, b) in ((-11, -8), (8, 11), (-19, -16), (16, 19)):
        mid = (a + b) // 2
        for x in range(a, b + 1):
            for y in (69, 70, 71, 72):
                if x == mid:
                    put(x, y, HZ1, "minecraft:crimson_fence")
                else:
                    put(x, y, HZ1, "minecraft:yellow_stained_glass")
            put(x, 68, HZ1, "minecraft:quartz_block")
    for sx in (HX0, HX1):
        for (a, b) in ((-41, -39), (-35, -33)):
            mid = (a + b) // 2
            for z in range(a, b + 1):
                for y in (69, 70, 71, 72):
                    if z == mid:
                        put(sx, y, z, "minecraft:crimson_fence")
                    else:
                        put(sx, y, z, "minecraft:yellow_stained_glass")
                put(sx, 68, z, "minecraft:quartz_block")

    # 5. 后墙金「福」
    for row, line in enumerate(FU):
        y = 77 - row
        for col, ch in enumerate(line):
            if ch == "#":
                put(col - 5, y, HZ0, "minecraft:gold_block")

    # 6. 廊柱
    for px in (-21, -13, -4, 4, 13, 21):
        put(px, 66, PORCH_Z, "minecraft:smooth_quartz")
        for y in range(67, 77):
            put(px, y, PORCH_Z, "minecraft:red_concrete")
        put(px, 77, PORCH_Z, "minecraft:gold_block")

    # 7. 额枋彩画带 + 天花板（y=78）
    for x in range(HX0, HX1 + 1):
        put(x, 78, HZ0, band_mat(x))
        put(x, 78, HZ1, band_mat(x))
        put(x, 78, PORCH_Z, band_mat(x))
    for z in range(HZ0, HZ1 + 1):
        put(HX0, 78, z, band_mat(z))
        put(HX1, 78, z, band_mat(z))
    for x in range(HX0 + 1, HX1):
        for z in range(HZ0 + 1, PORCH_Z):
            if z == HZ1:
                continue
            put(x, 78, z, "minecraft:spruce_planks")

    # 8. 屋顶
    build_roof(ROOF_X0, ROOF_X1, ROOF_Z0, ROOF_Z1, ROOF_EAVE_Y, 0)

    # 9. 屋脊与檐角
    for x in range(-13, 14):
        put(x, 91, -35, "minecraft:gold_block")
    for sx in (-1, 1):
        for (dx, dy) in ((13, 92), (14, 92), (14, 93), (15, 93)):
            put(sx * dx, dy, -35, "minecraft:gold_block")
    put(0, 92, -35, "minecraft:gold_block")
    put(0, 93, -35, "minecraft:gold_block")
    eave_corners_up(ROOF_X0, ROOF_X1, ROOF_Z0, ROOF_Z1, ROOF_EAVE_Y)
    # 檐角灯 + 前檐灯
    for (cx, cz) in ((ROOF_X0, ROOF_Z0), (ROOF_X0, ROOF_Z1), (ROOF_X1, ROOF_Z0), (ROOF_X1, ROOF_Z1)):
        lantern(cx, ROOF_EAVE_Y - 1, cz, hanging=True)
    for lx in (-20, -12, -4, 4, 12, 20):
        lantern(lx, ROOF_EAVE_Y - 1, -25, hanging=True)

    # 10. 室内：红毯、条凳、条案、灯笼
    for z in range(-42, -23):
        for x in (-1, 0, 1):
            put(x, 66, z, "minecraft:red_carpet")
    for z in (-40, -39, -38, -36, -35, -34):
        stair(-9, 66, z, "minecraft:dark_oak_stairs", "east")
        stair(9, 66, z, "minecraft:dark_oak_stairs", "west")
    for tx in (-9, 9):
        put(tx, 66, -37, "minecraft:spruce_planks")
        put(tx, 67, -37, "minecraft:potted_cherry_sapling" if tx < 0 else "minecraft:potted_red_tulip")
    # 室内大灯笼
    put(0, 71, -37, "minecraft:gold_block")
    big_lantern_body(0, 72, -37)
    put(0, 75, -37, "minecraft:gold_block")
    put(0, 76, -37, "minecraft:chain", axis="y", waterlogged="false")
    put(0, 77, -37, "minecraft:chain", axis="y", waterlogged="false")
    for lx in (-14, -6, 6, 14):
        put(lx, 77, -37, "minecraft:chain", axis="y", waterlogged="false")
        lantern(lx, 76, -37, hanging=True)

    # 11. 门廊：对联、匾额、大灯笼
    left_lines = ["阖家欢乐", "万事如意", "新春大吉"]   # 下联（x=-4，由下至上读）
    right_lines = ["岁岁平安", "五谷丰登", "福满人间"]  # 上联（x=+4）
    for i, y in enumerate((68, 69, 70)):
        sign(-4, y, -25, [left_lines[i]], color="gold", facing="south", wood="crimson")
        sign(4, y, -25, [right_lines[i]], color="gold", facing="south", wood="crimson")
    # 匾额
    for x in range(-2, 3):
        for y in range(73, 76):
            if x in (-2, 2) or y in (73, 75):
                put(x, y, -30, "minecraft:gold_block")
            else:
                put(x, y, -30, "minecraft:crimson_planks")
    sign(0, 74, -29, ["新春阁"], color="gold", facing="south", wood="mangrove")
    # 门廊两侧大灯笼
    for px in (-9, 9):
        put(px, 72, -28, "minecraft:gold_block")
        big_lantern_body(px, 73, -28)
        put(px, 76, -28, "minecraft:gold_block")
        put(px, 77, -28, "minecraft:chain", axis="y", waterlogged="false")


def big_lantern_body(cx, y0, cz):
    """3x3x3 红灯笼主体，中心 shroomlight；y0 为底层。"""
    for dy in range(3):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if dx == 0 and dz == 0:
                    put(cx, y0 + dy, cz, "minecraft:shroomlight")
                else:
                    put(cx + dx, y0 + dy, cz + dz, "minecraft:red_stained_glass")


def build_roof(x0, x1, z0, z1, eave_y, min_k=0):
    """四坡攒尖/庑殿顶：每层内收 1，边界用楼梯，四角金色垂脊。返回最高 k。"""
    kmax = 0
    for k in range(min_k, 64):
        xa, xb = x0 + k, x1 - k
        za, zb = z0 + k, z1 - k
        if xa > xb or za > zb:
            break
        kmax = k
        y = eave_y + k
        degenerate = (za == zb)
        for x in range(xa, xb + 1):
            for z in range(za, zb + 1):
                onb = x in (xa, xb) or z in (za, zb)
                corner = x in (xa, xb) and z in (za, zb)
                if degenerate:
                    put(x, y, z, roof_full_mat(x, z))
                elif not onb:
                    put(x, y, z, roof_full_mat(x, z))
                elif corner:
                    put(x, y, z, "minecraft:gold_block")
                else:
                    if z == za:
                        facing = "south"
                        rib = x % 6 == 0
                    elif z == zb:
                        facing = "north"
                        rib = x % 6 == 0
                    elif x == xa:
                        facing = "east"
                        rib = z % 6 == 0
                    else:
                        facing = "west"
                        rib = z % 6 == 0
                    mat = "minecraft:dark_prismarine_stairs" if rib else "minecraft:waxed_oxidized_cut_copper_stairs"
                    stair(x, y, z, mat, facing)
    return kmax


def eave_corners_up(x0, x1, z0, z1, eave_y):
    for cx in (x0, x1):
        for cz in (z0, z1):
            ox = -1 if cx == x0 else 1
            oz = -1 if cz == z0 else 1
            for (dx, dy, dz) in ((ox, 0, 0), (0, 0, oz), (ox, 0, oz),
                                 (ox, 1, oz), (2 * ox, 1, oz), (ox, 1, 2 * oz)):
                put(cx + dx, eave_y + dy, cz + dz, "minecraft:gold_block")


# ----------------------------------------------------------------------------
# 中央巨型灯笼塔 + 四角灯柱 + 灯串
# ----------------------------------------------------------------------------
def build_tower():
    TCX, TCZ = PCX, PCZ
    R2 = 26
    for dx in range(-6, 7):
        for dz in range(-6, 7):
            r2 = dx * dx + dz * dz
            if r2 > R2:
                continue
            x, z = TCX + dx, TCZ + dz
            edge = any((dx + a) ** 2 + (dz + b) ** 2 > R2 for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if edge:
                if abs(dx) >= abs(dz):
                    facing = "east" if dx < 0 else "west"
                else:
                    facing = "south" if dz < 0 else "north"
                stair(x, 65, z, "minecraft:quartz_stairs", facing)
            else:
                if r2 <= 4:
                    mat = "minecraft:chiseled_quartz_block"
                elif r2 <= 14:
                    mat = "minecraft:quartz_bricks"
                else:
                    mat = "minecraft:smooth_quartz"
                put(x, 65, z, mat)
    # 须弥座
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(TCX + dx, 66, TCZ + dz, "minecraft:red_terracotta")
            corner = abs(dx) == 1 and abs(dz) == 1
            put(TCX + dx, 67, TCZ + dz, "minecraft:gold_block" if corner else "minecraft:red_concrete")
    # 灯杆
    for y in range(68, 75):
        put(TCX, y, TCZ, "minecraft:red_concrete")
    put(TCX, 70, TCZ, "minecraft:gold_block")
    # 巨型灯笼：下金盖(75) + 5x5x5 红玻璃(76..80) + 上金盖(81)
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            put(TCX + dx, 75, TCZ + dz, "minecraft:gold_block")
            put(TCX + dx, 81, TCZ + dz, "minecraft:gold_block")
    for y in range(76, 81):
        for dx in range(-2, 3):
            for dz in range(-2, 3):
                if abs(dx) == 2 and abs(dz) == 2:
                    continue
                if dx == 0 and dz == 0:
                    put(TCX, y, TCZ, "minecraft:shroomlight")
                else:
                    put(TCX + dx, y, TCZ + dz, "minecraft:red_stained_glass")
    # 上段灯杆与宝珠
    for y in range(82, 90):
        put(TCX, y, TCZ, "minecraft:red_concrete")
    put(TCX, 90, TCZ, "minecraft:gold_block")
    put(TCX, 91, TCZ, "minecraft:gold_block")
    lantern(TCX, 92, TCZ, hanging=False)
    # 四角灯柱
    posts = [(23, -21), (23, 27), (-23, -21), (-23, 27)]
    for (px, pz) in posts:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                put(px + dx, 64, pz + dz,
                    "minecraft:chiseled_stone_bricks" if dx == 0 or dz == 0 else "minecraft:stone_bricks")
        for y in range(65, 85):
            put(px, y, pz, "minecraft:quartz_pillar", axis="y")
        put(px, 85, pz, "minecraft:gold_block")
        lantern(px, 86, pz, hanging=False)
        chain_line(TCX, 90, TCZ, px, 86, pz, sag=2.2, lantern_every=4)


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
# 摊位
# ----------------------------------------------------------------------------
def build_stall(side, c, name, glyph, goods):
    near = 20 * side
    mid = 21 * side
    far = 22 * side
    zs = range(c - 2, c + 3)
    for z in (c - 2, c + 2):
        for x in (near, far):
            for y in (65, 66, 67):
                put(x, y, z, "minecraft:dark_oak_fence")
    for z in zs:
        for y in (65, 66, 67):
            put(far, y, z, "minecraft:spruce_planks" if y < 67 else "minecraft:dark_oak_planks")
    for z in zs:
        put(near, 65, z, "minecraft:spruce_planks")
        put(near, 66, z, "minecraft:red_carpet")
    for z in zs:
        mat = "minecraft:red_wool" if z % 2 == 0 else "minecraft:white_wool"
        for x in (near, mid, far):
            put(x, 68, z, mat)
        put(mid, 69, z, mat)
    # 招牌（立式，位于柜台上）
    sign(near, 66, c, [name], color="gold",
         rotation=(4 if side > 0 else 12), wood="mangrove")
    # 柜台货品
    for z, (gname, gprops) in zip((c - 1, c + 1), goods):
        put(near, 66, z, gname, **gprops)
    # 檐下小灯笼
    for z in (c - 1, c + 1):
        lantern(near, 67, z, hanging=True)
    # 后墙单字小匾
    face = "west" if side > 0 else "east"
    sign(far - side, 66, c, [glyph], color="gold", facing=face, wood="crimson")


def build_stalls():
    def rc(n, lit=True):
        return ("minecraft:red_candle", {"candles": str(n), "lit": "true" if lit else "false",
                                         "waterlogged": "false"})

    def wc(n):
        return ("minecraft:white_candle", {"candles": str(n), "lit": "true", "waterlogged": "false"})

    def pot(block):
        return (block, {})

    west = [
        (-14, "糖葫芦", "甜", [rc(4), ("minecraft:cake", {})]),
        (-2, "春联", "福", [rc(2), pot("minecraft:potted_red_tulip")]),
        (10, "花灯", "灯", [("minecraft:lantern", {"hanging": "false", "waterlogged": "false"}), rc(3)]),
        (22, "年画", "春", [pot("minecraft:potted_cherry_sapling"), wc(2)]),
    ]
    east = [
        (-14, "年糕", "高", [("minecraft:cake", {}), wc(3)]),
        (-2, "剪纸", "花", [rc(3), pot("minecraft:potted_red_tulip")]),
        (10, "汤圆", "圆", [wc(4), ("minecraft:cake", {})]),
        (22, "饺子", "宝", [("minecraft:cake", {}), rc(1)]),
    ]
    for (c, name, glyph, goods) in west:
        build_stall(-1, c, name, glyph, goods)
    for (c, name, glyph, goods) in east:
        build_stall(1, c, name, glyph, goods)


# ----------------------------------------------------------------------------
# 牌坊（主入口 + 三个小游戏入口）
# ----------------------------------------------------------------------------
class Frame:
    """axis='x': 牌坊平面 x=p，跨度沿 z；axis='z': 平面 z=p，跨度沿 x。u 沿跨度，w 垂直于平面。"""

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

    def erase(self, u, y, w):
        x, yy, z = self.xyz(u, y, w)
        erase(x, yy, z)

    def dir_w(self, sign):
        if self.axis == "x":
            return "east" if sign > 0 else "west"
        return "south" if sign > 0 else "north"

    def dir_u(self, sign):
        if self.axis == "x":
            return "south" if sign > 0 else "north"
        return "east" if sign > 0 else "west"


def build_gate(axis, p, base_s, name_front, name_back, accent, color_front, color_back, front_w):
    F = Frame(axis, p, base_s)
    # 柱
    for su in (-4, 4):
        F.put(su, 65, 0, "minecraft:smooth_quartz")
        for y in range(66, 76):
            F.put(su, y, 0, "minecraft:red_concrete")
        F.put(su, 76, 0, accent)
    # 下额枋 y=74
    for u in range(-5, 6):
        if abs(u) == 4:
            mat = "minecraft:gold_block"
        elif u == 0:
            mat = "minecraft:gold_block"
        elif abs(u) == 2:
            mat = "minecraft:white_concrete"
        else:
            mat = "minecraft:cyan_concrete"
        F.put(u, 74, 0, mat)
    # 匾心 y=75
    for u in range(-2, 3):
        F.put(u, 75, 0, accent if abs(u) == 2 else "minecraft:red_concrete")
    # 上额枋 y=76
    for u in range(-5, 6):
        if abs(u) == 5:
            mat = accent
        elif u == 0:
            mat = "minecraft:gold_block"
        else:
            mat = "minecraft:red_concrete"
        F.put(u, 76, 0, mat)
    # 两面匾牌
    fx, fy, fz = F.xyz(0, 75, front_w)
    sign(fx, fy, fz, [name_front], color=color_front, facing=F.dir_w(front_w), wood="mangrove")
    bx, by, bz = F.xyz(0, 75, -front_w)
    sign(bx, by, bz, [name_back], color=color_back, facing=F.dir_w(-front_w), wood="mangrove")
    # 屋顶 13x7，k=0..3
    for k in range(0, 4):
        y = 77 + k
        u0, u1 = -6 + k, 6 - k
        w0, w1 = -3 + k, 3 - k
        degenerate = (w0 == w1)
        for u in range(u0, u1 + 1):
            for w in range(w0, w1 + 1):
                onb = u in (u0, u1) or w in (w0, w1)
                corner = u in (u0, u1) and w in (w0, w1)
                if degenerate:
                    mat = "minecraft:dark_prismarine" if u % 4 == 0 else "minecraft:waxed_oxidized_cut_copper"
                    F.put(u, y, w, mat)
                elif not onb:
                    mat = "minecraft:dark_prismarine" if u % 4 == 0 else "minecraft:waxed_oxidized_cut_copper"
                    F.put(u, y, w, mat)
                elif corner:
                    F.put(u, y, w, "minecraft:gold_block")
                else:
                    if w == w0:
                        facing = F.dir_w(1)
                        rib = u % 4 == 0
                    elif w == w1:
                        facing = F.dir_w(-1)
                        rib = u % 4 == 0
                    elif u == u0:
                        facing = F.dir_u(1)
                        rib = False
                    else:
                        facing = F.dir_u(-1)
                        rib = False
                    mat = "minecraft:dark_prismarine_stairs" if rib else "minecraft:waxed_oxidized_cut_copper_stairs"
                    F.stair(u, y, w, mat, facing)
    # 正脊 y=81
    for u in range(-3, 4):
        F.put(u, 81, 0, "minecraft:gold_block")
    for su in (-1, 1):
        for (du, dy) in ((3, 82), (4, 82), (4, 83)):
            F.put(su * du, dy, 0, "minecraft:gold_block")
    # 檐角起翘
    for su in (-1, 1):
        for sw in (-1, 1):
            u, w = 6 * su, 3 * sw
            y = 77
            for (du, dy, dw) in ((su, 0, 0), (0, 0, sw), (su, 0, sw),
                                 (su, 1, sw), (2 * su, 1, sw), (su, 1, 2 * sw)):
                F.put(u + du, y + dy, w + dw, "minecraft:gold_block")
    # 额枋下灯笼
    for su in (-3, 3, -5, 5):
        x, y, z = F.xyz(su, 73, 0)
        lantern(x, y, z, hanging=True)


def build_gate_displays():
    # --- 西：躲猫猫（草垛、花丛、木桶）---
    for x in (-42, -41):
        for z in (5, 6):
            for y in (65, 66):
                put(x, y, z, "minecraft:hay_block", axis="y")
    for x in (-43, -42, -41):
        for z in (0, 1):
            for y in (65, 66):
                put(x, y, z, "minecraft:flowering_azalea_leaves" if h(x, z, y) < 0.6 else "minecraft:azalea_leaves",
                    persistent="true", distance="1", waterlogged="false")
    put(-43, 65, 4, "minecraft:barrel", facing="up")
    signdata = (-42, 65, 3)
    sign(signdata[0], signdata[1], signdata[2], ["躲好别出声!"], color="green",
         rotation=12, wood="mangrove")

    # --- 东：肉鸽（石拱地牢、紫晶、营火）---
    for z in (1, 7):
        for y in range(65, 69):
            put(43, y, z, "minecraft:cracked_stone_bricks" if y % 2 else "minecraft:stone_bricks")
    for z in range(1, 8):
        put(43, 69, z, "minecraft:mossy_stone_bricks" if z % 2 else "minecraft:stone_bricks")
    put(43, 70, 4, "minecraft:chiseled_stone_bricks")
    for (yy, zz) in ((65, 2), (65, 6), (66, 3), (66, 5), (65, 4)):
        put(44, yy, zz, "minecraft:amethyst_block")
    put(44, 66, 4, "minecraft:end_rod", facing="up")
    put(42, 65, 2, "minecraft:campfire", facing="south", lit="true", signal_fire="false", waterlogged="false")
    sign(42, 65, 6, ["勇者请进"], color="light_purple", rotation=4, wood="mangrove")

    # --- 南：模拟经营（农田、堆肥桶、木桶）---
    for z in (41, 42):
        for x in (21, 22, 23):
            if x == 22:
                put(x, 64, z, "minecraft:water", level="0")
                erase(x, 65, z)
            else:
                put(x, 64, z, "minecraft:farmland", moisture="7")
                put(x, 65, z, "minecraft:wheat", age="7")
    put(20, 65, 43, "minecraft:composter", level="4")
    put(24, 65, 43, "minecraft:barrel", facing="up")
    put(24, 66, 43, "minecraft:emerald_block")
    sign(24, 65, 41, ["开业大吉"], color="gold", rotation=8, wood="mangrove")
    for x in (20, 21, 22, 23, 24):
        for z in (40, 43, 44):
            if block_at(x, 65, z) is None and block_at(x, 64, z) and block_at(x, 64, z) != "minecraft:water":
                if (x + z) % 5 == 0:
                    pass  # 保持通畅，不放花


# ----------------------------------------------------------------------------
# 园林：树、水池、亭子、花草
# ----------------------------------------------------------------------------
def build_tree(x, z, y0, height, radius):
    """樱花树：1x1 树干、上部分枝、椭球花冠。y0 为树干底部方块所在 y。"""
    for i in range(height):
        put(x, y0 + i, z, "minecraft:cherry_log", axis="y")
    top_y = y0 + height
    # 分枝
    dirs = [(-1, 0), (1, 0), (0, -1), (0, 1)]
    start = 0 if h(x, z, 41) < 0.5 else 1
    for idx in range(start, start + 2):
        dx, dz = dirs[idx % 4]
        bx, bz = x + dx, z + dz
        put(bx, top_y - 2, bz, "minecraft:cherry_log", axis="y")
        put(bx + dx, top_y - 1, bz + dz, "minecraft:cherry_log", axis="y")
    # 花冠：椭球
    cy = top_y + 1
    rx = radius
    ry = max(2, radius - 1)
    for dy in range(-ry, ry + 1):
        for dx in range(-rx, rx + 1):
            for dz in range(-rx, rx + 1):
                val = (dx / rx) ** 2 + (dy / ry) ** 2 + (dz / rx) ** 2
                if val <= 1.0 + (h(x + dx * 7 + dy, z + dz * 11 + dy, 42) - 0.5) * 0.35:
                    px, py, pz = x + dx, cy + dy, z + dz
                    if (px, py, pz) in B and block_at(px, py, pz) not in ("minecraft:air",):
                        if block_at(px, py, pz) == "minecraft:cherry_leaves":
                            continue
                        if block_at(px, py, pz) != "minecraft:cherry_log":
                            continue
                    if dy == ry and h(px, pz, 43) < 0.3:
                        continue
                    put(px, py, pz, "minecraft:cherry_leaves", persistent="true", distance="1",
                        waterlogged="false")


def build_pond():
    cx, cz = 36, 29
    for x in range(27, 46):
        for z in range(22, 37):
            e = ((x - cx) / 6.2) ** 2 + ((z - cz) / 4.2) ** 2 + (h(x, z, 9) - 0.5) * 0.4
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
    # 睡莲
    for x in range(29, 44):
        for z in range(24, 35):
            if block_at(x, 64, z) == "minecraft:water" and block_at(x, 65, z) is None and h(x, z, 11) < 0.16:
                put(x, 65, z, "minecraft:lily_pad")


def build_pavilion():
    cx, cz = -36, 28
    # 台基 7x7
    for x in range(cx - 3, cx + 4):
        for z in range(cz - 3, cz + 4):
            border = x in (cx - 3, cx + 3) or z in (cz - 3, cz + 3)
            put(x, 65, z, "minecraft:quartz_bricks" if border else "minecraft:smooth_quartz")
    stair(cx, 65, cz - 4, "minecraft:quartz_stairs", "north")
    stair(cx, 65, cz + 4, "minecraft:quartz_stairs", "south")
    stair(cx - 4, 65, cz, "minecraft:quartz_stairs", "east")
    stair(cx + 4, 65, cz, "minecraft:quartz_stairs", "west")
    # 四柱
    for sx in (cx - 3, cx + 3):
        for sz in (cz - 3, cz + 3):
            put(sx, 66, sz, "minecraft:smooth_quartz")
            for y in range(67, 73):
                put(sx, y, sz, "minecraft:red_concrete")
    # 额枋 y=73
    for t in range(cx - 3, cx + 4):
        put(t, 73, cz - 3, band_mat(t - cx))
        put(t, 73, cz + 3, band_mat(t - cx))
    for t in range(cz - 2, cz + 3):
        put(cx - 3, 73, t, band_mat(t - cz))
        put(cx + 3, 73, t, band_mat(t - cz))
    # 攒尖顶 y=74 起，底 9x9
    for k in range(0, 5):
        y = 74 + k
        r = 4 - k
        for x in range(cx - r, cx + r + 1):
            for z in range(cz - r, cz + r + 1):
                if r == 0:
                    put(x, y, z, "minecraft:waxed_oxidized_cut_copper")
                    continue
                onb = x in (cx - r, cx + r) or z in (cz - r, cz + r)
                corner = x in (cx - r, cx + r) and z in (cz - r, cz + r)
                if k == 0 and not onb:
                    put(x, y, z, "minecraft:spruce_planks")   # 顶棚
                elif corner:
                    put(x, y, z, "minecraft:gold_block")
                elif onb:
                    if z == cz - r:
                        facing = "south"
                        rib = (x - cx) % 6 == 0
                    elif z == cz + r:
                        facing = "north"
                        rib = (x - cx) % 6 == 0
                    elif x == cx - r:
                        facing = "east"
                        rib = (z - cz) % 6 == 0
                    else:
                        facing = "west"
                        rib = (z - cz) % 6 == 0
                    mat = "minecraft:dark_prismarine_stairs" if rib else "minecraft:waxed_oxidized_cut_copper_stairs"
                    stair(x, y, z, mat, facing)
                else:
                    put(x, y, z, "minecraft:waxed_oxidized_cut_copper")
    put(cx, 79, cz, "minecraft:gold_block")
    lantern(cx, 80, cz, hanging=False)
    put(cx, 69, cz, "minecraft:chain", axis="y", waterlogged="false")
    lantern(cx, 68, cz, hanging=True)
    # 家具
    put(cx, 66, cz, "minecraft:spruce_planks")
    put(cx, 67, cz, "minecraft:potted_cherry_sapling")
    stair(cx, 66, cz - 2, "minecraft:dark_oak_stairs", "north")
    stair(cx, 66, cz + 2, "minecraft:dark_oak_stairs", "south")
    stair(cx - 2, 66, cz, "minecraft:dark_oak_stairs", "west")
    stair(cx + 2, 66, cz, "minecraft:dark_oak_stairs", "east")


GARDEN_TREES = [
    (-33, 13, 5, 4), (-41, 21, 4, 3), (-34, 38, 5, 4),
    (-34, -38, 5, 4), (-40, -31, 4, 3),
    (34, -38, 5, 4), (40, -31, 4, 3),
    (30, 15, 4, 3), (42, 17, 4, 3), (29, 38, 5, 4), (40, 41, 4, 3),
    (-13, 41, 4, 3), (-13, 35, 4, 3),
    (36, 41, 4, 3), (42, 36, 4, 3),
]


def build_trees():
    for (x, z) in TREE_PLANTERS:
        build_tree(x, z, 65, 4, 3)
    for (x, z, hgt, r) in GARDEN_TREES:
        build_tree(x, z, 65, hgt, r)


def scatter_flora():
    # 草地花草
    for x in range(-44, 45):
        for z in range(-44, 45):
            if abs(x) >= WALL or abs(z) >= WALL:
                continue
            if block_at(x, 64, z) != "minecraft:grass_block":
                continue
            if block_at(x, 65, z) is not None or block_at(x, 66, z) is not None:
                continue
            n = h(x, z, 20)
            if 0.055 <= n < 0.09:
                put(x, 65, z, "minecraft:pink_petals", facing=("north", "east", "south", "west")[int(h(x, z, 21) * 4) % 4],
                    flower_amount=str(1 + int(h(x, z, 22) * 4) % 4))
            elif 0.09 <= n < 0.14:
                put(x, 65, z, "minecraft:short_grass")
            elif 0.14 <= n < 0.16:
                put(x, 65, z, "minecraft:pink_tulip")
    # 广场树池周围落花（铺装地面）
    for (tx, tz) in TREE_PLANTERS + [(x, z) for (x, z, _, _) in GARDEN_TREES]:
        for dx in range(-4, 5):
            for dz in range(-4, 5):
                x, z = tx + dx, tz + dz
                if block_at(x, 64, z) in ("minecraft:grass_block",):
                    continue
                if block_at(x, 64, z) is None:
                    continue
                if block_at(x, 65, z) is not None or block_at(x, 66, z) is not None:
                    continue
                if dx * dx + dz * dz > 16:
                    continue
                if h(x, z, 23) < 0.30:
                    put(x, 65, z, "minecraft:pink_petals", facing="north", flower_amount=str(1 + int(h(x, z, 24) * 4) % 4))


# ----------------------------------------------------------------------------
# 天上的花灯：孔明灯与高空灯串
# ----------------------------------------------------------------------------
BIG_SKY_LANTERNS = [
    (10, 98, -8, "minecraft:yellow_stained_glass"),
    (-12, 102, -14, "minecraft:orange_stained_glass"),
    (14, 106, 6, "minecraft:red_stained_glass"),
    (-10, 112, -2, "minecraft:yellow_stained_glass"),
    (2, 116, -20, "minecraft:orange_stained_glass"),
    (-16, 99, 14, "minecraft:yellow_stained_glass"),
    (20, 102, 22, "minecraft:orange_stained_glass"),
    (0, 110, 18, "minecraft:yellow_stained_glass"),
    (28, 104, -12, "minecraft:red_stained_glass"),
    (-28, 105, 10, "minecraft:orange_stained_glass"),
    (-6, 120, 8, "minecraft:yellow_stained_glass"),
    (34, 100, 30, "minecraft:orange_stained_glass"),
]
SKY_TINY_LANTERNS = [
    (-4, 96, 10), (8, 95, -4), (-8, 97, -18), (12, 99, 14), (-14, 104, 6),
    (4, 108, -10), (20, 97, 2), (-20, 98, -6), (16, 101, -20), (-22, 103, 20),
    (6, 114, 24), (-2, 118, -4), (30, 96, 4), (-30, 96, -30), (24, 112, -30),
    (-24, 100, 36), (38, 108, 10), (-38, 110, -6),
]


def build_sky_lantern(cx, y0, cz, mat):
    """孔明灯：底圈红金 + 灯芯，3x3 玻璃罩两层，上层十字收口，顶金钮。"""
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
    # 高空灯串：塔顶连前角楼，正脊两端连后角楼
    chain_line(PCX, 90, PCZ, 45, 78, 45, sag=3.0, lantern_every=5)
    chain_line(PCX, 90, PCZ, -45, 78, 45, sag=3.0, lantern_every=5)
    chain_line(13, 92, -35, 45, 78, -45, sag=2.0, lantern_every=4)
    chain_line(-13, 92, -35, -45, 78, -45, sag=2.0, lantern_every=4)


# ----------------------------------------------------------------------------
# 组装
# ----------------------------------------------------------------------------
def build_all():
    B.clear()
    SIGNS.clear()
    build_ground()
    build_perimeter()
    build_hall()
    build_tower()
    build_sky_lanterns()
    build_stalls()
    build_gate("x", -36, 4, "方块躲猫猫", "躲好别出声", "minecraft:emerald_block", "green", "green", +1)
    build_gate("x", 36, 4, "小型肉鸽", "勇者请进", "minecraft:amethyst_block", "light_purple", "light_purple", -1)
    build_gate("z", 38, 22, "模拟经营", "开业大吉", "minecraft:emerald_block", "gold", "gold", -1)
    build_gate("z", 38, 0, "新春大吉", "小游戏大厅", "minecraft:gold_block", "gold", "yellow", -1)
    build_gate_displays()
    build_pond()
    build_pavilion()
    build_trees()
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
    # 9 位一列，7 列一个 long，不跨 long；值 = (顶部方块 y + 1) - (-64)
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

    front = tag.Compound({
        "messages": msgs(front_lines),
        "color": tag.String(color),
        "has_glowing_text": tag.Byte(1 if glow else 0),
    })
    back = tag.Compound({
        "messages": msgs(back_lines or []),
        "color": tag.String(back_color),
        "has_glowing_text": tag.Byte(0),
    })
    return tag.Compound({
        "id": tag.String("minecraft:sign"),
        "x": tag.Int(x), "y": tag.Int(y), "z": tag.Int(z),
        "is_waxed": tag.Byte(0),
        "front_text": front,
        "back_text": back,
    })


def build_chunk_nbt(cx, cz, signs_by_chunk, tops):
    # 收集本区块方块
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

    # 高度图
    hs_surface = [0] * 256
    hs_motion = [0] * 256
    hs_noleaves = [0] * 256
    hs_ocean = [0] * 256
    NO_MOTION = ("minecraft:water", "minecraft:lily_pad")
    for lx in range(16):
        for lz in range(16):
            x, z = (cx << 4) + lx, (cz << 4) + lz
            top = tops.get((x, z), None)
            idx = lz * 16 + lx
            if top is None:
                continue
            hs_surface[idx] = top + 1 + 64
            hs_motion[idx] = top + 1 + 64
            hs_ocean[idx] = top + 1 + 64
            hs_noleaves[idx] = top + 1 + 64
    heightmaps = tag.Compound({
        "MOTION_BLOCKING": pack_heightmap(hs_motion),
        "MOTION_BLOCKING_NO_LEAVES": pack_heightmap(hs_noleaves),
        "OCEAN_FLOOR": pack_heightmap(hs_ocean),
        "WORLD_SURFACE": pack_heightmap(hs_surface),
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


def make_level_dat(spawn=(0, 65, 42), name="新春灯会大厅"):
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
    """chunks: list of ((cx,cz), nbt_bytes)"""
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
    # 高度图用：每列最高非空气方块 y
    tops = {}
    for (x, y, z), (name, props) in B.items():
        if name in ("minecraft:air", "minecraft:water", "minecraft:carpet" ,"minecraft:red_carpet",
                    "minecraft:pink_petals", "minecraft:lily_pad", "minecraft:wheat", "minecraft:short_grass",
                    "minecraft:pink_tulip", "minecraft:chain", "minecraft:lantern"):
            continue
        cur = tops.get((x, z))
        if cur is None or y > cur:
            tops[(x, z)] = y
    # 牌子实体按区块归类
    signs_by_chunk = {}
    for (x, y, z, fl, color, glow, bl, bc) in SIGNS:
        be = make_sign_be(x, y, z, fl, color, glow, bl, bc)
        signs_by_chunk.setdefault((x >> 4, z >> 4), []).append(be)
    # 区块 -3..2 × -3..2
    chunks_by_region = {}
    for cx in range(-3, 3):
        for cz in range(-3, 3):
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
