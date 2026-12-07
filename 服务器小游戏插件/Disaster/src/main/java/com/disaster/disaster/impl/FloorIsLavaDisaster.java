package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class FloorIsLavaDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("floor-is-lava", "地板变岩浆", 12, 6,
            "rising-flood", "blizzard");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&c&l地板正在变成岩浆 &7——别停下！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            int per = ctx.scaled(0.4);
            for (int i = 0; i < per; i++) {
                Location loc = player.getLocation().clone().add(
                        ctx.random().nextInt(-1, 2), -1.0, ctx.random().nextInt(-1, 2));
                if (!ctx.inside(loc)) {
                    continue;
                }
                Block block = loc.getBlock();
                if (block.getType().isAir() || block.getType() == Material.LAVA
                        || block.getType() == Material.MAGMA_BLOCK) {
                    continue;
                }
                block.setType(Material.MAGMA_BLOCK, false);
            }
            ctx.tag(player, 4000L);
        }
    }
}
