package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;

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
        // 每人每秒 15 个 TNT（2 人时约 30 个同时下落）
        int count = Math.max(1, ctx.alive().size()) * 15;
        for (int i = 0; i < count; i++) {
            if (ctx.spawnedCount() >= ctx.entityCap()) {
                return;
            }
            Player player = ctx.randomAlive();
            if (player == null) {
                return;
            }
            Location target = player.getLocation().clone().add(
                    ctx.random().nextDouble(-10.0, 10.0), 0.0,
                    ctx.random().nextDouble(-10.0, 10.0));
            if (!ctx.inside(target)) {
                continue;
            }
            Location spawn = new Location(target.getWorld(), target.getX(),
                    ctx.skyY(10) + ctx.random().nextDouble(5.0), target.getZ());
            TNTPrimed tnt = spawn.getWorld().spawn(spawn, TNTPrimed.class);
            tnt.setFuseTicks(60);
            tnt.setYield(8.0f);
            tnt.setVelocity(new Vector(0.0, -0.5, 0.0));
            ctx.track(tnt);
        }
    }
}
