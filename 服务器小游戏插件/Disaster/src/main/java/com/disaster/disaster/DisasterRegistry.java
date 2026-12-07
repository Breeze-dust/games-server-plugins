package com.disaster.disaster;

import com.disaster.disaster.impl.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** 所有灾难的定义与工厂。 */
public final class DisasterRegistry {

    private static final Map<String, DisasterDef> DEFS = new LinkedHashMap<>();
    private static final Map<String, Supplier<Disaster>> FACTORIES = new LinkedHashMap<>();

    static {
        register(TntRainDisaster.DEF, TntRainDisaster::new);
        register(AnvilRainDisaster.DEF, AnvilRainDisaster::new);
        register(ArrowRainDisaster.DEF, ArrowRainDisaster::new);
        register(FireballShowerDisaster.DEF, FireballShowerDisaster::new);
        register(MeteorShowerDisaster.DEF, MeteorShowerDisaster::new);
        register(LightningStormDisaster.DEF, LightningStormDisaster::new);
        register(AcidRainDisaster.DEF, AcidRainDisaster::new);
        register(RisingFloodDisaster.DEF, RisingFloodDisaster::new);
        register(RisingLavaDisaster.DEF, RisingLavaDisaster::new);
        register(FloorIsLavaDisaster.DEF, FloorIsLavaDisaster::new);
        register(DisappearingBlocksDisaster.DEF, DisappearingBlocksDisaster::new);
        register(SinkholeDisaster.DEF, SinkholeDisaster::new);
        register(TornadoDisaster.DEF, TornadoDisaster::new);
        register(BlizzardDisaster.DEF, BlizzardDisaster::new);
        register(HeatwaveDisaster.DEF, HeatwaveDisaster::new);
        register(ShrinkingBorderDisaster.DEF, ShrinkingBorderDisaster::new);
        register(LandminesDisaster.DEF, LandminesDisaster::new);
        register(CobwebsDisaster.DEF, CobwebsDisaster::new);
        register(EarthquakeDisaster.DEF, EarthquakeDisaster::new);
        register(ZombieHordeDisaster.DEF, ZombieHordeDisaster::new);
        register(WitherDisaster.DEF, WitherDisaster::new);
        register(PillagerInvasionDisaster.DEF, PillagerInvasionDisaster::new);
        register(ExplosiveSheepDisaster.DEF, ExplosiveSheepDisaster::new);
        register(ZeroGravityDisaster.DEF, ZeroGravityDisaster::new);
        register(MirrorControlsDisaster.DEF, MirrorControlsDisaster::new);
        register(SimonSaysDisaster.DEF, SimonSaysDisaster::new);
        register(RedLightGreenLightDisaster.DEF, RedLightGreenLightDisaster::new);
        register(SizeChangeDisaster.DEF, SizeChangeDisaster::new);
        register(NukeDisaster.DEF, NukeDisaster::new);
    }

    private DisasterRegistry() {
    }

    private static void register(DisasterDef def, Supplier<Disaster> factory) {
        DEFS.put(def.id(), def);
        FACTORIES.put(def.id(), factory);
    }

    public static List<DisasterDef> all() {
        return Collections.unmodifiableList(new ArrayList<>(DEFS.values()));
    }

    public static DisasterDef get(String id) {
        return id == null ? null : DEFS.get(id);
    }

    public static boolean exists(String id) {
        return id != null && DEFS.containsKey(id);
    }

    public static Disaster create(String id) {
        Supplier<Disaster> supplier = FACTORIES.get(id);
        return supplier == null ? null : supplier.get();
    }
}
