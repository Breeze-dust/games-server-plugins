package com.bridge.ui;

import com.bridge.BridgePlugin;
import com.bridge.game.Match;
import com.bridge.game.MatchPlayer;
import com.bridge.model.GameTeam;
import com.bridge.util.Packets;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 队伍染色：
 * <p>
 * 1) 进场地等待(准备)到比赛中，TAB 列表名字显示为「[模式] 队伍色名字」，例如 §7[双人] §c名字；
 * 2) 倒计时开始后，再给每个在线玩家的计分板注册 bridge_red / bridge_blue 两个队伍，
 * 这样所有人头顶上的名字也会变成红/蓝（1.8 里队伍前缀就是 nametag 前缀）。
 * <p>
 * 只改**比赛里的玩家**的 TAB 名字，并且改之前记下原来的名字（大厅/排位插件的前缀），
 * 离场、结算或重载时原样还原，绝不碰大厅里其他玩家的名字。
 */
public class NameTagService {

    private static final String TEAM_RED = "bridge_red";
    private static final String TEAM_BLUE = "bridge_blue";
    /** Board 里侧边栏 objective 的名字。 */
    private static final String BOARD_OBJECTIVE = "bridge";

    private final BridgePlugin plugin;
    /** 头顶 nametag（计分板队伍）用的颜色：倒计时开始后才生效。 */
    private final Map<UUID, GameTeam> colors = new HashMap<UUID, GameTeam>();
    /** 当前由我们写进 TAB 的名字：等待阶段选完队伍就生效，结算前还原。 */
    private final Map<UUID, String> listNames = new HashMap<UUID, String>();
    /** 染色前玩家原来的 TAB 名字（可能是大厅插件加的前缀），离场时还原。 */
    private final Map<UUID, String> originals = new HashMap<UUID, String>();
    private String signature = "";

    public NameTagService(BridgePlugin plugin) {
        this.plugin = plugin;
    }

    /** 把玩家染成队伍颜色（倒计时开始、比赛中重连时调用）。 */
    public void setTeamColor(Player player, GameTeam team) {
        if (player == null || team == null) {
            return;
        }
        colors.put(player.getUniqueId(), team);
        signature = "";
        refresh();
        // 本人屏幕上的计分板可能是刚建的（重连/刚开赛），单独补一次
        apply(player.getScoreboard());
    }

    /** 还原单个玩家（主动退出比赛时调用）。 */
    public void remove(Player player) {
        if (player == null) {
            return;
        }
        colors.remove(player.getUniqueId());
        restore(player.getUniqueId());
        signature = "";
        refresh();
    }

