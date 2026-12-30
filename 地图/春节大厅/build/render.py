#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""自写等轴体素渲染器：从方块数据直接绘制作品图（非 Blender）。"""
import sys
import math
from pathlib import Path
from PIL import Image, ImageDraw

import gen_world as G

# 方块主色（近似原版贴图平均色），(r,g,b)
COLORS = {
    "minecraft:amethyst_block": (150, 100, 205),
    "minecraft:andesite": (136, 136, 136),
    "minecraft:azalea_leaves": (110, 145, 70),
    "minecraft:barrel": (128, 98, 58),
    "minecraft:cake": (232, 226, 214),
    "minecraft:campfire": (190, 120, 60),
    "minecraft:chain": (90, 95, 105),
    "minecraft:cherry_leaves": (238, 172, 200),
    "minecraft:cherry_log": (62, 42, 48),
    "minecraft:chiseled_quartz_block": (234, 227, 216),
    "minecraft:chiseled_stone_bricks": (122, 122, 122),
    "minecraft:clay": (160, 166, 178),
    "minecraft:composter": (120, 92, 55),
    "minecraft:cracked_stone_bricks": (118, 118, 118),
    "minecraft:crimson_fence": (92, 34, 52),
    "minecraft:crimson_planks": (108, 44, 60),
    "minecraft:crimson_wall_sign": (104, 42, 58),
    "minecraft:cyan_concrete": (24, 138, 146),
    "minecraft:dark_oak_fence": (62, 42, 22),
    "minecraft:dark_oak_planks": (68, 44, 22),
    "minecraft:dark_oak_stairs": (68, 44, 22),
    "minecraft:dark_prismarine": (54, 98, 86),
    "minecraft:dark_prismarine_stairs": (60, 108, 94),
    "minecraft:dirt": (134, 96, 67),
    "minecraft:emerald_block": (60, 200, 92),
    "minecraft:end_rod": (236, 228, 250),
    "minecraft:farmland": (98, 68, 46),
    "minecraft:flowering_azalea_leaves": (196, 120, 150),
    "minecraft:gold_block": (247, 205, 60),
    "minecraft:grass_block": (98, 158, 72),
    "minecraft:gravel": (132, 128, 126),
    "minecraft:hay_block": (190, 165, 62),
    "minecraft:lantern": (238, 158, 64),
    "minecraft:lily_pad": (70, 130, 60),
    "minecraft:mangrove_sign": (124, 58, 46),
    "minecraft:mangrove_wall_sign": (124, 58, 46),
    "minecraft:mossy_cobblestone": (112, 122, 96),
    "minecraft:mossy_stone_bricks": (110, 120, 96),
    "minecraft:pink_petals": (244, 176, 204),
    "minecraft:pink_tulip": (240, 150, 190),
    "minecraft:polished_andesite": (132, 134, 133),
    "minecraft:potted_cherry_sapling": (220, 150, 170),
    "minecraft:potted_red_tulip": (170, 80, 80),
    "minecraft:quartz_block": (236, 230, 223),
    "minecraft:quartz_bricks": (235, 228, 219),
    "minecraft:quartz_pillar": (235, 229, 222),
    "minecraft:quartz_stairs": (236, 230, 223),
    "minecraft:red_candle": (190, 50, 45),
    "minecraft:red_carpet": (150, 38, 34),
    "minecraft:red_concrete": (150, 36, 36),
    "minecraft:red_stained_glass": (196, 56, 50),
    "minecraft:red_terracotta": (148, 86, 64),
    "minecraft:red_wool": (160, 40, 35),
    "minecraft:sand": (219, 207, 163),
    "minecraft:short_grass": (104, 158, 74),
    "minecraft:shroomlight": (244, 184, 92),
    "minecraft:smooth_quartz": (236, 230, 223),
    "minecraft:spruce_planks": (116, 86, 52),
    "minecraft:stone": (126, 126, 126),
    "minecraft:stone_bricks": (124, 124, 124),
    "minecraft:water": (74, 118, 214),
    "minecraft:waxed_oxidized_cut_copper": (76, 152, 134),
    "minecraft:waxed_oxidized_cut_copper_slab": (82, 156, 138),
    "minecraft:waxed_oxidized_cut_copper_stairs": (88, 160, 142),
    "minecraft:wheat": (200, 178, 74),
    "minecraft:white_candle": (232, 230, 224),
    "minecraft:calcite": (223, 224, 220),
    "minecraft:cobbled_deepslate": (84, 84, 86),
    "minecraft:cobbled_deepslate_stairs": (86, 86, 88),
    "minecraft:deepslate_brick_slab": (72, 74, 78),
    "minecraft:deepslate_brick_stairs": (72, 74, 78),
    "minecraft:deepslate_bricks": (72, 74, 78),
    "minecraft:deepslate_tile_stairs": (58, 60, 64),
    "minecraft:deepslate_tiles": (56, 58, 62),
    "minecraft:diorite": (188, 188, 188),
    "minecraft:dark_oak_log": (60, 40, 20),
    "minecraft:stripped_dark_oak_log": (80, 58, 32),
    "minecraft:light_gray_concrete": (125, 125, 115),
    "minecraft:mossy_stone_brick_stairs": (110, 120, 96),
    "minecraft:polished_deepslate": (75, 77, 80),
    "minecraft:prismarine_bricks": (100, 160, 140),
    "minecraft:purple_stained_glass": (150, 70, 200),
    "minecraft:waxed_weathered_cut_copper": (108, 150, 110),
    "minecraft:waxed_weathered_cut_copper_stairs": (112, 154, 114),
    "minecraft:white_terracotta": (209, 178, 161),
    "minecraft:white_concrete": (207, 213, 214),
    "minecraft:white_wool": (234, 236, 236),
    "minecraft:yellow_stained_glass": (242, 220, 90),
    "minecraft:orange_stained_glass": (236, 150, 62),
}

