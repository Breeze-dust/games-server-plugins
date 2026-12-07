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
        World world = center.getWorld();
        if (world != null) {
            for (int i = 0; i < 14; i++) {
                double angle = (phase + i * 26) * Math.PI / 30.0;
                double radius = 1.0 + i * 0.25;
                double x = center.getX() + Math.cos(angle) * radius;
                double z = center.getZ() + Math.sin(angle) * radius;
                double y = center.getY() + i * 0.45;
                world.spawnParticle(Particle.CLOUD, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
        for (Player player : ctx.alive()) {
            double dx = player.getLocation().getX() - center.getX();
            double dz = player.getLocation().getZ() - center.getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 6.0) {
                continue;
            }
            double tx = -dz / Math.max(dist, 0.1);
            double tz = dx / Math.max(dist, 0.1);
            player.setVelocity(player.getVelocity().add(new Vector(tx * 0.9, 0.7, tz * 0.9)));
            ctx.tag(player, 6000L);
        }
    }
}
