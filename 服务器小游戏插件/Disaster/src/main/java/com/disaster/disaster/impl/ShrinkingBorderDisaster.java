package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import com.disaster.util.ArenaBorder;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** 缩圈：方形安全区与世界边界一起向内收缩，不再画圆形粒子环。 */
public class ShrinkingBorderDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("shrinking-border", "缩圈", 20, 7);

    private double centerX;
    private double centerZ;
    private double size;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        centerX = (ctx.arena().getMinX() + ctx.arena().getMaxX() + 1) / 2.0;
        centerZ = (ctx.arena().getMinZ() + ctx.arena().getMaxZ() + 1) / 2.0;
        size = Math.max(3, Math.max(ctx.arena().getMaxX() - ctx.arena().getMinX() + 1,
                ctx.arena().getMaxZ() - ctx.arena().getMinZ() + 1));
        applyBorder(ctx);
        ctx.broadcast("&e&l安全区正在收缩！");
    }

    @Override
    public void stop(DisasterContext ctx) {
        for (Player player : ctx.arena().onlinePlayers()) {
            ArenaBorder.apply(player, ctx.arena());
        }
    }

    private void applyBorder(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            ArenaBorder.apply(player, centerX, centerZ, size);
        }
    }

    @Override
    public void pulse(DisasterContext ctx) {
        double shrink = Math.max(0.5, ctx.extraDouble("shrink-per-second", 1.0));
        size = Math.max(6.0, size - shrink * 2.0);
        applyBorder(ctx);
        double half = size / 2.0;
        for (Player player : ctx.alive()) {
            Location loc = player.getLocation();
            double dx = Math.abs(loc.getX() - centerX);
            double dz = Math.abs(loc.getZ() - centerZ);
            if (dx <= half && dz <= half) {
                continue;
            }
            player.damage(ctx.damage(2.0));
            ctx.tag(player, 4000L);
            Vector pull = new Vector(centerX - loc.getX(), 0.2, centerZ - loc.getZ())
                    .normalize().multiply(0.6);
            player.setVelocity(pull);
        }
    }
}
