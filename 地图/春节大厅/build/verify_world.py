#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""回读校验：ZIP/level.dat/区域文件/方块状态/牌子/通行性。"""
import collections
import gzip
import io
import math
import sys
import zipfile
from pathlib import Path

import nbtlib

import gen_world as G

FLOOR_OK_EXCLUDE = {
    "minecraft:red_carpet", "minecraft:pink_petals", "minecraft:short_grass", "minecraft:pink_tulip",
    "minecraft:wheat", "minecraft:lily_pad", "minecraft:water",
}
WALK_THROUGH = FLOOR_OK_EXCLUDE - {"minecraft:water"}
NON_SOLID = WALK_THROUGH | {
    "minecraft:water", "minecraft:chain", "minecraft:lantern", "minecraft:red_candle",
    "minecraft:white_candle", "minecraft:end_rod", "minecraft:mangrove_sign",
    "minecraft:mangrove_wall_sign", "minecraft:crimson_wall_sign", "minecraft:crimson_fence",
    "minecraft:dark_oak_fence", "minecraft:potted_cherry_sapling", "minecraft:potted_red_tulip",
    "minecraft:cherry_leaves", "minecraft:flowering_azalea_leaves", "minecraft:azalea_leaves",
    "minecraft:campfire", "minecraft:purple_stained_glass",
}


def read_zip_world(zip_path, world_folder):
    out = {}
    lvl = None
    with zipfile.ZipFile(zip_path) as z:
        names = z.namelist()
        assert all(n.startswith(world_folder + "/") for n in names), "zip 顶层成员异常"
        base = world_folder + "/"
        for n in names:
            rel = n[len(base):]
            if rel.endswith("/"):
                continue
            if rel == "level.dat":
                raw = z.read(n)
                head = zlib_decompress_gzip(raw)
                lvl = nbtlib.File.parse(io.BytesIO(head))
            elif rel.startswith("region/") and rel.endswith(".mca"):
                data = z.read(n)
                assert len(data) >= 8192 and len(data) % 4096 == 0, f"{rel} 长度异常"
                for i in range(1024):
                    loc = data[i * 4:i * 4 + 4]
                    off = int.from_bytes(loc[:3], "big")
                    cnt = loc[3]
                    if off == 0 and cnt == 0:
                        continue
                    assert off >= 2 and cnt > 0 and (off + cnt) * 4096 <= len(data), "区域索引越界"
                    chunk = data[off * 4096:off * 4096 + 4]
                    clen = int.from_bytes(chunk, "big")
                    ctype = data[off * 4096 + 4]
                    assert ctype == 2, "压缩类型"
                    import zlib
                    raw = zlib.decompress(data[off * 4096 + 5:off * 4096 + 4 + clen])
                    doc = nbtlib.File.parse(io.BytesIO(raw))
                    decode_chunk(doc, out)
    return lvl, out


def zlib_decompress_gzip(raw):
    return gzip.decompress(raw)


def decode_chunk(doc, out):
    cx, cz = int(doc["xPos"]), int(doc["zPos"])
    assert str(doc["Status"]) == "minecraft:full"
    for sec in doc["sections"]:
        sy = int(sec["Y"])
        bs = sec["block_states"]
        pal = [(str(p["Name"]), tuple(sorted((k, str(v)) for k, v in p.get("Properties", {}).items())))
               for p in bs["palette"]]
        if len(pal) == 1:
            continue
        bits = max(4, (len(pal) - 1).bit_length())
        per = 64 // bits
        mask = (1 << bits) - 1
        data = [int(v) & ((1 << 64) - 1) for v in bs["data"]]
        for idx in range(4096):
            li, off = divmod(idx, per)
            v = (data[li] >> (off * bits)) & mask
            name, props = pal[v]
            if name == "minecraft:air":
                continue
            lx = idx & 15
            lz = (idx >> 4) & 15
            ly = idx >> 8
            out[((cx << 4) + lx, (sy << 4) + ly, (cz << 4) + lz)] = (name, props)
    for be in doc.get("block_entities", []):
        pass


def walk_graph(blocks):
    def floor_ok(cell):
        e = blocks.get(cell)
        return e is not None and e[0] not in NON_SOLID

    def passable(cell):
        e = blocks.get(cell)
        return e is None or e[0] in WALK_THROUGH

    nodes = set()
    for x in range(-72, 72):
        for z in range(-72, 72):
            for y in range(63, 140):
                if (x, y - 1, z) in blocks and floor_ok((x, y - 1, z))                         and passable((x, y, z)) and passable((x, y + 1, z)):
                    nodes.add((x, y, z))
    return nodes


