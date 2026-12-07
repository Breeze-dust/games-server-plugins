package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class DisappearingBlocksDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("disappearing-blocks", "消失方块", 15, 8,
            "sinkhole");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&7&l脚下的方块开始消失了…");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            int per = ctx.scaled(0.4);
            for (int i = 0; i < per; i++) {
                Location below = player.getLocation().clone().add(
                        ctx.random().nextInt(-1, 2), -1.0, ctx.random().nextInt(-1, 2));
                if (!ctx.inside(below)) {
                    continue;
                }
                Block block = below.getBlock();
                if (block.getType().isAir()) {
                    continue;
                }
                block.setType(Material.AIR, false);
            }
            ctx.tag(player, 4000L);
        }
    }
}
