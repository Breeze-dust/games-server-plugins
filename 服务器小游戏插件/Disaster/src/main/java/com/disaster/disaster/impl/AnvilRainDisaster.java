package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;

public class AnvilRainDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("anvil-rain", "铁砧雨", 10, 8,
            "zero-gravity");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&7&l铁砧雨 &7开始了！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            if (ctx.random().nextInt(100) >= 35) {
                continue;
            }
            Location target = player.getLocation().clone().add(
                    ctx.random().nextDouble(-8.0, 8.0), 0.0,
                    ctx.random().nextDouble(-8.0, 8.0));
            if (!ctx.inside(target)) {
                continue;
            }
            Location spawn = target.clone().add(0.0, 15.0, 0.0);
            FallingBlock anvil = spawn.getWorld().spawnFallingBlock(spawn,
                    Material.ANVIL.createBlockData());
            anvil.setDropItem(false);
            anvil.setHurtEntities(true);
            ctx.track(anvil);
        }
    }
}
