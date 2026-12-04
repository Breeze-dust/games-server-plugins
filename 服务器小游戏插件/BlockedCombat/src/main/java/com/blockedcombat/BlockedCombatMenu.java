package com.blockedcombat;

import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 惊天矿工团房间菜单：选蓝本创建房间 / 加入已有房间。 */
public final class BlockedCombatMenu {

    public enum Kind {
        MAIN, CREATE
    }

    /** 菜单容器标记与槽位动作。 */
    public static final class Holder implements InventoryHolder {
        private final Kind kind;
        private final Map<Integer, String> actions = new HashMap<>();
        private Inventory inventory;

        Holder(Kind kind) {
            this.kind = kind;
        }

        public Kind kind() {
            return kind;
        }

        public void action(int slot, String action) {
            actions.put(slot, action);
        }

        public String action(int slot) {
            return actions.get(slot);
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class Draft {
        final BlockedCombatArena blueprint;
        BlockedCombatArena.Mode mode;
        int teams;

        Draft(BlockedCombatArena blueprint) {
            this.blueprint = blueprint;
            this.mode = blueprint.getMode();
            this.teams = blueprint.getTeams();
        }
    }

    private static final Map<UUID, Draft> DRAFTS = new HashMap<>();

    private BlockedCombatMenu() {
    }

    // ---------- 主菜单 ----------

    public static void openMain(BlockedCombatPlugin plugin, Player player) {
        Holder holder = new Holder(Kind.MAIN);
        Inventory inventory = Bukkit.createInventory(holder, 54, Chat.color("&6惊天矿工团 - 房间"));
        holder.setInventory(inventory);

        List<BlockedCombatArena> blueprints = new ArrayList<>(plugin.getManager().getArenas().values());
        int slot = 0;
        for (BlockedCombatArena blueprint : blueprints) {
            if (slot >= 9) {
                break;
            }
            List<String> lore = new ArrayList<>();
            lore.add("&7蓝本尺寸：&f" + (blueprint.maxX() - blueprint.minX() + 1) + "×"
                    + (blueprint.maxY() - blueprint.minY() + 1) + "×"
                    + (blueprint.maxZ() - blueprint.minZ() + 1));
            lore.add("&7默认：&f" + modeText(blueprint.getMode(), blueprint.getTeams()));
            lore.add(blueprint.isReady() ? "&a点击创建房间" : "&c蓝本尚未配置完整");
            inventory.setItem(slot, item(Material.GRASS_BLOCK, "&e" + blueprint.getName(), lore));
            holder.action(slot, "create:" + blueprint.getName());
            slot++;
        }
        if (blueprints.isEmpty()) {
            inventory.setItem(4, item(Material.BARRIER, "&c还没有蓝本", List.of(
                    "&7请 OP 先用命令配置一张蓝本：",
                    "&f/bc create <名字>",
                    "&f/bc pos1 &7/ &f/bc pos2",
                    "&f/bc lobby",
                    "&f/bc save")));
        }

        List<BlockedCombatRoom> rooms = new ArrayList<>(plugin.getManager().getRooms().all());
        int roomSlot = 27;
        for (BlockedCombatRoom room : rooms) {
            if (roomSlot >= 36) {
                break;
            }
            BlockedCombatArena arena = room.arena();
            String status = arena.isFilling() ? "生成地图中"
                    : arena.getState() == BlockedCombatArena.State.RUNNING ? "对局中" : "等待中";
            String host = hostName(room);
            boolean waiting = arena.getState() == BlockedCombatArena.State.WAITING && !arena.isFilling();
            List<String> lore = List.of(
                    "&7蓝本：&f" + room.blueprint().getName(),
                    "&7房主：&f" + host,
                    "&7模式：&f" + modeText(arena.getMode(), arena.getTeams()),
                    "&7状态：&f" + status,
                    "&7人数：&f" + arena.getPlayers().size() + "/" + plugin.getManager().maxPlayers(),
                    waiting ? "&a点击加入" : "&c对局已开始，不能中途加入");
            inventory.setItem(roomSlot, item(Material.OAK_DOOR, "&a房间 " + room.id(), lore));
            if (waiting) {
                holder.action(roomSlot, "join:" + room.id());
            }
            roomSlot++;
        }
        if (rooms.isEmpty()) {
            inventory.setItem(31, item(Material.GRAY_STAINED_GLASS_PANE, "&7当前没有房间", List.of()));
        }

        inventory.setItem(49, item(Material.COMPASS, "&e刷新", List.of("&7重新读取房间列表")));
        holder.action(49, "refresh");
        player.openInventory(inventory);
    }

    // ---------- 创建菜单 ----------

    public static void openCreate(BlockedCombatPlugin plugin, Player player, BlockedCombatArena blueprint) {
        if (blueprint == null) {
            openMain(plugin, player);
            return;
        }
        DRAFTS.put(player.getUniqueId(), new Draft(blueprint));
        renderCreate(plugin, player);
    }

    private static void renderCreate(BlockedCombatPlugin plugin, Player player) {
        Draft draft = DRAFTS.get(player.getUniqueId());
        if (draft == null) {
            openMain(plugin, player);
            return;
        }
        Holder holder = new Holder(Kind.CREATE);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                Chat.color("&e创建房间 - " + draft.blueprint.getName()));
        holder.setInventory(inventory);

        inventory.setItem(11, item(Material.PAPER, "&e模式：&f" + modeText(draft.mode, draft.teams),
                List.of("&7点击切换：单人混战 → 团队 2 队 → 3 队 → 4 队")));
        holder.action(11, "mode");

        inventory.setItem(13, item(Material.GRASS_BLOCK, "&e蓝本：&f" + draft.blueprint.getName(),
                List.of("&7最大尺寸：&f" + (draft.blueprint.maxX() - draft.blueprint.minX() + 1) + "×"
                        + (draft.blueprint.maxZ() - draft.blueprint.minZ() + 1),
                        "&7实际尺寸按人数自动计算",
                        "&7出生点也按人数自动生成")));

        inventory.setItem(15, item(Material.IRON_PICKAXE, "&6人数与场地",
                List.of("&7开局时按房间内人数计算",
                        "&7共 &f" + plugin.getManager().maxPlayers() + " &7个位置",
                        "&7人数越多，场地越大")));

        inventory.setItem(22, item(Material.LIME_WOOL, "&a创建房间",
                List.of("&7蓝本：&f" + draft.blueprint.getName(),
                        "&7模式：&f" + modeText(draft.mode, draft.teams))));
        holder.action(22, "create");

        inventory.setItem(26, item(Material.ARROW, "&7返回", List.of()));
        holder.action(26, "back");
        player.openInventory(inventory);
    }

