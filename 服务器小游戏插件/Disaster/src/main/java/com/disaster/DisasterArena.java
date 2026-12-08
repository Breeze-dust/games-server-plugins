package com.disaster;

import com.disaster.disaster.ActiveDisaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.modifier.GameModifier;
import com.disaster.room.RoomZone;
import com.disaster.snapshot.SnapshotService;
import com.disaster.util.RoundUtil;
import com.disaster.vote.VoteSession;
import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** 一张末日降临场地及其对局状态。 */
public final class DisasterArena {

    public enum State {
        WAITING, COUNTDOWN, LIVE, ENDING, SETTLING
    }

    public record DeathTag(String disasterId, UUID killer, long untilMs) {
    }

    private final String name;
    private String displayName;
    private final DisasterArenaSettings settings;
    private final DisasterPlugin plugin;

    private Location pos1;
    private Location pos2;
    private Location lobby;
    private Location spectator;
    private final List<Location> spawns = new ArrayList<>();

    private State state = State.WAITING;
    private final LinkedHashSet<UUID> players = new LinkedHashSet<>();
    private final LinkedHashSet<UUID> alive = new LinkedHashSet<>();
    private final Map<UUID, String> names = new LinkedHashMap<>();
    private final List<ActiveDisaster> activeDisasters = new ArrayList<>();
    private final Map<String, Integer> triggerCounts = new LinkedHashMap<>();
    private final Map<UUID, DeathTag> deathTags = new LinkedHashMap<>();
    private final Set<UUID> trackedEntities = new LinkedHashSet<>();
    private final Map<UUID, String> entityDisaster = new LinkedHashMap<>();
    private final Map<UUID, Integer> kills = new LinkedHashMap<>();
    private final Map<UUID, Long> joinedAt = new LinkedHashMap<>();
    private final Map<UUID, Long> diedAt = new LinkedHashMap<>();
    private final Map<String, Long> endedDisasters = new LinkedHashMap<>();
    private final List<GameModifier> modifiers = new ArrayList<>();

    private SnapshotService snapshot;
    private VoteSession vote;
    private final Random random = new Random();
    private int round;
    private int startPlayers;
    private UUID werewolf;
    private long startedAtMs;
    private long endsAtMs;
    private long nextDisasterAtMs;
    private com.disaster.disaster.DisasterDef pendingDisaster;
    private int lastWarnSecond = -1;
    private boolean finishing;
    private boolean pvpEnabled;
    private boolean template;
    private boolean ephemeral;
    private String roomId;

    private DisasterContext moveHookOwner;
    private DisasterContext.MoveHook moveHook;
    private DisasterContext jumpHookOwner;
    private DisasterContext.JumpHook jumpHook;
    private DisasterContext noJumpOwner;
    private boolean noJump;
    private DisasterContext sneakHookOwner;
    private DisasterContext.SneakHook sneakHook;

    public DisasterArena(DisasterPlugin plugin, String name, DisasterArenaSettings settings) {
        this(plugin, name, name, settings);
    }

    public DisasterArena(DisasterPlugin plugin, String name, String displayName,
                         DisasterArenaSettings settings) {
        this.plugin = plugin;
        this.name = name;
        this.displayName = displayName;
        this.settings = settings;
        this.snapshot = new SnapshotService(plugin, this);
    }

    /** 由模板生成一个房间场地：几何整体平移到副本槽位。 */
    public static DisasterArena roomInstance(DisasterPlugin plugin, DisasterArena template,
                                             String arenaName, String roomId, RoomZone zone) {
        DisasterArena arena = new DisasterArena(plugin, arenaName,
                template.getDisplayName() + " #" + roomId, template.getSettings());
        int dx = zone.minX() - template.getMinX();
        int dy = zone.minY() - template.getMinY();
        int dz = zone.minZ() - template.getMinZ();
        World world = zone.world();
        arena.pos1 = shift(template.pos1, world, dx, dy, dz);
        arena.pos2 = shift(template.pos2, world, dx, dy, dz);
        arena.lobby = shift(template.lobby, world, dx, dy, dz);
        arena.spectator = shift(template.spectator, world, dx, dy, dz);
        arena.spawns.clear();
        for (Location spawn : template.spawns) {
            Location shifted = shift(spawn, world, dx, dy, dz);
            if (shifted != null) {
                arena.spawns.add(shifted);
            }
        }
        arena.template = false;
        arena.ephemeral = true;
        arena.roomId = roomId;
        return arena;
    }

