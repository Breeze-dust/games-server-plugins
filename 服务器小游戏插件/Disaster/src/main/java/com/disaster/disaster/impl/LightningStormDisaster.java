package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public class LightningStormDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("lightning-storm", "雷暴", 10, 7);

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&e&l雷暴 &7正在酝酿！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int count = 1 + ctx.random().nextInt(2);
        for (int i = 0; i < count; i++) {
            Player player = ctx.randomAlive();
            if (player == null) {
                return;
            }
            Location loc = player.getLocation();
            if (!ctx.inside(loc)) {
                continue;
            }
            loc.getWorld().strikeLightningEffect(loc);
            player.damage(4.0);
            ctx.tag(player, 6000L);
        }
    }
}
