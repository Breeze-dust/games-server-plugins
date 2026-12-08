package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** 塌陷：选中一个点，球体范围随时间向外扩散破坏，圈内持续掉血。 */
public class SinkholeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("sinkhole", "塌陷", 20, 6,
            "disappearing-blocks", "earthquake");

    private Location center;
    private double radius;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        center = ctx.randomGround(4.0);
        radius = 0.0;
        if (center == null) {
            return;
        }
        ctx.broadcast("&8&l塌陷 &7——地面正在向下陷落，快离开！");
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
        double grow = Math.max(0.2, ctx.extraDouble("radius-per-second", 1.5));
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
                    block.setType(Material.AIR, false);
                    budget--;
                }
            }
        }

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
}