    /** 与比赛状态对账：比赛里的人在队伍里、不在比赛里的人还原。 */
    public void refresh() {
        Map<UUID, GameTeam> desiredTags = desiredTagColors();
        Map<UUID, String> desiredNames = desiredListNames();
        String desiredSignature = buildSignature(desiredTags) + "|" + buildNameSignature(desiredNames);
        if (desiredTags.equals(colors) && desiredNames.equals(listNames) && desiredSignature.equals(signature)) {
            return; // 没有变化就不重发数据包
        }

        // 先还原已经不该染色的玩家（离场、结算、比赛关闭）
        for (UUID uuid : new ArrayList<UUID>(listNames.keySet())) {
            if (!desiredNames.containsKey(uuid)) {
                restore(uuid);
            }
        }

        colors.clear();
        colors.putAll(desiredTags);
        listNames.clear();
        listNames.putAll(desiredNames);
        for (Map.Entry<UUID, String> entry : desiredNames.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                continue;
            }
            String current = player.getPlayerListName();
            // 第一次染色、或者期间被别的插件改过名字，都重新记住“原样”
            if (!entry.getValue().equals(current)) {
                originals.put(entry.getKey(), current == null ? player.getName() : current);
            }
            Packets.playerListName(player, entry.getValue());
        }

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            // 只改我们自己创建的计分板(有 bridge 侧边栏)，别去动起床等插件的计分板
            Scoreboard board = viewer.getScoreboard();
            if (board != null && board.getObjective(BOARD_OBJECTIVE) != null) {
                apply(board);
            }
        }
        signature = desiredSignature;
    }

    /** 关服/重载时清空。 */
    public void clearAll() {
        for (UUID uuid : new ArrayList<UUID>(originals.keySet())) {
            restore(uuid);
        }
        colors.clear();
        listNames.clear();
        originals.clear();
        signature = "";
    }

    /** 把玩家 TAB 名字还原成进战桥之前的样子。 */
    private void restore(UUID uuid) {
        listNames.remove(uuid);
        String original = originals.remove(uuid);
        if (original == null) {
            return;
        }
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            player.setPlayerListName(original);
        } catch (Throwable ignored) {
            // 名字异常时不还原，避免把玩家名字改坏
        }
    }

    /** 倒计时开始后才染头顶名字。 */
    private Map<UUID, GameTeam> desiredTagColors() {
        Map<UUID, GameTeam> desired = new HashMap<UUID, GameTeam>();
        if (plugin.games() == null) {
            return desired;
        }
        for (Match match : plugin.games().matches()) {
            Match.State state = match.state();
            if (state != Match.State.COUNTDOWN && state != Match.State.PLAYING && state != Match.State.ENDING) {
                continue;
            }
            for (UUID uuid : match.uuids()) {
                MatchPlayer player = match.player(uuid);
                if (player != null && player.getTeam() != null) {
                    desired.put(uuid, player.getTeam());
                }
            }
        }
        return desired;
    }

    /** 场地等待、准备、比赛中：TAB 名字变成「[模式] 队伍色名字」。 */
    private Map<UUID, String> desiredListNames() {
        Map<UUID, String> desired = new HashMap<UUID, String>();
        if (plugin.games() == null) {
            return desired;
        }
        for (Match match : plugin.games().matches()) {
            Match.State state = match.state();
            if (state != Match.State.WAITING && state != Match.State.COUNTDOWN && state != Match.State.PLAYING) {
                continue;
            }
            String prefix = "&7[" + match.format().display() + "] ";
            for (UUID uuid : match.uuids()) {
                MatchPlayer player = match.player(uuid);
                if (player != null && player.getTeam() != null) {
                    desired.put(uuid, prefix + player.getTeam().color() + player.getName());
                }
            }
        }
        return desired;
    }

    private String buildSignature(Map<UUID, GameTeam> desired) {
        List<String> keys = new ArrayList<String>();
        for (Map.Entry<UUID, GameTeam> entry : desired.entrySet()) {
            keys.add(entry.getKey() + ":" + entry.getValue().name());
        }
        Collections.sort(keys);
        return keys.toString();
    }

    private String buildNameSignature(Map<UUID, String> desired) {
        List<String> keys = new ArrayList<String>();
        for (Map.Entry<UUID, String> entry : desired.entrySet()) {
            keys.add(entry.getKey() + ":" + entry.getValue());
        }
        Collections.sort(keys);
        return keys.toString();
    }

    /** 在单个计分板上重建两个队伍。 */
    private void apply(Scoreboard board) {
        if (board == null) {
            return;
        }
        unregister(board, TEAM_RED);
        unregister(board, TEAM_BLUE);
        Team red = board.registerNewTeam(TEAM_RED);
        red.setPrefix(GameTeam.RED.color());
        Team blue = board.registerNewTeam(TEAM_BLUE);
        blue.setPrefix(GameTeam.BLUE.color());
        for (Map.Entry<UUID, GameTeam> entry : colors.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            Team team = entry.getValue() == GameTeam.RED ? red : blue;
            team.addEntry(player.getName());
        }
    }

    private void unregister(Scoreboard board, String name) {
        Team team = board.getTeam(name);
        if (team != null) {
            team.unregister();
        }
    }
}
