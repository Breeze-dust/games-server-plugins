package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import com.hub.util.Chat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * 禁止跳跃：跳跃事件被取消，同时给负等级跳跃提升让客户端自己也跳不起来，
 * 再兜底清掉落地时残留的向上速度。开始时 title 提示，剩余时间显示在经验条上方。
 */
public class NoJumpDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("no-jump", "禁止跳跃", 15, 6,
            "zero-gravity");

    private int remaining;
    private BukkitTask task;

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.setNoJump(true);
        remaining = Math.max(1, ctx.arena().getSettings()
                .getDurationSeconds(ctx.id(), DEF.defaultDurationSeconds()));
        for (Player player : ctx.alive()) {
            Chat.title(player, "&9&l禁止跳跃", "&7跳跃键已失效", 1);
            applyNegativeJump(player);
        }
        task = Bukkit.getScheduler().runTaskTimer(ctx.plugin(), () -> {
            if (!ctx.arena().isLive()) {
                cancelTask();
                return;
            }
            // 客户端已经起跳的那一 tick 把向上的速度清掉
            for (Player player : ctx.alive()) {
                if (player.isOnGround()) {
                    Vector velocity = player.getVelocity();
                    if (velocity.getY() > 0) {
                        player.setVelocity(new Vector(velocity.getX(), 0.0, velocity.getZ()));
                    }
                }
            }
        }, 1L, 1L);
    }

    @Override
    public void pulse(DisasterContext ctx) {
        remaining = Math.max(0, remaining - 1);
        ctx.actionBarAll("&9禁止跳跃 &8- &e" + remaining + "s");
    }

    @Override
    public void stop(DisasterContext ctx) {
        ctx.setNoJump(false);
        cancelTask();
        for (Player player : ctx.alive()) {
            player.removePotionEffect(PotionEffectType.JUMP_BOOST);
            Chat.title(player, "&a&l跳跃恢复", "&7可以起跳了", 1);
        }
    }

    /** 负等级跳跃提升：客户端预测的跳跃高度也会被压到 0。 */
    private void applyNegativeJump(Player player) {
        try {
            player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST,
                    (remaining + 3) * 20, -11, false, false, false));
        } catch (RuntimeException ignored) {
            // 该版本不接受负等级时，靠取消跳跃事件 + 清速度兜底
        }
    }

    private void cancelTask() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