    // ---------- 点击逻辑 ----------

    static void handle(BlockedCombatPlugin plugin, Player player, String action) {
        BlockedCombatManager manager = plugin.getManager();
        if (action.startsWith("create:")) {
            BlockedCombatArena blueprint = manager.getArena(action.substring("create:".length()));
            if (blueprint == null) {
                Chat.send(player, "&c蓝本不存在。");
                return;
            }
            openCreate(plugin, player, blueprint);
            return;
        }
        if (action.startsWith("join:")) {
            BlockedCombatRoom room = manager.getRooms().byId(action.substring("join:".length()));
            if (room == null) {
                Chat.send(player, "&c这个房间已经结束，请点「刷新」。");
                return;
            }
            if (manager.join(player, room.arena().getName())) {
                player.closeInventory();
                Chat.send(player, "&a已加入房间 &e" + room.id() + "&a。");
            }
            return;
        }
        switch (action) {
            case "refresh", "back" -> openMain(plugin, player);
            case "mode" -> {
                Draft draft = DRAFTS.get(player.getUniqueId());
                if (draft != null) {
                    if (draft.mode == BlockedCombatArena.Mode.TEAM) {
                        if (draft.teams < 4) {
                            draft.teams++;
                        } else {
                            draft.mode = BlockedCombatArena.Mode.FFA;
                        }
                    } else {
                        draft.mode = BlockedCombatArena.Mode.TEAM;
                        draft.teams = 2;
                    }
                    renderCreate(plugin, player);
                }
            }
            case "create" -> create(plugin, player);
            default -> {
            }
        }
    }

    private static void create(BlockedCombatPlugin plugin, Player player) {
        Draft draft = DRAFTS.get(player.getUniqueId());
        if (draft == null) {
            openMain(plugin, player);
            return;
        }
        if (plugin.getManager().getRooms().roomOf(player) != null) {
            Chat.send(player, "&c你已经在房间里了，先 /bc leave。");
            return;
        }
        if (!draft.blueprint.isReady()) {
            Chat.send(player, "&c这张蓝本还没配置完整。");
            return;
        }
        try {
            BlockedCombatRoom room = plugin.getManager().getRooms().create(player, draft.blueprint,
                    draft.mode, draft.teams);
            DRAFTS.remove(player.getUniqueId());
            player.closeInventory();
            Chat.send(player, "&a房间已创建：&e" + room.id() + " &7（"
                    + modeText(draft.mode, draft.teams) + "）");
            Chat.send(player, "&7其他玩家可打开菜单加入，或输入 &f/bc join " + room.id() + "&7。");
        } catch (BlockedCombatRooms.RoomException ex) {
            Chat.send(player, "&c无法创建房间：" + ex.getMessage());
        }
    }

    // ---------- 工具 ----------

    private static String hostName(BlockedCombatRoom room) {
        Player online = Bukkit.getPlayer(room.host());
        if (online != null) {
            return online.getName();
        }
        String name = Bukkit.getOfflinePlayer(room.host()).getName();
        return name == null ? "未知" : name;
    }

    private static String modeText(BlockedCombatArena.Mode mode, int teams) {
        return mode == BlockedCombatArena.Mode.TEAM ? "团队 " + teams + " 队" : "单人混战";
    }

    private static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Chat.noItalic(Chat.color(name)));
            List<net.kyori.adventure.text.Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(Chat.color(line));
            }
            meta.lore(lines);
            item.setItemMeta(meta);
        }
        return item;
    }
}
