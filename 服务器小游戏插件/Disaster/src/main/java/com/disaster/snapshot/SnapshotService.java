package com.disaster.snapshot;

import com.disaster.DisasterArena;
import com.disaster.DisasterPlugin;
import com.disaster.util.EntityTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.UUID;

/** 抓取/存读/分批还原场地快照，并清理场内残留实体。 */
public final class SnapshotService {

    private final DisasterPlugin plugin;
    private final DisasterArena arena;
    private ArenaSnapshot snapshot = new ArenaSnapshot();
    private boolean initialized;

    public SnapshotService(DisasterPlugin plugin, DisasterArena arena) {
        this.plugin = plugin;
        this.arena = arena;
        File file = file();
        if (file.isFile()) {
            try {
                snapshot = ArenaSnapshot.load(file);
                initialized = true;
            } catch (IOException ex) {
                plugin.getLogger().warning("读取快照失败 " + file.getName() + ": " + ex.getMessage());
            }
        }
    }

    public File file() {
        return new File(plugin.getDataFolder(), "arena-" + safe(arena.getName()) + ".snap");
    }

    private static String safe(String name) {
        return name.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    public boolean hasSnapshot() {
        return initialized && snapshot.size() > 0;
    }

    public int size() {
        return snapshot.size();
    }

    /** 抓取当前场地方块（必须在干净地图上调用）。 */
    public int capture() {
        World world = arena.getWorld();
        if (world == null || arena.getPos1() == null || arena.getPos2() == null) {
            return -1;
        }
        ArenaSnapshot fresh = new ArenaSnapshot();
        for (int x = arena.getMinX(); x <= arena.getMaxX(); x++) {
            for (int y = arena.getMinY(); y <= arena.getMaxY(); y++) {
                for (int z = arena.getMinZ(); z <= arena.getMaxZ(); z++) {
                    BlockData data = world.getBlockAt(x, y, z).getBlockData();
                    if (!data.getMaterial().isAir()) {
                        fresh.put(x, y, z, data);
                    }
                }
            }
        }
        snapshot = fresh;
        initialized = true;
        return snapshot.size();
    }

    public void saveFile() throws IOException {
        File file = file();
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            parent.mkdirs();
        }
        snapshot.save(file);
    }

    public int loadFile() throws IOException {
        snapshot = ArenaSnapshot.load(file());
        initialized = true;
        return snapshot.size();
    }

    /**
     * 按 tick 分批还原：每 tick 比较 blocksPerTick 个格子，只写差异；快照里没有的格子清成空气。
     * 完成后刷新区块并回调。
     */
    public void startRestore(int blocksPerTick, Runnable onDone) {
        World world = arena.getWorld();
        if (world == null || arena.getPos1() == null || arena.getPos2() == null
                || !hasSnapshot()) {
            if (onDone != null) {
                onDone.run();
            }
            return;
        }
        int budget = Math.max(256, blocksPerTick);
        int minX = arena.getMinX();
        int maxX = arena.getMaxX();
        int minY = arena.getMinY();
        int maxY = arena.getMaxY();
        int minZ = arena.getMinZ();
        int maxZ = arena.getMaxZ();

        new BukkitRunnable() {
            int x = minX;
            int y = minY;
            int z = minZ;

            @Override
            public void run() {
                int done = 0;
                while (done < budget) {
                    Block block = world.getBlockAt(x, y, z);
                    BlockData target = snapshot.get(x, y, z);
                    if (!block.getBlockData().equals(target)) {
                        block.setBlockData(target, false);
                    }
                    done++;
                    z++;
                    if (z > maxZ) {
                        z = minZ;
                        y++;
                        if (y > maxY) {
                            y = minY;
                            x++;
                            if (x > maxX) {
                                cancel();
                                refreshChunks(world);
                                if (onDone != null) {
                                    onDone.run();
                                }
                                return;
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void refreshChunks(World world) {
        int minCX = arena.getMinX() >> 4;
        int maxCX = arena.getMaxX() >> 4;
        int minCZ = arena.getMinZ() >> 4;
        int maxCZ = arena.getMaxZ() >> 4;
        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                world.refreshChunk(cx, cz);
            }
        }
    }

    /** 清掉场内的怪物、弹射物、TNT、掉落物、下落方块和带本场标记的实体。 */
    public void clearEntities() {
        World world = arena.getWorld();
        if (world == null) {
            return;
        }
        for (Entity entity : new ArrayList<>(world.getEntities())) {
            if (entity instanceof Player) {
                continue;
            }
            Location loc = entity.getLocation();
            String owner = EntityTag.get(entity, EntityTag.ARENA);
            boolean tagged = arena.getName().equals(owner);
            boolean loose = entity instanceof Item
                    || entity instanceof Monster
                    || entity instanceof Projectile
                    || entity instanceof TNTPrimed
                    || entity instanceof FallingBlock;
            if (!tagged && !loose) {
                continue;
            }
            // 掉落物按水平范围清（掉到场地下方/外面也要清）；其它实体仍按包围盒
            boolean inArea = arena.isInside(loc, 2)
                    || (entity instanceof Item && arena.containsColumn(loc, 4));
            if (inArea) {
                entity.remove();
            }
        }
    }

    /** 按 PDC 兜底清理（插件关闭/重启后调用，用于扫掉上次残留）。 */
    public int sweepByTag() {
        World world = arena.getWorld();
        if (world == null) {
            return 0;
        }
        int removed = 0;
        for (Entity entity : new ArrayList<>(world.getEntities())) {
            if (entity instanceof Player) {
                continue;
            }
            UUID id = entity.getUniqueId();
            if (arena.getName().equals(EntityTag.get(entity, EntityTag.ARENA))
                    && arena.isInside(entity.getLocation(), 4)) {
                entity.remove();
                removed++;
                arena.untrackEntity(id);
            }
        }
        return removed;
    }
}
