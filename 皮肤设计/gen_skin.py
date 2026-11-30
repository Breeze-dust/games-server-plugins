# -*- coding: utf-8 -*-
"""生成 64x64 Minecraft 皮肤（1.8 格式，Alex 纤细手臂）。"""
import os
from PIL import Image

OUT = os.path.dirname(os.path.abspath(__file__))

# ---------------------------------------------------------------- 调色板
SKIN      = (246, 223, 210)
SKIN_SH   = (229, 197, 181)
SKIN_LT   = (252, 234, 224)
BLUSH     = (249, 208, 199)
MOUTH     = (222, 158, 152)

WHITE     = (250, 250, 246)
WHITE_L   = (255, 255, 252)
WHITE_SH  = (224, 224, 216)

NAVY      = (46, 62, 112)
NAVY_LT   = (70, 92, 152)
NAVY_DK   = (28, 38, 74)

GOLD      = (216, 164, 66)
GOLD_LT   = (242, 206, 122)

CORAL     = (236, 166, 160)
PINK      = (234, 176, 182)

EYE       = (70, 206, 192)
EYE_DK    = (30, 130, 138)
EYE_W     = (234, 255, 251)

SHOE      = (34, 32, 42)
SHOE_LT   = (66, 62, 80)
SOLE      = (92, 62, 44)

SOCK      = (251, 251, 249)
SOCK_SH   = (226, 226, 222)

HAIR_STOPS = [
    (0.00, (44, 88, 132)),
    (0.16, (46, 108, 158)),
    (0.34, (62, 146, 180)),
    (0.52, (98, 186, 198)),
    (0.70, (140, 216, 214)),
    (0.86, (182, 234, 226)),
    (1.00, (224, 246, 240)),
]


def grad(stops, t):
    t = max(0.0, min(1.0, t))
    for i in range(len(stops) - 1):
        t0, c0 = stops[i]
        t1, c1 = stops[i + 1]
        if t0 <= t <= t1:
            k = (t - t0) / (t1 - t0) if t1 > t0 else 0.0
            return tuple(c0[j] + (c1[j] - c0[j]) * k for j in range(3))
    return stops[-1][1]


def _hash(x, y, s):
    n = (x * 374761393 + y * 668265263 + s * 2246822519) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFFFF) / 0xFFFFFF


def hair_color(x, y, t, seed=0):
    c = list(grad(HAIR_STOPS, t))
    col = _hash(x, 0, seed + 31)
    if col > 0.80:                      # 淡紫挑染
        c = [c[i] * 0.62 + (150, 160, 226)[i] * 0.38 for i in range(3)]
    elif col < 0.20:                    # 深色发丝
        c = [v * 0.80 for v in c]
    if _hash(x, y, seed + 77) > 0.975:  # 高光点
        return (238, 250, 249)
    n = (_hash(x, y, seed) - 0.5) * 18
    return tuple(int(max(0, min(255, v + n))) for v in c)


# ---------------------------------------------------------------- 画布
S = 64
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
P = img.load()


def sp(x, y, c):
    if 0 <= x < S and 0 <= y < S and c is not None:
        P[x, y] = (c[0], c[1], c[2], 255)


def face(x0, y0, w, h, fn):
    for v in range(h):
        for u in range(w):
            sp(x0 + u, y0 + v, fn(u, v))


# ---------------------------------------------------------------- 头部
def head_front(u, v):
    if v <= 1:
        return hair_color(u, v, 0.28 + v * 0.018, 5)
    if v == 2:
        if u in (0, 1, 2, 5, 6, 7):
            return hair_color(u, v, 0.34, 6)
        return SKIN_LT
    if v == 3:
        return hair_color(u, v, 0.36, 7) if u in (0, 7) else SKIN
    if v == 4:
        if u in (0, 7):
            return hair_color(u, v, 0.372, 7)
        return {1: EYE_DK, 2: EYE, 5: EYE, 6: EYE_DK}.get(u, SKIN)
    if v == 5:
        if u in (0, 7):
            return hair_color(u, v, 0.384, 8)
        return {1: EYE, 2: EYE_W, 5: EYE_W, 6: EYE}.get(u, SKIN)
    if v == 6:
        if u in (0, 7):
            return hair_color(u, v, 0.396, 8)
        return {1: BLUSH, 6: BLUSH}.get(u, SKIN)
    if v == 7:
        if u in (0, 7):
            return hair_color(u, v, 0.408, 9)
        return {1: SKIN_SH, 3: MOUTH, 4: MOUTH}.get(u, SKIN_LT)


