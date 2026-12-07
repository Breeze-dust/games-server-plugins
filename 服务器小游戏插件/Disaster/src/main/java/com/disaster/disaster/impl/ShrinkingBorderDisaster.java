package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.util.ArenaBorder;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class ShrinkingBorderDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("shrinking-border", "缩圈", 20, 7);

    private double centerX;
    private double centerZ;
    private double radius;
    private int arenaRadius;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        centerX = (ctx.arena().getMinX() + ctx.arena().getMaxX()) / 2.0 + 0.5;
        centerZ = (ctx.arena().getMinZ() + ctx.arena().getMaxZ()) / 2.0 + 0.5;
        arenaRadius = Math.max(4,
                Math.min(ctx.arena().getMaxX() - ctx.arena().getMinX(),
                        ctx.arena().getMaxZ() - ctx.arena().getMinZ()) / 2);
        radius = arenaRadius;
        applyBorder(ctx);
        ctx.broadcast("&e&l安全区正在收缩！");
    }



    /** 把每名存活玩家的世界边界收到当前圈内。 */
    private void applyBorder(DisasterContext ctx) {
        for (Player player : ctx.alive()) {
            ArenaBorder.apply(player, centerX, centerZ, radius * 2.0);
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        for (Player player : ctx.arena().onlinePlayers()) {
            ArenaBorder.apply(player, ctx.arena());
        }
    }

    /** 在每名存活玩家眼睛高度画红色粒子环，保证在任何地形高度都看得见。 */
    private void drawRing(DisasterContext ctx) {
        int points = Math.max(48, (int) Math.ceil(2.0 * Math.PI * radius / 1.5));
        Particle.DustOptions dust = new Particle.DustOptions(org.bukkit.Color.RED, 1.4f);
        for (Player player : ctx.alive()) {
            World world = player.getWorld();
            if (world == null) {
                continue;
            }
            double y = player.getLocation().getY() + 1.2;
            for (int i = 0; i < points; i++) {
                double angle = 2.0 * Math.PI * i / points;
                double x = centerX + Math.cos(angle) * radius;
                double z = centerZ + Math.sin(angle) * radius;
                world.spawnParticle(Particle.DUST, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, dust);
            }
        }
    }

    @Override
    public void pulse(DisasterContext ctx) {
        radius = Math.max(3.0, radius - ctx.extraInt("shrink-per-second", 1));
        applyBorder(ctx);
        drawRing(ctx);
        for (Player player : ctx.alive()) {
            Location loc = player.getLocation();
            double dx = loc.getX() - centerX;
            double dz = loc.getZ() - centerZ;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist <= radius) {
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
