package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

public class TntRainDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("tnt-rain", "TNT 雨", 12, 10,
            "rising-lava", "floor-is-lava");

    /** 落地后才点燃的 TNT（外部 UUID 集合，落地后设 0.5 秒引信）。 */
    private final Set<UUID> falling = new LinkedHashSet<>();

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        falling.clear();
        ctx.broadcast("&c&lTNT 雨 &7从天而降！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        igniteLanded(ctx);

        int count = ctx.scaled(Math.max(1, ctx.alive().size()) * 0.5);
        ctx.stagger(count, 5, amount -> {
            for (int i = 0; i < amount; i++) {
                if (ctx.spawnedCount() >= ctx.entityCap()) {
                    return;
                }
                Player player = ctx.randomAlive();
                if (player == null) {
                    return;
                }
                Location target = player.getLocation().clone().add(
                        ctx.random().nextDouble(-10.0, 10.0), 0.0,
                        ctx.random().nextDouble(-10.0, 10.0));
                if (!ctx.inside(target)) {
                    continue;
                }
                Location spawn = new Location(target.getWorld(), target.getX(),
                        ctx.skyY(10) + ctx.random().nextDouble(5.0), target.getZ());
                TNTPrimed tnt = spawn.getWorld().spawn(spawn, TNTPrimed.class);
                // 长引信：保证不会在半空爆炸；落地点燃由 igniteLanded 负责
                tnt.setFuseTicks(600);
                tnt.setYield(ctx.power(16.0f));
                tnt.setVelocity(new Vector(0.0, -0.5, 0.0));
                ctx.track(tnt);
                falling.add(tnt.getUniqueId());
            }
        });
    }

    /** 每秒检查一次：落地的 TNT 改成 0.5 秒引信。 */
    private void igniteLanded(DisasterContext ctx) {
        Iterator<UUID> it = falling.iterator();
        while (it.hasNext()) {
            UUID id = it.next();
            org.bukkit.entity.Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof TNTPrimed tnt)) {
                it.remove();
                continue;
            }
            if (!landed(tnt)) {
                continue;
            }
            tnt.setFuseTicks(10);
            it.remove();
        }
    }

    private static boolean landed(TNTPrimed tnt) {
        if (tnt.isOnGround() || tnt.isInWater() || tnt.isInLava()) {
            return true;
        }
        Location below = tnt.getLocation().subtract(0.0, 0.2, 0.0);
        return below.getBlock().getType().isSolid();
    }
}
