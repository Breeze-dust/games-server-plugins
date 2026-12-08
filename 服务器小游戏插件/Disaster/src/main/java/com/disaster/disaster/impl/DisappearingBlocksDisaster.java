package com.disaster.disaster.impl;

import com.disaster.DisasterArena;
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
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 易碎地面：玩家踩过的方块会被标记开裂，每秒加深一级，裂到第 4 级碎裂。
 * 裂痕每 5 tick 重发一次保证不消失；灾难结束后没裂完的方块会继续裂完，破坏永久保留。
 */
public class DisappearingBlocksDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("disappearing-blocks", "易碎地面", 15, 8,
            "sinkhole");

    private static final int MAX_STAGE = 4;
    /** 固定的虚拟挖掘者 id：让裂痕挂在"别的实体"名下，不会被玩家自身的挖掘状态清掉。 */
    private static final int CRACK_SOURCE = 2_000_000;

    private final Map<String, Integer> stages = new HashMap<>();
    private BukkitTask refreshTask;
    private BukkitTask finishTask;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        stages.clear();
        cancelTasks();
        ctx.announce("&7&l易碎地面 &7——踩过的方块会持续裂开，裂四次就碎！");
        // 踩到新方块立刻出现第一级裂痕
        ctx.setMoveHook(event -> {
            Player player = event.getPlayer();
            if (!ctx.arena().isAlive(player.getUniqueId())) {
                return;
            }
            Location to = event.getTo();
            if (to == null) {
                return;
            }
            Block block = blockUnder(ctx, to.clone().subtract(0.0, 1.0, 0.0));
            if (block != null) {
                crack(ctx, block);
            }
        });
        // 裂痕每 2 tick 重发一次，避免被客户端刷掉
        refreshTask = Bukkit.getScheduler().runTaskTimer(ctx.plugin(),
                () -> refreshCracks(ctx), 2L, 2L);
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 每秒把玩家脚下的方块推进一级（站着不动也会继续裂）
        for (Player player : ctx.alive()) {
            Block block = blockUnder(ctx,
                    player.getLocation().clone().subtract(0.0, 1.0, 0.0));
            if (block != null) {
                advance(ctx, block);
            }
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        World world = ctx.arena().getWorld();
        if (world == null || stages.isEmpty()) {
            stages.clear();
            return;
        }
        // 不还原：没裂完的方块继续按每秒一级裂到底
        DisasterArena arena = ctx.arena();
        int round = arena.getRound();
        finishTask = Bukkit.getScheduler().runTaskTimer(ctx.plugin(), () -> {
            if (!arena.isLive() || arena.getRound() != round) {
                clearAllCracks(arena);
                stages.clear();
                cancelTasks();
                return;
            }
            World finishWorld = arena.getWorld();
            if (finishWorld == null) {
                stages.clear();
                cancelTasks();
                return;
            }
            Iterator<Map.Entry<String, Integer>> iterator = stages.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<String, Integer> entry = iterator.next();
                Block block = blockOf(finishWorld, entry.getKey());
                if (block == null || block.getType().isAir()) {
                    iterator.remove();
                    continue;
                }
                int next = entry.getValue() + 1;
                if (next >= MAX_STAGE) {
                    clearCracks(arena, block.getLocation());
                    breakWithoutDrop(block);
                    iterator.remove();
                    continue;
                }
                entry.setValue(next);
                showCracksNear(arena, block.getLocation(), next / (float) MAX_STAGE);
            }
            refreshCracksIn(arena, finishWorld);
            if (stages.isEmpty()) {
                cancelTasks();
            }
        }, 20L, 20L);
    }

    /** 首次标记：从第 1 级裂痕开始。 */
    private void crack(DisasterContext ctx, Block block) {
        String key = key(block.getLocation());
        if (stages.containsKey(key)) {
            return;
        }
        stages.put(key, 1);
        showCracksNear(ctx.arena(), block.getLocation(), 1 / (float) MAX_STAGE);
    }

    /** 推进一级；裂到第 4 级直接碎裂。 */
    private void advance(DisasterContext ctx, Block block) {
        String key = key(block.getLocation());
        Integer stage = stages.get(key);
        if (stage == null) {
            crack(ctx, block);
            return;
        }
        int next = stage + 1;
        if (next >= MAX_STAGE) {
            clearCracks(ctx.arena(), block.getLocation());
            breakWithoutDrop(block);
            stages.remove(key);
            return;
        }
        stages.put(key, next);
        showCracksNear(ctx.arena(), block.getLocation(), next / (float) MAX_STAGE);
        World world = block.getWorld();
        BlockData data = block.getBlockData();
        world.spawnParticle(Particle.BLOCK,
                block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, 0.0, data);
        world.playSound(block.getLocation(),
                data.getSoundGroup().getHitSound(), 0.6f, 0.8f);
    }

    /** 破坏方块但不掉落物品（环境破坏不该刷物品）。 */
    private static void breakWithoutDrop(Block block) {
        BlockData data = block.getBlockData();
        World world = block.getWorld();
        world.spawnParticle(Particle.BLOCK,
                block.getLocation().add(0.5, 0.5, 0.5), 12, 0.3, 0.3, 0.3, 0.0, data);
        world.playSound(block.getLocation(),
                data.getSoundGroup().getBreakSound(), 0.8f, 0.9f);
        block.setType(Material.AIR, false);
    }

    private void refreshCracks(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world != null) {
            refreshCracksIn(ctx.arena(), world);
        }
    }

    private void refreshCracksIn(DisasterArena arena, World world) {
        Iterator<Map.Entry<String, Integer>> iterator = stages.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Integer> entry = iterator.next();
            Block block = blockOf(world, entry.getKey());
            if (block == null || block.getType().isAir()) {
                iterator.remove();
                continue;
            }
            showCracksNear(arena, block.getLocation(), entry.getValue() / (float) MAX_STAGE);
        }
    }

    private void clearAllCracks(DisasterArena arena) {
        World world = arena.getWorld();
        if (world == null) {
            return;
        }
        for (String key : stages.keySet()) {
            Block block = blockOf(world, key);
            if (block != null) {
                clearCracks(arena, block.getLocation());
            }
        }
    }

    private Block blockUnder(DisasterContext ctx, Location under) {
        if (!ctx.inside(under)) {
            return null;
        }
        Block block = under.getBlock();
        Material type = block.getType();
        if (type.isAir() || type == Material.BEDROCK) {
            return null;
        }
        return block;
    }

    private void showCracksNear(DisasterArena arena, Location loc, float progress) {
        for (Player player : arena.onlinePlayers()) {
            if (player.getWorld() == loc.getWorld()
                    && player.getLocation().distanceSquared(loc) <= 64.0 * 64.0) {
                player.sendBlockDamage(loc.clone(), progress, CRACK_SOURCE);
            }
        }
    }

    private void clearCracks(DisasterArena arena, Location loc) {
        for (Player player : arena.onlinePlayers()) {
            player.sendBlockDamage(loc.clone(), 0.0f, CRACK_SOURCE);
        }
    }

    private void cancelTasks() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        if (finishTask != null) {
            finishTask.cancel();
            finishTask = null;
        }
    }

    private static String key(Location loc) {
        return loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private static Block blockOf(World world, String key) {
        String[] parts = key.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return world.getBlockAt(Integer.parseInt(parts[0]),
                    Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
