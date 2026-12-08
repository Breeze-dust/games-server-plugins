package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * 易碎地面：玩家踩过的方块会持续开裂，裂到第 4 级碎裂；
 * 一直站在同一格也会每秒加深一级，裂痕每秒重发一次防止被客户端刷掉。
 */
public class DisappearingBlocksDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("disappearing-blocks", "易碎地面", 15, 8,
            "sinkhole");

    private static final int MAX_STAGE = 4;
    private static final long ADVANCE_COOLDOWN_MS = 500L;

    private final Map<String, Integer> stages = new HashMap<>();
    private final Map<String, Long> advancedAt = new HashMap<>();
    private final Map<UUID, String> lastBlock = new HashMap<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        stages.clear();
        advancedAt.clear();
        lastBlock.clear();
        ctx.broadcast("&7&l易碎地面 &7——踩过的方块会持续裂开，裂四次就碎！");
        ctx.setMoveHook(event -> onMove(ctx, event));
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 站着不动也会继续加深
        for (Player player : ctx.alive()) {
            Block block = blockUnder(ctx, player.getLocation().clone().subtract(0.0, 1.0, 0.0));
            if (block != null) {
                advance(ctx, block, player);
            }
        }
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        // 重发裂痕：方块更新会把客户端的破坏进度刷掉
        Iterator<Map.Entry<String, Integer>> iterator = stages.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Integer> entry = iterator.next();
            Block block = blockOf(world, entry.getKey());
            if (block == null || block.getType().isAir()) {
                iterator.remove();
                advancedAt.remove(entry.getKey());
                continue;
            }
            showCracks(ctx, block.getLocation(), entry.getValue() / (float) MAX_STAGE);
        }
    }

    @Override
    public void stop(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world != null) {
            for (String key : stages.keySet()) {
                Block block = blockOf(world, key);
                if (block != null) {
                    clearCracks(ctx, block.getLocation());
                }
            }
        }
        stages.clear();
        advancedAt.clear();
        lastBlock.clear();
    }

    private void onMove(DisasterContext ctx, PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!ctx.arena().isAlive(player.getUniqueId())) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Block block = blockUnder(ctx, to.clone().subtract(0.0, 1.0, 0.0));
        if (block == null) {
            return;
        }
        String key = key(block.getLocation());
        if (key.equals(lastBlock.get(player.getUniqueId()))) {
            return;
        }
        advance(ctx, block, player);
    }

    /** 推进一级裂痕；同一方块 0.5 秒内只推进一次，避免走动时一次跳两级。 */
    private void advance(DisasterContext ctx, Block block, Player player) {
        String key = key(block.getLocation());
        lastBlock.put(player.getUniqueId(), key);
        long now = System.currentTimeMillis();
        Long last = advancedAt.get(key);
        if (last != null && now - last < ADVANCE_COOLDOWN_MS) {
            return;
        }
        advancedAt.put(key, now);

        int stage = stages.merge(key, 1, Integer::sum);
        if (stage >= MAX_STAGE) {
            stages.remove(key);
            advancedAt.remove(key);
            lastBlock.remove(player.getUniqueId());
            clearCracks(ctx, block.getLocation());
            block.breakNaturally();
            ctx.tag(player, 4000L);
            return;
        }
        showCracks(ctx, block.getLocation(), stage / (float) MAX_STAGE);
        World world = block.getWorld();
        BlockData data = block.getBlockData();
        world.spawnParticle(Particle.BLOCK,
                block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, 0.0, data);
        world.playSound(block.getLocation(),
                data.getSoundGroup().getHitSound(), 0.6f, 0.8f);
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

    private void showCracks(DisasterContext ctx, Location loc, float progress) {
        for (Player player : ctx.arena().onlinePlayers()) {
            player.sendBlockDamage(loc.clone(), progress);
        }
    }

    private void clearCracks(DisasterContext ctx, Location loc) {
        for (Player player : ctx.arena().onlinePlayers()) {
            player.sendBlockDamage(loc.clone(), -1.0f);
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
