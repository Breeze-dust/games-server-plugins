package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import com.disaster.disaster.DisasterDef;

/** 禁止跳跃：事件期间所有存活玩家都无法起跳。 */
public class NoJumpDisaster implements Disaster {

    public static final DisasterDef DEF = DisasterDef.of("no-jump", "禁止跳跃", 15, 6,
            "zero-gravity");

    @Override
    public DisasterDef def() {
        return DEF;
    }

    @Override
    public void start(DisasterContext ctx) {
        ctx.setNoJump(true);
        ctx.broadcast("&9&l禁止跳跃 &7——所有人都跳不起来了！");
    }

    @Override
    public void pulse(DisasterContext ctx) {
        // 状态在 start/stop 里开关，每秒不需要额外处理
    }

    @Override
    public void stop(DisasterContext ctx) {
        ctx.setNoJump(false);
    }
}
