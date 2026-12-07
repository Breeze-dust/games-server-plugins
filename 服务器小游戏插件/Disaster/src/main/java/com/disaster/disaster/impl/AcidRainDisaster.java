package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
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
        for (Player player : ctx.alive()) {
            ctx.weather(player, WeatherType.DOWNFALL);
        }
        ctx.broadcast("&a&l酸雨 &7正在腐蚀一切！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        for (Player player : ctx.alive()) {
            ctx.weather(player, WeatherType.DOWNFALL);
            Location loc = player.getLocation();
            World world = loc.getWorld();
            if (world == null) {
                continue;
            }
            // the_void 群系不会渲染降雨；把玩家周围一圈强制成平原，配合 setPlayerWeather 才会真的下雨
            int bx = loc.getBlockX();
            int by = loc.getBlockY();
            int bz = loc.getBlockZ();
            for (int x = bx - 8; x <= bx + 8; x++) {
                for (int z = bz - 8; z <= bz + 8; z++) {
                    world.setBiome(x, by, z, org.bukkit.block.Biome.PLAINS);
                    world.setBiome(x, by + 8, z, org.bukkit.block.Biome.PLAINS);
                }
            }
            // 玩家头顶的雨滴，让「下雨」不只存在于状态栏
            world.spawnParticle(Particle.RAIN,
                    loc.clone().add(0.0, 6.0, 0.0), 30, 3.0, 1.5, 3.0, 0.0);
            world.spawnParticle(Particle.FALLING_WATER,
                    loc.clone().add(0.0, 4.0, 0.0), 18, 2.5, 1.0, 2.5, 0.0);
            if (timer % 2 != 0) {
                continue;
            }
            if (world.getHighestBlockYAt(loc) > loc.getBlockY()) {
                continue;
            }
            world.spawnParticle(Particle.HAPPY_VILLAGER, loc.clone().add(0.0, 1.0, 0.0),
                    10, 0.7, 1.0, 0.7, 0.0);
            player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
            player.damage(ctx.damage(1.0));
            ctx.tag(player, 4000L);
        }
    }
}
