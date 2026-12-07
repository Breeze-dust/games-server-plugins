package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

public class TornadoDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("tornado", "龙卷风", 15, 7,
            "zero-gravity");

    private Location center;
    private double dirX;
    private double dirZ;
    private int phase;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        Player player = ctx.randomAlive();
        center = player != null ? player.getLocation() : ctx.randomGround(3.0);
        dirX = ctx.random().nextDouble(-1.0, 1.0);
        dirZ = ctx.random().nextDouble(-1.0, 1.0);
        phase = 0;
        ctx.broadcast("&7&l龙卷风 &7登陆了！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        if (center == null) {
            return;
        }
        center = center.clone().add(dirX * 1.5, 0.0, dirZ * 1.5);
        if (!ctx.inside(center)) {
            dirX = -dirX;
            dirZ = -dirZ;
            center = center.clone().add(dirX * 3.0, 0.0, dirZ * 3.0);
        }
        phase++;
        drawFunnel(center);

        for (Player player : ctx.alive()) {
            double dx = player.getLocation().getX() - center.getX();
            double dz = player.getLocation().getZ() - center.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 6.0) {
                continue;
            }
            // 被卷起来的人长时间离地，放开飞行权限避免被原版反飞行踢出
            ctx.allowFlight(player, true);
            double tx = -dz / Math.max(dist, 0.1);
            double tz = dx / Math.max(dist, 0.1);
            player.setVelocity(player.getVelocity().add(new Vector(tx * 0.9, 0.7, tz * 0.9)));
            ctx.tag(player, 6000L);
        }
    }

    private void drawFunnel(Location base) {
        World world = base.getWorld();
        if (world == null) {
            return;
        }
        int points = 36;
        for (int i = 0; i < points; i++) {
            double t = i / (double) points;
            double angle = phase * 0.8 + t * Math.PI * 4.0;
            double radius = 1.2 + t * 3.8;
            double x = base.getX() + Math.cos(angle) * radius;
            double z = base.getZ() + Math.sin(angle) * radius;
            double y = base.getY() + t * 11.0;
            world.spawnParticle(Particle.CLOUD, x, y, z, 1, 0.08, 0.08, 0.08, 0.0);
            if (i % 3 == 0) {
                world.spawnParticle(Particle.SMOKE, x, y, z, 1, 0.05, 0.05, 0.05, 0.01);
            }
        }
        // 底部扬尘
        world.spawnParticle(Particle.POOF, base.getX(), base.getY() + 0.2, base.getZ(),
                12, 2.5, 0.2, 2.5, 0.02);
    }
}
