package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;
import com.hub.util.Chat;
import org.bukkit.entity.Player;

/** 禁止跳跃：事件期间所有存活玩家都无法起跳，开始/结束用 title 提示，剩余时间显示在经验条上方。 */
public class NoJumpDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("no-jump", "禁止跳跃", 15, 6,
            "zero-gravity");

    private int remaining;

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
        }
    }

    @Override
    public void pulse(DisasterContext ctx) {
        remaining = Math.max(0, remaining - 1);
        ctx.actionBarAll("&9禁止跳跃 &8- &e" + remaining + "s");
    }

    @Override
    public void stop(DisasterContext ctx) {
        ctx.setNoJump(false);
        for (Player player : ctx.alive()) {
            Chat.title(player, "&a&l跳跃恢复", "&7可以起跳了", 1);
        }
    }
}