    private static Location shift(Location loc, World target, int dx, int dy, int dz) {
        if (loc == null || target == null) {
            return null;
        }
        Location out = loc.clone();
        out.setWorld(target);
        out.setX(out.getX() + dx);
        out.setY(out.getY() + dy);
        out.setZ(out.getZ() + dz);
        return out;
    }

    public static DisasterArena fromConfig(DisasterPlugin plugin, String name, ConfigurationSection sec,
                                           FileConfiguration root, FileConfiguration disasters) {
        DisasterArena arena = new DisasterArena(plugin, name,
                new DisasterArenaSettings(root, disasters, sec));
        if (sec == null) {
            return arena;
        }
        World fallback = Bukkit.getWorld(plugin.getConfig().getString("world", "world_disaster"));
        if (fallback == null && !Bukkit.getWorlds().isEmpty()) {
            fallback = Bukkit.getWorlds().get(0);
        }
        arena.displayName = sec.getString("display-name", name);
        arena.template = sec.getBoolean("template", false);
        arena.pos1 = RoundUtil.deserialize(sec.getString("pos1"), fallback);
        arena.pos2 = RoundUtil.deserialize(sec.getString("pos2"), fallback);
        arena.lobby = RoundUtil.deserialize(sec.getString("lobby"), fallback);
        arena.spectator = RoundUtil.deserialize(sec.getString("spectator"), fallback);
        arena.spawns.clear();
        for (String line : sec.getStringList("spawns")) {
            Location loc = RoundUtil.deserialize(line, fallback);
            if (loc != null) {
                arena.spawns.add(loc);
            }
        }
        return arena;
    }

    public void save(ConfigurationSection sec) {
        sec.set("display-name", displayName);
        sec.set("template", template);
        sec.set("pos1", RoundUtil.serialize(pos1));
        sec.set("pos2", RoundUtil.serialize(pos2));
        sec.set("lobby", RoundUtil.serialize(lobby));
        sec.set("spectator", RoundUtil.serialize(spectator));
        List<String> lines = new ArrayList<>();
        for (Location loc : spawns) {
            lines.add(RoundUtil.serialize(loc));
        }
        sec.set("spawns", lines);
    }

    // ---------- 基础信息 ----------

    public String getName() {
        return name;
    }

