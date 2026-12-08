package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 塌陷：选中一个点，球体范围随时间向外扩散。
 * 新进入范围的方块先出现裂痕，三级之后才碎裂，读秒能看清塌陷边缘。
 */
public class SinkholeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("sinkhole", "塌陷", 20, 6,
            "disappearing-blocks", "earthquake", "rising-flood", "rising-lava");

    private static final int MAX_STAGE = 4;

    private static final class Crack {
        int stage = 1;
        int seconds;
    }

    private Location center;
    private double radius;
    private final Map<String, Crack> cracks = new LinkedHashMap<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        center = ctx.randomGround(4.0);
        radius = 0.0;
        cracks.clear();
        if (center == null) {
            return;
        }
        ctx.announce("&8&l塌陷 &7——地面正在向下陷落，快离开！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        if (center == null) {
            return;
        }
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        double grow = Math.max(0.05, ctx.extraDouble("radius-per-second", 0.35));
        double maxRadius = Math.max(2.0, ctx.extraDouble("max-radius", 12.0));
        radius = Math.min(maxRadius, radius + grow);
        // 扩到上限就换一个新位置接着塌，常驻时不至于只剩一个死坑
        if (radius >= maxRadius) {
            Location next = ctx.randomGround(4.0);
            if (next != null) {
                center = next;
                radius = 0.0;
            }
        }

        advanceCracks(ctx, world);
        markNewBlocks(ctx, world);

        double radiusSq = radius * radius;
        double damage = ctx.extraDouble("damage-per-second", 1.0);
        if (damage > 0) {
            for (Player player : ctx.alive()) {
                if (player.getWorld() != world) {
                    continue;
                }
                if (player.getLocation().distanceSquared(center) <= radiusSq) {
                    player.damage(ctx.damage(damage));
                    ctx.tag(player, 4000L);
                }
            }
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        for (String key : cracks.keySet()) {
            Block block = blockOf(world, key);
            if (block != null) {
                clearCracks(ctx, block.getLocation());
            }
        }
        cracks.clear();
    }

    /** 把已经开裂的方块推进一级，裂满三级的直接碎掉；stage-seconds 控制每级间隔。 */
    private void advanceCracks(DisasterContext ctx, World world) {
        int stageSeconds = Math.max(1, ctx.extraInt("stage-seconds", 1));
        Iterator<Map.Entry<String, Crack>> iterator = cracks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Crack> entry = iterator.next();
            Block block = blockOf(world, entry.getKey());
            if (block == null || block.getType().isAir()) {
                iterator.remove();
                continue;
            }
            Crack crack = entry.getValue();
            crack.seconds++;
            if (crack.seconds < stageSeconds) {
                continue;
            }
            crack.seconds = 0;
            crack.stage++;
            if (crack.stage >= MAX_STAGE) {
                clearCracks(ctx, block.getLocation());
                block.setType(Material.AIR, false);
                iterator.remove();
                continue;
            }
            showCracks(ctx, block.getLocation(), crack.stage / (float) MAX_STAGE);
        }
    }

    /** 球体内新进入的方块开始出现裂痕。 */
    private void markNewBlocks(DisasterContext ctx, World world) {
        int budget = Math.max(16, ctx.extraInt("blocks-per-pulse", 512));
        int r = (int) Math.ceil(radius);
        int bx = center.getBlockX();
        int by = center.getBlockY();
        int bz = center.getBlockZ();
        double radiusSq = radius * radius;
        for (int dx = -r; dx <= r && budget > 0; dx++) {
            for (int dy = -r; dy <= r && budget > 0; dy++) {
                for (int dz = -r; dz <= r && budget > 0; dz++) {
                    if (dx * dx + dy * dy + dz * dz > radiusSq) {
                        continue;
                    }
                    Location loc = new Location(world, bx + dx, by + dy, bz + dz);
                    if (!ctx.inside(loc)) {
                        continue;
                    }
                    Block block = loc.getBlock();
                    Material type = block.getType();
                    if (type.isAir() || type == Material.BEDROCK) {
                        continue;
                    }
                    String key = key(loc);
                    if (cracks.containsKey(key)) {
                        continue;
                    }
                    cracks.put(key, new Crack());
                    showCracks(ctx, block.getLocation(), 1 / (float) MAX_STAGE);
                    budget--;
                }
            }
        }
    }

    private void showCracks(DisasterContext ctx, Location loc, float progress) {
        for (Player player : ctx.arena().onlinePlayers()) {
            player.sendBlockDamage(loc.clone(), progress);
        }
    }

    private void clearCracks(DisasterContext ctx, Location loc) {
        for (Player player : ctx.arena().onlinePlayers()) {
            player.sendBlockDamage(loc.clone(), 0.0f);
        }
    }

    private static String key(Location loc) {
        return loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private static Block blockOf(World world, String key) {
        String[] parts = key.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return world.getBlockAt(Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