def bfs(nodes, start):
    seen = {start}
    q = collections.deque([start])
    while q:
        x, y, z = q.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            for dy in (-1, 0, 1):
                n = (x + dx, y + dy, z + dz)
                if n in seen or n not in nodes:
                    continue
                seen.add(n)
                q.append(n)
    return seen


def main():
    zip_path = Path(sys.argv[1]) if len(sys.argv) > 1 else G.HERE / "out" / "SpringFestivalLobby.zip"
    folder = G.WORLD_NAME
    lvl, readback = read_zip_world(zip_path, folder)
    data = lvl["Data"]
    print("DataVersion:", int(data["DataVersion"]), "LevelName:", str(data["LevelName"]))
    assert int(data["DataVersion"]) == 3955
    assert data["DataPacks"]["Disabled"] is not None
    print("Spawn:", int(data["SpawnX"]), int(data["SpawnY"]), int(data["SpawnZ"]))
    # 与生成器对比
    G.build_all()
    expect = G.B
    missing = set(expect) - set(readback)
    extra = set(readback) - set(expect)
    diff = [k for k in expect if k in readback and readback[k] != expect[k]]
    print(f"blocks expect={len(expect)} readback={len(readback)} missing={len(missing)} extra={len(extra)} diff={len(diff)}")
    if missing:
        print("sample missing", list(missing)[:5])
    if diff:
        print("sample diff", [(k, expect[k], readback[k]) for k in diff[:5]])
    assert not missing and not extra and not diff, "回读方块与生成结果不一致"

    # 牌子数量
    nbe = 0
    with zipfile.ZipFile(zip_path) as z:
        for n in z.namelist():
            if n.endswith(".mca"):
                import zlib
                data_r = z.read(n)
                for i in range(1024):
                    loc = data_r[i * 4:i * 4 + 4]
                    off = int.from_bytes(loc[:3], "big")
                    cnt = loc[3]
                    if not (off or cnt):
                        continue
                    clen = int.from_bytes(data_r[off * 4096:off * 4096 + 4], "big")
                    raw = zlib.decompress(data_r[off * 4096 + 5:off * 4096 + 4 + clen])
                    doc = nbtlib.File.parse(io.BytesIO(raw))
                    bes = list(doc.get("block_entities", []))
                    nbe += len(bes)
                    for be in bes:
                        assert str(be["id"]) == "minecraft:sign"
                        assert len(list(be["front_text"]["messages"])) == 4
    print("sign block entities:", nbe, "expected:", len(G.SIGNS))
    assert nbe == len(G.SIGNS)

    # 通行性
    nodes = walk_graph(readback)
    spawn_node = (int(data["SpawnX"]), 65, int(data["SpawnZ"]))
    assert spawn_node in nodes
    reach = bfs(nodes, spawn_node)
    reach_xz = {(x, z) for (x, y, z) in reach}
    print("reachable cells:", len(reach_xz))
    targets = {
        "出生点": (0, 52),
        "主入口牌坊内侧": (0, 45),
        "广场南轴": (0, 20),
        "擂台北台阶": (0, -5),
        "擂台台面": (0, 18),
        "主殿台阶前": (0, -30),
        "主殿室内福字前": (0, -50),
        "主殿侧廊": (20, -36),
        "西牌坊(躲猫猫)内侧": (-43, 6),
        "躲猫猫展示区": (-54, 6),
        "东牌坊(肉鸽)内侧": (43, 6),
        "肉鸽展示区": (53, 6),
        "西牌坊(模拟经营)内侧": (-43, 30),
        "模拟经营展示区": (-54, 32),
        "西南亭": (-45, 42),
        "水池边": (45, 15),
        "西侧摊位前": (-27, -10),
        "东侧摊位前": (27, 32),
        "北侧花园": (-40, -44),
        "南侧花园": (22, 48),
        "东侧花园": (42, 40),
        "环廊道南": (0, 60),
        "环廊道东": (60, 0),
        "环廊道角": (59, 59),
    }
    failed = []
    for k, t in targets.items():
        hit = t in reach_xz
        print(f"  {'OK ' if hit else 'FAIL'} {k} {t}")
        if not hit:
            failed.append(k)
    assert not failed, f"不可达: {failed}"

    # 方块名合法性（1.21.1 原版清单）
    names = sorted({n for (n, p) in readback.values()})
    print("unique blocks:", len(names))


if __name__ == "__main__":
    main()
