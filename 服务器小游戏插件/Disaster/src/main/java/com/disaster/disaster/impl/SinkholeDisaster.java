package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

public class SinkholeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("sinkhole", "塌陷", 12, 6,
            "disappearing-blocks", "earthquake");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&8&l地面开始塌陷！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        Player player = ctx.randomAlive();
        if (player == null) {
            return;
        }
        World world = player.getWorld();
        Location center = player.getLocation();
        int radius = 2;
        int depth = 4;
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
        ctx.tag(player, 4000L);
    }
}
