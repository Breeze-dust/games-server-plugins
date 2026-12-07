package com.disaster.snapshot;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/** 场地方块快照：只存非空气方块，key 是打包后的坐标。 */
public final class ArenaSnapshot {

    private final Map<Long, BlockData> blocks = new HashMap<>();
    private final BlockData air = Material.AIR.createBlockData();

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (y & 0xFFF) << 26)
                | (z & 0x3FFFFFF);
    }

    public void put(int x, int y, int z, BlockData data) {
        blocks.put(pack(x, y, z), data);
    }

    public BlockData get(int x, int y, int z) {
        BlockData data = blocks.get(pack(x, y, z));
        return data == null ? air : data;
    }

    public int size() {
        return blocks.size();
    }

    public void clear() {
        blocks.clear();
    }

    public void save(File file) throws IOException {
        StringBuilder sb = new StringBuilder(blocks.size() * 40);
        for (Map.Entry<Long, BlockData> entry : blocks.entrySet()) {
            long key = entry.getKey();
            int x = (int) (key >> 38);
            int y = (int) ((key >> 26) & 0xFFF);
            int z = (int) (key & 0x3FFFFFF);
            sb.append(x).append(',').append(y).append(',').append(z)
                    .append(';').append(entry.getValue().getAsString()).append('\n');
        }
        Files.writeString(file.toPath(), sb.toString(), StandardCharsets.UTF_8);
    }

    public static ArenaSnapshot load(File file) throws IOException {
        ArenaSnapshot snapshot = new ArenaSnapshot();
        for (String raw : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            int semi = line.indexOf(';');
            if (semi <= 0) {
                continue;
            }
            String[] parts = line.substring(0, semi).split(",");
            if (parts.length != 3) {
                continue;
            }
            try {
                int x = Integer.parseInt(parts[0].trim());
                int y = Integer.parseInt(parts[1].trim());
                int z = Integer.parseInt(parts[2].trim());
                snapshot.blocks.put(pack(x, y, z),
                        Bukkit.createBlockData(line.substring(semi + 1)));
            } catch (IllegalArgumentException ignored) {
                // 单行坏了就跳过，不整份作废
            }
        }
        return snapshot;
    }
}