    public String getDisplayName() {
        return displayName == null ? name : displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public DisasterPlugin getPlugin() {
        return plugin;
    }

    public DisasterArenaSettings getSettings() {
        return settings;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public boolean isLive() {
        return state == State.LIVE;
    }

    public boolean isWaiting() {
        return state == State.WAITING;
    }

    public boolean isOpenForJoin() {
        return state == State.WAITING;
    }

    public boolean isEmpty() {
        return players.isEmpty();
    }

    public boolean isFull() {
        return players.size() >= settings.getMaxPlayers();
    }

    public Location getPos1() {
        return pos1;
    }

    public void setPos1(Location pos1) {
        this.pos1 = pos1;
    }

    public Location getPos2() {
        return pos2;
    }

    public void setPos2(Location pos2) {
        this.pos2 = pos2;
    }

    public Location getLobby() {
        return lobby;
    }

    public void setLobby(Location lobby) {
        this.lobby = lobby;
    }

    public Location getSpectator() {
        return spectator;
    }

    public void setSpectator(Location spectator) {
        this.spectator = spectator;
    }

    public List<Location> getSpawns() {
        return spawns;
    }

    public World getWorld() {
        if (pos1 != null && pos1.getWorld() != null) {
            return pos1.getWorld();
        }
        if (lobby != null) {
            return lobby.getWorld();
        }
        return null;
    }

    public boolean isReady() {
        return pos1 != null && pos2 != null && lobby != null && getWorld() != null
                && pos1.getWorld() == pos2.getWorld() && !spawns.isEmpty();
    }

    /** 观战点：没配就取场地上方 10 格。 */
    public Location getSpectatorSpot() {
        if (spectator != null) {
            return spectator;
        }
        if (pos1 == null || pos2 == null) {
            return null;
        }
        World world = getWorld();
        if (world == null) {
            return null;
        }
        return new Location(world,
                (getMinX() + getMaxX()) / 2.0 + 0.5,
                getMaxY() + 10.0,
                (getMinZ() + getMaxZ()) / 2.0 + 0.5);
    }

    // ---------- 边界 ----------

    public int getMinX() {
        return (int) Math.floor(Math.min(pos1.getX(), pos2.getX()));
    }

    public int getMaxX() {
        return (int) Math.floor(Math.max(pos1.getX(), pos2.getX()));
    }

    public int getMinY() {
        return (int) Math.floor(Math.min(pos1.getY(), pos2.getY()));
    }

    public int getMaxY() {
        return (int) Math.floor(Math.max(pos1.getY(), pos2.getY()));
    }

    public int getMinZ() {
        return (int) Math.floor(Math.min(pos1.getZ(), pos2.getZ()));
    }

    public int getMaxZ() {
        return (int) Math.floor(Math.max(pos1.getZ(), pos2.getZ()));
    }

    public boolean isInside(Location loc) {
        return isInside(loc, 0);
    }

    /** 只看水平范围（世界 + x/z），不管高度；用于清理掉到场地下方/外面的掉落物。 */
    public boolean containsColumn(Location loc, double margin) {
        if (loc == null || pos1 == null || pos2 == null) {
            return false;
        }
        World world = getWorld();
        if (world == null || loc.getWorld() == null || !world.equals(loc.getWorld())) {
            return false;
        }
        return loc.getX() >= getMinX() - margin && loc.getX() <= getMaxX() + 1 + margin
                && loc.getZ() >= getMinZ() - margin && loc.getZ() <= getMaxZ() + 1 + margin;
    }

    /** 场地区域内“露天”的最低地面方块 Y（每列最高非空气方块里取最小）。 */
    public int lowestExposedBlockY() {
        World world = getWorld();
        if (world == null || pos1 == null || pos2 == null) {
            return getMinY();
        }
        int lowest = Integer.MAX_VALUE;
        for (int x = getMinX(); x <= getMaxX(); x++) {
            for (int z = getMinZ(); z <= getMaxZ(); z++) {
                int top = world.getHighestBlockYAt(x, z);
                if (top < getMinY() || top > getMaxY()) {
                    continue;
                }
                if (world.getBlockAt(x, top, z).getType().isAir()) {
                    continue;
                }
                lowest = Math.min(lowest, top);
            }
        }
        return lowest == Integer.MAX_VALUE ? getMinY() : lowest;
    }

    /** 场地区域内最高的非空气方块 Y（按列扫描，不含 pos2 以上的建筑）。 */
    public int highestBlockY() {
        World world = getWorld();
        if (world == null || pos1 == null || pos2 == null) {
            return getMaxY();
        }
        int top = getMinY();
        for (int x = getMinX(); x <= getMaxX(); x++) {
            for (int z = getMinZ(); z <= getMaxZ(); z++) {
                top = Math.max(top, world.getHighestBlockYAt(x, z));
            }
        }
        return Math.min(top, getMaxY());
    }

    public boolean isInside(Location loc, double margin) {
        if (loc == null || pos1 == null || pos2 == null) {
            return false;
        }
        World world = getWorld();
        if (world == null || loc.getWorld() == null || !world.equals(loc.getWorld())) {
            return false;
        }
        return loc.getX() >= getMinX() - margin && loc.getX() <= getMaxX() + 1 + margin
                && loc.getZ() >= getMinZ() - margin && loc.getZ() <= getMaxZ() + 1 + margin
                && loc.getY() >= getMinY() - 4 && loc.getY() <= getMaxY() + 24;
    }

    public Location center() {
        World world = getWorld();
        if (world == null) {
            return null;
        }
        return new Location(world,
                (getMinX() + getMaxX()) / 2.0 + 0.5,
                getMinY() + 2.0,
                (getMinZ() + getMaxZ()) / 2.0 + 0.5);
    }

    // ---------- 玩家 ----------

    public Set<UUID> getPlayers() {
        return players;
    }

    public Set<UUID> getAlive() {
        return alive;
    }

    public Map<UUID, String> getNames() {
        return names;
    }

    public boolean isInGame(UUID id) {
        return players.contains(id);
    }

    public boolean isAlive(UUID id) {
        return alive.contains(id);
    }

    public List<Player> alivePlayers() {
        List<Player> list = new ArrayList<>();
        for (UUID id : alive) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                list.add(player);
            }
        }
        return list;
    }

