package com.disaster.disaster;

import com.disaster.DisasterArena;
import com.disaster.DisasterPlugin;
import com.disaster.util.RoundUtil;

import java.util.ArrayList;
import java.util.List;

/** 灾难的抽取与每秒推进。 */
public final class DisasterScheduler {

    private static final long RETRY_DELAY_MS = 2000L;

    private DisasterScheduler() {
    }

    public static void tick(DisasterArena arena, DisasterPlugin plugin) {
        long now = System.currentTimeMillis();

        for (ActiveDisaster active : new ArrayList<>(arena.getActiveDisasters())) {
            try {
                active.disaster().pulse(active.context());
            } catch (Throwable t) {
                plugin.getLogger().warning("灾难 " + active.def().id() + " pulse 失败: " + t);
            }
            boolean expired = now >= active.endsAtMs();
            if (expired || !arena.isLive()) {
                try {
                    active.disaster().stop(active.context());
                } catch (Throwable t) {
                    plugin.getLogger().warning("灾难 " + active.def().id() + " stop 失败: " + t);
                }
                active.context().cleanup();
                arena.getActiveDisasters().remove(active);
            }
        }

        if (!arena.isLive()) {
            return;
        }

        if (now < arena.getNextDisasterAtMs()) {
            return;
        }

        if (arena.getActiveDisasters().size() >= arena.getSettings().getMaxSimultaneous()) {
            arena.setNextDisasterAtMs(now + RETRY_DELAY_MS);
            return;
        }

        DisasterDef def = pick(arena);
        if (def == null) {
            arena.setNextDisasterAtMs(now + RETRY_DELAY_MS);
            return;
        }
        activate(arena, def, plugin, now);
        arena.setNextDisasterAtMs(now + arena.nextIntervalMs());
    }

    public static DisasterDef pick(DisasterArena arena) {
        List<DisasterDef> candidates = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        for (DisasterDef def : DisasterRegistry.all()) {
            if (!arena.getSettings().isDisasterEnabled(def.id())) {
                continue;
            }
            if (def.partyOnly() && !arena.getSettings().isPartyMode()) {
                continue;
            }
            if (arena.triggerCount(def.id()) >= arena.getSettings().getMaxTriggers(def.id())) {
                continue;
            }
            if (arena.hasActive(def.id())) {
                continue;
            }
            boolean incompatible = false;
            for (ActiveDisaster active : arena.getActiveDisasters()) {
                if (def.incompatible().contains(active.def().id())
                        || active.def().incompatible().contains(def.id())) {
                    incompatible = true;
                    break;
                }
            }
            if (incompatible) {
                continue;
            }
            candidates.add(def);
            weights.add(arena.getSettings().getWeight(def.id(), def.defaultWeight()));
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(RoundUtil.pickWeighted(arena.getRandom(), weights));
    }

    public static void activate(DisasterArena arena, DisasterDef def, DisasterPlugin plugin, long now) {
        Disaster disaster = DisasterRegistry.create(def.id());
        if (disaster == null) {
            return;
        }
        DisasterContext ctx = new DisasterContext(plugin, arena, def.id());
        int seconds = arena.getSettings().getDurationSeconds(def.id(), def.defaultDurationSeconds());
        ActiveDisaster active = new ActiveDisaster(disaster, def, ctx, now + seconds * 1000L);
        try {
            disaster.start(ctx);
        } catch (Throwable t) {
            plugin.getLogger().warning("灾难 " + def.id() + " start 失败: " + t);
            ctx.cleanup();
            return;
        }
        arena.getActiveDisasters().add(active);
        arena.addTrigger(def.id());
        arena.broadcast("&c&l⚠ &f" + def.display() + " &7降临！");
    }
}
