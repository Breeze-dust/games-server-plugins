package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** 玩家走过的路：黄色羊毛 → 橙色羊毛 → 红色羊毛 → 岩浆。 */
public class FloorIsLavaDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("floor-is-lava", "地板变岩浆", 12, 6,
            "rising-flood", "blizzard");

    private static final class Trail {
        final BlockData original;
        int stage;
        int seconds;

        Trail(BlockData original) {
            this.original = original;
        }
    }

    private final Map<String, Trail> trail = new LinkedHashMap<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        trail.clear();
        ctx.broadcast("&c&l地板变岩浆 &7——走过的路会变成岩浆，别停下！");
        // 每一步都立即在脚底生成，跑动也不会留空档
        ctx.setMoveHook(event -> {
            Player player = event.getPlayer();
            if (ctx.arena().isAlive(player.getUniqueId())) {
                touch(ctx, player);
            }
        });
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int stageSeconds = Math.max(1, ctx.extraInt("stage-seconds", 2));
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        // 站着不动也在脚底持续生成
        for (Player player : ctx.alive()) {
            touch(ctx, player);
        }
        // 推进颜色：黄 → 橙 → 红 → 岩浆
        Iterator<Map.Entry<String, Trail>> it = trail.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Trail> entry = it.next();
            Trail value = entry.getValue();
            if (value.stage >= 3) {
                continue;
            }
            value.seconds++;
            if (value.seconds < stageSeconds) {
                continue;
            }
            value.seconds = 0;
            value.stage++;
            Block block = blockOf(world, entry.getKey());
            if (block == null) {
                it.remove();
                continue;
            }
            switch (value.stage) {
                case 1 -> block.setType(Material.ORANGE_WOOL, false);
                case 2 -> block.setType(Material.RED_WOOL, false);
                default -> block.setType(Material.LAVA, false);
            }
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world != null) {
            for (Map.Entry<String, Trail> entry : trail.entrySet()) {
                Block block = blockOf(world, entry.getKey());
                if (block != null) {
                    block.setBlockData(entry.getValue().original, false);
                }
            }
        }
        trail.clear();
    }

    /** 把玩家脚下的方块标记成第一级（黄色羊毛）。 */
    private void touch(DisasterContext ctx, Player player) {
        Location below = player.getLocation().clone().subtract(0.0, 1.0, 0.0);
        if (!ctx.inside(below)) {
            return;
        }
        Block block = below.getBlock();
        Material type = block.getType();
        if (type.isAir() || type == Material.BEDROCK || type == Material.LAVA) {
            return;
        }
        String key = key(block.getLocation());
        if (trail.containsKey(key)) {
            return;
        }
        trail.put(key, new Trail(block.getBlockData()));
        block.setType(Material.YELLOW_WOOL, false);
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
