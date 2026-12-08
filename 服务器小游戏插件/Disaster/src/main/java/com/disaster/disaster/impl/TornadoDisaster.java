package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** 龙卷风：沿途卷碎方块，靠近的玩家被直接吸上天（只升不推）。 */
public class TornadoDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("tornado", "龙卷风", 15, 7,
            "zero-gravity");

    private Location center;
    private double dirX;
    private double dirZ;
    private int phase;
    private final Set<UUID> lifted = new LinkedHashSet<>();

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
        lifted.clear();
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
        breakAlongPath(ctx);
        liftPlayers(ctx);
    }

    @Override
    public void stop(DisasterContext ctx) {
        lifted.clear();
    }

    /** 沿途把半径内的方块卷成飞溅碎片。 */
    private void breakAlongPath(DisasterContext ctx) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        int budget = Math.max(1, ctx.extraInt("blocks-per-pulse", 24));
        int radius = Math.max(1, ctx.extraInt("break-radius", 3));
        int columns = Math.max(1, ctx.extraInt("break-height", 5));
        int baseY = Math.max(ctx.arena().getMinY(), center.getBlockY() - 1);
        int attempts = budget * 6;
        while (budget > 0 && attempts-- > 0) {
            int dx = ctx.random().nextInt(-radius, radius + 1);
            int dz = ctx.random().nextInt(-radius, radius + 1);
            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }
            int y = baseY + ctx.random().nextInt(columns);
            Block block = world.getBlockAt(center.getBlockX() + dx, y, center.getBlockZ() + dz);
            if (!ctx.inside(block.getLocation())) {
                continue;
            }
            Material type = block.getType();
            if (type.isAir() || type == Material.BEDROCK) {
                continue;
            }
            BlockData data = block.getBlockData();
            block.setType(Material.AIR, false);
            FallingBlock debris = world.spawnFallingBlock(
                    block.getLocation().add(0.5, 0.2, 0.5), data);
            debris.setDropItem(false);
            debris.setHurtEntities(true);
            debris.setVelocity(new Vector(
                    ctx.random().nextDouble(-0.12, 0.12),
                    0.9 + ctx.random().nextDouble(0.6),
                    ctx.random().nextDouble(-0.12, 0.12)));
            ctx.track(debris);
            budget--;
        }
    }

    /** 靠近的玩家被竖直吸起来，到上限高度后悬停；离开范围恢复重力。 */
    private void liftPlayers(DisasterContext ctx) {
        World world = center.getWorld();
        if (world == null) {
            return;
        }
        double radius = Math.max(2.0, ctx.extraDouble("pull-radius", 6.0));
        double rise = Math.max(0.2, ctx.extraDouble("lift-speed", 1.0));
        double maxLift = Math.max(1.0, ctx.extraDouble("max-lift", 14.0));
        Set<UUID> inside = new HashSet<>();
        for (Player player : ctx.alive()) {
            if (player.getWorld() != world) {
                continue;
            }
            double dx = player.getLocation().getX() - center.getX();
            double dz = player.getLocation().getZ() - center.getZ();
            if (dx * dx + dz * dz > radius * radius) {
                continue;
            }
            UUID id = player.getUniqueId();
            inside.add(id);
            lifted.add(id);
            // 长时间离地会被原版反飞行踢出，先放开飞行权限
            ctx.allowFlight(player, true);
            ctx.noGravity(player, true);
            double height = player.getLocation().getY() - center.getY();
            player.setVelocity(new Vector(0.0, height >= maxLift ? 0.0 : rise, 0.0));
            ctx.tag(player, 6000L);
        }
        Iterator<UUID> iterator = lifted.iterator();
        while (iterator.hasNext()) {
            UUID id = iterator.next();
            if (inside.contains(id)) {
                continue;
            }
            iterator.remove();
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                ctx.noGravity(player, false);
            }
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
