package com.blockedcombat;

/** 房间在副本世界里占用的格子。整格都会在开局时清理/填充，避免残留方块。 */
public record RoomZone(int slot, String worldName,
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
}
