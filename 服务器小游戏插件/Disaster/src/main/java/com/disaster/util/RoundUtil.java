package com.disaster.util;

import org.bukkit.Location;

import java.util.List;
import java.util.random.RandomGenerator;

public final class RoundUtil {

    private RoundUtil() {
    }

    public static int pickWeighted(RandomGenerator random, List<Integer> weights) {
        int total = 0;
        for (int w : weights) {
            total += Math.max(1, w);
        }
        int roll = random.nextInt(total);
        for (int i = 0; i < weights.size(); i++) {
            roll -= Math.max(1, weights.get(i));
            if (roll < 0) {
                return i;
            }
        }
        return weights.size() - 1;
    }

    public static String clock(long seconds) {
        long s = Math.max(0, seconds);
        return String.format("%d:%02d", s / 60, s % 60);
    }

    public static String loc(Location loc) {
        if (loc == null) {
            return "无";
        }
        String world = loc.getWorld() == null ? "?" : loc.getWorld().getName();
        return world + " " + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    /** world,x,y,z,yaw,pitch */
    public static String serialize(Location loc) {
        if (loc == null) {
            return "";
        }
        String world = loc.getWorld() == null ? "" : loc.getWorld().getName();
        return world + "," + loc.getX() + "," + loc.getY() + "," + loc.getZ()
                + "," + loc.getYaw() + "," + loc.getPitch();
    }

    public static Location deserialize(String text, org.bukkit.World fallbackWorld) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String[] parts = text.split(",");
        if (parts.length < 4) {
            return null;
        }
        org.bukkit.World world = org.bukkit.Bukkit.getWorld(parts[0].trim());
        if (world == null) {
            world = fallbackWorld;
        }
        if (world == null) {
            return null;
        }
        try {
            double x = Double.parseDouble(parts[1].trim());
            double y = Double.parseDouble(parts[2].trim());
            double z = Double.parseDouble(parts[3].trim());
            float yaw = parts.length > 4 ? Float.parseFloat(parts[4].trim()) : 0f;
            float pitch = parts.length > 5 ? Float.parseFloat(parts[5].trim()) : 0f;
            return new Location(world, x, y, z, yaw, pitch);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
