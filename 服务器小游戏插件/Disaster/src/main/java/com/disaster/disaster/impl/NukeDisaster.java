package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public class NukeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.party("nuke", "核弹", 8, 2,
            "tnt-rain", "meteor-shower", "fireball-shower", "landmines");

    private boolean exploded;
    private int timer;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        exploded = false;
        timer = 0;
        ctx.broadcast("&4&l核弹 &7将在 5 秒后命中场地中心！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        if (exploded) {
            return;
        }
        int left = 5 - timer;
        if (left > 0) {
            ctx.actionBarAll("&c核弹来袭：&e" + left + "s");
            return;
        }
        exploded = true;
        Location center = ctx.randomGround(0.0);
        if (center == null) {
            return;
        }
        center = center.add(0.0, 1.0, 0.0);
        center.getWorld().createExplosion(center, ctx.power(24.0f), false, true);
        for (Player player : ctx.alive()) {
            if (player.getWorld() != center.getWorld()) {
                continue;
            }
            double dist = player.getLocation().distance(center);
            if (dist > 24.0) {
                continue;
            }
            double damage = Math.max(2.0, 18.0 * (1.0 - dist / 24.0));
            player.damage(ctx.damage(damage));
            ctx.tag(player, 8000L);
        }
        ctx.broadcast("&4&l核爆！");
    }
}
