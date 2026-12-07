package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

public class AcidRainDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("acid-rain", "酸雨", 15, 6,
            "heatwave");

    private int timer;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        timer = 0;
        ctx.broadcast("&a&l酸雨 &7正在腐蚀一切！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        if (timer % 2 != 0) {
            return;
        }
        for (Player player : ctx.alive()) {
            Location loc = player.getLocation();
            World world = loc.getWorld();
            if (world == null) {
                continue;
            }
            if (world.getHighestBlockYAt(loc) > loc.getBlockY()) {
                continue;
            }
            world.spawnParticle(Particle.HAPPY_VILLAGER, loc.add(0.0, 1.0, 0.0),
                    8, 0.6, 1.0, 0.6, 0.0);
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(
                    PotionEffectType.POISON, 100, 0));
            player.damage(1.0);
            ctx.tag(player, 4000L);
        }
    }
}