TRANSPARENT = {
    "minecraft:red_stained_glass": 0.42,
    "minecraft:yellow_stained_glass": 0.42,
    "minecraft:orange_stained_glass": 0.42,
    "minecraft:purple_stained_glass": 0.42,
    "minecraft:water": 0.30,
    "minecraft:chain": 0.0,
}
THIN_TOP = {"minecraft:red_carpet": 0.07, "minecraft:pink_petals": 0.06, "minecraft:lily_pad": 0.05}
PLANTS = {"minecraft:wheat", "minecraft:short_grass", "minecraft:pink_tulip"}
POSTS = {"minecraft:chain": 0.16, "minecraft:crimson_fence": 0.28, "minecraft:dark_oak_fence": 0.28}
SMALL_BOX = {  # (width, height, bottom_y_offset)
    "minecraft:lantern": (0.42, 0.56, 0.0),
    "minecraft:red_candle": (0.30, 0.38, 0.0),
    "minecraft:white_candle": (0.30, 0.38, 0.0),
    "minecraft:flowering_azalea_leaves": None,
    "minecraft:potted_cherry_sapling": (0.45, 0.5, 0.0),
    "minecraft:potted_red_tulip": (0.45, 0.5, 0.0),
    "minecraft:end_rod": (0.22, 0.9, 0.0),
    "minecraft:mangrove_sign": (0.5, 0.9, 0.0),
    "minecraft:mangrove_wall_sign": (0.8, 0.7, 0.25),
    "minecraft:crimson_wall_sign": (0.8, 0.7, 0.25),
}
STAIRS = {
    "minecraft:quartz_stairs", "minecraft:dark_oak_stairs", "minecraft:dark_prismarine_stairs",
    "minecraft:waxed_oxidized_cut_copper_stairs",
}
SLABS = {"minecraft:waxed_oxidized_cut_copper_slab"}


def props_dict(props):
    return dict(props)


def shade(c, m):
    return (min(255, int(c[0] * m)), min(255, int(c[1] * m)), min(255, int(c[2] * m)))


def blend(c, bg, keep):
    return (int(c[0] * keep + bg[0] * (1 - keep)),
            int(c[1] * keep + bg[1] * (1 - keep)),
            int(c[2] * keep + bg[2] * (1 - keep)))