def head_top(u, v):
    dx, dy = u - 3.5, v - 3.5
    d = (dx * dx + dy * dy) ** 0.5
    return hair_color(u, v, 0.30 + d / 14.0, 9)


def head_left_side(u, v):          # (0,8)-(7,15)
    return hair_color(7 - u, v, 0.30 + v * 0.036, 11)


def head_right_side(u, v):         # (16,8)-(23,15)
    return hair_color(u, v, 0.30 + v * 0.036, 11)


def head_back(u, v):
    c = hair_color(u, v, 0.30 + v * 0.042, 17)
    if u in (3, 4) and v < 6:
        c = tuple(int(c[i] * 0.55 + (242, 250, 248)[i] * 0.45) for i in range(3))
    return c


face(8, 8, 8, 8, head_front)
face(8, 0, 8, 8, head_top)
face(16, 0, 8, 8, lambda u, v: SKIN_LT)      # 头顶底面（不可见）
face(0, 8, 8, 8, head_left_side)
face(16, 8, 8, 8, head_right_side)
face(24, 8, 8, 8, head_back)


# ---------------------------------------------------------------- 白色蕾丝帽（头 overlay）
def hat_top(u, v):
    if u in (0, 7) or v in (0, 7):
        return (222, 229, 234)
    dx, dy = u - 3.5, v - 3.5
    d = (dx * dx + dy * dy) ** 0.5
    if 2.2 < d < 3.2 and (u + v) % 2 == 0:
        return (230, 236, 240)          # 蕾丝环
    if d < 1.6:
        return WHITE_L
    return WHITE


def hat_front(u, v):
    if v == 0:
        return (222, 229, 234) if u in (0, 7) else WHITE
    if v == 1:
        return WHITE if u in (1, 3, 5) else None
    return None


def hat_left(u, v):
    if v <= 1:
        return WHITE
    if v == 2:
        return WHITE if u % 2 == 0 else None
    return None


def hat_right(u, v):
    return hat_left(u, v)


def hat_back(u, v):
    if v <= 3:
        return WHITE if v < 3 else WHITE_SH
    if v == 4:
        return WHITE if u % 2 == 1 else None
    return None


face(40, 0, 8, 8, hat_top)
face(48, 0, 8, 8, lambda u, v: None)
face(32, 8, 8, 8, hat_left)
face(40, 8, 8, 8, hat_front)
face(48, 8, 8, 8, hat_right)
face(56, 8, 8, 8, hat_back)


# ---------------------------------------------------------------- 身体
def body_front(u, v):
    if v <= 7 and u in (0, 7):
        return hair_color(u, v + 8, 0.42 + v * 0.045, 33)
    if v == 0:
        return WHITE
    if v == 1:
        return WHITE
    if v == 2:
        if u in (3, 4):
            return CORAL
        if u in (2, 5):
            return PINK
        return WHITE
    if v == 3:
        return WHITE_L if u in (1, 6) else WHITE
    if v == 4:
        return WHITE
    if v == 5:
        if u in (3, 4):
            return GOLD_LT
        return NAVY_LT
    if v == 6:
        return NAVY if u in (3, 4) else WHITE
    if v in (7, 8):
        return WHITE
    if v == 9:
        return WHITE_SH if u % 2 == 0 else WHITE_L
    if v == 10:
        return NAVY
    return NAVY_DK


def body_back(u, v):
    if v <= 6:
        return hair_color(u, v, 0.36 + v * 0.075, 23)
    if v == 7:
        return NAVY_LT if u in (3, 4) else WHITE
    if v == 8:
        return NAVY_LT if u in (3, 4) else (WHITE_SH if u in (0, 7) else WHITE)
    if v == 9:
        return WHITE_SH if u in (0, 7) else WHITE
    if v == 10:
        return NAVY
    return NAVY_DK


def body_left(u, v):
    if v <= 4:
        return WHITE if u >= 2 else WHITE_SH
    if v == 5:
        return NAVY_LT
    if v == 9:
        return WHITE_SH
    if v <= 8:
        return WHITE
    if v == 10:
        return GOLD if u in (1, 3) else NAVY
    return NAVY_DK


def body_right(u, v):
    if v <= 4:
        return WHITE if u <= 1 else WHITE_SH
    if v == 5:
        return NAVY_LT
    if v == 9:
        return WHITE_SH
    if v <= 8:
        return WHITE
    if v == 10:
        return GOLD if u in (0, 2) else NAVY
    return NAVY_DK


