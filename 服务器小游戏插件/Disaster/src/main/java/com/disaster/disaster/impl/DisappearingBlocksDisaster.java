package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.Map;

/** 易碎地面：玩家每踩上一格，该方块裂痕加深一级；第 4 级直接碎裂。 */
public class DisappearingBlocksDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("disappearing-blocks", "易碎地面", 15, 8,
            "sinkhole");

    private static final int MAX_STAGE = 4;

    private final Map<String, Integer> stages = new HashMap<>();
    private final Map<java.util.UUID, String> lastBlock = new HashMap<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        stages.clear();
        lastBlock.clear();
        ctx.broadcast("&7&l易碎地面 &7——走过的方块会越来越裂，踩四次就碎！");
        ctx.setMoveHook(event -> onMove(ctx, event));
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 只在玩家踩上去时推进裂痕，不需要每秒处理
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
        Location under = to.clone().subtract(0.0, 1.0, 0.0);
        if (!ctx.inside(under)) {
            return;
        }
        Block block = under.getBlock();
        Material type = block.getType();
        if (type.isAir() || type == Material.BEDROCK) {
            return;
        }
        String key = key(block.getLocation());
        if (key.equals(lastBlock.get(player.getUniqueId()))) {
            return;
        }
        lastBlock.put(player.getUniqueId(), key);

        int stage = stages.merge(key, 1, Integer::sum);
        if (stage >= MAX_STAGE) {
            stages.remove(key);
            lastBlock.remove(player.getUniqueId());
            clearCracks(ctx, block.getLocation());
            block.breakNaturally();
            ctx.tag(player, 4000L);
            return;
        }
        showCracks(ctx, block.getLocation(), stage / (float) MAX_STAGE);
        World world = block.getWorld();
        world.spawnParticle(Particle.BLOCK,
                block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, 0.0,
                block.getBlockData());
        world.playSound(block.getLocation(),
                block.getBlockData().getSoundGroup().getHitSound(), 0.6f, 0.8f);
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
