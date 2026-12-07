package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** 压力板地雷：踩上去才爆炸。 */
public class LandminesDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("landmines", "地雷", 15, 7,
            "tnt-rain");

    private final Set<String> mines = new LinkedHashSet<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&4&l地雷 &7被埋进了场地，小心脚下！");
        ctx.setMoveHook(event -> checkStep(ctx, event));
    }

    @Override
    public void pulse(DisasterContext ctx) {
        int count = ctx.scaled(30 + ctx.random().nextInt(31));
        ctx.stagger(count, 5, amount -> {
            for (int i = 0; i < amount; i++) {
                place(ctx);
            }
        });
    }

    private void place(DisasterContext ctx) {
        Location ground = ctx.randomGround(2.0);
        if (ground == null) {
            return;
        }
        Block block = ground.getBlock();
        if (!block.getType().isAir()) {
            return;
        }
        block.setType(Material.STONE_PRESSURE_PLATE, false);
        mines.add(key(block.getLocation()));
    }

    private void checkStep(DisasterContext ctx, PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!ctx.arena().isAlive(player.getUniqueId())) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        String key = key(to.getBlock().getLocation());
        if (!mines.remove(key)) {
            return;
        }
        Location loc = to.getBlock().getLocation().add(0.5, 0.0, 0.5);
        loc.getBlock().setType(Material.AIR, false);
        World world = loc.getWorld();
        if (world != null) {
            world.createExplosion(loc, ctx.power(10.0f), false, true);
        }
        for (Player target : ctx.alive()) {
            if (target.getWorld() != loc.getWorld()) {
                continue;
            }
            if (target.getLocation().distanceSquared(loc) <= 36.0) {
                target.damage(ctx.damage(8.0));
                ctx.tag(target, 6000L);
            }
        }
        ctx.tag(player, 6000L);
    }

    private static String key(Location loc) {
        return loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }
}
