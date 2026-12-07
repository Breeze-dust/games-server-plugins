package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.FallingBlock;

public class AnvilRainDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("anvil-rain", "铁砧雨", 10, 8,
            "zero-gravity");

    private int spawnY;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        int worldTop = ctx.arena().getWorld() == null
                ? ctx.arena().getMaxY()
                : ctx.arena().getWorld().getMaxHeight() - 2;
        // 场地最高方块再高 10 格开始下落
        spawnY = Math.min(worldTop, ctx.arena().highestBlockY() + 10);
        ctx.broadcast("&7&l铁砧雨 &7开始了！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 场地内随机落点，不追人；每秒 150–240 个
        int count = 150 + ctx.random().nextInt(91);
        for (int i = 0; i < count; i++) {
            if (ctx.spawnedCount() >= ctx.entityCap()) {
                return;
            }
            Location spawn = ctx.randomAt(spawnY);
            if (spawn == null) {
                return;
            }
            FallingBlock anvil = spawn.getWorld().spawnFallingBlock(spawn,
                    Material.ANVIL.createBlockData());
            anvil.setDropItem(false);
            anvil.setHurtEntities(true);
            ctx.track(anvil);
        }
    }
}