face(20, 20, 8, 12, body_front)
face(16, 20, 4, 12, body_left)
face(28, 20, 4, 12, body_right)
face(32, 20, 8, 12, body_back)
face(20, 16, 8, 4, lambda u, v: WHITE)
face(28, 16, 8, 4, lambda u, v: WHITE_SH)


def body_overlay_front(u, v):
    if v == 9:
        return NAVY_LT
    if v == 10:
        return NAVY
    if v == 11:
        return NAVY_DK
    return None


def body_overlay_back(u, v):
    if v <= 3:
        return hair_color(u, v, 0.42 + v * 0.06, 29)
    if v == 9:
        return NAVY_LT
    if v == 10:
        return NAVY
    if v == 11:
        return NAVY_DK
    return None


def body_overlay_side(u, v):
    if v == 9:
        return NAVY
    if v == 10:
        return NAVY_DK
    return None


face(20, 36, 8, 12, body_overlay_front)
face(16, 36, 4, 12, body_overlay_side)
face(28, 36, 4, 12, body_overlay_side)
face(32, 36, 8, 12, body_overlay_back)
face(20, 32, 8, 4, lambda u, v: None)
face(28, 32, 8, 4, lambda u, v: None)


# ---------------------------------------------------------------- 手臂（纤细 3 宽）
# 纤细手臂的 UV 比经典模型少一列，整条区域按行铺满可避免错位
ARM_ROWS = [WHITE, WHITE, NAVY_LT, SKIN, SKIN, SKIN,
            WHITE_L, WHITE, WHITE, WHITE, WHITE, WHITE_SH]


def paint_arm(x0, y0, front_x):
    for v in range(12):
        base = ARM_ROWS[v]
        for col in range(x0, x0 + 16):
            c = base
            if base in (WHITE, WHITE_L) and not (front_x <= col <= front_x + 2):
                c = WHITE_SH
            sp(col, y0 + v, c)
    for v in range(y0 - 4, y0):
        for col in range(x0, x0 + 16):
            sp(col, v, WHITE)


paint_arm(40, 20, 44)      # 右臂
paint_arm(32, 52, 36)      # 左臂


def arm_overlay_front(u, v):
    if v == 0:
        return WHITE
    if v == 1:
        return WHITE
    return None


def arm_overlay_side(u, v):
    if v <= 1:
        return WHITE
    return None


face(44, 36, 4, 12, arm_overlay_front)      # 右臂 overlay 正面
face(40, 36, 4, 12, arm_overlay_side)
face(48, 36, 4, 12, arm_overlay_side)
face(52, 36, 4, 12, arm_overlay_side)
face(44, 32, 4, 4, lambda u, v: WHITE)
face(48, 32, 4, 4, lambda u, v: None)

face(52, 52, 4, 12, arm_overlay_front)      # 左臂 overlay 正面
face(48, 52, 4, 12, arm_overlay_side)
face(56, 52, 4, 12, arm_overlay_side)
face(60, 52, 4, 12, arm_overlay_side)
face(52, 48, 4, 4, lambda u, v: WHITE)
face(56, 48, 4, 4, lambda u, v: None)


# ---------------------------------------------------------------- 腿
def leg_front(u, v):
    if v == 0:
        return NAVY_LT
    if v <= 3:
        return NAVY
    if v == 4:
        return GOLD
    if v == 5:
        return WHITE_L if u % 2 == 0 else SOCK_SH
    if v <= 8:
        return SOCK_SH if u in (0, 3) else SOCK
    if v == 9:
        return SHOE_LT if u in (1, 2) else SHOE
    if v == 10:
        return SHOE
    return SHOE


def leg_back(u, v):
    if v <= 4:
        return leg_front(u, v)
    if v == 5:
        return WHITE_L if u % 2 == 0 else SOCK_SH
    if v <= 8:
        return SOCK_SH if u in (0, 3) else SOCK
    if v == 9:
        return SHOE_LT
    if v == 10:
        return SHOE
    return SOLE if u in (1, 2) else SHOE


def leg_side(u, v):
    if v == 0:
        return NAVY_LT
    if v <= 3:
        return NAVY
    if v == 4:
        return GOLD
    if v == 5:
        return WHITE_L if u % 2 == 0 else SOCK_SH
    if v <= 8:
        return SOCK_SH if u in (0, 3) else SOCK
    if v == 9:
        return SHOE_LT
    return SHOE


face(4, 20, 4, 12, leg_front)       # 右腿 正面
face(0, 20, 4, 12, leg_side)        # 右腿 外侧
face(8, 20, 4, 12, leg_side)        # 右腿 内侧
face(12, 20, 4, 12, leg_back)       # 右腿 背面
face(4, 16, 4, 4, lambda u, v: NAVY)
face(8, 16, 4, 4, lambda u, v: SHOE)

