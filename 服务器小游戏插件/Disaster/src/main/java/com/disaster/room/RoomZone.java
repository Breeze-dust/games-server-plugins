package com.disaster.room;

import org.bukkit.World;

/** 一个房间在副本世界里占用的网格槽位。 */
public record RoomZone(int slot, World world,
                       int minX, int minY, int minZ,
                       int maxX, int maxY, int maxZ) {

    public int sizeX() {
        return maxX - minX + 1;
    }

    public int sizeY() {
        return maxY - minY + 1;
    }

    public int sizeZ() {
        return maxZ - minZ + 1;
    }

    public long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    public String worldName() {
        return world == null ? "" : world.getName();
    }
}
