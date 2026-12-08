package com.disaster;

import com.disaster.disaster.ActiveDisaster;
import com.disaster.disaster.DisasterScheduler;
import com.disaster.loot.LootService;
import com.disaster.modifier.GameModifier;
import com.disaster.modifier.ModifierRegistry;
import com.disaster.room.DisasterRoom;
import com.disaster.room.RoomManager;
import com.disaster.util.ArenaBorder;
import com.disaster.util.ChatFrame;
import com.disaster.vote.VoteOption;
import com.disaster.vote.VoteSession;
import com.hub.api.ArcadeBridge;
import com.hub.api.GameState;
import com.hub.api.HubAPI;
import com.hub.data.PlayerStats;
import com.hub.util.Chat;
import com.hub.util.LiveSidebar;
import com.hub.util.StartCountdown;
import com.hub.util.WaitCountdown;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** 末日降临的全局管理器：场地、对局、结算、统计、主城联动。 */
public final class DisasterManager {

    public static final String GAME = "末日降临";
    public static final String NAMESPACE = "disaster";

    private final DisasterPlugin plugin;
    private final Map<String, DisasterArena> arenas = new LinkedHashMap<>();
    private final Map<UUID, String> playerArena = new LinkedHashMap<>();
    private final Map<String, WaitCountdown> waits = new LinkedHashMap<>();
    private final Map<String, BukkitTask> liveTasks = new LinkedHashMap<>();
    private final Map<String, LootService> loots = new LinkedHashMap<>();
    private final Map<String, BukkitTask> startTasks = new LinkedHashMap<>();
    private final Map<String, BukkitTask> countdownSounds = new LinkedHashMap<>();
    private final StartCountdown startCountdown;

    private final LiveSidebar sidebar;
    private final RoomManager rooms;
    private final ArenaStore arenaStore;
    private final DisasterStore disasterStore;
    private DisasterMessages messages;
    private YamlConfiguration disastersConfig;
    private YamlConfiguration data;
    private BukkitTask straySpectatorGuard;

    public DisasterManager(DisasterPlugin plugin) {
        this.plugin = plugin;
        this.startCountdown = new StartCountdown(plugin);
        this.sidebar = new LiveSidebar(plugin);
        this.rooms = new RoomManager(plugin, this);
        this.arenaStore = new ArenaStore(plugin);
        this.disasterStore = new DisasterStore(plugin);
    }


