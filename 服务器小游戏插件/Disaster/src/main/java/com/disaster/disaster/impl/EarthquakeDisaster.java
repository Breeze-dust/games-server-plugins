package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

public class EarthquakeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("earthquake", "地震", 12, 7,
            "sinkhole");

    private int timer;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        timer = 0;
        ctx.broadcast("&8&l地震 &7！站稳了！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        for (Player player : ctx.alive()) {
            ctx.effect(player, PotionEffectType.NAUSEA, 3, 0);
            player.setVelocity(player.getVelocity()
                    .add(new Vector(ctx.random().nextDouble(-0.15, 0.15), 0.15,
                            ctx.random().nextDouble(-0.15, 0.15))));
        }
        int count = ctx.scaled(90 + ctx.random().nextInt(91));
        ctx.stagger(count, 5, amount -> {
            for (int i = 0; i < amount; i++) {
                if (ctx.spawnedCount() >= ctx.entityCap()) {
                    return;
                }
                Location spawn = ctx.skySpawn(6);
                if (spawn == null) {
                    return;
                }
                Material material = ctx.random().nextBoolean() ? Material.SAND : Material.GRAVEL;
                FallingBlock block = spawn.getWorld().spawnFallingBlock(spawn, material.createBlockData());
                block.setDropItem(false);
                block.setHurtEntities(true);
                ctx.track(block);
            }
        });
        if (timer % 3 == 0) {
            for (Player player : ctx.alive()) {
                player.damage(1.0);
                ctx.tag(player, 4000L);
            }
        }
    }
}
