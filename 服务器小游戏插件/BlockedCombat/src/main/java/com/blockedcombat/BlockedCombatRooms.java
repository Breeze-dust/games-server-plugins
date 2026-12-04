package com.blockedcombat;

import com.hub.api.HubAPI;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 房间登记与副本格子分配。
 * <p>
 * 蓝本（OP 用 pos1/pos2 配的场地）只提供最大尺寸和等待点；每个房间在
 * {@code rooms.world} 的虚空世界里占一格（蓝本最大尺寸 + gap），
 * 开局时按人数在格子里计算实际游戏区域并随机填满；格子其余部分补基岩，
 * 实际场地四周/底部也是基岩、顶部是不可破坏玻璃。
 * 房间结束只释放格子，不清方块（下次填图会覆盖整格）。
 */
public final class BlockedCombatRooms {

    /** 创建房间失败，消息直接给玩家看。 */
    public static final class RoomException extends Exception {
        public RoomException(String message) {
            super(message);
        }
    }

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final BlockedCombatPlugin plugin;
    private final BlockedCombatManager manager;
    private final Map<String, BlockedCombatRoom> rooms = new LinkedHashMap<>();
    private final Map<String, BlockedCombatRoom> byArena = new LinkedHashMap<>();
    private final Map<Integer, RoomZone> zones = new LinkedHashMap<>();
    private final Set<Integer> usedSlots = new LinkedHashSet<>();
    private final Random random = new Random();
    private World cachedWorld;

    public BlockedCombatRooms(BlockedCombatPlugin plugin, BlockedCombatManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ---------- 创建 / 查询 ----------

    public BlockedCombatRoom create(Player host, BlockedCombatArena blueprint,
                                    BlockedCombatArena.Mode mode, int teams)
            throws RoomException {
        if (blueprint == null || !blueprint.isReady()) {
            throw new RoomException("这张蓝本还没配好：需要 pos1/pos2 和等待点。");
        }
        if (blueprint.isEphemeral()) {
            throw new RoomException("不能用房间场地当蓝本。");
        }
        int bpX = blueprint.maxX() - blueprint.minX() + 1;
        int bpZ = blueprint.maxZ() - blueprint.minZ() + 1;
        if (bpX < 8 || bpZ < 8) {
            throw new RoomException("蓝本水平尺寸太小（至少 8×8）。");
        }
        if (rooms.size() >= maxRooms()) {
            throw new RoomException("房间数已达上限（" + maxRooms() + "）。");
        }
        String id = newId();
        RoomZone zone = allocate(blueprint);
        BlockedCombatArena arena = new BlockedCombatArena("R" + id);
        arena.setEphemeral(true);
        arena.setMode(mode == null ? blueprint.getMode() : mode);
        arena.setTeams(teams <= 0 ? blueprint.getTeams() : teams);
        arena.setLobby(blueprint.getLobby());
        arena.setFillBounds(zone.minX(), zone.minY(), zone.minZ(),
                zone.maxX(), zone.maxY(), zone.maxZ());
        BlockedCombatRoom room = new BlockedCombatRoom(id, blueprint, arena, zone, host.getUniqueId(),
                bpX, bpZ);
        layout(room, 2);
        rooms.put(id, room);
        byArena.put(arena.getName(), room);
        if (!manager.join(host, arena.getName())) {
            removeRoom(room);
            throw new RoomException("房间创建失败：无法把房主加入房间。");
        }
        return room;
    }

    public BlockedCombatRoom byId(String id) {
        return id == null ? null : rooms.get(id.toUpperCase(Locale.ROOT));
    }

    public BlockedCombatRoom byArenaName(String arenaName) {
        return arenaName == null ? null : byArena.get(arenaName);
    }

    public BlockedCombatRoom roomOf(Player player) {
        if (player == null) {
            return null;
        }
        UUID id = player.getUniqueId();
        for (BlockedCombatRoom room : rooms.values()) {
            if (room.arena().getPlayers().contains(id)) {
                return room;
            }
        }
        return null;
    }

    public Collection<BlockedCombatRoom> all() {
        return new ArrayList<>(rooms.values());
    }

    public int size() {
        return rooms.size();
    }

    public boolean inUse(String blueprintName) {
        for (BlockedCombatRoom room : rooms.values()) {
            if (room.blueprint().getName().equals(blueprintName)) {
                return true;
            }
        }
        return false;
    }

    public String displayArenaName(BlockedCombatArena arena) {
        BlockedCombatRoom room = byArenaName(arena.getName());
        return room == null ? arena.getName() : room.blueprint().getName();
    }

    // ---------- 开局前按人数重排 ----------

    /** 按当前在线人数重新计算场地大小和出生点；返回人数。 */
    public int prepare(BlockedCombatRoom room) {
        int online = 0;
        for (UUID id : room.arena().getPlayers()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                online++;
            }
        }
        layout(room, Math.max(1, online));
        return online;
    }

