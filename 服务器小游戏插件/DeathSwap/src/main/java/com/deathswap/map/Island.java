package com.deathswap.map;

import org.bukkit.Location;
import org.bukkit.World;

/** 一座浮空岛。 */
public final class Island {

    private final World world;
    private final int index;
    private final int centerX;
    private final int centerZ;
    private final int surfaceY;
    private final int radius;
    private final IslandTheme theme;
    private final long seed;

    public Island(World world, int index, int centerX, int centerZ, int surfaceY,
                  int radius, IslandTheme theme, long seed) {
        this.world = world;
        this.index = index;
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.surfaceY = surfaceY;
        this.radius = radius;
        this.theme = theme;
        this.seed = seed;
    }

    public World world() {
        return world;
    }

    public int index() {
        return index;
    }

    public int centerX() {
        return centerX;
    }

    public int centerZ() {
        return centerZ;
    }

    public int surfaceY() {
        return surfaceY;
    }

    public int radius() {
        return radius;
    }

    public IslandTheme theme() {
        return theme;
    }

    public long seed() {
        return seed;
    }

    /** 出生点：岛中心地表上方一格，面朝 +Z。 */
    public Location spawn() {
        return new Location(world, centerX + 0.5, surfaceY + 1.0, centerZ + 0.5, 0f, 0f);
    }

    /** 环形屏障所在半径。 */
    public int wallRadius() {
        return radius + 2;
    }

    public boolean contains(Location loc) {
        if (loc == null || loc.getWorld() != world) {
            return false;
        }
        double dx = loc.getX() - centerX;
        double dz = loc.getZ() - centerZ;
        return dx * dx + dz * dz <= (double) wallRadius() * wallRadius();
    }
}
