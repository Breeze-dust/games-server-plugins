package com.blockedcombat;

import java.util.UUID;

/** 一个惊天矿工团房间：临时的场地 + 副本格子 + 房主。 */
public class BlockedCombatRoom {

    private final String id;
    private final BlockedCombatArena blueprint;
    private final BlockedCombatArena arena;
    private final RoomZone zone;
    private final int blueprintSizeX;
    private final int blueprintSizeZ;
    private final long createdAt = System.currentTimeMillis();
    private UUID host;

    public BlockedCombatRoom(String id, BlockedCombatArena blueprint,
                             BlockedCombatArena arena, RoomZone zone, UUID host,
                             int blueprintSizeX, int blueprintSizeZ) {
        this.id = id;
        this.blueprint = blueprint;
        this.arena = arena;
        this.zone = zone;
        this.host = host;
        this.blueprintSizeX = blueprintSizeX;
        this.blueprintSizeZ = blueprintSizeZ;
    }

    public String id() {
        return id;
    }

    public BlockedCombatArena blueprint() {
        return blueprint;
    }

    public BlockedCombatArena arena() {
        return arena;
    }

    public RoomZone zone() {
        return zone;
    }

    /** 开房时锁定的蓝本水平尺寸（之后改蓝本不影响已开的房间）。 */
    public int blueprintSizeX() {
        return blueprintSizeX;
    }

    public int blueprintSizeZ() {
        return blueprintSizeZ;
    }

    public UUID host() {
        return host;
    }

    public void setHost(UUID host) {
        this.host = host;
    }

    public long createdAt() {
        return createdAt;
    }

    public boolean isHost(UUID player) {
        return host != null && host.equals(player);
    }
}