    private void layout(BlockedCombatRoom room, int players) {
        BlockedCombatArena arena = room.arena();
        RoomZone zone = room.zone();
        int bpX = room.blueprintSizeX();
        int bpZ = room.blueprintSizeZ();
        int maxBp = Math.max(bpX, bpZ);
        int base = baseSize();
        int perPlayer = perPlayer();
        int cap = Math.min(maxSize(), maxBp);
        int target = base + perPlayer * Math.max(0, players - 2);
        target = Math.max(Math.min(base, cap), Math.min(cap, target));
        double scale = maxBp <= 0 ? 1.0 : Math.min(1.0, (double) target / maxBp);
        int sizeX = Math.min(bpX, Math.max(8, (int) Math.round(bpX * scale)));
        int sizeZ = Math.min(bpZ, Math.max(8, (int) Math.round(bpZ * scale)));

        World world = Bukkit.getWorld(zone.worldName());
        if (world == null) {
            world = ensureWorld(zone.worldName());
        }
        if (world == null) {
            return;
        }
        int minX = zone.minX() + (zone.sizeX() - sizeX) / 2;
        int minZ = zone.minZ() + (zone.sizeZ() - sizeZ) / 2;
        int minY = zone.minY();
        int maxX = minX + sizeX - 1;
        int maxY = zone.maxY();
        int maxZ = minZ + sizeZ - 1;

        arena.setPos1(new Location(world, minX, minY, minZ));
        arena.setPos2(new Location(world, maxX, maxY, maxZ));

        int count;
        if (arena.getMode() == BlockedCombatArena.Mode.TEAM) {
            count = Math.max(2, Math.min(arena.getTeams(), Math.max(2, players)));
        } else {
            count = Math.max(1, players);
        }
        int spawnY = minY + Math.max(2, (int) Math.round((maxY - minY + 1) * spawnYPercent()));
        spawnY = Math.max(minY + 2, Math.min(maxY - 2, spawnY));
        arena.getSpawns().clear();
        arena.getSpawns().addAll(generateSpawns(world, minX, minY, minZ, maxX, maxY, maxZ, count, spawnY));
        arena.setBuilt(true);
    }

