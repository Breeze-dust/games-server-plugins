package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Bat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 蝙蝠大军：刷一批蝙蝠，飞到玩家头顶贴着，接触时拉扯玩家并扣血；
 * 玩家攻击蝙蝠会把它赶走一段时间。
 */
public class BatArmyDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("bat-army", "蝙蝠大军", 20, 6,
            "explosive-sheep");

    private static final class Flee {
        final UUID player;
        final long until;

        Flee(UUID player, long until) {
            this.player = player;
            this.until = until;
        }
    }

    /** 被玩家打过的蝙蝠会躲开该玩家一段时间（跨实例共享）。 */
    private static final Map<UUID, Flee> FLEE = new ConcurrentHashMap<>();

    private BukkitTask task;
    private final List<UUID> bats = new ArrayList<>();
    private final Map<UUID, Long> lastDamageMs = new HashMap<>();
    private final Map<UUID, Vector> grabDir = new HashMap<>();
    private final Map<UUID, Float> grabbedWalkSpeed = new HashMap<>();
    private int damageCooldownMs = 1000;
    private double speed = 0.25;
    private double fleeSpeed = 0.6;
    private double pullStrength = 0.2;
    private int maxPerPlayer = 2;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    public static void markFlee(Bat bat, Player player, int seconds) {
        if (bat == null || player == null) {
            return;
        }
        FLEE.put(bat.getUniqueId(), new Flee(player.getUniqueId(),
                System.currentTimeMillis() + Math.max(1, seconds) * 1000L));
    }

    @Override
    public void start(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        bats.clear();
        FLEE.clear();
        lastDamageMs.clear();
        grabDir.clear();
        damageCooldownMs = Math.max(200, (int) (ctx.extraDouble("damage-cooldown-seconds", 1.0) * 1000));
        speed = Math.max(0.05, ctx.extraDouble("speed", 0.25));
        fleeSpeed = Math.max(0.1, ctx.extraDouble("flee-speed", 0.6));
        pullStrength = Math.max(0.0, ctx.extraDouble("pull-strength", 0.2));
        maxPerPlayer = Math.max(1, ctx.extraInt("max-per-player", 2));
        int count = Math.max(1, ctx.extraInt("count", 30));
        for (int i = 0; i < count && ctx.spawnedCount() < ctx.entityCap(); i++) {
            Location ground = ctx.randomGround(2.0);
            if (ground == null) {
                continue;
            }
            Location spawn = ground.clone().add(0.0, 2.0 + ctx.random().nextDouble(3.0), 0.0);
            Bat bat = world.spawn(spawn, Bat.class, entity -> {
                entity.setAwake(true);
                entity.setPersistent(true);
                entity.setSilent(false);
            });
            ctx.track(bat);
            bats.add(bat.getUniqueId());
        }
        ctx.announce("&8&l蝙蝠大军 &7笼罩了场地，别让它们贴上来！");
        task = Bukkit.getScheduler().runTaskTimer(ctx.plugin(), () -> tick(ctx), 1L, 1L);
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 追踪逻辑在每 tick 的任务里
    }

    @Override
    public void stop(DisasterContext ctx) {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID id : new ArrayList<>(bats)) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
            ctx.untrack(id);
            FLEE.remove(id);
        }
        bats.clear();
        lastDamageMs.clear();
        grabDir.clear();
        for (Map.Entry<UUID, Float> entry : grabbedWalkSpeed.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null) {
                player.setWalkSpeed(entry.getValue());
            }
        }
        grabbedWalkSpeed.clear();
    }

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
        long now = System.currentTimeMillis();
        double damage = ctx.extraDouble("damage", 1.0);
        java.util.Set<UUID> grabbedNow = new java.util.HashSet<>();
        java.util.Map<UUID, Integer> cling = new java.util.HashMap<>();
        Iterator<UUID> iterator = bats.iterator();
        while (iterator.hasNext()) {
            UUID id = iterator.next();
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof Bat bat) || !bat.isValid() || bat.isDead()) {
                iterator.remove();
                ctx.untrack(id);
                FLEE.remove(id);
                continue;
            }
            Flee flee = FLEE.get(id);
            if (flee != null && now < flee.until) {
                Player scared = Bukkit.getPlayer(flee.player);
                if (scared != null && scared.getWorld() == world) {
                    // 远离打它的玩家
                    Vector away = bat.getLocation().toVector()
                            .subtract(scared.getLocation().toVector());
                    if (away.lengthSquared() < 0.01) {
                        away = new Vector(1.0, 0.2, 0.0);
                    }
                    Location next = bat.getLocation().add(away.normalize().multiply(fleeSpeed));
                    next.setYaw(bat.getLocation().getYaw());
                    bat.teleport(next);
                    continue;
                }
                FLEE.remove(id);
            } else if (flee != null) {
                FLEE.remove(id);
            }

            Player target = nearestPlayer(ctx, bat.getLocation());
            if (target == null) {
                continue;
            }
            int clinging = cling.getOrDefault(target.getUniqueId(), 0);
            if (clinging >= maxPerPlayer) {
                // 已经有足够多的蝙蝠锁着这个人了，其它蝙蝠自动远离
                Vector away = bat.getLocation().toVector()
                        .subtract(target.getLocation().toVector());
                if (away.lengthSquared() < 0.01) {
                    away = new Vector(1.0, 0.2, 0.0);
                }
                Location avoid = bat.getLocation().add(away.normalize().multiply(speed));
                bat.teleport(avoid);
                continue;
            }
            Location head = target.getLocation().clone().add(0.0, 1.8, 0.0);
            Vector direction = head.toVector().subtract(bat.getLocation().toVector());
            double distance = direction.length();
            if (distance <= 1.6) {
                cling.put(target.getUniqueId(), clinging + 1);
                // 贴紧：沿固定方向拉扯玩家 + 扣血，同时锁住玩家自己的水平移动
                grabbedNow.add(target.getUniqueId());
                freezeWalk(target);
                playerGrab(target, bat, ctx, now, damage);
                continue;
            }
            grabDir.remove(id);
            Location next = bat.getLocation().add(direction.normalize().multiply(speed));
            next.setYaw(bat.getLocation().getYaw());
            bat.teleport(next);
        }
        // 不再被抓住的人恢复移动
        for (UUID id : new ArrayList<>(grabbedWalkSpeed.keySet())) {
            if (grabbedNow.contains(id)) {
                continue;
            }
            Float original = grabbedWalkSpeed.remove(id);
            Player player = Bukkit.getPlayer(id);
            if (player != null && original != null) {
                player.setWalkSpeed(original);
            }
        }
    }

    private void freezeWalk(Player player) {
        if (grabbedWalkSpeed.containsKey(player.getUniqueId())) {
            return;
        }
        grabbedWalkSpeed.put(player.getUniqueId(), player.getWalkSpeed());
        player.setWalkSpeed(0.0f);
    }

    private void playerGrab(Player player, Bat bat, DisasterContext ctx, long now, double damage) {
        Vector fixed = grabDir.get(bat.getUniqueId());
        if (fixed == null) {
            double angle = ctx.random().nextDouble(Math.PI * 2.0);
            fixed = new Vector(Math.cos(angle), 0.0, Math.sin(angle));
            grabDir.put(bat.getUniqueId(), fixed);
        }
        // 抓住期间始终朝同一个方向拉扯
        Vector pull = new Vector(fixed.getX() * pullStrength, 0.08, fixed.getZ() * pullStrength);
        player.setVelocity(player.getVelocity().add(pull));
        Long last = lastDamageMs.get(player.getUniqueId());
        if (last != null && now - last < damageCooldownMs) {
            return;
        }
        lastDamageMs.put(player.getUniqueId(), now);
        player.damage(ctx.damage(damage), bat);
        ctx.tag(player, 4000L);
    }

    private Player nearestPlayer(DisasterContext ctx, Location loc) {
        Player nearest = null;
        double best = Double.MAX_VALUE;
        for (Player player : ctx.alive()) {
            if (player.getWorld() != loc.getWorld()) {
                continue;
            }
            double dist = player.getLocation().distanceSquared(loc);
            if (dist < best) {
                best = dist;
                nearest = player;
            }
        }
        return nearest;
    }
}
