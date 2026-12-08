package com.disaster;

import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class DisasterCommand implements TabExecutor {

    private final DisasterPlugin plugin;

    public DisasterCommand(DisasterPlugin plugin) {
        this.plugin = plugin;
    }

    private DisasterManager manager() {
        return plugin.getManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            help(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "help" -> help(sender);
            case "list" -> list(sender);
            case "join" -> {
                if (!(sender instanceof Player player)) {
                    return true;
                }
                if (args.length < 2) {
                    manager().joinBestRoom(player);
                    return true;
                }
                manager().join(player, args[1]);
            }
            case "leave" -> {
                if (!(sender instanceof Player player)) {
                    return true;
                }
                if (!manager().leave(player, false)) {
                    Chat.send(player, "&7你不在任何末日降临场地里。");
                }
            }
            case "start" -> {
                if (!(sender instanceof Player player)) {
                    return true;
                }
                DisasterArena arena = args.length >= 2
                        ? manager().arena(args[1]) : manager().arenaOf(player);
                if (arena == null) {
                    Chat.send(sender, "&c找不到场地。");
                    return true;
                }
                if (args.length >= 2 && !admin(sender)) {
                    Chat.send(sender, "&c没有权限。");
                    return true;
                }
                manager().start(player, arena.getName());
            }
            case "stop" -> {
                if (!admin(sender)) {
                    Chat.send(sender, "&c没有权限。");
                    return true;
                }
                DisasterArena arena = args.length >= 2
                        ? manager().arena(args[1])
                        : sender instanceof Player player ? manager().arenaOf(player) : null;
                if (arena == null) {
                    Chat.send(sender, "&c找不到场地。");
                    return true;
                }
                manager().stop(arena);
                Chat.send(sender, "&e已结束 " + arena.getName() + " 的对局。");
            }
            case "stats" -> stats(sender, args);
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    return true;
                }
                if (args.length < 2) {
                    List<String> templates = templateNames();
                    if (templates.isEmpty()) {
                        Chat.send(player, "&7还没有模板地图，先让 OP 用 /disaster new <名字> 配一张。");
                    } else {
                        Chat.send(player, "&e用法：/disaster create <模板|random> &7可选："
                                + String.join(", ", templates));
                    }
                    return true;
                }
                String templateName = args[1];
                if ("random".equalsIgnoreCase(templateName)) {
                    List<String> templates = templateNames();
                    if (templates.isEmpty()) {
                        Chat.send(player, "&c当前没有任何模板地图，无法随机创建。");
                        return true;
                    }
                    templateName = templates.get(java.util.concurrent.ThreadLocalRandom.current()
                            .nextInt(templates.size()));
                    Chat.send(player, "&7随机到模板：&e" + templateName);
                }
                manager().createRoom(player, templateName);
            }
            case "new" -> {
                if (!admin(sender) || args.length < 2) {
                    if (!admin(sender)) {
                        Chat.send(sender, "&c没有权限。");
                    } else {
                        usage(sender, "/disaster new <名字>");
                    }
                    return true;
                }
                if (manager().createArena(args[1]) == null) {
                    Chat.send(sender, "&c同名场地已存在。");
                } else {
                    Chat.send(sender, "&a已创建场地 &e" + args[1] + "&a，接着用 pos1/pos2/lobby/spawn 配置。");
                }
            }
            case "remove" -> {
                if (!admin(sender) || args.length < 3 || !"confirm".equalsIgnoreCase(args[2])) {
                    Chat.send(sender, "&c用法：/disaster remove <名字> confirm");
                    return true;
                }
                Chat.send(sender, manager().removeArena(args[1]) ? "&a已删除场地。" : "&c场地不存在。");
            }
            case "display" -> {
                if (!admin(sender) || args.length < 3) {
                    Chat.send(sender, "&c用法：/disaster display <名字> <显示名>");
                    return true;
                }
                DisasterArena arena = manager().arena(args[1]);
                if (arena == null) {
                    Chat.send(sender, "&c场地不存在。");
                    return true;
                }
                arena.setDisplayName(String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                manager().saveAll();
                Chat.send(sender, "&a已更新显示名。");
            }
            case "pos1", "pos2", "lobby", "spectator" -> {
                if (!(sender instanceof Player player) || !admin(sender) || args.length < 2) {
                    Chat.send(sender, "&c用法：/disaster " + sub + " <场地>");
                    return true;
                }
                DisasterArena arena = manager().arena(args[1]);
                if (arena == null) {
                    Chat.send(sender, "&c场地不存在。");
                    return true;
                }
                Location loc = player.getLocation();
                switch (sub) {
                    case "pos1" -> arena.setPos1(loc);
                    case "pos2" -> arena.setPos2(loc);
                    case "lobby" -> arena.setLobby(loc);
                    default -> arena.setSpectator(loc);
                }
                manager().saveAll();
                Chat.send(player, "&a已设置 &e" + sub + " &7(" + com.disaster.util.RoundUtil.loc(loc) + ")");
            }
            case "spawn" -> spawn(sender, args);
            case "template" -> {
                if (!admin(sender) || args.length < 3) {
                    Chat.send(sender, "&c用法：/disaster template <场地> <true|false>");
                    return true;
                }
                DisasterArena arena = manager().arena(args[1]);
                if (arena == null) {
                    Chat.send(sender, "&c场地不存在。");
                    return true;
                }
                boolean template = Boolean.parseBoolean(args[2]);
                arena.setTemplate(template);
                manager().saveAll();
                Chat.send(sender, "&a场地 &e" + arena.getName() + " &7模板标记 = &e" + template);
            }
            case "room" -> room(sender, args);
            case "save" -> {
                if (!admin(sender) || args.length < 2) {
                    Chat.send(sender, "&c用法：/disaster save <场地>");
                    return true;
                }
                DisasterArena arena = manager().arena(args[1]);
                if (arena == null) {
                    Chat.send(sender, "&c场地不存在。");
                    return true;
                }
                if (arena.getState() != DisasterArena.State.WAITING) {
                    Chat.send(sender, "&c对局中或还原中不能抓快照，等场地回到等待状态。");
                    return true;
                }
                int count = arena.getSnapshot().capture();
                if (count < 0) {
                    Chat.send(sender, "&c场地没有 pos1/pos2 或世界未加载。");
                    return true;
                }
                try {
                    arena.getSnapshot().saveFile();
                    Chat.send(sender, "&a已保存快照：&e" + count + " &a个方块。");
                } catch (Exception ex) {
                    Chat.send(sender, "&c保存快照失败：" + ex.getMessage());
                }
            }
            case "reload" -> {
                if (!admin(sender)) {
                    Chat.send(sender, "&c没有权限。");
                    return true;
                }
                boolean full = manager().reload();
                int limit = manager().maxVolume();
                if (full) {
                    Chat.send(sender, "&a已重载配置：rooms.max-volume=" + limit
                            + "，场地数 " + manager().arenas().size());
                } else {
                    Chat.send(sender, "&e配置已重新读盘：rooms.max-volume=" + limit
                            + " &7（有房间/玩家在游戏中，场地列表未重载）");
                }
            }
            default -> help(sender);
        }
        return true;
    }

    private void room(CommandSender sender, String[] args) {
        if (args.length < 2) {
            Chat.send(sender, "&c用法：/disaster room <create|join|list|stop|leave> ...");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (!(sender instanceof Player player) || args.length < 3) {
                    Chat.send(sender, "&c用法：/disaster room create <模板>");
                    return;
                }
                manager().createRoom(player, args[2]);
            }
            case "join" -> {
                if (!(sender instanceof Player player) || args.length < 3) {
                    Chat.send(sender, "&c用法：/disaster room join <房间号>");
                    return;
                }
                manager().join(player, args[2]);
            }
            case "list" -> {
                var rooms = manager().roomManager().rooms();
                if (rooms.isEmpty()) {
                    Chat.send(sender, "&7当前没有开放的房间。");
                    return;
                }
                Chat.send(sender, "&c&l当前房间：");
                for (var room : rooms) {
                    Chat.send(sender, "&e" + room.id() + " &7- " + room.blueprintName()
                            + " &8[" + room.state() + "] "
                            + room.arena().getPlayers().size() + "/"
                            + room.arena().getSettings().getMaxPlayers());
                }
            }
            case "stop" -> {
                if (args.length < 3) {
                    Chat.send(sender, "&c用法：/disaster room stop <房间号>");
                    return;
                }
                var room = manager().roomManager().byId(args[2]);
                if (room == null) {
                    Chat.send(sender, "&c房间不存在。");
                    return;
                }
                boolean byAdmin = admin(sender);
                boolean host = sender instanceof Player player
                        && room.host().equals(player.getUniqueId());
                if (!byAdmin && !host) {
                    Chat.send(sender, "&c只有房主或管理员能关闭房间。");
                    return;
                }
                manager().roomManager().stop(room, byAdmin);
                Chat.send(sender, "&e已关闭房间 " + room.id() + "。");
            }
            case "leave" -> {
                if (sender instanceof Player player) {
                    manager().leave(player, false);
                }
            }
            default -> Chat.send(sender, "&c用法：/disaster room <create|join|list|stop|leave> ...");
        }
    }

    private void spawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player) || !admin(sender) || args.length < 3) {
            Chat.send(sender, "&c用法：/disaster spawn <add|clear|auto> <场地> [数量]");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        DisasterArena arena = manager().arena(args[2]);
        if (arena == null) {
            Chat.send(sender, "&c场地不存在。");
            return;
        }
        switch (action) {
            case "add" -> {
                arena.getSpawns().add(player.getLocation());
                manager().saveAll();
                Chat.send(sender, "&a已添加出生点（共 " + arena.getSpawns().size() + " 个）。");
            }
            case "clear" -> {
                arena.getSpawns().clear();
                manager().saveAll();
                Chat.send(sender, "&a已清空出生点。");
            }
            case "auto" -> {
                int count = args.length >= 4 ? parseInt(args[3], 8) : 8;
                Location center = arena.center();
                if (center == null) {
                    Chat.send(sender, "&c场地没有世界信息。");
                    return;
                }
                double rx = Math.max(2.0, (arena.getMaxX() - arena.getMinX()) / 2.0 - 3);
                double rz = Math.max(2.0, (arena.getMaxZ() - arena.getMinZ()) / 2.0 - 3);
                arena.getSpawns().clear();
                for (int i = 0; i < count; i++) {
                    double angle = 2 * Math.PI * i / count;
                    double x = center.getX() + rx * Math.cos(angle);
                    double z = center.getZ() + rz * Math.sin(angle);
                    arena.getSpawns().add(new Location(center.getWorld(), x, center.getY(), z,
                            (float) (angle * 180 / Math.PI), 0f));
                }
                manager().saveAll();
                Chat.send(sender, "&a已生成 " + count + " 个环形出生点。");
            }
            default -> Chat.send(sender, "&c用法：/disaster spawn <add|clear|auto> <场地> [数量]");
        }
    }

    private void stats(CommandSender sender, String[] args) {
        if (args.length >= 3 && "reset".equalsIgnoreCase(args[1])) {
            if (!admin(sender)) {
                Chat.send(sender, "&c没有权限。");
                return;
            }
            var target = Bukkit.getOfflinePlayer(args[2]);
            manager().resetStats(target.getUniqueId());
            Chat.send(sender, "&a已清空 " + args[2] + " 的末日降临记录。");
            return;
        }
        var target = (args.length >= 2 && Bukkit.getPlayerExact(args[1]) != null)
                ? Bukkit.getPlayerExact(args[1])
                : sender instanceof Player player ? player : null;
        if (target == null) {
            Chat.send(sender, "&c用法：/disaster stats [玩家]");
            return;
        }
        Chat.send(sender, "&e" + target.getName() + " 的末日降临记录：");
        Chat.send(sender, "&7胜场 &f" + manager().getWins(target.getUniqueId()));
        Chat.send(sender, "&7场次 &f" + manager().getGames(target.getUniqueId()));
        Chat.send(sender, "&7击杀 &f" + manager().getKills(target.getUniqueId())
                + " &7死亡 &f" + manager().getDeaths(target.getUniqueId()));
        Chat.send(sender, "&7最长存活 &f" + manager().getBestSurvival(target.getUniqueId()) + " 秒");
    }

    private void help(CommandSender sender) {
        Chat.send(sender, "&c&l末日降临 &7命令：");
        Chat.send(sender, "&e/disaster create <模板> &7- 创建房间");
        Chat.send(sender, "&e/disaster join [房间号] &7- 加入房间（不填=进人最多的房间）");
        Chat.send(sender, "&e/disaster leave &7- 退出");
        Chat.send(sender, "&e/disaster room list &7- 房间列表");
        Chat.send(sender, "&e/disaster room stop <房间号> &7- 关闭自己的房间");
        Chat.send(sender, "&e/disaster list &7- 场地列表");
        Chat.send(sender, "&e/disaster stats [玩家] &7- 战绩");
        if (admin(sender)) {
            Chat.send(sender, "&e/disaster new <名字> &7- 新建场地配置（配模板用）");
            Chat.send(sender, "&e/disaster template <场地> <true|false> &7- 标记为模板");
            Chat.send(sender, "&e/disaster pos1|pos2|lobby|spectator <场地> &7- 设置点位");
            Chat.send(sender, "&e/disaster spawn add|clear|auto <场地> [数量] &7- 出生点");
            Chat.send(sender, "&e/disaster save <场地> &7- 抓取地图快照（固定场地用）");
            Chat.send(sender, "&e/disaster start|stop [场地] &7- 开始/结束");
            Chat.send(sender, "&e/disaster remove <名字> confirm &7- 删除");
            Chat.send(sender, "&e/disaster reload &7- 重载配置");
        }
    }

    private void list(CommandSender sender) {
        if (manager().arenas().isEmpty()) {
            Chat.send(sender, "&7还没有配置任何场地。");
            return;
        }
        Chat.send(sender, "&c&l末日降临场地：");
        for (DisasterArena arena : manager().arenas()) {
            String extra = arena.isTemplate() ? " &b[模板]"
                    : arena.isEphemeral() ? " &d[房间 " + arena.getRoomId() + "]" : "";
            Chat.send(sender, "&e" + arena.getName() + " &7- " + arena.getDisplayName()
                    + " &7[" + arena.getState() + "] "
                    + arena.getPlayers().size() + "/" + arena.getSettings().getMaxPlayers()
                    + extra
                    + (arena.isReady() ? "" : " &c(未配置完)"));
        }
    }

    private boolean admin(CommandSender sender) {
        return sender.isOp() || sender.hasPermission("disaster.admin");
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private void usage(CommandSender sender, String usage) {
        Chat.send(sender, "&c用法：" + usage);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(Arrays.asList(
                    "help", "list", "join", "create", "leave", "start", "stats", "room"));
            if (admin(sender)) {
                subs.addAll(Arrays.asList("new", "stop", "remove", "display", "template",
                        "pos1", "pos2", "lobby", "spectator", "spawn", "save", "reload"));
            }
            return filter(subs, args[0]);
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if ("room".equals(sub)) {
                return filter(List.of("create", "join", "list", "stop", "leave"), args[1]);
            }
            if ("create".equals(sub)) {
                List<String> options = templateNames();
                options.add("random");
                return filter(options, args[1]);
            }
            if (List.of("join", "start", "stop", "remove", "display", "pos1", "pos2",
                    "lobby", "spectator", "save", "spawn", "template").contains(sub)) {
                if ("spawn".equals(sub)) {
                    return filter(List.of("add", "clear", "auto"), args[1]);
                }
                if ("join".equals(sub)) {
                    List<String> options = roomIds();
                    options.addAll(arenaNames());
                    return filter(options, args[1]);
                }
                return filter(arenaNames(), args[1]);
            }
            if ("stats".equals(sub)) {
                return filter(List.of("reset"), args[1]);
            }
        }
        if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if ("room".equals(sub)) {
                String action = args[1].toLowerCase(Locale.ROOT);
                if ("create".equals(action)) {
                    return filter(templateNames(), args[2]);
                }
                if ("join".equals(action) || "stop".equals(action)) {
                    return filter(roomIds(), args[2]);
                }
            }
            if ("spawn".equals(sub)) {
                return filter(arenaNames(), args[2]);
            }
            if ("remove".equals(sub)) {
                return filter(List.of("confirm"), args[2]);
            }
            if ("template".equals(sub)) {
                return filter(List.of("true", "false"), args[2]);
            }
        }
        return Collections.emptyList();
    }

    private List<String> templateNames() {
        List<String> names = new ArrayList<>();
        for (DisasterArena arena : manager().arenas()) {
            if (arena.isTemplate()) {
                names.add(arena.getName());
            }
        }
        return names;
    }

    private List<String> roomIds() {
        List<String> ids = new ArrayList<>();
        for (var room : manager().roomManager().rooms()) {
            ids.add(room.id());
        }
        return ids;
    }

    private List<String> arenaNames() {
        List<String> names = new ArrayList<>();
        for (DisasterArena arena : manager().arenas()) {
            names.add(arena.getName());
        }
        return names;
    }

    private List<String> filter(List<String> options, String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(option);
            }
        }
        Collections.sort(out);
        return out;
    }
}