def render(blocks, out_path, target_long=2560, margin=60, bg_top=(196, 222, 244), bg_bot=(240, 234, 222),
           crop_filter=None):
    items = []
    for (x, y, z), (name, props) in blocks.items():
        if crop_filter and not crop_filter(x, y, z):
            continue
        items.append((x, y, z, name, props))
    if not items:
        raise SystemExit("no blocks to render")
    # 计算投影范围
    us, vs = [], []
    for (x, y, z, name, props) in items:
        for (cx, cy, cz) in ((x, y, z), (x + 1, y, z), (x, y, z + 1), (x + 1, y, z + 1),
                             (x, y + 1, z), (x + 1, y + 1, z), (x, y + 1, z + 1), (x + 1, y + 1, z + 1)):
            us.append(cx - cz)
            vs.append((cx + cz) * 0.5 - cy)
    u0, u1 = min(us), max(us)
    v0, v1 = min(vs), max(vs)
    W = 3200
    s = min((W - 2 * margin) / (u1 - u0), (target_long - 2 * margin) / (v1 - v0))
    img_w = int((u1 - u0) * s + 2 * margin)
    img_h = int((v1 - v0) * s + 2 * margin)
    ox = margin - u0 * s
    oy = margin - v0 * s

    # 背景渐变
    img = Image.new("RGB", (img_w, img_h), bg_bot)
    dr = ImageDraw.Draw(img)
    for row in range(img_h):
        t = row / max(1, img_h - 1)
        col = tuple(int(bg_top[i] * (1 - t) + bg_bot[i] * t) for i in range(3))
        dr.line([(0, row), (img_w, row)], fill=col)

    def P(x, y, z):
        return (ox + (x - z) * s, oy + ((x + z) * 0.5 - y) * s)

    def opaque_at(x, y, z):
        e = blocks.get((x, y, z))
        if not e:
            return False
        n = e[0]
        if n in ("minecraft:red_stained_glass", "minecraft:yellow_stained_glass", "minecraft:orange_stained_glass", "minecraft:purple_stained_glass", "minecraft:water",
                 "minecraft:chain", "minecraft:pink_petals", "minecraft:red_carpet", "minecraft:lily_pad",
                 "minecraft:short_grass", "minecraft:pink_tulip", "minecraft:wheat", "minecraft:lantern",
                 "minecraft:end_rod"):
            return False
        if n in ("minecraft:crimson_fence", "minecraft:dark_oak_fence", "minecraft:mangrove_sign",
                 "minecraft:mangrove_wall_sign", "minecraft:crimson_wall_sign",
                 "minecraft:potted_cherry_sapling", "minecraft:potted_red_tulip"):
            return False
        return True

    def draw_box(x0, x1, y0, y1, z0, z1, rgb, base_y, name, is_cube, alpha=None):
        top_m, ex_m, sz_m = 1.0, 0.82, 0.64
        faces = []
        if is_cube:
            if not opaque_at(int(x0), int(y1), int(z0)) or (int(y1) > y0):
                pass
        # 顶面
        faces.append(([P(x0, y1, z0), P(x1, y1, z0), P(x1, y1, z1), P(x0, y1, z1)], top_m, "top"))
        # +x 面
        faces.append(([P(x1, y0, z0), P(x1, y1, z0), P(x1, y1, z1), P(x1, y0, z1)], ex_m, "x"))
        # +z 面
        faces.append(([P(x0, y0, z1), P(x1, y0, z1), P(x1, y1, z1), P(x0, y1, z1)], sz_m, "z"))
        for pts, m, kind in faces:
            c = shade(rgb, m)
            if alpha is not None:
                bgc = (214, 222, 232) if kind == "top" else (190, 196, 206)
                c = blend(c, bgc, alpha)
            dr.polygon(pts, fill=c)

    def draw_cube_block(x, y, z, name, props, rgb):
        alpha = TRANSPARENT.get(name)
        glow = None
        if name in ("minecraft:red_stained_glass", "minecraft:yellow_stained_glass", "minecraft:orange_stained_glass", "minecraft:purple_stained_glass"):
            alpha = 0.62
            glow = ((255, 214, 110), (244, 180, 78))
        elif name == "minecraft:water":
            alpha = 0.78
        # 顶面可见？
        top_vis = not opaque_at(x, y + 1, z)
        x_vis = not opaque_at(x + 1, y, z)
        z_vis = not opaque_at(x, y, z + 1)
        if not (top_vis or x_vis or z_vis):
            return
        shades = []
        if top_vis:
            shades.append((1.0, "top"))
        if x_vis:
            shades.append((0.82, "x"))
        if z_vis:
            shades.append((0.64, "z"))
        for m, kind in shades:
            c = shade(rgb, m)
            if alpha is not None:
                if glow is not None:
                    bgc = glow[0] if kind == "top" else glow[1]
                else:
                    bgc = (214, 222, 232) if kind == "top" else (190, 196, 206)
                c = blend(c, bgc, alpha)
            if kind == "top":
                pts = [P(x, y + 1, z), P(x + 1, y + 1, z), P(x + 1, y + 1, z + 1), P(x, y + 1, z + 1)]
            elif kind == "x":
                pts = [P(x + 1, y, z), P(x + 1, y + 1, z), P(x + 1, y + 1, z + 1), P(x + 1, y, z + 1)]
            else:
                pts = [P(x, y, z + 1), P(x + 1, y, z + 1), P(x + 1, y + 1, z + 1), P(x, y + 1, z + 1)]
            dr.polygon(pts, fill=c)

    # 绘制顺序：由远及近
    items.sort(key=lambda it: (it[0] + it[1] + it[2], it[1], it[0], it[2]))
    for (x, y, z, name, props) in items:
        rgb = COLORS.get(name)
        if rgb is None:
            rgb = (255, 0, 255)
        if name in THIN_TOP:
            ht = THIN_TOP[name]
            pts = [P(x + 0.05, y + ht, z + 0.05), P(x + 0.95, y + ht, z + 0.05),
                   P(x + 0.95, y + ht, z + 0.95), P(x + 0.05, y + ht, z + 0.95)]
            dr.polygon(pts, fill=shade(rgb, 1.0))
            continue
        if name in PLANTS:
            for (ax, az, bx, bz) in ((0.25, 0.3, 0.25, 0.7), (0.75, 0.3, 0.75, 0.7)):
                pts = [P(x + ax, y + 0.05, z + az), P(x + bx, y + 0.05, z + bz),
                       P(x + bx, y + 0.8, z + bz), P(x + ax, y + 0.8, z + az)]
                dr.polygon(pts, fill=shade(rgb, 0.95))
            continue
        if name in POSTS or name.endswith("_fence"):
            w = POSTS.get(name, 0.28)
            c = 0.5 - w / 2
            draw_box(x + c, x + 1 - c, y, y + 1, z + c, z + 1 - c, rgb, y, name, False)
            continue
        if name in SMALL_BOX and SMALL_BOX[name] is not None:
            w, ht, off = SMALL_BOX[name]
            pd = props_dict(props)
            if name == "minecraft:lantern" and pd.get("hanging") == "true":
                y0, y1 = y + 1 - ht, y + 1
            else:
                y0, y1 = y + off, y + off + ht
            c = 0.5 - w / 2
            draw_box(x + c, x + 1 - c, y0, y1, z + c, z + 1 - c, rgb, y, name, False)
            continue
        if name.endswith("_stairs"):
            pd = props_dict(props)
            facing = pd.get("facing", "north")
            # 下半整块
            draw_box(x, x + 1, y, y + 0.5, z, z + 1, rgb, y, name, False)
            # 上半靠 facing 一侧
            x0, x1, z0, z1 = x, x + 1, z, z + 1
            if facing == "north":
                z1 = z + 0.5
            elif facing == "south":
                z0 = z + 0.5
            elif facing == "west":
                x1 = x + 0.5
            else:
                x0 = x + 0.5
            draw_box(x0, x1, y + 0.5, y + 1, z0, z1, rgb, y, name, False)
            continue
        if name.endswith("_slab"):
            pd = props_dict(props)
            if pd.get("type") == "top":
                draw_box(x, x + 1, y + 0.5, y + 1, z, z + 1, rgb, y, name, False)
            else:
                draw_box(x, x + 1, y, y + 0.5, z, z + 1, rgb, y, name, False)
            continue
        if name.endswith("_sign"):
            c = 0.5 - 0.4 / 2
            draw_box(x + 0.08, x + 0.92, y, y + 0.95, z + c, z + 1 - c, rgb, y, name, False)
            continue
        # 普通整块
        draw_cube_block(x, y, z, name, props, rgb)

    img.save(out_path)
    print("saved", out_path, img.size)


def main():
    G.build_all()
    blocks = G.B
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else G.HERE.parent / "previews"
    out.mkdir(parents=True, exist_ok=True)
    render(blocks, out / "cover.png", target_long=2560, margin=70)
    render(blocks, out / "detail.png", target_long=2560, margin=70,
           crop_filter=lambda x, y, z: -38 <= x <= 38 and -64 <= z <= -24 and y >= 60)


if __name__ == "__main__":
    main()
