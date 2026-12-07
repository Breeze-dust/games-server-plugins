package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class CobwebsDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("cobwebs", "蜘蛛网", 12, 6);

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&f&l蜘蛛网 &7铺满了地面！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            int per = ctx.scaled(0.3);
            for (int i = 0; i < per; i++) {
                Location loc = player.getLocation().clone().add(
                        ctx.random().nextInt(-1, 2), 0.0, ctx.random().nextInt(-1, 2));
                if (!ctx.inside(loc)) {
                    continue;
                }
                Block block = loc.getBlock();
                if (!block.getType().isAir()) {
                    continue;
                }
                block.setType(Material.COBWEB, false);
            }
            ctx.tag(player, 4000L);
        }
    }
}
