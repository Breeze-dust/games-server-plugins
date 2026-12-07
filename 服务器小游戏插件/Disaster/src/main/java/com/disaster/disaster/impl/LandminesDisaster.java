package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;

public class LandminesDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("landmines", "地雷", 15, 7,
            "tnt-rain");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&4&l地雷 &7被埋进了场地！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int count = 30 + ctx.random().nextInt(31);
        for (int i = 0; i < count; i++) {
            if (ctx.spawnedCount() >= ctx.entityCap()) {
                return;
            }
            Location ground = ctx.randomGround(2.0);
            if (ground == null) {
                return;
            }
            TNTPrimed tnt = ground.getWorld().spawn(ground, TNTPrimed.class);
            tnt.setFuseTicks(40);
            tnt.setYield(5.0f);
            tnt.setVelocity(new Vector(0.0, 0.2, 0.0));
            ctx.track(tnt);
        }
    }
}
