package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.FallingBlock;
import org.bukkit.util.Vector;

/** 流星雨：岩浆块从天随机落下，带随机水平漂移，不追踪玩家。 */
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
        int count = ctx.scaled(1 + ctx.random().nextInt(2));
        ctx.stagger(count, 20, amount -> {
            for (int i = 0; i < amount; i++) {
                if (ctx.spawnedCount() >= ctx.entityCap()) {
                    return;
                }
                Location spawn = ctx.skySpawn(12);
                if (spawn == null) {
                    return;
                }
                FallingBlock meteor = spawn.getWorld().spawnFallingBlock(spawn,
                        Material.MAGMA_BLOCK.createBlockData());
                meteor.setDropItem(false);
                meteor.setHurtEntities(true);
                meteor.setVelocity(new Vector(
                        ctx.random().nextDouble(-0.25, 0.25),
                        -0.4 - ctx.random().nextDouble(0.5),
                        ctx.random().nextDouble(-0.25, 0.25)));
                ctx.track(meteor);
            }
        });
    }
}
