package com.blockedcombat;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

/** 房间菜单点击处理。 */
public class BlockedCombatMenuListener implements Listener {

    private final BlockedCombatPlugin plugin;

    public BlockedCombatMenuListener(BlockedCombatPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof BlockedCombatMenu.Holder holder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getClickedInventory() != top) {
            return;
        }
        String action = holder.action(event.getRawSlot());
        if (action != null) {
            // 点击事件里直接 openInventory / 传送容易被服务端随后关掉，延后 1 tick
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    BlockedCombatMenu.handle(plugin, player, action);
                }
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BlockedCombatMenu.Holder) {
            event.setCancelled(true);
        }
    }
}
