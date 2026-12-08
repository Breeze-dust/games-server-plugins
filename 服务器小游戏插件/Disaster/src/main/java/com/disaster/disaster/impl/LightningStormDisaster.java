package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class LightningStormDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("lightning-storm", "雷暴", 10, 7);

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.broadcast("&e&l雷暴 &7正在酝酿！注意脚下的落雷。");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        int minX = ctx.arena().getMinX() + 2;
        int maxX = ctx.arena().getMaxX() - 2;
        int minZ = ctx.arena().getMinZ() + 2;
        int maxZ = ctx.arena().getMaxZ() - 2;
        if (minX > maxX || minZ > maxZ) {
            minX = ctx.arena().getMinX();
            maxX = ctx.arena().getMaxX();
            minZ = ctx.arena().getMinZ();
            maxZ = ctx.arena().getMaxZ();
        }
        final int fminX = minX;
        final int fmaxX = maxX;
        final int fminZ = minZ;
        final int fmaxZ = maxZ;
        final Set<UUID> hit = new HashSet<>();
        int strikes = ctx.scaled((2 + ctx.random().nextInt(3)) * 30);
        ctx.stagger(strikes, 20, amount -> {
            for (int i = 0; i < amount; i++) {
                int x = fminX + ctx.random().nextInt(fmaxX - fminX + 1);
                int z = fminZ + ctx.random().nextInt(fmaxZ - fminZ + 1);
                int topY = world.getHighestBlockYAt(x, z);
                Location strike = new Location(world, x + 0.5, topY + 1.0, z + 0.5);
                world.strikeLightningEffect(strike);
                for (Player player : ctx.alive()) {
                    if (hit.contains(player.getUniqueId())) {
                        continue;
                    }
                    if (player.getWorld() != world) {
                        continue;
                    }
                    if (!exposed(player.getLocation())) {
                        continue;
                    }
                    if (player.getLocation().distanceSquared(strike) > 9.0) {
                        continue;
                    }
                    player.damage(ctx.damage(3.0));
                    ctx.tag(player, 5000L);
                    hit.add(player.getUniqueId());
                }
            }
        });
    }

    /** 该位置上方没有遮挡（露天）。 */
    private static boolean exposed(Location loc) {
        World world = loc.getWorld();
        return world != null && world.getHighestBlockYAt(loc) <= loc.getBlockY();
    }
}
