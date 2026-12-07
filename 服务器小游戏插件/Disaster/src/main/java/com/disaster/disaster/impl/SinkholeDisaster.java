package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;

public class SinkholeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("sinkhole", "塌陷", 12, 6,
            "disappearing-blocks", "earthquake");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&8&l地面开始随机塌陷！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 随机挑场地里的地面，不追人；每秒 30 个坑
        int count = ctx.scaled(1);
        for (int i = 0; i < count; i++) {
            carve(ctx);
        }
    }

    private void carve(DisasterContext ctx) {
        Location center = ctx.randomGround(3.0);
        if (center == null) {
            return;
        }
        World world = center.getWorld();
        int radius = Math.max(1, ctx.extraInt("radius", 2));
        int depth = Math.max(1, ctx.extraInt("depth", 2));
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                for (int dy = 1; dy <= depth; dy++) {
                    Location loc = center.clone().add(dx, -dy, dz);
                    if (!ctx.inside(loc)) {
                        continue;
                    }
                    world.getBlockAt(loc).setType(Material.AIR, false);
                }
            }
        }
    }
}
