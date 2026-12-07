package com.disaster.room;

import com.disaster.DisasterArena;

import java.util.UUID;

/** 一个开出来的房间：模板名、房主、副本槽位和已平移的场地。 */
public final class DisasterRoom {

    public enum State {
        COPYING, READY, CLOSED
    }

    private final String id;
    private final String blueprintName;
    private UUID host;
    private final RoomZone zone;
    private final DisasterArena arena;
    private final long createdAt;
    private State state = State.COPYING;
    private RoomCopyJob job;

    public DisasterRoom(String id, String blueprintName, UUID host, RoomZone zone, DisasterArena arena) {
        this.id = id;
        this.blueprintName = blueprintName;
        this.host = host;
        this.zone = zone;
        this.arena = arena;
        this.createdAt = System.currentTimeMillis();
    }

    public String id() {
        return id;
    }

    public String blueprintName() {
        return blueprintName;
    }

    public UUID host() {
        return host;
    }

    public void setHost(UUID host) {
        this.host = host;
    }

    public RoomZone zone() {
        return zone;
    }

    public DisasterArena arena() {
        return arena;
    }

    public long createdAt() {
        return createdAt;
    }

    public State state() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public RoomCopyJob job() {
        return job;
    }

    public void setJob(RoomCopyJob job) {
        this.job = job;
    }
}
