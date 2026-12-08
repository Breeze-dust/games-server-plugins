package com.disaster.room;

import com.disaster.DisasterArena;
import com.disaster.DisasterPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** 把模板区域按 tick 分批复制进房间槽位（槽位里多出来的部分清成空气）。 */
public final class RoomCopyJob {

    private static final BlockData AIR = Material.AIR.createBlockData();

    private final DisasterPlugin plugin;
    private final DisasterArena blueprint;
    private final World target;
    private final RoomZone zone;
    private final Consumer<Boolean> callback;
    private BukkitTask task;
    private boolean cancelled;

    private int x;
    private int y;
    private int z;

    private RoomCopyJob(DisasterPlugin plugin, DisasterArena blueprint, World target,
                        RoomZone zone, Consumer<Boolean> callback) {
        this.plugin = plugin;
        this.blueprint = blueprint;
        this.target = target;
        this.zone = zone;
        this.callback = callback;
        this.x = zone.minX();
        this.y = zone.minY();
        this.z = zone.minZ();
    }

    public static RoomCopyJob start(DisasterPlugin plugin, DisasterArena blueprint, World target,
                                    RoomZone zone, int blocksPerTick, Consumer<Boolean> callback) {
        RoomCopyJob job = new RoomCopyJob(plugin, blueprint, target, zone, callback);
        job.purgeEntities();
        job.loadChunks(blueprint);
        job.loadChunks(target);
        job.task = new BukkitRunnable() {
            @Override
            public void run() {
                job.tick(Math.max(256, blocksPerTick));
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return job;
    }

    private void tick(int budget) {
        if (cancelled) {
            return;
        }
        if (blueprint.getPos1() == null || blueprint.getPos2() == null) {
            finish(false);
            return;
        }
        int dx = zone.minX() - blueprint.getMinX();
        int dy = zone.minY() - blueprint.getMinY();
        int dz = zone.minZ() - blueprint.getMinZ();
        int done = 0;
        while (done < budget) {
            int sourceX = x - dx;
            int sourceY = y - dy;
            int sourceZ = z - dz;
            boolean inBlueprint = sourceX >= blueprint.getMinX() && sourceX <= blueprint.getMaxX()
                    && sourceY >= blueprint.getMinY() && sourceY <= blueprint.getMaxY()
                    && sourceZ >= blueprint.getMinZ() && sourceZ <= blueprint.getMaxZ();
            BlockData data = inBlueprint
                    ? blueprint.getWorld().getBlockAt(sourceX, sourceY, sourceZ).getBlockData()
                    : AIR;
            Block block = target.getBlockAt(x, y, z);
            if (!block.getBlockData().equals(data)) {
                block.setBlockData(data, false);
            }
            done++;
            if (!advance()) {
                finish(true);
                return;
            }
        }
    }

    private boolean advance() {
        z++;
        if (z > zone.maxZ()) {
            z = zone.minZ();
            y++;
            if (y > zone.maxY()) {
                y = zone.minY();
                x++;
                if (x > zone.maxX()) {
                    return false;
                }
            }
        }
        return true;
    }

    private void finish(boolean success) {
        if (cancelled) {
            return;
        }
        cancelled = true;
        if (task != null) {
            task.cancel();
        }
        if (success) {
            copyTileEntities();
            // 副本世界是 the_void 群系，原版不会下雨；改成平原让酸雨/天气效果可见
            for (int x = zone.minX(); x <= zone.maxX(); x++) {
                for (int z = zone.minZ(); z <= zone.maxZ(); z++) {
                    target.setBiome(x, zone.minY() + 1, z, org.bukkit.block.Biome.PLAINS);
                    target.setBiome(x, zone.minY() + 8, z, org.bukkit.block.Biome.PLAINS);
                }
            }
        }
        refreshChunks();
        if (callback != null) {
            callback.accept(success);
        }
    }

    public void cancel() {
        cancelled = true;
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * 方块数据里不含方块实体（头颅皮肤、告示牌文字、箱子内容等），
     * 这些要在方块复制完之后按原始位置再复制一遍 NBT。
     */
    private void copyTileEntities() {
        World source = blueprint.getWorld();
        if (source == null) {
            return;
        }
        int dx = zone.minX() - blueprint.getMinX();
        int dy = zone.minY() - blueprint.getMinY();
        int dz = zone.minZ() - blueprint.getMinZ();
        for (int cx = blueprint.getMinX() >> 4; cx <= blueprint.getMaxX() >> 4; cx++) {
            for (int cz = blueprint.getMinZ() >> 4; cz <= blueprint.getMaxZ() >> 4; cz++) {
                for (BlockState state : source.getChunkAt(cx, cz).getTileEntities()) {
                    if (state.getX() < blueprint.getMinX() || state.getX() > blueprint.getMaxX()
                            || state.getY() < blueprint.getMinY() || state.getY() > blueprint.getMaxY()
                            || state.getZ() < blueprint.getMinZ() || state.getZ() > blueprint.getMaxZ()) {
                        continue;
                    }
                    try {
                        state.copy(new Location(target,
                                state.getX() + dx, state.getY() + dy, state.getZ() + dz))
                                .update(true, false);
                    } catch (RuntimeException ex) {
                        plugin.getLogger().warning("复制方块实体失败 (" + state.getX() + ","
                                + state.getY() + "," + state.getZ() + "): " + ex.getMessage());
                    }
                }
            }
        }
    }

    private void purgeEntities() {        // 按水平范围清（不分高度），避免上一次房间掉到下方的物品残留
        for (org.bukkit.entity.Entity entity : new ArrayList<>(target.getEntities())) {
            if (entity instanceof org.bukkit.entity.Player) {
                continue;
            }
            Location loc = entity.getLocation();
            if (loc.getX() >= zone.minX() - 4 && loc.getX() <= zone.maxX() + 5
                    && loc.getZ() >= zone.minZ() - 4 && loc.getZ() <= zone.maxZ() + 5) {
                entity.remove();
            }
        }
    }

    private void loadChunks(DisasterArena arena) {
        loadChunks(arena.getWorld(), arena.getMinX(), arena.getMinZ(), arena.getMaxX(), arena.getMaxZ());
    }

    private void loadChunks(World world) {
        loadChunks(world, zone.minX(), zone.minZ(), zone.maxX(), zone.maxZ());
    }

    private static void loadChunks(World world, int minX, int minZ, int maxX, int maxZ) {
        if (world == null) {
            return;
        }
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                world.getChunkAt(cx, cz).load();
            }
        }
    }

    private void refreshChunks() {
        List<int[]> chunks = new ArrayList<>();
        for (int cx = zone.minX() >> 4; cx <= zone.maxX() >> 4; cx++) {
            for (int cz = zone.minZ() >> 4; cz <= zone.maxZ() >> 4; cz++) {
                chunks.add(new int[]{cx, cz});
            }
        }
        for (int[] chunk : chunks) {
            target.refreshChunk(chunk[0], chunk[1]);
        }
    }

    /** 测试/调试用：当前区域的最小点。 */
    public Location origin() {
        return new Location(target, zone.minX(), zone.minY(), zone.minZ());
    }
}