    /** 兜底：大厅世界里非本游戏成员、也不是主城观战的旁观玩家，自动恢复生存。 */
    private void startStraySpectatorGuard() {
        if (straySpectatorGuard != null) {
            return;
        }
        straySpectatorGuard = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Location lobby = HubAPI.getLobby();
            if (lobby == null || lobby.getWorld() == null) {
                return;
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getWorld() != lobby.getWorld()) {
                    continue;
                }
                if (player.getGameMode() != GameMode.SPECTATOR) {
                    continue;
                }
                if (arenaOf(player) != null) {
                    continue;
                }
                if (HubAPI.isSpectating(player.getUniqueId())) {
                    continue;
                }
                player.setGameMode(GameMode.SURVIVAL);
                player.setAllowFlight(false);
                player.setFlying(false);
                plugin.getLogger().warning("已恢复卡在旁观模式的玩家 " + player.getName());
            }
        }, 100L, 40L);
    }

    // ---------- 载入 ----------

    public void load() {
        for (WaitCountdown countdown : waits.values()) {
            countdown.cancel();
        }
        waits.clear();
        for (BukkitTask task : liveTasks.values()) {
            task.cancel();
        }
        liveTasks.clear();
        for (BukkitTask task : startTasks.values()) {
            task.cancel();
        }
        startTasks.clear();
        for (BukkitTask task : countdownSounds.values()) {
            task.cancel();
        }
        countdownSounds.clear();
        arenas.clear();
        disastersConfig = disasterStore.load();
        messages = new DisasterMessages(disastersConfig);
        arenaStore.migrateFromConfig();
        YamlConfiguration arenaYml = arenaStore.load();
        for (String name : arenaYml.getKeys(false)) {
            ConfigurationSection entry = arenaYml.getConfigurationSection(name);
            arenamap(name, DisasterArena.fromConfig(plugin, name, entry,
                    plugin.getConfig(), disastersConfig));
        }
        data = PlayerStats.load(NAMESPACE, new File(plugin.getDataFolder(), "data.yml"));
        rooms.load();
        plugin.getLogger().info("已载入 " + arenas.size() + " 个末日降临场地");
        List<String> templateNames = new ArrayList<>();
        for (DisasterArena arena : arenas.values()) {
            if (arena.isTemplate()) {
                templateNames.add(arena.getName());
            }
        }
        plugin.getLogger().info("模板地图：" + (templateNames.isEmpty()
                ? "无" : String.join("、", templateNames)));
        plugin.getLogger().info("配置 " + new File(plugin.getDataFolder(), "config.yml").getAbsolutePath()
                + " | 场地 " + arenaStore.file().getAbsolutePath()
                + " | 灾难 " + disasterStore.file().getAbsolutePath());
        startStraySpectatorGuard();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            HubAPI.registerGame(GAME, GAME, "FIRE_CHARGE", "c");
            for (DisasterArena arena : arenas.values()) {
                if (arena.isTemplate()) {
                    continue;
                }
                arena.getSnapshot().sweepByTag();
                reportArena(arena);
            }
        }, 60L);
    }

    private void arenamap(String name, DisasterArena arena) {
        arenas.put(name, arena);
    }

    public void saveAll() {
        YamlConfiguration yml = arenaStore.load();
        for (String key : new ArrayList<>(yml.getKeys(false))) {
            DisasterArena arena = arenas.get(key);
            if (arena == null || arena.isEphemeral()) {
                yml.set(key, null);
            }
        }
        for (DisasterArena arena : arenas.values()) {
            if (arena.isEphemeral()) {
                continue;
            }
            ConfigurationSection section = yml.getConfigurationSection(arena.getName());
            if (section == null) {
                section = yml.createSection(arena.getName());
            }
            arena.save(section);
        }
        try {
            arenaStore.save(yml);
        } catch (IOException ex) {
            plugin.getLogger().warning("保存 arenas.yml 失败：" + ex.getMessage());
        }
    }

    public void shutdown() {
        if (straySpectatorGuard != null) {
            straySpectatorGuard.cancel();
            straySpectatorGuard = null;
        }
        rooms.shutdown();
        for (BukkitTask task : new ArrayList<>(liveTasks.values())) {
            task.cancel();
        }
        liveTasks.clear();
        for (DisasterArena arena : arenas.values()) {
            for (ActiveDisaster active : new ArrayList<>(arena.getActiveDisasters())) {
                try {
                    active.disaster().stop(active.context());
                } catch (Throwable ignored) {
                    // 关闭时尽力而为
                }
                active.context().cleanup();
            }
            arena.getActiveDisasters().clear();
            for (GameModifier modifier : new ArrayList<>(arena.getModifiers())) {
                try {
                    modifier.revert(arena);
                } catch (Throwable ignored) {
                    // 关闭时尽力而为
                }
            }
            arena.getModifiers().clear();
            LootService loot = loots.remove(arena.getName());
            if (loot != null) {
                loot.clear();
            }
            for (UUID id : new ArrayList<>(arena.getPlayers())) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    player.setGravity(true);
                    player.setAllowFlight(false);
                    player.setFlying(false);
                    ArenaBorder.clear(player);
                    HubAPI.clearGame(id);
                    HubAPI.teleportToLobby(player);
                }
            }
            arena.getPlayers().clear();
            arena.getAlive().clear();
            arena.setState(DisasterArena.State.WAITING);
        }
        saveAll();
    }

    /**
     * 重新读盘。返回 true = 连场地列表也重载了；false = 有房间/玩家在游戏中，
     * 只更新了配置值（max-volume 等即时生效），场地列表保持不动。
     */
    public boolean reload() {
        plugin.reloadConfig();
        if (rooms.activeCount() > 0) {
            return false;
        }
        for (DisasterArena arena : arenas.values()) {
            if (!arena.getPlayers().isEmpty()) {
                return false;
            }
        }
        load();
        return true;
    }

    public int maxVolume() {
        return Math.max(1000, plugin.getConfig().getInt("rooms.max-volume", 1500000));
    }

    // ---------- 查询 ----------

    public Collection<DisasterArena> arenas() {
        return arenas.values();
    }

    public DisasterArena arena(String name) {
        if (name == null) {
            return null;
        }
        DisasterArena exact = arenas.get(name);
        if (exact != null) {
            return exact;
        }
        // 名字大小写/前后空格不一致也尽量找到
        String trimmed = name.trim();
        for (Map.Entry<String, DisasterArena> entry : arenas.entrySet()) {
            if (entry.getKey().trim().equalsIgnoreCase(trimmed)) {
                return entry.getValue();
            }
        }
        return null;
    }

    public DisasterArena arenaOf(Player player) {
        String name = playerArena.get(player.getUniqueId());
        return name == null ? null : arenas.get(name);
    }

    public DisasterArena arenaAt(Location loc) {
        if (loc == null) {
            return null;
        }
        for (DisasterArena arena : arenas.values()) {
            if (arena.isInside(loc, 1)) {
                return arena;
            }
        }
        return null;
    }

    public DisasterMessages messages() {
        return messages;
    }

    public DisasterPlugin plugin() {
        return plugin;
    }

    public DisasterArena createArena(String name) {
        if (name == null || name.isBlank() || arenas.containsKey(name)) {
            return null;
        }
        DisasterArena arena = new DisasterArena(plugin, name,
                new DisasterArenaSettings(plugin.getConfig(), disastersConfig, null));
        arenas.put(name, arena);
        saveAll();
        return arena;
    }

    public boolean removeArena(String name) {
        DisasterArena arena = arenas.remove(name);
        if (arena == null) {
            return false;
        }
        HubAPI.removeArena(GAME, name);
        saveAll();
        return true;
    }

    public int getWins(UUID id) {
        return data == null ? 0 : data.getInt("wins." + id, 0);
    }

    public int getGames(UUID id) {
        return data == null ? 0 : data.getInt("games." + id, 0);
    }

    public int getKills(UUID id) {
        return data == null ? 0 : data.getInt("kills." + id, 0);
    }

    public int getDeaths(UUID id) {
        return data == null ? 0 : data.getInt("deaths." + id, 0);
    }

    public int getBestSurvival(UUID id) {
        return data == null ? 0 : data.getInt("survival." + id, 0);
    }

    public void resetStats(UUID id) {
        if (data == null) {
            return;
        }
        for (String key : List.of("wins", "games", "kills", "deaths", "survival")) {
            data.set(key + "." + id, null);
        }
        saveData();
    }

    // ---------- 加入 / 离开 ----------

    public boolean join(Player player, String arenaName) {
        DisasterRoom room = rooms.byId(arenaName);
        DisasterArena arena = room != null ? room.arena() : arena(arenaName);
        if (room != null && room.state() != DisasterRoom.State.READY) {
            Chat.send(player, "&e房间 " + room.id() + " 还在生成地图，稍等。");
            return false;
        }
        if (arena == null) {
            Chat.send(player, "&c场地不存在：" + arenaName);
            return false;
        }
        if (arena.isTemplate()) {
            Chat.send(player, "&c这是模板地图，请用 /disaster room create " + arena.getName() + " 开房。");
            return false;
        }
        String current = HubAPI.gameOf(player.getUniqueId());
        if (current != null && !GAME.equals(current)) {
            Chat.send(player, "&c你正在其它游戏中，先退出再来。");
            return false;
        }
        DisasterArena existing = arenaOf(player);
        if (existing != null) {
            if (existing == arena) {
                Chat.send(player, "&e你已经在这个场地里了。");
                return false;
            }
            leave(player, true);
        }
        if (!arena.isOpenForJoin()) {
            Chat.send(player, "&c这个场地正在对局中，等结算后再来。");
            return false;
        }
        if (!arena.isReady()) {
            Chat.send(player, "&c这个场地还没配置好（需要 pos1/pos2/lobby/出生点）。");
            return false;
        }
        if (arena.isFull()) {
            Chat.send(player, "&c场地已满。");
            return false;
        }

        UUID id = player.getUniqueId();
        playerArena.put(id, arena.getName());
        arena.getPlayers().add(id);
        arena.getAlive().add(id);
        arena.getNames().put(id, player.getName());
        arena.getKills().put(id, 0);
        arena.getJoinedAt().put(id, System.currentTimeMillis());
        if (arena.getVote() == null && isVotingEnabled()) {
            arena.setVote(new VoteSession(plugin, arena));
        }

        player.getInventory().clear();
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setHealth(20.0);
        player.setFoodLevel(20);
        player.getActivePotionEffects().forEach(effect -> player.removePotionEffect(effect.getType()));
        Location lobby = arena.getLobby() != null ? arena.getLobby() : HubAPI.getLobby();
        if (lobby != null) {
            player.teleport(lobby);
        }
        ArenaBorder.apply(player, arena);

        HubAPI.setGame(id, GAME);
        HubAPI.announceJoin(GAME, player.getName(), arena.getName());
        giveWaitItems(arena, player);
        applyNoCollision(player);
        updateWaitCountdown(arena);
        reportArena(arena);
        Chat.send(player, "&a你加入了 &e" + arena.getDisplayName() + "&a，等待开始…");
        return true;
    }

    /** 玩家之间不互相挤压（整局都在一个 team 里，碰撞规则设成 NEVER）。 */
    private void applyNoCollision(Player player) {
        try {
            org.bukkit.scoreboard.Scoreboard board =
                    Bukkit.getScoreboardManager().getMainScoreboard();
            org.bukkit.scoreboard.Team team = board.getTeam("disaster-nopush");
            if (team == null) {
                team = board.registerNewTeam("disaster-nopush");
                team.setOption(org.bukkit.scoreboard.Team.Option.COLLISION_RULE,
                        org.bukkit.scoreboard.Team.OptionStatus.NEVER);
            }
            team.addEntry(player.getName());
        } catch (RuntimeException ignored) {
            // 记分板异常不影响游戏
        }
    }

    private void removeNoCollision(Player player) {
        if (player == null) {
            return;
        }
        try {
            org.bukkit.scoreboard.Scoreboard board =
                    Bukkit.getScoreboardManager().getMainScoreboard();
            org.bukkit.scoreboard.Team team = board.getTeam("disaster-nopush");
            if (team != null) {
                team.removeEntry(player.getName());
            }
        } catch (RuntimeException ignored) {
            // 记分板异常不影响游戏
        }
    }

    private void giveWaitItems(DisasterArena arena, Player player) {
        player.getInventory().clear();
        com.disaster.util.GameItems.giveLeaveBed(player);
        if (isVotingEnabled()) {
            com.disaster.util.GameItems.giveVoteItem(player);
        }
        wait(arena).giveReadyItem(player);
        if (player.isOp() || player.hasPermission("disaster.admin")) {
            com.disaster.util.GameItems.giveStartPaper(player);
        }
    }

    private boolean isVotingEnabled() {
        return plugin.getConfig().getBoolean("voting.enabled", true);
    }

    public RoomManager roomManager() {
        return rooms;
    }

    public DisasterRoom createRoom(Player host, String blueprintName) {
        DisasterArena blueprint = arena(blueprintName);
        if (blueprint == null) {
            List<String> templates = new ArrayList<>();
            for (DisasterArena arena : arenas.values()) {
                if (arena.isTemplate()) {
                    templates.add(arena.getName());
                }
            }
            Chat.send(host, "&c场地不存在：" + blueprintName
                    + (templates.isEmpty() ? "（当前没有任何模板）"
                    : "（现有模板：" + String.join("、", templates) + "）"));
            return null;
        }
        if (!blueprint.isTemplate()) {
            Chat.send(host, "&c" + blueprintName
                    + " 还不是模板，先用 /disaster template " + blueprintName + " true 标记。");
            return null;
        }
        if (arenaOf(host) != null) {
            leave(host, false);
        }
        return rooms.create(host, blueprint);
    }

    /** /disaster join 不带参数：进人最多的、还在等待的房间。 */
    public boolean joinBestRoom(Player player) {
        DisasterRoom best = null;
        for (DisasterRoom room : rooms.rooms()) {
            if (room.state() != DisasterRoom.State.READY) {
                continue;
            }
            DisasterArena arena = room.arena();
            if (!arena.isOpenForJoin() || arena.isFull()) {
                continue;
            }
            if (best == null || arena.getPlayers().size()
                    > best.arena().getPlayers().size()) {
                best = room;
            }
        }
        if (best == null) {
            Chat.send(player, "&7现在没有可加入的房间，用 /disaster create <模板> 开一个。");
            return false;
        }
        return join(player, best.id());
    }

    public void onRoomReady(DisasterRoom room) {        if (room == null || room.state() != DisasterRoom.State.READY) {
            return;
        }
        Player host = Bukkit.getPlayer(room.host());
        if (host == null || !host.isOnline()) {
            if (room.arena().getPlayers().isEmpty()) {
                rooms.release(room);
            }
            return;
        }
        if (!join(host, room.arena().getName())) {
            Chat.send(host, "&c房间 " + room.id() + " 准备失败，已释放。");
            rooms.release(room);
        }
    }

    public void putRoomArena(DisasterArena arena) {
        if (arena != null) {
            arenas.put(arena.getName(), arena);
        }
    }

    public void dropArena(String name) {
        arenas.remove(name);
        HubAPI.removeArena(GAME, name);
    }

    public boolean leave(Player player, boolean silent) {
        UUID id = player.getUniqueId();
        DisasterArena arena = arenaOf(player);
        if (arena == null) {
            return false;
        }
        boolean wasAlive = arena.getAlive().remove(id);
        arena.getPlayers().remove(id);
        arena.getNames().remove(id);
        arena.getKills().remove(id);
        arena.getJoinedAt().remove(id);
        arena.getDiedAt().remove(id);
        playerArena.remove(id);

        WaitCountdown countdown = waits.get(arena.getName());
        if (countdown != null) {
            countdown.removeReady(id);
        }
        if (arena.getVote() != null) {
            arena.getVote().removeVoter(id);
        }
        clearGameItems(player);
        removeNoCollision(player);

        if (arena.getState() == DisasterArena.State.COUNTDOWN) {
            if (arena.getPlayers().size() < 2) {
                cancelStartTask("disaster:" + arena.getName());
                cancelCountdownSound("disaster:" + arena.getName());
                startCountdown.cancel("disaster:" + arena.getName());
                arena.setState(DisasterArena.State.WAITING);
                arena.broadcast("&c人数不足，开局取消。");
            }
        }
        if (arena.getState() == DisasterArena.State.LIVE) {
            if (wasAlive && arena.getAlive().size() <= 1) {
                Bukkit.getScheduler().runTask(plugin, () -> endGame(arena, false));
            }
        }
        if (arena.isEphemeral() && !arena.isLive()) {
            DisasterRoom room = rooms.byArena(arena.getName());
            if (room != null) {
                rooms.onPlayerLeave(room, player);
            }
        }

        HubAPI.clearGame(id);
        ArenaBorder.clear(player);
        player.setAllowFlight(false);
        player.setFlying(false);
        if (player.getGameMode() == GameMode.SPECTATOR) {
            player.setGameMode(GameMode.SURVIVAL);
        }
        if (!silent) {
            afterRespawnIfDead(player, () -> {
                player.setGameMode(GameMode.SURVIVAL);
                player.setHealth(20.0);
                player.setFoodLevel(20);
                HubAPI.teleportToLobby(player);
            });
        }
        if (!arena.isEphemeral() || rooms.byArena(arena.getName()) != null) {
            updateWaitCountdown(arena);
            reportArena(arena);
        }
        return true;
    }

    public void handleQuit(Player player) {
        leave(player, true);
    }

    private void clearGameItems(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            org.bukkit.inventory.ItemStack item = player.getInventory().getItem(slot);
            if (item == null) {
                continue;
            }
            if (com.disaster.util.GameItems.isLeaveBed(item)
                    || com.disaster.util.GameItems.isStartPaper(item)
                    || com.disaster.util.GameItems.isVoteItem(item)
                    || com.hub.util.ReadyItems.isReadyItem(item)) {
                player.getInventory().setItem(slot, null);
            }
        }
    }

    // ---------- 等待倒计时 ----------

    private WaitCountdown wait(DisasterArena arena) {
        return waits.computeIfAbsent(arena.getName(), name -> new WaitCountdown(plugin,
                new WaitCountdown.Host() {
                    @Override
                    public Collection<UUID> waitingPlayers() {
                        return arena.getPlayers();
                    }

                    @Override
                    public int minPlayers() {
                        return arena.getSettings().getMinPlayers();
                    }

                    @Override
                    public int maxPlayers() {
                        return arena.getSettings().getMaxPlayers();
                    }

                    @Override
                    public boolean hasOpQueued() {
                        for (UUID id : arena.getPlayers()) {
                            Player player = Bukkit.getPlayer(id);
                            if (player != null && (player.isOp()
                                    || player.hasPermission("disaster.admin"))) {
                                return true;
                            }
                        }
                        return false;
                    }

                    @Override
                    public void onTick(long secondsLeft) {
                        for (UUID id : arena.getPlayers()) {
                            Player player = Bukkit.getPlayer(id);
                            if (player != null) {
                                Chat.actionBar(player, "&6开始倒计时：&e" + secondsLeft + "s");
                            }
                        }
                    }

                    @Override
                    public void onMessage(String message) {
                        arena.broadcast(message);
                    }

                    @Override
                    public void onStart() {
                        Player opener = null;
                        for (UUID id : arena.getPlayers()) {
                            opener = Bukkit.getPlayer(id);
                            if (opener != null) {
                                break;
                            }
                        }
                        if (opener != null) {
                            start(opener, arena.getName());
                        }
                    }
                }).exemptFromGlobalSuppression());
    }

    private void updateWaitCountdown(DisasterArena arena) {
        if (arena.getState() == DisasterArena.State.WAITING) {
            wait(arena).update();
        } else {
            wait(arena).cancel();
        }
    }

    // ---------- 开局 ----------

    public boolean start(Player opener, String arenaName) {
        DisasterArena arena = arena(arenaName);
        if (arena == null) {
            return false;
        }
        if (arena.getState() == DisasterArena.State.LIVE
                || arena.getState() == DisasterArena.State.ENDING
                || arena.getState() == DisasterArena.State.SETTLING) {
            return false;
        }
        boolean adminStart = opener != null
                && (opener.isOp() || opener.hasPermission("disaster.admin"));
        int playerCount = arena.getPlayers().size();
        if (playerCount < 2 && !(adminStart && playerCount == 1)) {
            if (opener != null) {
                Chat.send(opener, "&c至少需要 2 名玩家才能开局（管理员可以单人开局）。");
            }
            return false;
        }
        if (arena.getState() == DisasterArena.State.WAITING) {
            arena.setState(DisasterArena.State.COUNTDOWN);
        }
        String key = "disaster:" + arena.getName();
        if (startTasks.containsKey(key)) {
            return true;
        }
        // MiniGameLib 配置里 freeze: true 时走它自己的倒计时（按配置时间/文案并锁移动）
        if (countdownFreeze()) {
            if (startCountdown.begin(key, new ArrayList<>(arena.getPlayers()),
                    () -> start(opener, arenaName))) {
                wait(arena).cancel();
                arena.broadcast("&e对局即将开始…");
                FileConfiguration cfg = libConfig();
                int seconds = cfg == null ? 3 : Math.max(1, cfg.getInt("countdown.seconds", 3));
                playCountdownSound(arena, key, seconds);
                return true;
            }
            beginLive(arena);
            return true;
        }
        // freeze: false 时自己起倒计时，准备阶段玩家可以自由走动
        FileConfiguration libCfg = libConfig();
        int total = libCfg == null ? 3 : Math.max(1, libCfg.getInt("countdown.seconds", 3));
        String titleTemplate = libCfg == null ? "&e游戏即将开始：{time}"
                : libCfg.getString("countdown.title", "&e游戏即将开始：{time}");
        String subtitle = libCfg == null ? "&7准备好"
                : libCfg.getString("countdown.subtitle", "&7准备好");
        wait(arena).cancel();
        arena.broadcast("&e对局即将开始…");
        final int[] left = {total};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (arena.getState() != DisasterArena.State.COUNTDOWN
                    || !startTasks.containsKey(key)) {
                cancelStartTask(key);
                return;
            }
            if (left[0] <= 0) {
                cancelStartTask(key);
                for (UUID id : arena.getPlayers()) {
                    Player player = Bukkit.getPlayer(id);
                    if (player != null) {
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING,
                                1.0f, 1.0f);
                        Chat.title(player, "&c&l末日降临", "&7活到最后", 1);
                    }
                }
                beginLive(arena);
                return;
            }
            for (UUID id : arena.getPlayers()) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    Chat.title(player,
                            titleTemplate.replace("{time}", String.valueOf(left[0])),
                            subtitle, 1);
                    // 每秒一声"叮"，音高固定不变
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING,
                            1.0f, 1.0f);
                }
            }
            left[0]--;
        }, 0L, 20L);
        startTasks.put(key, task);
        return true;
    }

    private FileConfiguration libConfig() {
        org.bukkit.plugin.Plugin lib = Bukkit.getPluginManager().getPlugin("MiniGameLib");
        return lib == null ? null : lib.getConfig();
    }

    private boolean countdownFreeze() {
        FileConfiguration cfg = libConfig();
        return cfg == null || cfg.getBoolean("countdown.freeze", true);
    }

    private void playCountdownSound(DisasterArena arena, String key, int seconds) {
        cancelCountdownSound(key);
        final int[] left = {seconds};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (left[0] < 0 || arena.getState() != DisasterArena.State.COUNTDOWN) {
                cancelCountdownSound(key);
                return;
            }
            for (UUID id : arena.getPlayers()) {
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    // 固定音调的"叮"
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING,
                            1.0f, 1.0f);
                }
            }
            left[0]--;
        }, 0L, 20L);
        countdownSounds.put(key, task);
    }

    private void cancelCountdownSound(String key) {
        BukkitTask task = countdownSounds.remove(key);
        if (task != null) {
            task.cancel();
        }
    }

    private void cancelStartTask(String key) {
        BukkitTask task = startTasks.remove(key);
        if (task != null) {
            task.cancel();
        }
    }

    private void beginLive(DisasterArena arena) {
        if (arena.getState() != DisasterArena.State.COUNTDOWN) {
            return;
        }
        if (!arena.getSnapshot().hasSnapshot() && !arena.isEphemeral()) {
            int blocks = arena.getSnapshot().capture();
            if (blocks > 0) {
                try {
                    arena.getSnapshot().saveFile();
                } catch (IOException ex) {
                    plugin.getLogger().warning("自动保存快照失败：" + ex.getMessage());
                }
                plugin.getLogger().warning("场地 " + arena.getName()
                        + " 没有快照，已按当前地图自动抓取 " + blocks + " 个方块（请确认地图是干净的）");
            }
        }
        wait(arena).cancel();
        cancelStartTask("disaster:" + arena.getName());
        cancelCountdownSound("disaster:" + arena.getName());
        startCountdown.cancel("disaster:" + arena.getName());

        List<String> selected = List.of();
        String voteText = null;
        VoteSession vote = arena.getVote();
        if (vote != null) {
            Map<String, String> displays = new LinkedHashMap<>();
            for (VoteOption option : vote.options()) {
                displays.put(option.id(), option.display());
            }
            selected = vote.resolve();
            arena.setVote(null);
            if (!selected.isEmpty()) {
                List<String> names = new ArrayList<>();
                for (String id : selected) {
                    names.add(displays.getOrDefault(id, id));
                }
                voteText = String.join("、", names);
            }
        }
        for (String id : selected) {
            GameModifier modifier = ModifierRegistry.create(id);
            if (modifier != null) {
                arena.getModifiers().add(modifier);
                modifier.apply(arena);
            }
        }

        arena.setState(DisasterArena.State.LIVE);
        arena.startRound();
        long now = System.currentTimeMillis();
        arena.setStartMillis(now);
        arena.setEndsAtMs(now + arena.getSettings().getGameSeconds() * 1000L);
        arena.setNextDisasterAtMs(now + arena.getSettings().getFirstDelaySeconds() * 1000L);
        arena.getAlive().clear();
        arena.getAlive().addAll(arena.getPlayers());
        arena.setStartPlayers(arena.getPlayers().size());
        arena.getDiedAt().clear();

        List<Location> spawnPool = new ArrayList<>(arena.getSpawns());
        java.util.Collections.shuffle(spawnPool, arena.getRandom());
        List<Player> participants = new ArrayList<>(arena.onlinePlayers());
        java.util.Collections.shuffle(participants, arena.getRandom());
        int spawnIndex = 0;
        for (Player player : participants) {
            HubAPI.setPlaying(player.getUniqueId(), GAME);
            clearGameItems(player);
            player.getInventory().clear();
            player.setGameMode(GameMode.SURVIVAL);
            player.setHealth(20.0);
            player.setFoodLevel(20);
            player.setFireTicks(0);
            player.getActivePotionEffects().forEach(effect ->
                    player.removePotionEffect(effect.getType()));
            Location spawn = spawnPool.isEmpty()
                    ? arena.getLobby()
                    : spawnPool.get(spawnIndex % spawnPool.size());
            spawnIndex++;
            if (spawn != null) {
                player.teleport(spawn);
            }
            ArenaBorder.apply(player, arena);
            Chat.title(player, "&c&l末日降临", "&7活到最后");
        }
        arena.broadcast("&c&l灾难即将降临 &7——活到最后！");
        if (voteText != null) {
            final String result = voteText;
            arena.broadcast("&e本局规则投票：&f" + result);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!arena.isLive()) {
                    return;
                }
                for (Player player : arena.onlinePlayers()) {
                    Chat.title(player, "&e&l本局规则", "&f" + result, 3);
                }
            }, 30L);
        }

        LootService loot = new LootService(plugin, arena);
        loot.start();
        loots.put(arena.getName(), loot);

        BukkitTask old = liveTasks.remove(arena.getName());
        if (old != null) {
            old.cancel();
        }
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin,
                () -> tickLive(arena), 20L, 20L);
        liveTasks.put(arena.getName(), task);
        reportArena(arena);
    }

    // ---------- 每秒推进 ----------

    private void tickLive(DisasterArena arena) {
        if (!arena.isLive()) {
            return;
        }
        DisasterScheduler.tick(arena, plugin);

        LootService loot = loots.get(arena.getName());
        if (loot != null) {
            loot.tick();
        }

        int second = (int) ((System.currentTimeMillis() - arena.getStartMillis()) / 1000L);
        for (GameModifier modifier : new ArrayList<>(arena.getModifiers())) {
            try {
                modifier.tick(arena, second);
            } catch (Throwable t) {
                plugin.getLogger().warning("修正 " + modifier.id() + " tick 失败: " + t);
            }
        }

        // 兜底：卡在死亡界面的玩家强制重生，避免"灵魂出窍"卡住道具
        for (UUID id : new ArrayList<>(arena.getPlayers())) {
            Player dead = Bukkit.getPlayer(id);
            if (dead != null && dead.isDead()) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (dead.isOnline() && dead.isDead()) {
                        dead.spigot().respawn();
                    }
                });
            }
        }
        // 自愈：存活玩家若被错误留在旁观模式，立即恢复生存
        for (Player player : new ArrayList<>(arena.alivePlayers())) {
            if (player.getGameMode() == GameMode.SPECTATOR) {
                player.setGameMode(GameMode.SURVIVAL);
            }
        }
        double margin = arena.getSettings().getRegionMargin();
        for (Player player : new ArrayList<>(arena.alivePlayers())) {
            Location loc = player.getLocation();
            if (loc.getY() < arena.getMinY() - 8 || !arena.isInside(loc, margin)) {
                arena.tagPlayer(player.getUniqueId(), "out-of-bounds", 3000L);
                player.setHealth(0.0);
            }
        }
        sweepDroppedItems(arena);

        if (arena.getStartPlayers() > 1 && arena.getAlive().size() <= 1) {
            endGame(arena, false);
            return;
        }
        if (arena.getStartPlayers() <= 1 && arena.getAlive().isEmpty()) {
            endGame(arena, false);
            return;
        }
        if (System.currentTimeMillis() >= arena.getEndsAtMs()) {
            endGame(arena, true);
            return;
        }
        updateSidebar(arena);
        reportArena(arena);
    }

    /** 清掉场地水平范围内、非空投产生的掉落物（包括掉到场地下方/外面的）。 */
    private void sweepDroppedItems(DisasterArena arena) {
        org.bukkit.World world = arena.getWorld();
        if (world == null) {
            return;
        }
        for (org.bukkit.entity.Entity entity : new ArrayList<>(world.getEntities())) {
            if (!(entity instanceof org.bukkit.entity.Item)) {
                continue;
            }
            if (com.disaster.util.EntityTag.get(entity,
                    com.disaster.util.EntityTag.LOOT) != null) {
                continue;
            }
            // 玩家刚挖出来的方块留 2 秒，方便顺手捡起
            if (((org.bukkit.entity.Item) entity).getTicksLived() < 40) {
                continue;
            }
            if (arena.containsColumn(entity.getLocation(), 4)) {
                entity.remove();
            }
        }
    }

    private void updateSidebar(DisasterArena arena) {
        List<LiveSidebar.Line> lines = new ArrayList<>();
        int score = 100;
        lines.add(new LiveSidebar.Line(side("&7剩余时间 &f"
                + com.disaster.util.RoundUtil.clock(arena.getRemainingSeconds())), score--));
        lines.add(new LiveSidebar.Line(side("&7存活 &f" + arena.getAlive().size()
                + "&7/&f" + arena.getPlayers().size()), score--));
        // 灾难优先展示（侧边栏最多约 15 行）
        for (com.disaster.disaster.ActiveDisaster active : arena.getActiveDisasters()) {
            if (lines.size() >= 12) {
                break;
            }
            lines.add(new LiveSidebar.Line(side("&" + disasterColor(active.def().id())
                    + "● " + active.def().display()), score--));
        }
        for (String ended : arena.getEndedDisasters(0).keySet()) {
            if (lines.size() >= 13) {
                break;
            }
            lines.add(new LiveSidebar.Line(side("&7&m" + ended + "&r"), score--));
        }
        sidebar.update("disaster:" + arena.getName(), "&c&l末日降临",
                new ArrayList<>(arena.getPlayers()), lines);
    }

    private static final String[] DISASTER_COLORS = {
            "c", "6", "e", "a", "b", "d", "9", "f", "3", "5"
    };

    private static String disasterColor(String id) {
        return DISASTER_COLORS[Math.floorMod(id.hashCode(), DISASTER_COLORS.length)];
    }

    /** LiveSidebar 的条目不会自动转换 & 颜色码，必须传 § 文本。 */
    private static String side(String text) {
        return Chat.toLegacy(Chat.color(text));
    }

    // ---------- 死亡 ----------

    public void onDeath(DisasterArena arena, Player player) {
        if (!arena.isLive()) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!arena.getAlive().remove(id)) {
            return;
        }
        arena.getDiedAt().put(id, System.currentTimeMillis());
        addStat("deaths", id);

        DisasterArena.DeathTag tag = arena.deathTag(id);
        String disasterId = tag == null ? null : tag.disasterId();
        UUID killer = tag == null ? null : tag.killer();
        if (killer != null) {
            arena.getKills().merge(killer, 1, Integer::sum);
            addStat("kills", killer);
        }
        String message = messages.death(player, killer, disasterId);
        arena.broadcast(message);

        long survival = Math.max(0,
                (System.currentTimeMillis() - arena.getJoinedAt().getOrDefault(id, System.currentTimeMillis())) / 1000L);
        if (data != null) {
            int best = getBestSurvival(id);
            if (survival > best) {
                data.set("survival." + id, (int) survival);
                saveData();
            }
        }
    }

    public void onRespawn(DisasterArena arena, Player player) {
        // 只在对局进行中把死亡玩家转成旁观；结算/回大厅后绝不能补设 SPECTATOR
        if (arena == null || arena.getState() != DisasterArena.State.LIVE) {
            return;
        }
        if (!arena.isInGame(player.getUniqueId())) {
            return;
        }
        Location spot = arena.getSpectatorSpot();
        if (spot != null) {
            player.teleport(spot);
        }
        ArenaBorder.apply(player, arena);
        final int round = arena.getRound();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (arena.getRound() != round
                    || arena.getState() != DisasterArena.State.LIVE
                    || !arena.isInGame(player.getUniqueId())) {
                return;
            }
            // 只有真正死亡的才转旁观；如果已经复活成存活状态，强制恢复生存
            if (arena.isAlive(player.getUniqueId())) {
                player.setGameMode(GameMode.SURVIVAL);
            } else {
                player.setGameMode(GameMode.SPECTATOR);
            }
        });
    }

    /**
     * 死亡重生后的兜底：如果这一死让对局当场结算（最后一个存活者被炸死），
     * endGame 的传送会因为玩家还在死亡界面而失效；等他重生的落点是场地世界默认出生点、
     * 对局状态已清空，就会出现“物品点不动但还能和场景交互”。这里把人收回大厅。
     */
    /** 死人改状态/传送会卡在死亡界面（别人看到"灵魂出窍"），先强制重生再执行操作。 */
    private void afterRespawnIfDead(Player player, Runnable action) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!player.isDead()) {
            action.run();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (player.isDead()) {
                player.spigot().respawn();
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    action.run();
                }
            }, 2L);
        });
    }

    public void normalizeRespawn(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        // 在别的小游戏里（活着或观战）不要动
        String game = HubAPI.gameOf(player.getUniqueId());
        if (game != null && !GAME.equals(game)) {
            return;
        }
        DisasterArena arena = arenaOf(player);
        if (arena != null && arena.getState() == DisasterArena.State.LIVE
                && arena.isInGame(player.getUniqueId())) {
            return;
        }
        if (player.getGameMode() != GameMode.SURVIVAL) {
            player.setGameMode(GameMode.SURVIVAL);
        }
        player.setAllowFlight(false);
        player.setFlying(false);
        player.setHealth(20.0);
        player.setFoodLevel(20);
        HubAPI.clearGame(player.getUniqueId());
        Location lobby = HubAPI.getLobby();
        if (lobby != null && lobby.getWorld() != null
                && player.getWorld() != lobby.getWorld()) {
            HubAPI.teleportToLobby(player);
        }
    }

    // ---------- 结算 ----------

    public void endGame(DisasterArena arena, boolean timeUp) {
        if (!arena.isLive() || arena.isFinishing()) {
            return;
        }
        arena.setFinishing(true);
        arena.setState(DisasterArena.State.ENDING);

        BukkitTask task = liveTasks.remove(arena.getName());
        if (task != null) {
            task.cancel();
        }
        for (ActiveDisaster active : new ArrayList<>(arena.getActiveDisasters())) {
            try {
                active.disaster().stop(active.context());
            } catch (Throwable t) {
                plugin.getLogger().warning("灾难 " + active.def().id() + " 收尾失败: " + t);
            }
            active.context().cleanup();
        }
        arena.getActiveDisasters().clear();

        LootService loot = loots.remove(arena.getName());
        if (loot != null) {
            loot.clear();
        }
        for (GameModifier modifier : new ArrayList<>(arena.getModifiers())) {
            try {
                modifier.revert(arena);
            } catch (Throwable t) {
                plugin.getLogger().warning("修正 " + modifier.id() + " 还原失败: " + t);
            }
        }
        arena.getModifiers().clear();

        List<UUID> firsts = new ArrayList<>(arena.getAlive());
        List<UUID> seconds = new ArrayList<>();
        List<UUID> thirds = new ArrayList<>();
        // 狼人：必须活到最后且亲手击杀其余所有玩家才算获胜，否则按普通规则结算
        UUID wolf = arena.getWerewolf();
        if (wolf != null && firsts.contains(wolf)
                && arena.getKills().getOrDefault(wolf, 0) >= arena.getStartPlayers() - 1) {
            firsts.clear();
            firsts.add(wolf);
            seconds.clear();
            thirds.clear();
        } else if (firsts.isEmpty() && arena.getStartPlayers() > 1) {
            List<UUID> ranked = rankDead(arena);
            if (!ranked.isEmpty()) {
                firsts.add(ranked.get(0));
            }
            for (int i = 1; i < ranked.size() && seconds.size() < 2; i++) {
                seconds.add(ranked.get(i));
            }
        }

        List<String> frameLines = new ArrayList<>();
        frameLines.add("&b&l末日降临");
        if (timeUp) {
            frameLines.add("&7时间到！按存活状态与血量排名。");
        }
        if (!firsts.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (UUID id : firsts) {
                Player player = Bukkit.getPlayer(id);
                names.append(player != null ? player.getName() : "?").append(" ");
                addStat("wins", id);
            }
            frameLines.add("&6&l幸存者：&f" + names.toString().trim());
            ArcadeBridge.report("disaster", firsts, seconds, thirds);
        } else {
            frameLines.add("&7本局没有产生获胜者。");
        }
        for (UUID id : arena.getPlayers()) {
            addStat("games", id);
        }
        saveData();

        // 结算框固定 10 行：1 行顶边 + 8 行内容/空行 + 1 行底边，标题也放在中间
        arena.broadcast(ChatFrame.border("&b"));
        int slots = 8;
        int offset = Math.max(0, (slots - frameLines.size()) / 2);
        for (int i = 0; i < slots; i++) {
            int index = i - offset;
            if (index >= 0 && index < frameLines.size()) {
                arena.broadcast(ChatFrame.line(frameLines.get(index)));
            } else {
                arena.broadcast(" ");
            }
        }
        arena.broadcast(ChatFrame.border("&b"));

        sidebar.hide("disaster:" + arena.getName());

        for (UUID id : new ArrayList<>(arena.getPlayers())) {
            Player player = Bukkit.getPlayer(id);
            playerArena.remove(id);
            HubAPI.clearGame(id);
            removeNoCollision(player);
            if (player != null && player.isOnline()) {
                afterRespawnIfDead(player, () -> {
                    player.setGameMode(GameMode.SURVIVAL);
                    player.setHealth(20.0);
                    player.getInventory().clear();
                    player.setFireTicks(0);
                    player.getActivePotionEffects().forEach(effect ->
                            player.removePotionEffect(effect.getType()));
                    org.bukkit.attribute.AttributeInstance scale =
                            player.getAttribute(org.bukkit.attribute.Attribute.SCALE);
                    if (scale != null) {
                        scale.setBaseValue(1.0);
                    }
                    player.setGravity(true);
                    player.setAllowFlight(false);
                    player.setFlying(false);
                    ArenaBorder.clear(player);
                    HubAPI.teleportToLobby(player);
                    // 结算后下一 tick 再兜底一次，清掉任何延迟任务残留的旁观/飞行状态
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline() && arenaOf(player) == null) {
                            player.setGameMode(GameMode.SURVIVAL);
                            player.setAllowFlight(false);
                            player.setFlying(false);
                        }
                    });
                });
            }
        }
        arena.getPlayers().clear();
        arena.getAlive().clear();
        arena.getNames().clear();
        arena.getKills().clear();
        arena.getJoinedAt().clear();
        arena.getDiedAt().clear();

        if (arena.isEphemeral()) {
            DisasterRoom room = rooms.byArena(arena.getName());
            if (room != null) {
                rooms.release(room);
            }
            arena.resetRoundState();
            arena.setState(DisasterArena.State.WAITING);
            arena.setFinishing(false);
            return;
        }

        arena.getSnapshot().clearEntities();
        arena.setState(DisasterArena.State.SETTLING);
        int perTick = plugin.getConfig().getInt("restore.blocks-per-tick", 8192);
        arena.getSnapshot().startRestore(perTick, () -> {
            arena.resetRoundState();
            arena.setState(DisasterArena.State.WAITING);
            arena.setFinishing(false);
            reportArena(arena);
            updateWaitCountdown(arena);
            plugin.getLogger().info("场地 " + arena.getName() + " 已还原");
        });
    }

    private List<UUID> rankDead(DisasterArena arena) {
        List<UUID> ranked = new ArrayList<>(arena.getPlayers());
        ranked.removeIf(id -> arena.getAlive().contains(id));
        ranked.sort(Comparator.<UUID>comparingLong(id ->
                        arena.getDiedAt().getOrDefault(id, 0L)).reversed()
                .thenComparing(Comparator.<UUID>comparingInt(id ->
                        arena.getKills().getOrDefault(id, 0)).reversed()));
        return ranked;
    }

    public boolean stop(DisasterArena arena) {
        if (arena == null || !arena.isLive()) {
            return false;
        }
        endGame(arena, false);
        ArcadeBridge.aborted("disaster");
        return true;
    }

    // ---------- 工具 ----------

    private void addStat(String key, UUID id) {
        if (data == null || id == null) {
            return;
        }
        int value = data.getInt(key + "." + id, 0) + 1;
        data.set(key + "." + id, value);
    }

    private void saveData() {
        if (data == null) {
            return;
        }
        try {
            PlayerStats.save(NAMESPACE, data);
        } catch (IOException ex) {
            plugin.getLogger().warning("保存玩家记录失败：" + ex.getMessage());
        }
    }

    public void reportArena(DisasterArena arena) {
        if (!HubAPI.isReady() || arena.isTemplate()) {
            return;
        }
        GameState state = arena.getState() == DisasterArena.State.LIVE
                ? GameState.PLAYING : GameState.WAITING;
        String extra = null;
        if (arena.getState() == DisasterArena.State.LIVE) {
            extra = "存活 " + arena.getAlive().size() + "/" + arena.getPlayers().size();
        }
        HubAPI.setArena(GAME, arena.getName(), state, arena.getPlayers().size(), extra);
        HubAPI.setArenaSpectator(GAME, arena.getName(), arena.getSpectatorSpot());
    }

    public Random random() {
        return new Random();
    }
}
