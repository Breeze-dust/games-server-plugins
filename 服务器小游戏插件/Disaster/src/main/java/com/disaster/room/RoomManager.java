package com.disaster.room;

import com.disaster.DisasterArena;
import com.disaster.DisasterManager;
import com.disaster.DisasterPlugin;
import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 房间管理：模板地图按需复制到副本世界的网格槽位，每个房间一个独立的 DisasterArena。
 * 房间结束后只释放槽位、清实体；方块留给下一次复制覆盖，启动时清理上次遗留。
 */
public final class RoomManager {

    private static final String FILE = "instances.yml";
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final DisasterPlugin plugin;
    private final DisasterManager manager;
    private final Map<String, DisasterRoom> rooms = new LinkedHashMap<>();
    private final Set<Integer> usedSlots = new LinkedHashSet<>();
    private World cachedWorld;

    public RoomManager(DisasterPlugin plugin, DisasterManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    // ---------- 配置 ----------

    public String worldName() {
        return plugin.getConfig().getString("rooms.world", "world_disaster_rooms");
    }

    public int maxRooms() {
        return Math.max(1, plugin.getConfig().getInt("rooms.max-rooms", 8));
    }

    private int gap() {
        return Math.max(8, plugin.getConfig().getInt("rooms.gap", 64));
    }

    private int columns() {
        return Math.max(1, plugin.getConfig().getInt("rooms.columns", 4));
    }

    private int copyBudget() {
        return Math.max(512, plugin.getConfig().getInt("rooms.copy-blocks-per-tick", 4096));
    }

    // ---------- 开房 ----------

    public DisasterRoom create(Player host, DisasterArena blueprint) {
        if (blueprint == null || !blueprint.isTemplate()) {
            Chat.send(host, "&c那不是模板地图。先用 /disaster template <名字> true 标记。");
            return null;
        }
        if (!blueprint.isReady()) {
            Chat.send(host, "&c模板地图还没配置完（pos1/pos2/lobby/出生点）。");
            return null;
        }
        if (rooms.size() >= maxRooms()) {
            Chat.send(host, "&c房间已满（上限 " + maxRooms() + " 个）。");
            return null;
        }
        if (blueprint.getWorld() == null) {
            Chat.send(host, "&c模板地图所在世界未加载。");
            return null;
        }
        if (worldName().equals(blueprint.getWorld().getName())) {
            Chat.send(host, "&c副本世界不能和模板世界相同（rooms.world=" + worldName() + "）。");
            return null;
        }
        int sizeX = blueprint.getMaxX() - blueprint.getMinX() + 1;
        int sizeY = blueprint.getMaxY() - blueprint.getMinY() + 1;
        int sizeZ = blueprint.getMaxZ() - blueprint.getMinZ() + 1;
        long volume = (long) sizeX * sizeY * sizeZ;
        int maxVolume = manager.maxVolume();
        if (volume > maxVolume) {
            Chat.send(host, "&c模板太大（" + volume + " 格）。当前上限 " + maxVolume
                    + " 格，可在 plugins/Disaster/config.yml 的 rooms.max-volume 调高。");
            return null;
        }
        World world = ensureWorld();
        if (world == null) {
            Chat.send(host, "&c副本世界 " + worldName() + " 创建失败。");
            return null;
        }
        if (!inRegion(blueprint, blueprint.getLobby())) {
            Chat.send(host, "&c模板的等待点（lobby）必须在 pos1/pos2 范围内，否则复制不到房间里。");
            return null;
        }
        if (blueprint.getSpectator() != null && !inRegion(blueprint, blueprint.getSpectator())) {
            Chat.send(host, "&c模板的观战点必须在 pos1/pos2 范围内。");
            return null;
        }
        for (Location spawn : blueprint.getSpawns()) {
            if (!inRegion(blueprint, spawn)) {
                Chat.send(host, "&c模板的出生点必须在 pos1/pos2 范围内（会被一起复制）。");
                return null;
            }
        }
        int minY = blueprint.getMinY();
        int maxY = blueprint.getMaxY();
        if (minY < world.getMinHeight() || maxY >= world.getMaxHeight()) {
            Chat.send(host, "&c模板高度超出副本世界范围（Y " + minY + ".." + maxY + "）。");
            return null;
        }

        String id = newId();
        RoomZone zone = allocate(world, sizeX, sizeY, sizeZ, minY);
        DisasterArena arena = DisasterArena.roomInstance(plugin, blueprint, "R" + id, id, zone);
        DisasterRoom room = new DisasterRoom(id, blueprint.getName(), host.getUniqueId(), zone, arena);
        rooms.put(id, room);
        usedSlots.add(zone.slot());
        manager.putRoomArena(arena);
        save();

        Chat.send(host, "&a已创建房间 &e" + id + "&a，正在复制地图…");
        RoomCopyJob job = RoomCopyJob.start(plugin, blueprint, world, zone, copyBudget(), success -> {
            DisasterRoom current = rooms.get(id);
            if (current == null) {
                return;
            }
            if (!success) {
                Chat.send(host, "&c房间 " + id + " 地图复制失败，已释放。");
                release(current);
                return;
            }
            current.setState(DisasterRoom.State.READY);
            current.setJob(null);
            Player owner = Bukkit.getPlayer(host.getUniqueId());
            if (owner != null && owner.isOnline()) {
                Chat.send(owner, "&a房间 &e" + id + " &a已就绪！其他人可用 /disaster join " + id + " 加入。");
                manager.onRoomReady(current);
            } else if (current.arena().getPlayers().isEmpty()) {
                release(current);
            }
        });
        room.setJob(job);
        return room;
    }

    private RoomZone allocate(World world, int sizeX, int sizeY, int sizeZ, int minY) {
        int cell = Math.max(sizeX, sizeZ);
        for (DisasterArena arena : manager.arenas()) {
            if (arena.isTemplate() && arena.isReady()) {
                cell = Math.max(cell, Math.max(
                        arena.getMaxX() - arena.getMinX() + 1,
                        arena.getMaxZ() - arena.getMinZ() + 1));
            }
        }
        cell += gap();
        int slot = 0;
        while (usedSlots.contains(slot)) {
            slot++;
        }
        int column = slot % columns();
        int row = slot / columns();
        int originX = column * cell;
        int originZ = row * cell;
        return new RoomZone(slot, world, originX, minY, originZ,
                originX + sizeX - 1, minY + sizeY - 1, originZ + sizeZ - 1);
    }

    private static boolean inRegion(DisasterArena arena, Location loc) {
        if (loc == null) {
            return false;
        }
        return loc.getBlockX() >= arena.getMinX() && loc.getBlockX() <= arena.getMaxX()
                && loc.getBlockY() >= arena.getMinY() && loc.getBlockY() <= arena.getMaxY()
                && loc.getBlockZ() >= arena.getMinZ() && loc.getBlockZ() <= arena.getMaxZ();
    }

    private String newId() {        java.util.Random random = new java.util.Random();
        for (int attempt = 0; attempt < 1000; attempt++) {
            StringBuilder sb = new StringBuilder(4);
            for (int i = 0; i < 4; i++) {
                sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
            String id = sb.toString();
            if (!rooms.containsKey(id)) {
                return id;
            }
        }
        throw new IllegalStateException("无法生成房间号");
    }

    // ---------- 释放 ----------

    public void release(DisasterRoom room) {
        if (room == null || room.state() == DisasterRoom.State.CLOSED) {
            return;
        }
        room.setState(DisasterRoom.State.CLOSED);
        if (room.job() != null) {
            room.job().cancel();
            room.setJob(null);
        }
        rooms.remove(room.id());
        manager.dropArena(room.arena().getName());
        purgeEntities(room.zone());
        // 槽位等清空完成后再释放，避免下一个房间的复制和清理交错
        clearZone(room.zone(), () -> usedSlots.remove(room.zone().slot()));
        save();
    }

    public boolean stop(DisasterRoom room, boolean byAdmin) {
        if (room == null) {
            return false;
        }
        if (room.arena().isLive()) {
            manager.stop(room.arena());
            return true;
        }
        for (UUID id : new ArrayList<>(room.arena().getPlayers())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                manager.leave(player, false);
            }
        }
        release(room);
        return true;
    }

    /** 房主离开：转移房主；等待室里没人了就释放房间。 */
    public void onPlayerLeave(DisasterRoom room, Player player) {
        if (room == null) {
            return;
        }
        if (room.arena().getPlayers().isEmpty()) {
            release(room);
            return;
        }
        if (room.host().equals(player.getUniqueId())) {
            for (UUID id : room.arena().getPlayers()) {
                Player next = Bukkit.getPlayer(id);
                if (next != null) {
                    room.setHost(id);
                    Chat.send(next, "&e你成为了房间 " + room.id() + " 的房主。");
                    break;
                }
            }
        }
    }

    // ---------- 查询 ----------

    public DisasterRoom byId(String raw) {
        if (raw == null) {
            return null;
        }
        String id = raw.trim().toUpperCase(Locale.ROOT);
        if (id.startsWith("R") && id.length() == 5) {
            id = id.substring(1);
        }
        return rooms.get(id);
    }

    public DisasterRoom byArena(String arenaName) {
        for (DisasterRoom room : rooms.values()) {
            if (room.arena().getName().equals(arenaName)) {
                return room;
            }
        }
        return null;
    }

    public List<DisasterRoom> rooms() {
        return new ArrayList<>(rooms.values());
    }

    public int activeCount() {
        return rooms.size();
    }

    // ---------- 世界 ----------

    public World ensureWorld() {
        World world = Bukkit.getWorld(worldName());
        if (world == null) {
            try {
                WorldCreator creator = new WorldCreator(worldName());
                creator.type(WorldType.FLAT);
                creator.generateStructures(false);
                creator.generatorSettings("{\"layers\":[],\"biome\":\"minecraft:the_void\"}");
                world = Bukkit.createWorld(creator);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("创建副本世界 " + worldName() + " 失败：" + ex.getMessage());
                return null;
            }
        }
        if (world != null && cachedWorld != world) {
            cachedWorld = world;
            world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
            world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
            world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
            world.setGameRule(GameRule.KEEP_INVENTORY, true);
            world.setPVP(false);
            world.setStorm(false);
            world.setThundering(false);
        }
        return world;
    }

    // ---------- 启动清理 / 持久化 ----------

    public void load() {
        rooms.clear();
        usedSlots.clear();
        File file = file();
        if (!file.isFile()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yml.getConfigurationSection("zones");
        if (root == null) {
            return;
        }
        List<RoomZone> stale = new ArrayList<>();
        for (String key : root.getKeys(false)) {
            ConfigurationSection sec = root.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            World world = Bukkit.getWorld(sec.getString("world", ""));
            if (world == null) {
                continue;
            }
            stale.add(new RoomZone(sec.getInt("slot"), world,
                    sec.getInt("min-x"), sec.getInt("min-y"), sec.getInt("min-z"),
                    sec.getInt("max-x"), sec.getInt("max-y"), sec.getInt("max-z")));
        }
        if (stale.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (RoomZone zone : stale) {
                usedSlots.add(zone.slot());
                clearZone(zone, () -> usedSlots.remove(zone.slot()));
            }
        }, 80L);
        save();
    }

    public void shutdown() {
        for (DisasterRoom room : new ArrayList<>(rooms.values())) {
            if (room.job() != null) {
                room.job().cancel();
                room.setJob(null);
            }
        }
        save();
        rooms.clear();
        usedSlots.clear();
    }

    private void save() {
        File file = file();
        if (rooms.isEmpty()) {
            if (file.exists() && !file.delete()) {
                plugin.getLogger().warning("无法删除 " + FILE);
            }
            return;
        }
        YamlConfiguration yml = new YamlConfiguration();
        ConfigurationSection root = yml.createSection("zones");
        for (DisasterRoom room : rooms.values()) {
            RoomZone zone = room.zone();
            ConfigurationSection sec = root.createSection(room.id());
            sec.set("world", zone.worldName());
            sec.set("slot", zone.slot());
            sec.set("min-x", zone.minX());
            sec.set("min-y", zone.minY());
            sec.set("min-z", zone.minZ());
            sec.set("max-x", zone.maxX());
            sec.set("max-y", zone.maxY());
            sec.set("max-z", zone.maxZ());
        }
        try {
            File folder = plugin.getDataFolder();
            if (!folder.exists() && !folder.mkdirs()) {
                plugin.getLogger().warning("无法创建插件数据目录。");
            }
            yml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("保存 " + FILE + " 失败：" + ex.getMessage());
        }
    }

    private File file() {
        return new File(plugin.getDataFolder(), FILE);
    }

    private void purgeEntities(RoomZone zone) {
        World world = zone.world();
        if (world == null) {
            return;
        }
        // 按水平范围清（不分高度），把掉到房间下方/外面的方块掉落物也带走
        for (org.bukkit.entity.Entity entity : new ArrayList<>(world.getEntities())) {
            if (entity instanceof Player) {
                continue;
            }
            org.bukkit.Location loc = entity.getLocation();
            if (loc.getX() >= zone.minX() - 4 && loc.getX() <= zone.maxX() + 5
                    && loc.getZ() >= zone.minZ() - 4 && loc.getZ() <= zone.maxZ() + 5) {
                entity.remove();
            }
        }
    }

    /** 按 tick 分批把槽位清成空气（启动清理用）。 */
    private void clearZone(RoomZone zone, Runnable onDone) {
        World world = zone.world();
        if (world == null) {
            onDone.run();
            return;
        }
        new BukkitRunnable() {
            int x = zone.minX();
            int y = zone.minY();
            int z = zone.minZ();

            @Override
            public void run() {
                int budget = Math.max(512, plugin.getConfig().getInt("rooms.clear-blocks-per-tick", 8192));
                while (budget-- > 0) {
                    org.bukkit.block.Block block = world.getBlockAt(x, y, z);
                    if (!block.getType().isAir()) {
                        block.setBlockData(Material.AIR.createBlockData(), false);
                    }
                    z++;
                    if (z > zone.maxZ()) {
                        z = zone.minZ();
                        y++;
                        if (y > zone.maxY()) {
                            y = zone.minY();
                            x++;
                            if (x > zone.maxX()) {
                                cancel();
                                onDone.run();
                                return;
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }
}
