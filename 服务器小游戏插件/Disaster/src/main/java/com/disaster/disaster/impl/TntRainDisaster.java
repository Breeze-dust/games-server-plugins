package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;

import java.util.List;

public class TntRainDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("tnt-rain", "TNT 雨", 12, 10,
            "rising-lava", "floor-is-lava");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&c&lTNT 雨 &7从天而降！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        List<Player> alive = ctx.alive();
        for (Player player : alive) {
            if (ctx.random().nextInt(100) >= 40) {
                continue;
            }
            Location base = player.getLocation();
            Location target = base.clone().add(
                    ctx.random().nextDouble(-10.0, 10.0), 0.0,
                    ctx.random().nextDouble(-10.0, 10.0));
            if (!ctx.inside(target)) {
                continue;
            }
            Location spawn = target.clone().add(0.0, 14.0 + ctx.random().nextDouble(8.0), 0.0);
            TNTPrimed tnt = spawn.getWorld().spawn(spawn, TNTPrimed.class);
            tnt.setFuseTicks(60);
            tnt.setYield(4.0f);
            tnt.setVelocity(new Vector(0.0, -0.5, 0.0));
            ctx.track(tnt);
        }
    }
}
