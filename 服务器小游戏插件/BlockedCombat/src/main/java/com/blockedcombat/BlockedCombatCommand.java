package com.blockedcombat;

import com.hub.util.Chat;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** /bc 命令（别名 /kbg）。玩家只走房间菜单；蓝本配置是 OP 命令。 */
public class BlockedCombatCommand implements CommandExecutor, TabCompleter {

    private final BlockedCombatPlugin plugin;
    private final Map<UUID, String> editing = new LinkedHashMap<>();

    public BlockedCombatCommand(BlockedCombatPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isAdmin(Player p) {
        return p.isOp() || p.hasPermission("bc.admin");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        BlockedCombatManager m = plugin.getManager();
        boolean admin = sender instanceof Player p ? isAdmin(p) : true;
        if (args.length == 0) {
            menu(sender);
            return true;
        }
        String sub = args[0].toLowerCase();
        switch (sub) {
            case "menu", "rooms" -> {
                menu(sender);
                return true;
            }
            case "join" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc join <房间号>");
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c只有玩家能加入房间。");
                    return true;
                }
                joinRoom(p, args[1]);
                return true;
            }
            case "leave" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c只有玩家能离开房间。");
                    return true;
                }
                m.leave(p);
                return true;
            }
            case "list" -> {
                list(sender);
                return true;
            }
            case "room" -> {
                room(sender, args);
                return true;
            }
            case "start" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c请用 /bc room start <房间号>。");
                    return true;
                }
                BlockedCombatRoom room = roomArg(p, args, 1);
                if (room == null) {
                    return true;
                }
                if (!room.isHost(p.getUniqueId()) && !isAdmin(p)) {
                    Chat.send(sender, "&c只有房主或管理员可以开始。");
                    return true;
                }
                m.start(p, room.arena().getName());
                return true;
            }
            case "stop" -> {
                if (!admin) {
                    noPerm(sender);
                    return true;
                }
                if (args.length >= 2) {
                    BlockedCombatRoom room = m.getRooms().byId(args[1]);
                    if (room == null) {
                        Chat.send(sender, "&c房间不存在。");
                        return true;
                    }
                    stopRoom(room);
                    Chat.send(sender, "&a已结束房间 &e" + room.id() + "&a。");
                } else if (sender instanceof Player p) {
                    BlockedCombatRoom room = m.getRooms().roomOf(p);
                    if (room == null) {
                        Chat.send(sender, "&c你不在任何房间。");
                        return true;
                    }
                    stopRoom(room);
                    Chat.send(sender, "&a已结束房间 &e" + room.id() + "&a。");
                } else {
                    Chat.send(sender, "&c用法：/bc stop <房间号>");
                }
                return true;
            }
            case "stats" -> {
                stats(sender, args, admin);
                return true;
            }
            case "reload" -> {
                if (!admin) {
                    noPerm(sender);
                    return true;
                }
                if (m.hasPlayers()) {
                    Chat.send(sender, "&c有玩家在场，不能重载配置。");
                    return true;
                }
                m.reload();
                Chat.send(sender, "&a配置已重新载入。");
                return true;
            }
            case "create", "remove", "rename", "edit", "pos1", "pos2", "lobby", "spectator",
                    "mode", "teams", "save" -> {
                blueprint(sender, sub, args, admin);
                return true;
            }
            case "help" -> help(sender);
            default -> Chat.send(sender, "&c未知子命令。");
        }
        return true;
    }

    // ---------- 房间 ----------

    private void room(CommandSender sender, String[] args) {
        BlockedCombatManager m = plugin.getManager();
        if (args.length < 2) {
            Chat.send(sender, "&c用法：/bc room create|join|leave|start|stop|list|info");
            return;
        }
        String action = args[1].toLowerCase();
        switch (action) {
            case "create" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c只有玩家能创建房间。");
                    return;
                }
                if (args.length < 3) {
                    Chat.send(sender, "&c用法：/bc room create <蓝本> [ffa|team2|team3|team4]");
                    return;
                }
                BlockedCombatArena blueprint = m.getArena(args[2]);
                if (blueprint == null) {
                    Chat.send(sender, "&c蓝本不存在。");
                    return;
                }
                if (m.getRooms().roomOf(p) != null) {
                    Chat.send(sender, "&c你已经在房间里了，先 /bc leave。");
                    return;
                }
                BlockedCombatArena.Mode mode = blueprint.getMode();
                int teams = blueprint.getTeams();
                if (args.length >= 4) {
                    String choice = args[3].toLowerCase();
                    if (choice.equals("ffa") || choice.equals("solo")) {
                        mode = BlockedCombatArena.Mode.FFA;
                    } else if (choice.startsWith("team")) {
                        mode = BlockedCombatArena.Mode.TEAM;
                        try {
                            teams = Math.max(2, Math.min(4, Integer.parseInt(choice.substring(4))));
                        } catch (NumberFormatException ex) {
                            Chat.send(sender, "&c队伍模式写 team2 / team3 / team4。");
                            return;
                        }
                    } else {
                        Chat.send(sender, "&c模式只能是 ffa、team2、team3、team4。");
                        return;
                    }
                }
                try {
                    BlockedCombatRoom room = m.getRooms().create(p, blueprint, mode, teams);
                    Chat.send(sender, "&a房间已创建：&e" + room.id() + "&7（"
                            + modeText(mode, teams) + "）");
                    Chat.send(sender, "&7其他玩家可用 &f/bc join " + room.id() + " &7或打开菜单加入。");
                } catch (BlockedCombatRooms.RoomException ex) {
                    Chat.send(sender, "&c无法创建房间：" + ex.getMessage());
                }
            }
            case "join" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c只有玩家能加入房间。");
                    return;
                }
                if (args.length < 3) {
                    Chat.send(sender, "&c用法：/bc room join <房间号>");
                    return;
                }
                joinRoom(p, args[2]);
            }
            case "leave" -> {
                if (sender instanceof Player p) {
                    m.leave(p);
                } else {
                    Chat.send(sender, "&c只有玩家能离开房间。");
                }
            }
            case "start" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c只有玩家能开始房间。");
                    return;
                }
                BlockedCombatRoom room = args.length >= 3
                        ? m.getRooms().byId(args[2]) : m.getRooms().roomOf(p);
                if (room == null) {
                    Chat.send(sender, "&c房间不存在。");
                    return;
                }
                if (!room.isHost(p.getUniqueId()) && !isAdmin(p)) {
                    Chat.send(sender, "&c只有房主或管理员可以开始。");
                    return;
                }
                m.start(p, room.arena().getName());
            }
            case "stop" -> {
                if (!(sender instanceof Player p ? isAdmin(p) : true)) {
                    noPerm(sender);
                    return;
                }
                BlockedCombatRoom room = args.length >= 3
                        ? m.getRooms().byId(args[2])
                        : (sender instanceof Player p ? m.getRooms().roomOf(p) : null);
                if (room == null) {
                    Chat.send(sender, "&c房间不存在。");
                    return;
                }
                stopRoom(room);
                Chat.send(sender, "&a已结束房间 &e" + room.id() + "&a。");
            }
            case "list" -> list(sender);
            case "info" -> {
                BlockedCombatRoom room = args.length >= 3
                        ? m.getRooms().byId(args[2])
                        : (sender instanceof Player p ? m.getRooms().roomOf(p) : null);
                if (room == null) {
                    Chat.send(sender, "&c房间不存在。");
                    return;
                }
                Chat.send(sender, "&6房间 &e" + room.id() + " &7| 蓝本 &f" + room.blueprint().getName()
                        + " &7| " + modeText(room.arena().getMode(), room.arena().getTeams())
                        + " &7| " + status(room) + " &7| 人数 &f" + room.arena().getPlayers().size()
                        + "/" + m.maxPlayers() + " &7| 房主 &f" + hostName(room));
            }
            default -> Chat.send(sender, "&c用法：/bc room create|join|leave|start|stop|list|info");
        }
    }

    private void joinRoom(Player p, String id) {
        BlockedCombatRoom room = plugin.getManager().getRooms().byId(id);
        if (room == null) {
            Chat.send(p, "&c房间不存在或已结束。");
            return;
        }
        if (plugin.getManager().join(p, room.arena().getName())) {
            Chat.send(p, "&a已加入房间 &e" + room.id() + "&a。");
        }
    }

    private void stopRoom(BlockedCombatRoom room) {
        BlockedCombatManager m = plugin.getManager();
        BlockedCombatArena arena = room.arena();
        if (arena.getState() == BlockedCombatArena.State.RUNNING) {
            m.stop(arena);
        } else {
            for (UUID id : new ArrayList<>(arena.getPlayers())) {
                Player p = plugin.getServer().getPlayer(id);
                if (p != null) {
                    m.leave(p);
                }
            }
            if (m.getRooms().byId(room.id()) != null) {
                m.getRooms().removeRoom(room);
            }
        }
    }

    private BlockedCombatRoom roomArg(Player p, String[] args, int index) {
        BlockedCombatManager m = plugin.getManager();
        BlockedCombatRoom room = args.length > index ? m.getRooms().byId(args[index]) : m.getRooms().roomOf(p);
        if (room == null) {
            Chat.send(p, "&c房间不存在。");
        }
        return room;
    }

    // ---------- 蓝本 ----------

    private void blueprint(CommandSender sender, String sub, String[] args, boolean admin) {
        if (!admin) {
            noPerm(sender);
            return;
        }
        BlockedCombatManager m = plugin.getManager();
        switch (sub) {
            case "create" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc create <蓝本名>");
                    return;
                }
                if (m.createArena(args[1])) {
                    if (sender instanceof Player p) {
                        editing.put(p.getUniqueId(), args[1]);
                    }
                    Chat.send(sender, "&a已创建蓝本 &e" + args[1] + "&a。下一步：/bc pos1、/bc pos2、/bc lobby、/bc save。");
                } else {
                    Chat.send(sender, "&c蓝本已存在，或名字不合法（1~20 个中英文/数字/下划线/短横线）。");
                }
            }
            case "remove" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc remove <蓝本名>");
                    return;
                }
                if (m.removeArena(args[1])) {
                    Chat.send(sender, "&a已删除蓝本 &e" + args[1] + "&a。");
                } else {
                    Chat.send(sender, "&c删除失败：蓝本不存在、有房间在使用，或名字不合法。");
                }
            }
            case "rename" -> {
                if (args.length < 3) {
                    Chat.send(sender, "&c用法：/bc rename <旧名> <新名>");
                    return;
                }
                if (m.renameArena(args[1], args[2])) {
                    for (Map.Entry<UUID, String> e : editing.entrySet()) {
                        if (e.getValue().equals(args[1])) {
                            e.setValue(args[2]);
                        }
                    }
                    Chat.send(sender, "&a已将蓝本 &e" + args[1] + "&a 改名为 &e" + args[2] + "&a。");
                } else {
                    Chat.send(sender, "&c改名失败：蓝本不存在、新名重复/不合法，或有房间在使用。");
                }
            }
            case "edit" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc edit <蓝本名>");
                    return;
                }
                if (m.getArena(args[1]) == null) {
                    Chat.send(sender, "&c蓝本不存在。");
                    return;
                }
                if (sender instanceof Player p) {
                    editing.put(p.getUniqueId(), args[1]);
                }
                Chat.send(sender, "&a已进入 &e" + args[1] + "&a 编辑。");
            }
            case "pos1", "pos2", "lobby", "spectator" -> {
                if (!(sender instanceof Player p)) {
                    Chat.send(sender, "&c该命令需要玩家执行。");
                    return;
                }
                BlockedCombatArena a = editing(p);
                if (a == null) {
                    return;
                }
                if (sub.equals("pos1")) {
                    if (a.getPos2() != null && !a.getPos2().getWorld().equals(p.getWorld())) {
                        Chat.send(sender, "&c两个对角必须在同一个世界。");
                        return;
                    }
                    a.setPos1(p.getLocation());
                    m.saveAll();
                    Chat.send(sender, "&a对角 1：&e" + shortLoc(p.getLocation()));
                } else if (sub.equals("pos2")) {
                    if (a.getPos1() != null && !a.getPos1().getWorld().equals(p.getWorld())) {
                        Chat.send(sender, "&c两个对角必须在同一个世界。");
                        return;
                    }
                    a.setPos2(p.getLocation());
                    m.saveAll();
                    Chat.send(sender, "&a对角 2：&e" + shortLoc(p.getLocation())
                            + "&a。区域 &e" + (a.maxX() - a.minX() + 1) + "×"
                            + (a.maxY() - a.minY() + 1) + "×" + (a.maxZ() - a.minZ() + 1) + "&a。");
                } else if (sub.equals("lobby")) {
                    a.setLobby(p.getLocation());
                    m.saveAll();
                    Chat.send(sender, "&a等待点已设为 &e" + shortLoc(p.getLocation())
                            + "&a（必须在蓝本区域外）。");
                } else {
                    a.setSpectator(p.getLocation());
                    m.saveAll();
                    Chat.send(sender, "&a观战落点已设为 &e" + shortLoc(p.getLocation()) + "&a。");
                }
            }
            case "mode" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc mode team|ffa");
                    return;
                }
                BlockedCombatArena a = editing(sender);
                if (a == null) {
                    return;
                }
                if (args[1].equalsIgnoreCase("team")) {
                    a.setMode(BlockedCombatArena.Mode.TEAM);
                } else if (args[1].equalsIgnoreCase("ffa")) {
                    a.setMode(BlockedCombatArena.Mode.FFA);
                } else {
                    Chat.send(sender, "&c模式只能是 team 或 ffa。");
                    return;
                }
                m.saveAll();
                Chat.send(sender, "&a蓝本默认模式：&e" + a.getMode());
            }
            case "teams" -> {
                if (args.length < 2) {
                    Chat.send(sender, "&c用法：/bc teams <2-4>");
                    return;
                }
                BlockedCombatArena a = editing(sender);
                if (a == null) {
                    return;
                }
                try {
                    int n = Integer.parseInt(args[1]);
                    if (n < 2 || n > 4) {
                        throw new NumberFormatException();
                    }
                    a.setTeams(n);
                    m.saveAll();
                    Chat.send(sender, "&a蓝本默认最多 &e" + n + "&a 队。");
                } catch (NumberFormatException ex) {
                    Chat.send(sender, "&c队伍数需在 2~4 之间。");
                }
            }
            case "save" -> {
                BlockedCombatArena a = editing(sender);
                if (a == null) {
                    return;
                }
                m.saveAll();
                Chat.send(sender, "&a蓝本 &e" + a.getName() + "&a 已保存。");
            }
            default -> {
            }
        }
    }

    private BlockedCombatArena editing(Player p) {
        String name = editing.get(p.getUniqueId());
        if (name == null) {
            Chat.send(p, "&c请先 /bc create 或 /bc edit <蓝本名>。");
            return null;
        }
        BlockedCombatArena arena = plugin.getManager().getArena(name);
        if (arena == null) {
            editing.remove(p.getUniqueId());
            Chat.send(p, "&c蓝本已被删除。");
            return null;
        }
        return arena;
    }

    private BlockedCombatArena editing(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            Chat.send(sender, "&c该命令需要玩家执行。");
            return null;
        }
        return editing(p);
    }

    // ---------- 列表 / 战绩 / 帮助 ----------

    private void menu(CommandSender sender) {
        if (!(sender instanceof Player p)) {
            Chat.send(sender, "&c只有玩家能打开房间菜单。");
            return;
        }
        BlockedCombatMenu.openMain(plugin, p);
    }

    private void list(CommandSender sender) {
        BlockedCombatManager m = plugin.getManager();
        if (m.getRooms().all().isEmpty()) {
            Chat.send(sender, "&7当前没有房间。");
        } else {
            Chat.send(sender, "&6====== 房间列表 ======");
            for (BlockedCombatRoom room : m.getRooms().all()) {
                Chat.send(sender, "&e" + room.id() + " &7| &f" + room.blueprint().getName()
                        + " &7| " + modeText(room.arena().getMode(), room.arena().getTeams())
                        + " &7| " + status(room) + " &7| &f" + room.arena().getPlayers().size()
                        + "/" + m.maxPlayers() + " &7| 房主 &f" + hostName(room));
            }
        }
        if (sender instanceof Player p ? isAdmin(p) : true) {
            Chat.send(sender, "&6------ 蓝本（OP） ------");
            if (m.getArenas().isEmpty()) {
                Chat.send(sender, "&7暂无蓝本：/bc create <名字> 后配置 pos1/pos2/lobby。");
            }
            for (BlockedCombatArena a : m.getArenas().values()) {
                Chat.send(sender, "&e" + a.getName() + " &7| "
                        + (a.isReady() ? "&a可用" : "&c未配置完整")
                        + " &7| " + modeText(a.getMode(), a.getTeams())
                        + " &7| 尺寸 " + (a.maxX() - a.minX() + 1) + "×"
                        + (a.maxY() - a.minY() + 1) + "×" + (a.maxZ() - a.minZ() + 1));
            }
        }
    }

    private void stats(CommandSender sender, String[] args, boolean admin) {
        BlockedCombatManager m = plugin.getManager();
        if (!(sender instanceof Player p)) {
            Chat.send(sender, "&c该命令需要玩家执行。");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
            if (!admin) {
                noPerm(sender);
                return;
            }
            m.resetStats();
            Chat.send(sender, "&a已清空全部战绩记录。");
            return;
        }
        Player target = p;
        if (args.length >= 2) {
            target = plugin.getServer().getPlayerExact(args[1]);
            if (target == null) {
                Chat.send(sender, "&c玩家不在线。");
                return;
            }
        }
        UUID id = target.getUniqueId();
        Chat.send(sender, "&6" + target.getName() + " 的 " + BlockedCombatManager.GAME + " 战绩："
                + "&e胜场 &f" + m.getStat("wins", id)
                + " &6击杀 &f" + m.getStat("kills", id)
                + " &6死亡 &f" + m.getStat("deaths", id)
                + " &6局数 &f" + m.getStat("games", id));
    }

    private String status(BlockedCombatRoom room) {
        BlockedCombatArena arena = room.arena();
        if (arena.isFilling()) {
            return "生成地图中";
        }
        return arena.getState() == BlockedCombatArena.State.RUNNING ? "对局中" : "等待中";
    }

    private String modeText(BlockedCombatArena.Mode mode, int teams) {
        return mode == BlockedCombatArena.Mode.TEAM ? "团队 " + teams + " 队" : "单人混战";
    }

    private String hostName(BlockedCombatRoom room) {
        Player online = plugin.getServer().getPlayer(room.host());
        if (online != null) {
            return online.getName();
        }
        String name = plugin.getServer().getOfflinePlayer(room.host()).getName();
        return name == null ? "未知" : name;
    }

    private String shortLoc(Location loc) {
        return loc.getWorld().getName() + " " + loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ();
    }

    private void help(CommandSender sender) {
        boolean admin = sender instanceof Player p ? isAdmin(p) : true;
        Chat.send(sender, "&6====== 惊天矿工团 /bc ======");
        Chat.send(sender, "&e/bc menu&f 房间菜单（创建/加入）  &e/bc join <房间号>&f 加入  &e/bc leave&f 离开");
        Chat.send(sender, "&e/bc room create <蓝本> [ffa|team2|team3|team4]&f 创建房间");
        Chat.send(sender, "&e/bc room start|stop|info [房间号]&f 开始/结束/查看  &e/bc room list&f 列表");
        Chat.send(sender, "&e/bc list&f 房间与蓝本  &e/bc stats [玩家]&f 战绩  &e/bc help");
        if (admin) {
            Chat.send(sender, "&6-- OP 蓝本配置 --");
            Chat.send(sender, "&e/bc create/edit/remove/rename <蓝本>&f 创建/编辑/删除/改名");
            Chat.send(sender, "&e/bc pos1&f / &e/bc pos2&f 框出蓝本最大区域  &e/bc lobby&f 等待点  &e/bc spectator&f 观战点");
            Chat.send(sender, "&e/bc mode team|ffa&f 默认模式  &e/bc teams <2-4>&f 默认队数  &e/bc save&f 保存");
            Chat.send(sender, "&7房间实际尺寸/出生点按人数自动生成：config.yml 的 rooms 段。");
        }
    }

    private void noPerm(CommandSender sender) {
        Chat.send(sender, "&c只有管理员（OP 或 bc.admin）可以使用。");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender instanceof Player p ? isAdmin(p) : true;
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("menu", "join", "leave", "list", "room", "stats", "help"));
            if (admin) {
                subs.addAll(List.of("create", "remove", "edit", "rename", "pos1", "pos2", "lobby",
                        "spectator", "mode", "teams", "save", "reload", "start", "stop"));
            }
            subs.stream().filter(s -> s.startsWith(args[0].toLowerCase())).forEach(out::add);
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase();
            if (List.of("join", "start", "stop").contains(sub)) {
                out.addAll(plugin.getManager().getRooms().all().stream()
                        .map(BlockedCombatRoom::id)
                        .filter(id -> id.toLowerCase().startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList()));
            } else if (List.of("edit", "remove", "rename", "room").contains(sub)) {
                if (sub.equals("room")) {
                    for (String s : List.of("create", "join", "leave", "start", "stop", "list", "info")) {
                        if (s.startsWith(args[1].toLowerCase())) {
                            out.add(s);
                        }
                    }
                } else {
                    out.addAll(plugin.getManager().getArenas().keySet().stream()
                            .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                            .collect(Collectors.toList()));
                }
            } else if (sub.equals("mode")) {
                out.addAll(List.of("team", "ffa"));
            } else if (sub.equals("stats")) {
                out.add("reset");
            }
        } else if (args.length == 3) {
            String sub = args[0].toLowerCase();
            if (sub.equals("room")) {
                String action = args[1].toLowerCase();
                if (action.equals("create")) {
                    out.addAll(plugin.getManager().getArenas().keySet());
                } else if (List.of("join", "start", "stop", "info").contains(action)) {
                    out.addAll(plugin.getManager().getRooms().all().stream()
                            .map(BlockedCombatRoom::id).collect(Collectors.toList()));
                }
            } else if (sub.equals("join")) {
                out.addAll(plugin.getManager().getRooms().all().stream()
                        .map(BlockedCombatRoom::id).collect(Collectors.toList()));
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("room")
                && args[1].equalsIgnoreCase("create")) {
            out.addAll(List.of("ffa", "team2", "team3", "team4"));
        }
        return out;
    }
}
