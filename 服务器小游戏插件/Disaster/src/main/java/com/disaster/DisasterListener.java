package com.disaster;

import com.disaster.util.EntityTag;
import com.disaster.util.GameItems;
import com.disaster.vote.VoteGui;
import com.disaster.vote.VoteOption;
import com.hub.util.Chat;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.WitherSkull;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/** 所有 Bukkit 事件入口。规则：先判断是不是本场，不是就 return（AGENTS.md §5.5）。 */
public final class DisasterListener implements Listener {

    private final DisasterManager manager;

    public DisasterListener(DisasterManager manager) {
        this.manager = manager;
    }

    // ---------- 加入 / 离开 ----------

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        manager.handleQuit(event.getPlayer());
    }

    // ---------- 交互（道具 / 投票 / 保护） ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_AIR
                && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        DisasterArena arena = manager.arenaOf(player);
        if (arena != null && item != null) {
            if (GameItems.isLeaveBed(item)) {
                event.setCancelled(true);
                manager.leave(player, false);
                return;
            }
            if (GameItems.isStartPaper(item)) {
                event.setCancelled(true);
                if (player.isOp() || player.hasPermission("disaster.admin")) {
                    manager.start(player, arena.getName());
                }
                return;
            }
            if (GameItems.isVoteItem(item)) {
                event.setCancelled(true);
                if (arena.getVote() != null) {
                    arena.getVote().open(player);
                } else {
                    Chat.send(player, "&7现在没有进行中的投票。");
                }
                return;
            }
        }
        // 末影珍珠之类的投掷物要能对着方块丢出去
        if (item != null && item.getType() == Material.ENDER_PEARL) {
            return;
        }
        if (event.getClickedBlock() != null) {
            DisasterArena clicked = manager.arenaAt(event.getClickedBlock().getLocation());
            if (clicked != null) {
                boolean templateAdmin = clicked.isTemplate() && (player.isOp()
                        || player.hasPermission("disaster.admin"));
                if (!templateAdmin) {
                    // 场地里的按钮/箱子/门一律不让动，保护地图
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof VoteGui gui)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        VoteOption option = gui.optionAt(event.getRawSlot());
        if (option == null) {
            return;
        }
        gui.session().vote(player, option.id());
        Chat.send(player, "&a你投给了 &e" + option.display() + "&a。");
        player.closeInventory();
    }

    // ---------- 方块保护 ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockBreak(BlockBreakEvent event) {
        DisasterArena arena = manager.arenaAt(event.getBlock().getLocation());
        if (arena == null) {
            return;
        }
        if (arena.isTemplate() && (event.getPlayer().isOp()
                || event.getPlayer().hasPermission("disaster.admin"))) {
            return;
        }
        // 对局中允许存活玩家挖方块（会让方块碎成掉落物，由每秒清扫处理）
        if (arena.isLive() && arena.isAlive(event.getPlayer().getUniqueId())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        DisasterArena arena = manager.arenaAt(event.getBlock().getLocation());
        if (arena == null) {
            return;
        }
        if (arena.isTemplate() && (event.getPlayer().isOp()
                || event.getPlayer().hasPermission("disaster.admin"))) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockFromTo(BlockFromToEvent event) {
        DisasterArena from = manager.arenaAt(event.getBlock().getLocation());
        DisasterArena to = manager.arenaAt(event.getToBlock().getLocation());
        if (from != null || to != null) {
            if (from == null || to == null || from != to) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onIgnite(BlockIgniteEvent event) {
        if (manager.arenaAt(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBurn(BlockBurnEvent event) {
        if (manager.arenaAt(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        Entity entity = event.getEntity();
        // 地震的飞溅碎片落地后直接消失，不铺方块
        String debrisTag = EntityTag.get(entity, EntityTag.DISASTER);
        // 流星落地：爆炸 + 火焰 + 方块飞溅
        if (entity instanceof FallingBlock && "meteor-shower".equals(debrisTag)) {
            meteorImpact(entity, event);
            return;
        }
        if (entity instanceof FallingBlock
                && ("earthquake".equals(debrisTag) || "tornado".equals(debrisTag)
                || "debris".equals(debrisTag))) {
            // 碎片在场地内落地正常堆方块；落到场外则取消，避免污染地图外面
            if (manager.arenaAt(event.getBlock().getLocation()) == null) {
                event.setCancelled(true);
                entity.remove();
            }
            return;
        }
        // 铁砧落地：把周围 3 格内的小范围方块砸飞
        if (entity instanceof FallingBlock && "anvil-rain".equals(debrisTag)) {
            DisasterArena arena = manager.arenaAt(event.getBlock().getLocation());
            if (arena != null && arena.isLive()) {
                knockNearbyBlocks(arena, event.getBlock().getLocation());
            }
            return;
        }
        if ((entity instanceof Wither || entity instanceof org.bukkit.entity.Enderman)
                && manager.arenaAt(event.getBlock().getLocation()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityExplode(EntityExplodeEvent event) {
        DisasterArena arena = manager.arenaAt(event.getLocation());
        if (arena == null) {
            return;
        }
        if (!arena.isLive()) {
            event.setCancelled(true);
            return;
        }
        event.blockList().removeIf(block -> !arena.isInside(block.getLocation(), 0));
        spawnExplosionDebris(arena, event.getLocation(), event.blockList());
        // 环境破坏不掉落物品：自己清掉方块，再把爆炸的破坏列表清空
        for (Block block : event.blockList()) {
            block.setType(Material.AIR, false);
        }
        event.blockList().clear();
    }



    /** 流星落地：场内炸出小范围爆炸（带火），方块飞溅交给 onEntityExplode。 */
    private void meteorImpact(Entity entity, EntityChangeBlockEvent event) {
        Location loc = event.getBlock().getLocation();
        DisasterArena arena = manager.arenaAt(loc);
        if (arena == null) {
            event.setCancelled(true);
            entity.remove();
            return;
        }
        if (!arena.isLive() || loc.getWorld() == null) {
            return;
        }
        Location center = loc.clone().add(0.5, 0.5, 0.5);
        float power = (float) Math.max(0.5,
                arena.getSettings().getPowerMultiplier("meteor-shower")) * 2.0f;
        for (Player player : arena.alivePlayers()) {
            if (player.getWorld() == loc.getWorld()
                    && player.getLocation().distanceSquared(center) <= 64.0) {
                arena.tagPlayer(player.getUniqueId(), "meteor-shower", 6000L);
            }
        }
        loc.getWorld().createExplosion(center, power, true, true);
    }

    /** 铁砧落地：随机把周围 3 格内最多 4 块方块变成飞溅碎片。 */
    private void knockNearbyBlocks(DisasterArena arena, org.bukkit.Location center) {
        org.bukkit.World world = center.getWorld();
        if (world == null) {
            return;
        }
        int removed = 0;
        for (int i = 0; i < 16 && removed < 4; i++) {
            int dx = arena.getRandom().nextInt(-3, 4);
            int dy = arena.getRandom().nextInt(0, 3);
            int dz = arena.getRandom().nextInt(-3, 4);
            Block block = world.getBlockAt(center.getBlockX() + dx,
                    center.getBlockY() + dy, center.getBlockZ() + dz);
            if (!arena.isInside(block.getLocation())) {
                continue;
            }
            Material type = block.getType();
            if (type.isAir() || type == Material.BEDROCK
                    || type == Material.WATER || type == Material.LAVA) {
                continue;
            }
            BlockData data = block.getBlockData();
            block.setType(Material.AIR, false);
            org.bukkit.entity.FallingBlock debris = world.spawnFallingBlock(
                    block.getLocation().add(0.5, 0.2, 0.5), data);
            debris.setDropItem(false);
            debris.setHurtEntities(true);
            debris.setVelocity(new org.bukkit.util.Vector(
                    dx * 0.15 + arena.getRandom().nextDouble(-0.2, 0.2),
                    0.5 + arena.getRandom().nextDouble(0.4),
                    dz * 0.15 + arena.getRandom().nextDouble(-0.2, 0.2)));
            EntityTag.tag(debris, EntityTag.ARENA, arena.getName());
            EntityTag.tag(debris, EntityTag.DISASTER, "debris");
            removed++;
        }
    }

    /** 爆炸飞溅：从被炸掉的方块里挑一些，做成带速度的碎片（落地即消失，不铺方块）。 */
    private void spawnExplosionDebris(DisasterArena arena, Location center, List<Block> blocks) {
        if (blocks.isEmpty()) {
            return;
        }
        org.bukkit.World world = center.getWorld();
        if (world == null) {
            return;
        }
        int count = Math.min(32, blocks.size());
        for (int i = 0; i < count; i++) {
            Block block = blocks.get(arena.getRandom().nextInt(blocks.size()));
            BlockData data = block.getBlockData();
            Location loc = block.getLocation().add(0.5, 0.5, 0.5);
            FallingBlock debris = world.spawnFallingBlock(loc, data);
            debris.setDropItem(false);
            debris.setHurtEntities(true);
            org.bukkit.util.Vector dir = loc.toVector().subtract(center.toVector());
            if (dir.lengthSquared() < 0.01) {
                dir = new org.bukkit.util.Vector(
                        arena.getRandom().nextDouble(-1.0, 1.0), 0.0,
                        arena.getRandom().nextDouble(-1.0, 1.0));
            }
            dir = dir.normalize().multiply(0.4);
            debris.setVelocity(new org.bukkit.util.Vector(
                    dir.getX() + arena.getRandom().nextDouble(-0.2, 0.2),
                    0.7 + arena.getRandom().nextDouble(0.6),
                    dir.getZ() + arena.getRandom().nextDouble(-0.2, 0.2)));
            EntityTag.tag(debris, EntityTag.ARENA, arena.getName());
            EntityTag.tag(debris, EntityTag.DISASTER, "debris");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockExplode(BlockExplodeEvent event) {
        DisasterArena arena = manager.arenaAt(event.getBlock().getLocation());
        if (arena == null) {
            return;
        }
        if (!arena.isLive()) {
            event.setCancelled(true);
            return;
        }
        event.blockList().removeIf(block -> !arena.isInside(block.getLocation(), 0));
        for (Block block : event.blockList()) {
            block.setType(Material.AIR, false);
        }
        event.blockList().clear();
    }

    // ---------- 伤害 / 死亡 ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        DisasterArena arena = manager.arenaOf(victim);
        if (arena == null) {
            return;
        }
        if (!arena.isLive() || !arena.isAlive(victim.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Player attacker) {
                DisasterArena attackerArena = manager.arenaOf(attacker);
                if (attackerArena == arena && arena.isAlive(attacker.getUniqueId())) {
                    if (!arena.isPvpEnabled() && !isWerewolfFight(arena, attacker, victim)) {
                        event.setCancelled(true);
                        return;
                    }
                    event.setCancelled(false);
                    arena.tagPvp(victim.getUniqueId(), attacker.getUniqueId(), 8000L);
                    return;
                }
            }
            if (damager instanceof Projectile projectile
                    && projectile.getShooter() instanceof Player attacker) {
                DisasterArena attackerArena = manager.arenaOf(attacker);
                if (attackerArena == arena && arena.isAlive(attacker.getUniqueId())) {
                    if (!arena.isPvpEnabled() && !isWerewolfFight(arena, attacker, victim)) {
                        event.setCancelled(true);
                        return;
                    }
                    event.setCancelled(false);
                    arena.tagPvp(victim.getUniqueId(), attacker.getUniqueId(), 8000L);
                    return;
                }
            }
            String disasterId = arena.disasterOfEntity(damager.getUniqueId());
            if (disasterId != null) {
                // 爆炸伤害也按该灾难的 damage-multiplier 缩放（TNT 爆炸原始伤害很高）
                if (isExplosion(event.getCause())) {
                    double multiplier = arena.getSettings().getDamageMultiplier(disasterId);
                    if (multiplier != 1.0) {
                        event.setDamage(event.getDamage() * multiplier);
                    }
                }
                arena.tagPlayer(victim.getUniqueId(), disasterId, 6000L);
                return;
            }
        }

        // 环境伤害按当前激活的灾难认领
        switch (event.getCause()) {
            case HOT_FLOOR -> {
                if (arena.hasActive("floor-is-lava")) {
                    arena.tagPlayer(victim.getUniqueId(), "floor-is-lava", 4000L);
                }
            }
            case LAVA -> {
                if (arena.hasActive("rising-lava")) {
                    arena.tagPlayer(victim.getUniqueId(), "rising-lava", 4000L);
                }
            }
            case FIRE, FIRE_TICK -> {
                // 烧死的统一播报为火焰，不再算在具体灾难头上
                arena.tagPlayer(victim.getUniqueId(), "fire", 4000L);
            }
            case DROWNING -> {
                if (arena.hasActive("rising-flood")) {
                    arena.tagPlayer(victim.getUniqueId(), "rising-flood", 4000L);
                }
            }
            case FALL -> {
                if (arena.hasActive("disappearing-blocks")) {
                    arena.tagPlayer(victim.getUniqueId(), "disappearing-blocks", 4000L);
                } else if (arena.hasActive("sinkhole")) {
                    arena.tagPlayer(victim.getUniqueId(), "sinkhole", 4000L);
                } else if (arena.hasActive("earthquake")) {
                    arena.tagPlayer(victim.getUniqueId(), "earthquake", 4000L);
                }
            }
            default -> {
            }
        }
    }

    /** 狼人参与的战斗始终允许（PVP 没投票开启时也一样），否则狼人拿剑也打不出伤害。 */
    private static boolean isWerewolfFight(DisasterArena arena, Player attacker, Player victim) {
        java.util.UUID wolf = arena.getWerewolf();
        return wolf != null
                && (wolf.equals(attacker.getUniqueId()) || wolf.equals(victim.getUniqueId()));
    }

    private static boolean isExplosion(EntityDamageEvent.DamageCause cause) {
        return cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION;
    }

    /** 放开 allowFlight 是为了躲原版反飞行踢人，但不允许玩家真的起飞。 */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onToggleFlight(org.bukkit.event.player.PlayerToggleFlightEvent event) {
        if (!event.isFlying()) {
            return;
        }
        Player player = event.getPlayer();
        DisasterArena arena = manager.arenaOf(player);
        if (arena != null && arena.isLive() && arena.isAlive(player.getUniqueId())) {
            event.setCancelled(true);
            player.setFlying(false);
        }
    }

    /** 本插件刷出来的僵尸不允许白天自燃。 */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCombust(org.bukkit.event.entity.EntityCombustEvent event) {
        Entity entity = event.getEntity();
        if (entity instanceof org.bukkit.entity.Zombie
                && EntityTag.get(entity, EntityTag.DISASTER) != null) {
            event.setCancelled(true);
            entity.setFireTicks(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        DisasterArena arena = manager.arenaOf(player);
        if (arena == null) {
            return;
        }
        event.setShowDeathMessages(false);
        event.deathMessage(null);
        event.getDrops().clear();
        event.setDroppedExp(0);
        manager.onDeath(arena, player);
        org.bukkit.Bukkit.getScheduler().runTask(manager.plugin(), () -> {
            if (player.isOnline() && player.isDead()) {
                player.spigot().respawn();
            }
            // 若这一死直接结束了对局（最后一个存活者），重生时必须再兜一次：送回大厅
            org.bukkit.Bukkit.getScheduler().runTaskLater(manager.plugin(),
                    () -> manager.normalizeRespawn(player), 2L);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        DisasterArena arena = manager.arenaOf(player);
        if (arena == null || arena.getState() != DisasterArena.State.LIVE
                || !arena.isInGame(player.getUniqueId())) {
            // 死亡那一瞬间对局可能已经结算/房间已释放：不管哪个灾难造成的，
            // 只要已经不在进行中的对局里就统一收回大厅，避免道具失效、下一局免伤
            manager.normalizeRespawn(player);
            return;
        }
        Location spot = arena.getSpectatorSpot();
        if (spot != null) {
            event.setRespawnLocation(spot);
        }
        manager.onRespawn(arena, player);
    }

    // ---------- 移动 / 输入 ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        DisasterArena arena = manager.arenaOf(player);
        if (arena == null) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (arena.isWaiting() && to.getY() < arena.getMinY() - 10) {
            Location lobby = arena.getLobby();
            if (lobby != null) {
                player.teleport(lobby);
            }
            return;
        }
        if (arena.isLive() && arena.isAlive(player.getUniqueId())
                && to.getY() < arena.getMinY() - 12) {
            arena.tagPlayer(player.getUniqueId(), "out-of-bounds", 3000L);
            player.setHealth(0.0);
            return;
        }
        var hook = arena.getMoveHook();
        if (hook != null) {
            hook.onMove(event);
        }
    }

    /** 凋灵骷髅命中方块：炸一小块并产生溅射碎片。 */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onWitherSkullHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof WitherSkull skull)) {
            return;
        }
        if (event.getHitBlock() == null) {
            return;
        }
        DisasterArena arena = manager.arenaAt(skull.getLocation());
        if (arena == null || !arena.isLive()) {
            return;
        }
        Location loc = event.getHitBlock().getLocation().add(0.5, 0.5, 0.5);
        skull.remove();
        float power = (float) Math.max(0.5,
                arena.getSettings().getPowerMultiplier("wither")) * 2.0f;
        loc.getWorld().createExplosion(loc, power, false, true);
        // 世界的 mob-griefing 是关的，原版爆炸不炸方块，这里手动炸一小圈
        witherSplash(arena, loc, 3);
    }

    /** 凋灵射弹的手动破坏：半径内随机炸碎方块并生成飞溅碎片。 */
    private void witherSplash(DisasterArena arena, Location center, int radius) {
        org.bukkit.World world = center.getWorld();
        if (world == null) {
            return;
        }
        int count = radius * radius * 2;
        int attempts = count * 4;
        while (count > 0 && attempts-- > 0) {
            int x = center.getBlockX() + arena.getRandom().nextInt(-radius, radius + 1);
            int y = center.getBlockY() + arena.getRandom().nextInt(-2, 2);
            int z = center.getBlockZ() + arena.getRandom().nextInt(-radius, radius + 1);
            Block block = world.getBlockAt(x, y, z);
            if (!arena.isInside(block.getLocation())) {
                continue;
            }
            Material type = block.getType();
            if (type.isAir() || type == Material.BEDROCK) {
                continue;
            }
            BlockData data = block.getBlockData();
            block.setType(Material.AIR, false);
            FallingBlock debris = world.spawnFallingBlock(
                    block.getLocation().add(0.5, 0.2, 0.5), data);
            debris.setDropItem(false);
            debris.setHurtEntities(true);
            debris.setVelocity(new org.bukkit.util.Vector(
                    arena.getRandom().nextDouble(-0.5, 0.5),
                    0.5 + arena.getRandom().nextDouble(0.5),
                    arena.getRandom().nextDouble(-0.5, 0.5)));
            EntityTag.tag(debris, EntityTag.ARENA, arena.getName());
            EntityTag.tag(debris, EntityTag.DISASTER, "debris");
            count--;
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBatHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof org.bukkit.entity.Bat bat)) {
            return;
        }
        if (!"bat-army".equals(EntityTag.get(bat, EntityTag.DISASTER))) {
            return;
        }
        // 蝙蝠打不死，只会被赶走
        event.setCancelled(true);
        if (event.getDamager() instanceof Player player) {
            DisasterArena arena = manager.arenaOf(player);
            if (arena == null) {
                return;
            }
            int seconds = arena.getSettings().getExtraInt("bat-army", "flee-seconds", 12);
            com.disaster.disaster.impl.BatArmyDisaster.markFlee(bat, player, seconds);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onJumpBlocked(PlayerJumpEvent event) {
        DisasterArena arena = manager.arenaOf(event.getPlayer());
        if (arena != null && arena.isNoJump()
                && arena.isAlive(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJump(PlayerJumpEvent event) {
        DisasterArena arena = manager.arenaOf(event.getPlayer());
        if (arena == null) {
            return;
        }
        var hook = arena.getJumpHook();
        if (hook != null) {
            hook.onJump(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSneak(PlayerToggleSneakEvent event) {
        DisasterArena arena = manager.arenaOf(event.getPlayer());
        if (arena == null) {
            return;
        }
        var hook = arena.getSneakHook();
        if (hook != null) {
            hook.onSneak(event.getPlayer(), event.isSneaking());
        }
    }

    // ---------- 其它保护 ----------

    @EventHandler
    public void onFood(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player && manager.arenaOf(player) != null
                && !manager.arenaOf(player).isLive()) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        DisasterArena arena = manager.arenaOf(event.getPlayer());
        if (arena != null && !arena.isLive()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPortal(PlayerPortalEvent event) {
        if (manager.arenaOf(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBucket(org.bukkit.event.player.PlayerBucketEmptyEvent event) {
        if (manager.arenaAt(event.getBlock().getLocation()) != null
                || manager.arenaOf(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBucketFill(org.bukkit.event.player.PlayerBucketFillEvent event) {
        if (manager.arenaAt(event.getBlock().getLocation()) != null
                || manager.arenaOf(event.getPlayer()) != null) {
            event.setCancelled(true);
        }
    }
}
