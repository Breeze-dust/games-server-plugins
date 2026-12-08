package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.Player;

public class FireballShowerDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("fireball-shower", "火球雨", 12, 8,
            "blizzard");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&6&l火球雨 &7从场地边缘袭来！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int perPlayer = ctx.scaled(0.4);
        ctx.stagger(perPlayer, 20, amount -> {
            for (Player player : ctx.alive()) {
                for (int i = 0; i < amount; i++) {
                    if (ctx.spawnedCount() >= ctx.entityCap()) {
                        return;
                    }
                    Location target = player.getLocation();
                    Location spawn = new Location(target.getWorld(),
                            target.getX() + ctx.random().nextDouble(-18.0, 18.0),
                            ctx.skyY(10),
                            target.getZ() + ctx.random().nextDouble(-18.0, 18.0));
                    LargeFireball fireball = spawn.getWorld().spawn(spawn, LargeFireball.class);
                    fireball.setDirection(target.toVector()
                            .add(new org.bukkit.util.Vector(0.0, 0.5, 0.0))
                            .subtract(spawn.toVector()).normalize().multiply(1.2));
                    fireball.setYield(ctx.power(1.5f));
                    fireball.setIsIncendiary(false);
                    ctx.track(fireball);
                }
            }
        });
    }
}
