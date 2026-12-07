package com.disaster.disaster;

/** 已经处于激活状态的一个灾难。 */
public record ActiveDisaster(Disaster disaster, DisasterDef def, DisasterContext context, long endsAtMs) {
}
