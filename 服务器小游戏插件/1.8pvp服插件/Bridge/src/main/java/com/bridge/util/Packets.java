package com.bridge.util;

import net.minecraft.server.v1_8_R3.ChatComponentText;
import net.minecraft.server.v1_8_R3.EntityPlayer;
import net.minecraft.server.v1_8_R3.IChatBaseComponent;
import net.minecraft.server.v1_8_R3.PacketPlayOutChat;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo;
import net.minecraft.server.v1_8_R3.PacketPlayOutPlayerListHeaderFooter;
import net.minecraft.server.v1_8_R3.PacketPlayOutTitle;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.v1_8_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.util.List;

/**
 * 1.8.8 原生数据包封装：标题、动作栏、TAB 页眉页脚。
 * <p>
 * 全部走 NMS，避免依赖 ProtocolLib；反射失败时静默降级(只影响显示)。
 */
public final class Packets {

    private static Field headerField;
    private static Field footerField;
    private static Field infoListField;
    private static Field infoDisplayField;

    static {
        try {
            headerField = PacketPlayOutPlayerListHeaderFooter.class.getDeclaredField("a");
            headerField.setAccessible(true);
            footerField = PacketPlayOutPlayerListHeaderFooter.class.getDeclaredField("b");
            footerField.setAccessible(true);
        } catch (Throwable t) {
            headerField = null;
            footerField = null;
        }
        try {
            infoListField = PacketPlayOutPlayerInfo.class.getDeclaredField("b");
            infoListField.setAccessible(true);
            Class<?> dataClass = Class.forName("net.minecraft.server.v1_8_R3.PacketPlayOutPlayerInfo$PlayerInfoData");
            // 1.8.8: b=latency(int) c=gamemode d=GameProfile e=displayName(IChatBaseComponent)
            infoDisplayField = dataClass.getDeclaredField("e");
            infoDisplayField.setAccessible(true);
        } catch (Throwable t) {
            infoListField = null;
            infoDisplayField = null;
        }
    }

    private Packets() {
    }

    private static IChatBaseComponent json(String legacyText) {
        String text = Text.color(legacyText).replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n");
        return IChatBaseComponent.ChatSerializer.a("{\"text\":\"" + text + "\"}");
    }

    /** 发送标题 + 副标题。 */
    public static void title(Player player, String title, String subtitle, int fadeIn, int stay, int fadeOut) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            Object connection = connection(player);
            if (connection == null) {
                return;
            }
            send(player, new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TIMES,
                    (IChatBaseComponent) null, fadeIn, stay, fadeOut));
            if (title != null && !title.isEmpty()) {
                send(player, new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.TITLE, json(title)));
            }
            if (subtitle != null && !subtitle.isEmpty()) {
                send(player, new PacketPlayOutTitle(PacketPlayOutTitle.EnumTitleAction.SUBTITLE, json(subtitle)));
            }
        } catch (Throwable ignored) {
            // 显示失败不影响游戏逻辑
        }
    }

    /** 发送动作栏消息(物品栏上方)。 */
    public static void actionBar(Player player, String text) {
        if (player == null || !player.isOnline() || text == null) {
            return;
        }
        try {
            send(player, new PacketPlayOutChat(json(text), (byte) 2));
        } catch (Throwable ignored) {
            // ignore
        }
    }

    /** 设置 TAB 页眉/页脚(可传 null 表示留空)。 */
    public static void tab(Player player, String header, String footer) {
        if (player == null || !player.isOnline() || headerField == null) {
            return;
        }
        try {
            PacketPlayOutPlayerListHeaderFooter packet = new PacketPlayOutPlayerListHeaderFooter();
            headerField.set(packet, header == null ? new ChatComponentText("") : json(header));
            footerField.set(packet, footer == null ? new ChatComponentText("") : json(footer));
            send(player, packet);
        } catch (Throwable ignored) {
            // ignore
        }
    }

    private static Object connection(Player player) {
        return ((CraftPlayer) player).getHandle().playerConnection;
    }

    /**
     * 修改某玩家在所有人 TAB 列表里的显示名。
     * <p>
     * Bukkit 的 setPlayerListName 限制 16 字符，装不下「[模式] 队伍色名字」，
     * 这里直接发 player_info 的 UPDATE_DISPLAY_NAME 包，绕过长度限制。
     * 反射失败时退回 Bukkit API（超长截断），只影响显示。
     */
    public static void playerListName(Player target, String legacyText) {
        if (target == null || !target.isOnline() || legacyText == null) {
            return;
        }
        try {
            if (infoListField != null && infoDisplayField != null) {
                EntityPlayer handle = ((CraftPlayer) target).getHandle();
                PacketPlayOutPlayerInfo packet = new PacketPlayOutPlayerInfo(
                        PacketPlayOutPlayerInfo.EnumPlayerInfoAction.UPDATE_DISPLAY_NAME, handle);
                IChatBaseComponent component = json(legacyText);
                List<?> data = (List<?>) infoListField.get(packet);
                for (Object item : data) {
                    infoDisplayField.set(item, component);
                }
                for (Player receiver : Bukkit.getOnlinePlayers()) {
                    send(receiver, packet);
                }
                return;
            }
        } catch (Throwable ignored) {
            // 反射失败走下面的 API 降级
        }
        try {
            String cut = legacyText.length() > 16 ? legacyText.substring(0, 16) : legacyText;
            target.setPlayerListName(cut);
        } catch (Throwable ignored) {
            // 显示失败不影响游戏逻辑
        }
    }

    private static void send(Player player, net.minecraft.server.v1_8_R3.Packet<?> packet) {
        ((CraftPlayer) player).getHandle().playerConnection.sendPacket(packet);
    }
}