face(20, 52, 4, 12, leg_front)      # 左腿 正面
face(16, 52, 4, 12, leg_side)
face(24, 52, 4, 12, leg_side)
face(28, 52, 4, 12, leg_back)
face(20, 48, 4, 4, lambda u, v: NAVY)
face(24, 48, 4, 4, lambda u, v: SHOE)


def leg_overlay_front(u, v):
    if v <= 3:
        return NAVY if v < 3 else NAVY_LT
    if v == 4:
        return GOLD
    return None


def leg_overlay_side(u, v):
    if v <= 3:
        return NAVY
    if v == 4:
        return GOLD
    return None


def leg_overlay_back(u, v):
    if v <= 3:
        return NAVY if v < 3 else NAVY_LT
    if v == 4:
        return GOLD
    return None


face(4, 36, 4, 12, leg_overlay_front)     # 右腿 overlay
face(0, 36, 4, 12, leg_overlay_side)
face(8, 36, 4, 12, leg_overlay_side)
face(12, 36, 4, 12, leg_overlay_back)
face(4, 32, 4, 4, lambda u, v: NAVY)

face(4, 52, 4, 12, leg_overlay_front)     # 左腿 overlay
face(0, 52, 4, 12, leg_overlay_side)
face(8, 52, 4, 12, leg_overlay_side)
face(12, 52, 4, 12, leg_overlay_back)
face(4, 48, 4, 4, lambda u, v: NAVY)


# ---------------------------------------------------------------- 输出
skin_path = os.path.join(OUT, "skin.png")
img.save(skin_path)


def crop(x0, y0, w, h):
    return img.crop((x0, y0, x0 + w, y0 + h))


def build_view(view):
    W, H = 14, 32
    canvas = Image.new("RGBA", (W, H), (0, 0, 0, 0))

    def put(im, x, y):
        canvas.alpha_composite(im, (x, y))

    if view == "front":
        put(crop(8, 8, 8, 8), 3, 0)
        put(crop(40, 8, 8, 8), 3, 0)
        put(crop(20, 20, 8, 12), 3, 8)
        put(crop(20, 36, 8, 12), 3, 8)
        put(crop(44, 20, 3, 12), 0, 8)
        put(crop(44, 36, 3, 12), 0, 8)
        put(crop(36, 52, 3, 12), 11, 8)
        put(crop(52, 52, 3, 12), 11, 8)
        put(crop(4, 20, 4, 12), 3, 20)
        put(crop(4, 36, 4, 12), 3, 20)
        put(crop(20, 52, 4, 12), 7, 20)
        put(crop(4, 52, 4, 12), 7, 20)
    else:                                   # back
        put(crop(24, 8, 8, 8), 3, 0)
        put(crop(56, 8, 8, 8), 3, 0)
        put(crop(32, 20, 8, 12), 3, 8)
        put(crop(32, 36, 8, 12), 3, 8)
        put(crop(52, 20, 3, 12), 11, 8)
        put(crop(52, 36, 3, 12), 11, 8)
        put(crop(44, 52, 3, 12), 0, 8)
        put(crop(60, 52, 3, 12), 0, 8)
        put(crop(12, 20, 4, 12), 7, 20)
        put(crop(12, 36, 4, 12), 7, 20)
        put(crop(28, 52, 4, 12), 3, 20)
        put(crop(12, 52, 4, 12), 3, 20)
    return canvas


SCALE = 14
front = build_view("front").resize((14 * SCALE, 32 * SCALE), Image.NEAREST)
back = build_view("back").resize((14 * SCALE, 32 * SCALE), Image.NEAREST)

front.save(os.path.join(OUT, "preview_front.png"))
back.save(os.path.join(OUT, "preview_back.png"))

pad, gap = 40, 48
W = pad * 2 + front.width * 2 + gap
H = pad * 2 + front.height

bg = Image.new("RGBA", (W, H), (30, 34, 46, 255))
for y in range(H):                      # 柔和渐变背景
    k = y / H
    row = tuple(int(30 + (58 - 30) * k) if i < 3 else 255 for i in range(3)) + (255,)
    for x in range(W):
        bg.putpixel((x, y), row)

bg.alpha_composite(front, (pad, pad))
bg.alpha_composite(back, (pad + front.width + gap, pad))
bg.convert("RGB").save(os.path.join(OUT, "preview.png"))

img.resize((64 * 8, 64 * 8), Image.NEAREST).save(os.path.join(OUT, "skin_x8.png"))
print("done:", skin_path)
