package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import com.disaster.util.EntityTag;
import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * 狂奔兽群：预警后一群动物从地图一侧冲向另一侧。
 * 兽群只在一条「长方体」预警带里活动/破坏方块，不会推平整层高度。
 */
public class StampedeDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("stampede", "狂奔兽群", 25, 6);

    private BukkitTask task;
    private final List<UUID> animals = new ArrayList<>();
    private int timer;
    private int nextWaveAt;
    private boolean warning;
    private int warningEnd;
    private int bandBaseY;
    private int bandRange;
    private int bandCenter;
    private int bandWidth;
    private boolean bandXAxis;
    private int bandDir;
    private int breakBudget;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        timer = 0;
        nextWaveAt = 0;
        warning = false;
        animals.clear();
        ctx.announce("&6&l狂奔兽群 &7正在靠近，注意红色预警区域！");
        task = Bukkit.getScheduler().runTaskTimer(ctx.plugin(), () -> tick(ctx), 1L, 1L);
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        if (!warning && timer >= nextWaveAt) {
            startWarning(ctx);
        }
        if (warning) {
            if (timer >= warningEnd) {
                spawnWave(ctx);
                warning = false;
                nextWaveAt = timer + Math.max(4, ctx.extraInt("spawn-interval-seconds", 12));
            } else {
                showWarning(ctx);
            }
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        cancelTask();
        for (UUID id : new ArrayList<>(animals)) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
            ctx.arena().untrackEntity(id);
        }
        animals.clear();
        warning = false;
    }

    private void startWarning(DisasterContext ctx) {
        boolean fullHeight = ctx.extraInt("full-height", 1) != 0;
        bandRange = Math.max(1, Math.min(20, ctx.extraInt("vertical-range", 5)));
        // 以玩家站立的高度为准，避免场地有屋顶时把刷新带算进天花板里
        int playerY = Integer.MAX_VALUE;
        World world = ctx.arena().getWorld();
        for (Player player : ctx.alive()) {
            if (world != null && player.getWorld() == world) {
                playerY = Math.min(playerY, player.getLocation().getBlockY() - 1);
            }
        }
        int base = playerY == Integer.MAX_VALUE
                ? ctx.arena().lowestExposedBlockY()
                : playerY;
        int maxBase = ctx.arena().getMaxY() - bandRange + 1;
        bandBaseY = Math.max(ctx.arena().getMinY(),
                Math.min(base, Math.max(ctx.arena().getMinY(), maxBase)));
        if (fullHeight) {
            // 整根高度都出兽群：从地面一直铺到场地顶部
            bandRange = Math.max(1, ctx.arena().getMaxY() - bandBaseY + 1);
        }
        bandXAxis = ctx.random().nextBoolean();
        bandDir = ctx.random().nextBoolean() ? 1 : -1;
        // 垂直于运动方向的一条带子，兽群只在这条带子里冲
        int perpMin = bandXAxis ? ctx.arena().getMinZ() + 1 : ctx.arena().getMinX() + 1;
        int perpMax = bandXAxis ? ctx.arena().getMaxZ() - 1 : ctx.arena().getMaxX() - 1;
        int wanted = Math.max(2, ctx.extraInt("band-width", 12));
        bandWidth = Math.max(2, Math.min(wanted, perpMax - perpMin + 1));
        int low = perpMin + bandWidth / 2;
        int high = perpMax - bandWidth / 2;
        bandCenter = low >= high
                ? (perpMin + perpMax) / 2
                : low + ctx.random().nextInt(high - low + 1);
        warning = true;
        warningEnd = timer + Math.max(1, ctx.extraInt("warning-seconds", 4));
        ctx.plugin().getLogger().info("[stampede] 预警带 宽=" + bandWidth
                + " Y=" + bandBaseY + "~" + (bandBaseY + bandRange - 1)
                + " 方向=" + (bandXAxis ? "X" : "Z") + bandDir);
        ctx.broadcast("&c&l兽群警告 &7——红色标记区域内即将有兽群冲过！");
    }

    /** 预警粒子铺满整个长方体预警带。 */
    private void showWarning(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        int left = Math.max(0, warningEnd - timer);
        for (Player player : ctx.alive()) {
            if (inStrip(ctx, player.getLocation())) {
                Chat.actionBar(player, "&c兽群 &7将在 &e" + left + "s &7后冲过这里");
            }
        }
        Particle.DustOptions dust = new Particle.DustOptions(org.bukkit.Color.RED, 2.0f);
        int alongMin = bandXAxis ? ctx.arena().getMinX() + 1 : ctx.arena().getMinZ() + 1;
        int alongMax = bandXAxis ? ctx.arena().getMaxX() - 1 : ctx.arena().getMaxZ() - 1;
        int perpMin = bandCenter - bandWidth / 2;
        int perpMax = bandCenter + bandWidth / 2;
        for (int i = 0; i < 120; i++) {
            int along = alongMin + ctx.random().nextInt(Math.max(1, alongMax - alongMin + 1));
            int perp = perpMin + ctx.random().nextInt(Math.max(1, perpMax - perpMin + 1));
            int x = bandXAxis ? along : perp;
            int z = bandXAxis ? perp : along;
            int y = bandBaseY + ctx.random().nextInt(bandRange);
            Block block = world.getBlockAt(x, y, z);
            if (!block.getType().isAir()) {
                continue;
            }
            if (!ctx.inside(block.getLocation())) {
                continue;
            }
            Location loc = new Location(world, x + 0.5, y + 0.5, z + 0.5);
            world.spawnParticle(Particle.DUST, loc, 2, 0.25, 0.25, 0.25, 0.0, dust);
            world.spawnParticle(Particle.LAVA, loc, 1, 0.0, 0.0, 0.0, 0.0);
            world.spawnParticle(Particle.BLOCK_MARKER, loc, 1,
                    Material.BARRIER.createBlockData());
        }
    }

    /** 位置是否落在预警带的长方体空间里。 */
    private boolean inStrip(DisasterContext ctx, Location loc) {
        if (loc.getWorld() != ctx.arena().getWorld()) {
            return false;
        }
        return inStrip(ctx, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private boolean inStrip(DisasterContext ctx, int x, int y, int z) {
        if (y < bandBaseY || y >= bandBaseY + bandRange) {
            return false;
        }
        int perp = bandXAxis ? z : x;
        return Math.abs(perp - bandCenter) <= bandWidth / 2;
    }

    private void spawnWave(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world == null) {
            ctx.plugin().getLogger().warning("[stampede] 场地世界为空，兽群取消");
            return;
        }
        int count = Math.max(4, ctx.extraInt("animal-count", 30));
        EntityType[] types = {EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN};
        int axisMin = bandXAxis ? ctx.arena().getMinX() + 1 : ctx.arena().getMinZ() + 1;
        int axisMax = bandXAxis ? ctx.arena().getMaxX() - 1 : ctx.arena().getMaxZ() - 1;
        int start = bandDir > 0 ? axisMin : axisMax;
        int perpMin = bandCenter - bandWidth / 2;
        int perpMax = bandCenter + bandWidth / 2;
        int topY = bandBaseY + bandRange - 1;
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            if (ctx.spawnedCount() >= ctx.entityCap()) {
                ctx.plugin().getLogger().warning("[stampede] 实体达到上限 " + ctx.entityCap()
                        + "，本波只生成 " + spawned + " 只");
                break;
            }
            // 只在出发那一侧稍微错开，形成有疏密的兽群，不会从两边同时冒出来
            int jitter = ctx.random().nextInt(0, 3);
            int along = bandDir > 0 ? start + jitter : start - jitter;
            along = Math.max(axisMin, Math.min(axisMax, along));
            int perp = perpMin + ctx.random().nextInt(Math.max(1, perpMax - perpMin + 1));
            int x = bandXAxis ? along : perp;
            int z = bandXAxis ? perp : along;
            int y = bandBaseY + ctx.random().nextInt(bandRange);
            if (!world.getBlockAt(x, y, z).getType().isAir()) {
                y = airY(world, x, z, y, topY + 8);
                if (y < 0) {
                    continue;
                }
            }
            Location spawn = new Location(world, x + 0.5, y, z + 0.5);
            spawn.setYaw(yaw());
            try {
                Entity entity = world.spawnEntity(spawn,
                        types[ctx.random().nextInt(types.length)]);
                if (!(entity instanceof LivingEntity animal)) {
                    entity.remove();
                    continue;
                }
                animal.setGravity(false);
                if (animal instanceof org.bukkit.entity.Mob mob) {
                    mob.setAI(false);
                }
                animal.setPersistent(true);
                ctx.track(animal);
                animals.add(animal.getUniqueId());
                spawned++;
            } catch (Throwable throwable) {
                ctx.plugin().getLogger().warning("[stampede] 生成动物失败 ("
                        + spawn.getBlockX() + "," + spawn.getBlockY() + "," + spawn.getBlockZ()
                        + "): " + throwable);
            }
        }
        ctx.plugin().getLogger().info("[stampede] 兽群生成 " + spawned + "/" + count
                + " 只，区域 Y=" + bandBaseY + "~" + topY);
        ctx.broadcast("&6&l兽群冲过来了！");
    }

    /** 在区域内找一个空气格，避免动物生成在实心方块里看不见。 */
    private static int airY(World world, int x, int z, int from, int to) {
        for (int y = from; y <= to; y++) {
            if (world.getBlockAt(x, y, z).getType().isAir()) {
                return y;
            }
        }
        return -1;
    }

    private float yaw() {
        if (bandXAxis) {
            return bandDir > 0 ? -90.0f : 90.0f;
        }
        return bandDir > 0 ? 0.0f : 180.0f;
    }

    private void tick(DisasterContext ctx) {
        if (!ctx.arena().isLive()) {
            cancelTask();
            return;
        }
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        double speed = Math.max(0.05, ctx.extraDouble("speed", 0.45));
        Vector direction = bandXAxis
                ? new Vector(bandDir * speed, 0.0, 0.0)
                : new Vector(0.0, 0.0, bandDir * speed);
        int breakPerAnimal = Math.max(0, ctx.extraInt("block-break-per-tick", 2));
        breakBudget = Math.max(8, breakPerAnimal * Math.max(1, animals.size()) / 2);

        Iterator<UUID> iterator = animals.iterator();
        while (iterator.hasNext()) {
            UUID id = iterator.next();
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof LivingEntity animal) || !animal.isValid() || animal.isDead()) {
                iterator.remove();
                ctx.arena().untrackEntity(id);
                continue;
            }
            animal.setGravity(false);
            // 直接推进位置：比 setVelocity 更可靠，同时朝运动方向转身
            Location loc = animal.getLocation();
            Location next = loc.clone().add(direction);
            next.setYaw(yaw());
            next.setPitch(0.0f);
            animal.teleport(next);
            if (outOfMap(ctx, next)) {
                animal.remove();
                iterator.remove();
                ctx.arena().untrackEntity(id);
                continue;
            }
            for (int i = 0; i < breakPerAnimal && breakBudget > 0; i++) {
                breakBlock(ctx, world, next, direction);
            }
            for (Player player : ctx.alive()) {
                if (player.getWorld() != world
                        || player.getLocation().distanceSquared(next) > 9.0) {
                    continue;
                }
                Vector push = new Vector(direction.getX(), 0.0, direction.getZ());
                if (push.lengthSquared() < 0.001) {
                    push = new Vector(1.0, 0.0, 0.0);
                }
                push.normalize().multiply(1.4);
                push.setY(0.55);
                player.setVelocity(player.getVelocity().add(push));
                player.damage(ctx.damage(ctx.extraDouble("player-damage", 2.0)));
                ctx.tag(player, 5000L);
            }
        }
    }

    private boolean outOfMap(DisasterContext ctx, Location loc) {
        if (bandXAxis) {
            return bandDir > 0
                    ? loc.getX() > ctx.arena().getMaxX()
                    : loc.getX() < ctx.arena().getMinX();
        }
        return bandDir > 0
                ? loc.getZ() > ctx.arena().getMaxZ()
                : loc.getZ() < ctx.arena().getMinZ();
    }

    private void breakBlock(DisasterContext ctx, World world, Location loc, Vector direction) {
        int dx = bandXAxis ? bandDir : 0;
        int dz = bandXAxis ? 0 : bandDir;
        int x = loc.getBlockX() + dx;
        int y = loc.getBlockY() + ctx.random().nextInt(-1, 2);
        int z = loc.getBlockZ() + dz;
        if (!inStrip(ctx, x, y, z)) {
            return;
        }
        Block block = world.getBlockAt(x, y, z);
        if (!ctx.inside(block.getLocation())) {
            return;
        }
        Material type = block.getType();
        if (type.isAir() || type == Material.BEDROCK) {
            return;
        }
        BlockData data = block.getBlockData();
        block.setType(Material.AIR, false);
        FallingBlock debris = world.spawnFallingBlock(block.getLocation().add(0.5, 0.2, 0.5), data);
        debris.setDropItem(false);
        debris.setHurtEntities(true);
        debris.setVelocity(new Vector(
                direction.getX() * 2.0 + ctx.random().nextDouble(-0.2, 0.2),
                0.5 + ctx.random().nextDouble(0.4),
                direction.getZ() * 2.0 + ctx.random().nextDouble(-0.2, 0.2)));
        EntityTag.tag(debris, EntityTag.ARENA, ctx.arena().getName());
        EntityTag.tag(debris, EntityTag.DISASTER, "debris");
        breakBudget--;
    }

    private void cancelTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
