package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** 流星雨：岩浆块斜着落下，落地爆炸起火并炸飞方块。 */
public class MeteorShowerDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("meteor-shower", "流星雨", 14, 6,
            "rising-lava", "zero-gravity");

    private double dirX;
    private double dirZ;
    private BukkitTask task;
    private final Set<UUID> meteors = new LinkedHashSet<>();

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
        meteors.clear();
        ctx.broadcast("&c&l流星雨 &7正在坠落！");
        task = Bukkit.getScheduler().runTaskTimer(ctx.plugin(), () -> tick(ctx), 1L, 1L);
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
                // 斜向下，速度放慢让轨迹看得清
                meteor.setVelocity(new Vector(
                        dirX * 0.2,
                        -0.8 - ctx.random().nextDouble(0.4),
                        dirZ * 0.2));
                ctx.track(meteor);
                meteors.add(meteor.getUniqueId());
            }
        });
    }

    @Override
    public void stop(DisasterContext ctx) {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID id : new ArrayList<>(meteors)) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
            ctx.untrack(id);
        }
        meteors.clear();
    }

    /** 每 tick 检查流星是否落地：一落地就炸，本身不再变成岩浆块。 */
    private void tick(DisasterContext ctx) {
        if (!ctx.arena().isLive()) {
            if (task != null) {
                task.cancel();
                task = null;
            }
            return;
        }
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        Iterator<UUID> iterator = meteors.iterator();
        while (iterator.hasNext()) {
            UUID id = iterator.next();
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof FallingBlock meteor) || !meteor.isValid()) {
                iterator.remove();
                ctx.untrack(id);
                continue;
            }
            if (!landed(meteor)) {
                continue;
            }
            Location loc = meteor.getLocation();
            iterator.remove();
            ctx.untrack(id);
            meteor.remove();
            if (!ctx.inside(loc)) {
                continue;
            }
            world.createExplosion(loc, ctx.power(2.0f), true, true);
            for (Player player : ctx.alive()) {
                if (player.getWorld() == world
                        && player.getLocation().distanceSquared(loc) <= 64.0) {
                    ctx.tag(player, 6000L);
                }
            }
        }
    }

    private static boolean landed(FallingBlock meteor) {
        if (meteor.isOnGround() || meteor.isInWater() || meteor.isInLava()) {
            return true;
        }
        Location below = meteor.getLocation().subtract(0.0, 0.3, 0.0);
        return below.getBlock().getType().isSolid();
    }
}
