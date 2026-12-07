package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.LargeFireball;

public class MeteorShowerDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("meteor-shower", "流星雨", 14, 6,
            "rising-lava", "zero-gravity");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&c&l流星雨 &7正在坠落！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int count = ctx.scaled(30 + ctx.random().nextInt(31));
        ctx.stagger(count, 5, amount -> {
            for (int i = 0; i < amount; i++) {
                if (ctx.spawnedCount() >= ctx.entityCap()) {
                    return;
                }
                Location spawn = ctx.skySpawn(12);
                if (spawn == null) {
                    return;
                }
                LargeFireball meteor = spawn.getWorld().spawn(spawn, LargeFireball.class);
                meteor.setDirection(new org.bukkit.util.Vector(0.0, -1.0, 0.0));
                meteor.setYield(ctx.power(16.0f));
                meteor.setIsIncendiary(false);
                ctx.track(meteor);
            }
        });
    }
}
