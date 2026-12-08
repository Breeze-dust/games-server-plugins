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

    private double dirX;
    private double dirZ;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        // 本局的流星统一朝一个随机水平方向飞
        double angle = ctx.random().nextDouble() * Math.PI * 2.0;
        dirX = Math.cos(angle);
        dirZ = Math.sin(angle);
        ctx.broadcast("&c&l流星雨 &7正在坠落！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int count = ctx.scaled((1 + ctx.random().nextInt(2)) * 30);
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
                // 斜向下：水平方向统一，垂直速度明显更快，落地时沿场地边方向滑出
                meteor.setVelocity(new Vector(
                        dirX * 0.35,
                        -1.4 - ctx.random().nextDouble(0.8),
                        dirZ * 0.35));
                ctx.track(meteor);
            }
        });
    }
}
