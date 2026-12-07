package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;

public class ZombieHordeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("zombie-horde", "僵尸潮", 18, 7,
            "wither", "pillager-invasion");

    private int timer;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        timer = 0;
        ctx.broadcast("&2&l僵尸潮 &7从四面涌来！");
        spawnWave(ctx, ctx.scaled(90));
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        if (timer % 3 == 0) {
            spawnWave(ctx, ctx.scaled(60));
        }
    }

    private void spawnWave(DisasterContext ctx, int count) {
        if (ctx.spawnedCount() >= ctx.entityCap()) {
            return;
        }
        for (int i = 0; i < count; i++) {
            Player target = ctx.randomAlive();
            Location ground = target != null ? ctx.blindSpawn(target, 8.0, 16.0) : null;
            if (ground == null) {
                ground = ctx.randomGround(3.0);
            }
            if (ground == null) {
                return;
            }
            Zombie zombie = ground.getWorld().spawn(ground, Zombie.class);
            zombie.setShouldBurnInDay(false);
            if (target != null) {
                zombie.setTarget(target);
            }
            zombie.setRemoveWhenFarAway(true);
            ctx.track(zombie);
        }
    }
}