    public List<Player> onlinePlayers() {
        List<Player> list = new ArrayList<>();
        for (UUID id : players) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && player.isOnline()) {
                list.add(player);
            }
        }
        return list;
    }

    public Map<UUID, Integer> getKills() {
        return kills;
    }

    public Map<UUID, Long> getJoinedAt() {
        return joinedAt;
    }

    public Map<UUID, Long> getDiedAt() {
        return diedAt;
    }

    public void broadcast(String message) {
        for (Player player : onlinePlayers()) {
            Chat.send(player, message);
        }
    }

    public Random getRandom() {
        return random;
    }

    /** 记录刚结束的灾难（侧边栏用灰色划掉显示，整局保留不删除）。 */
    public void addEndedDisaster(String display) {
        endedDisasters.put(display, System.currentTimeMillis());
    }

    public void removeEndedDisaster(String display) {
        endedDisasters.remove(display);
    }

    public Map<String, Long> getEndedDisasters(int ttlSeconds) {
        if (ttlSeconds > 0) {
            long cutoff = System.currentTimeMillis() - ttlSeconds * 1000L;
            endedDisasters.entrySet().removeIf(entry -> entry.getValue() < cutoff);
        }
        return endedDisasters;
    }

    // ---------- 计时 ----------

    public long getStartMillis() {
        return startedAtMs;
    }

    public void setStartMillis(long startedAtMs) {
        this.startedAtMs = startedAtMs;
    }

    public long getEndsAtMs() {
        return endsAtMs;
    }

    public void setEndsAtMs(long endsAtMs) {
        this.endsAtMs = endsAtMs;
    }

    public long getNextDisasterAtMs() {
        return nextDisasterAtMs;
    }

    public void setNextDisasterAtMs(long nextDisasterAtMs) {
        this.nextDisasterAtMs = nextDisasterAtMs;
    }

    public com.disaster.disaster.DisasterDef getPendingDisaster() {
        return pendingDisaster;
    }

    public void setPendingDisaster(com.disaster.disaster.DisasterDef pendingDisaster) {
        this.pendingDisaster = pendingDisaster;
    }

    public int getLastWarnSecond() {
        return lastWarnSecond;
    }

    public void setLastWarnSecond(int lastWarnSecond) {
        this.lastWarnSecond = lastWarnSecond;
    }

    /** 本场已经触发过多少次灾难（用于判断“第一个灾难”）。 */
    public int totalTriggers() {
        int total = 0;
        for (int value : triggerCounts.values()) {
            total += value;
        }
        return total;
    }

    public long getRemainingSeconds() {
        if (endsAtMs <= 0) {
            return 0;
        }
        return Math.max(0, (endsAtMs - System.currentTimeMillis()) / 1000L);
    }

    public long nextIntervalMs() {
        // 实时读 config.yml，改了间隔不用重启也不用 reload
        int base = plugin.getConfig().getInt("disaster-interval-seconds",
                settings.getIntervalSeconds());
        int jitter = plugin.getConfig().getInt("disaster-interval-jitter-seconds", -1);
        if (jitter < 0) {
            return Math.max(3, base) * 1000L;
        }
        int delta = jitter == 0 ? 0 : random.nextInt(jitter * 2 + 1) - jitter;
        return Math.max(3, base + delta) * 1000L;
    }

    public int getRound() {
        return round;
    }

    public int getStartPlayers() {
        return startPlayers;
    }

    public void setStartPlayers(int startPlayers) {
        this.startPlayers = startPlayers;
    }

    public int startRound() {
        round++;
        return round;
    }

    public boolean isFinishing() {
        return finishing;
    }

    public void setFinishing(boolean finishing) {
        this.finishing = finishing;
    }

    /** 本轮被选中的狼人（没有就返回 null）。 */
    public UUID getWerewolf() {
        return werewolf;
    }

    public void setWerewolf(UUID werewolf) {
        this.werewolf = werewolf;
    }

    public void resetRoundState() {
        werewolf = null;
        alive.clear();
        activeDisasters.clear();
        triggerCounts.clear();
        deathTags.clear();
        trackedEntities.clear();
        entityDisaster.clear();
        kills.clear();
        joinedAt.clear();
        diedAt.clear();
        modifiers.clear();
        endedDisasters.clear();
        vote = null;
        pvpEnabled = false;
        startPlayers = 0;
        startedAtMs = 0;
        endsAtMs = 0;
        nextDisasterAtMs = 0;
        pendingDisaster = null;
        lastWarnSecond = -1;
    }

    // ---------- 灾难 ----------

    public List<ActiveDisaster> getActiveDisasters() {
        return activeDisasters;
    }

    public boolean hasActive(String id) {
        for (ActiveDisaster active : activeDisasters) {
            if (active.def().id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    public int triggerCount(String id) {
        return triggerCounts.getOrDefault(id, 0);
    }

    public void addTrigger(String id) {
        triggerCounts.merge(id, 1, Integer::sum);
    }

    // ---------- 伤害归属 ----------

    public void tagPlayer(UUID id, String disasterId, long ttlMs) {
        deathTags.put(id, new DeathTag(disasterId, null, System.currentTimeMillis() + ttlMs));
    }

    public void tagPvp(UUID victim, UUID killer, long ttlMs) {
        deathTags.put(victim, new DeathTag(null, killer, System.currentTimeMillis() + ttlMs));
    }

    public DeathTag deathTag(UUID id) {
        DeathTag tag = deathTags.get(id);
        if (tag == null || tag.untilMs() < System.currentTimeMillis()) {
            return null;
        }
        return tag;
    }

    public void trackEntity(UUID entityId, String disasterId) {
        trackedEntities.add(entityId);
        entityDisaster.put(entityId, disasterId);
    }

    public void untrackEntity(UUID entityId) {
        trackedEntities.remove(entityId);
        entityDisaster.remove(entityId);
    }

    public String disasterOfEntity(UUID entityId) {
        return entityDisaster.get(entityId);
    }

    // ---------- 移动钩子 ----------

    public void setMoveHook(DisasterContext owner, DisasterContext.MoveHook hook) {
        moveHookOwner = owner;
        moveHook = hook;
    }

    public void setJumpHook(DisasterContext owner, DisasterContext.JumpHook hook) {
        jumpHookOwner = owner;
        jumpHook = hook;
    }

    /** 禁止跳跃（禁止跳跃灾难期间为 true）。 */
    public void setNoJump(DisasterContext owner, boolean value) {
        if (value) {
            noJumpOwner = owner;
            noJump = true;
        } else if (noJumpOwner == owner) {
            noJumpOwner = null;
            noJump = false;
        }
    }

    public boolean isNoJump() {
        return noJump;
    }

    public void setSneakHook(DisasterContext owner, DisasterContext.SneakHook hook) {
        sneakHookOwner = owner;
        sneakHook = hook;
    }

    public void clearHooks(DisasterContext owner) {
        if (moveHookOwner == owner) {
            moveHookOwner = null;
            moveHook = null;
        }
        if (jumpHookOwner == owner) {
            jumpHookOwner = null;
            jumpHook = null;
        }
        if (noJumpOwner == owner) {
            noJumpOwner = null;
            noJump = false;
        }
        if (sneakHookOwner == owner) {
            sneakHookOwner = null;
            sneakHook = null;
        }
    }

    public DisasterContext.MoveHook getMoveHook() {
        return moveHook;
    }

    public DisasterContext.JumpHook getJumpHook() {
        return jumpHook;
    }

    public DisasterContext.SneakHook getSneakHook() {
        return sneakHook;
    }

    // ---------- 投票 / 修正 ----------

    public VoteSession getVote() {
        return vote;
    }

    public void setVote(VoteSession vote) {
        this.vote = vote;
    }

    public List<GameModifier> getModifiers() {
        return modifiers;
    }

    public boolean isPvpEnabled() {
        return pvpEnabled;
    }

    public void setPvpEnabled(boolean pvpEnabled) {
        this.pvpEnabled = pvpEnabled;
    }

    public boolean isTemplate() {
        return template;
    }

    public void setTemplate(boolean template) {
        this.template = template;
    }

    public boolean isEphemeral() {
        return ephemeral;
    }

    public String getRoomId() {
        return roomId;
    }

    public void setRoomId(String roomId) {
        this.roomId = roomId;
    }

    // ---------- 快照 ----------

    public SnapshotService getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(SnapshotService snapshot) {
        this.snapshot = snapshot;
    }
}