    private List<Location> generateSpawns(World world, int minX, int minY, int minZ,
                                          int maxX, int maxY, int maxZ, int count, int y) {
        List<Location> out = new ArrayList<>();
        int cx = (minX + maxX) / 2;
        int cz = (minZ + maxZ) / 2;
        int yy = Math.max(minY + 2, Math.min(maxY - 2, y));
        if (count <= 1) {
            out.add(new Location(world, cx + 0.5, yy, cz + 0.5));
            return out;
        }
        // 内圈：离边缘至少 spawn-inset 格，避免出生口袋贴着基岩外壳
        int inset = spawnInset();
        double rx = Math.max(2.0, (maxX - minX) / 2.0 - inset);
        double rz = Math.max(2.0, (maxZ - minZ) / 2.0 - inset);
        int clampMinX = Math.min(cx, minX + inset);
        int clampMaxX = Math.max(cx, maxX - inset);
        int clampMinZ = Math.min(cz, minZ + inset);
        int clampMaxZ = Math.max(cz, maxZ - inset);
        Set<String> used = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            int x = (int) Math.round(cx + rx * Math.cos(angle));
            int z = (int) Math.round(cz + rz * Math.sin(angle));
            x = Math.max(clampMinX, Math.min(clampMaxX, x));
            z = Math.max(clampMinZ, Math.min(clampMaxZ, z));
            String key = x + ":" + z;
            int guard = 0;
            while (!used.add(key) && guard++ < count) {
                x = x >= clampMaxX ? clampMinX : x + 1;
                key = x + ":" + z;
            }
            out.add(new Location(world, x + 0.5, yy, z + 0.5));
        }
        return out;
    }

    // ---------- 生命周期 ----------

    /** 玩家离开等待中的房间：房主转移；没人了关房。 */
    public void onPlayerLeave(BlockedCombatRoom room, Player player) {
        if (room == null || !rooms.containsKey(room.id())) {
            return;
        }
        if (room.isHost(player.getUniqueId())) {
            Player next = firstOnline(room);
            if (next != null) {
                room.setHost(next.getUniqueId());
                manager.giveStartPaper(next);
                manager.broadcast(room.arena(), "&e房主已转移给 " + next.getName() + "。");
            }
        }
        if (room.arena().getState() == BlockedCombatArena.State.WAITING
                && room.arena().getPlayers().isEmpty()) {
            removeRoom(room);
        }
    }

    private Player firstOnline(BlockedCombatRoom room) {
        for (UUID id : room.arena().getPlayers()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                return p;
            }
        }
        return null;
    }

    public void removeRoom(BlockedCombatRoom room) {
        if (room == null) {
            return;
        }
        BlockedCombatRoom current = rooms.remove(room.id());
        if (current == null) {
            return;
        }
        byArena.remove(room.arena().getName());
        for (UUID id : new ArrayList<>(room.arena().getPlayers())) {
            manager.forgetPlayer(id);
        }
        manager.cleanupRoomArena(room.arena());
        room.arena().getPlayers().clear();
        room.arena().getNames().clear();
        release(room.zone());
    }

    public void shutdown() {
        for (BlockedCombatRoom room : new ArrayList<>(rooms.values())) {
            for (UUID id : new ArrayList<>(room.arena().getPlayers())) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) {
                    p.setInvulnerable(false);
                    p.setGameMode(GameMode.SURVIVAL);
                    HubAPI.clearGame(id);
                    HubAPI.teleportToLobby(p);
                }
                manager.forgetPlayer(id);
            }
            manager.cleanupRoomArena(room.arena());
            room.arena().getPlayers().clear();
            release(room.zone());
        }
        rooms.clear();
        byArena.clear();
    }

    // ---------- 副本格子 ----------

    private RoomZone allocate(BlockedCombatArena blueprint) throws RoomException {
        if (!Bukkit.isPrimaryThread()) {
            throw new RoomException("创建房间必须在主线程执行。");
        }
        World world = ensureWorld(worldName());
        if (world == null) {
            throw new RoomException("副本世界 " + worldName() + " 创建失败。");
        }
        if (blueprint.getWorld() != null && blueprint.getWorld().equals(world)) {
            throw new RoomException("蓝本世界不能和副本世界相同（rooms.world=" + worldName() + "）。");
        }
        int sizeX = blueprint.maxX() - blueprint.minX() + 1;
        int sizeZ = blueprint.maxZ() - blueprint.minZ() + 1;
        int sizeY = roomHeight(blueprint);
        int y = roomY(blueprint, world, sizeY);
        long volume = (long) sizeX * sizeY * sizeZ;
        if (volume > manager.maxVolume()) {
            throw new RoomException("蓝本太大（" + sizeX + "×" + sizeY + "×" + sizeZ
                    + "，上限 " + manager.maxVolume() + " 格）。");
        }
        int slot = nextSlot();
        int columns = Math.max(1, plugin.getConfig().getInt("rooms.columns", 3));
        int column = slot % columns;
        int row = slot / columns;
        int originX = column * (sizeX + gap());
        int originZ = row * (sizeZ + gap());
        int maxX = originX + sizeX - 1;
        int maxY = y + sizeY - 1;
        int maxZ = originZ + sizeZ - 1;
        if (y < world.getMinHeight() || maxY >= world.getMaxHeight()) {
            throw new RoomException("房间高度超出副本世界范围（Y " + y + ".." + maxY + "）。"
                    + "请调整 rooms.y / rooms.height。");
        }
        RoomZone zone = new RoomZone(slot, world.getName(), originX, y, originZ, maxX, maxY, maxZ);
        zones.put(slot, zone);
        usedSlots.add(slot);
        return zone;
    }

    private void release(RoomZone zone) {
        if (zone == null) {
            return;
        }
        zones.remove(zone.slot());
        usedSlots.remove(zone.slot());
    }

    private int nextSlot() {
        int slot = 0;
        while (usedSlots.contains(slot)) {
            slot++;
        }
        return slot;
    }

    private World ensureWorld(String name) {
        if (cachedWorld != null && cachedWorld.getName().equals(name)) {
            return cachedWorld;
        }
        World world = Bukkit.getWorld(name);
        if (world == null) {
            try {
                WorldCreator creator = new WorldCreator(name);
                creator.type(WorldType.FLAT);
                creator.generateStructures(false);
                creator.generatorSettings("{\"layers\":[],\"biome\":\"minecraft:the_void\"}");
                world = Bukkit.createWorld(creator);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("创建副本世界 " + name + " 失败：" + ex.getMessage());
                return null;
            }
        }
        if (world != null) {
            world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            world.setPVP(false);
            world.setDifficulty(Difficulty.NORMAL);
            world.setStorm(false);
            world.setThundering(false);
            world.setAutoSave(false);
            cachedWorld = world;
        }
        return world;
    }

    // ---------- 配置 ----------

    public String worldName() {
        return plugin.getConfig().getString("rooms.world", "world_bc_rooms");
    }

    private int gap() {
        return Math.max(16, plugin.getConfig().getInt("rooms.gap", 64));
    }

    private int maxRooms() {
        return Math.max(1, plugin.getConfig().getInt("rooms.max-rooms", 8));
    }

    private int baseSize() {
        return Math.max(8, plugin.getConfig().getInt("rooms.base-size", 24));
    }

    private int perPlayer() {
        return Math.max(0, plugin.getConfig().getInt("rooms.per-player", 4));
    }

    private int maxSize() {
        return Math.max(8, plugin.getConfig().getInt("rooms.max-size", 64));
    }

    private double spawnYPercent() {
        return Math.max(0.05, Math.min(0.95,
                plugin.getConfig().getDouble("rooms.spawn-y-percent", 0.5)));
    }

    /** 出生点离场地边缘的最小距离（格）。 */
    private int spawnInset() {
        int maxInset = 12;
        return Math.max(2, Math.min(maxInset,
                plugin.getConfig().getInt("rooms.spawn-inset", 5)));
    }

    private int roomHeight(BlockedCombatArena blueprint) {
        int configured = plugin.getConfig().getInt("rooms.height", 0);
        if (configured > 0) {
            return Math.max(5, configured);
        }
        return Math.max(5, blueprint.maxY() - blueprint.minY() + 1);
    }

    private int roomY(BlockedCombatArena blueprint, World world, int height) {
        int configured = plugin.getConfig().getInt("rooms.y", 0);
        int y = configured > 0 ? configured : blueprint.minY();
        if (y < world.getMinHeight()) {
            y = world.getMinHeight();
        }
        if (y + height > world.getMaxHeight()) {
            y = Math.max(world.getMinHeight(), world.getMaxHeight() - height);
        }
        return y;
    }

    private String newId() {
        for (int attempt = 0; attempt < 200; attempt++) {
            StringBuilder builder = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                builder.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String id = builder.toString();
            if (!rooms.containsKey(id)) {
                return id;
            }
        }
        return "R" + (System.currentTimeMillis() % 1000);
    }
}
