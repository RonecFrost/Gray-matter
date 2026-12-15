package com.ronecfrost.graymatter;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Only affects local visual effects; never changes block throughput or resource costs. */
public final class SwarmConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue DENSITY,MAX_GRAINS,RANGE;
    public static final ModConfigSpec.BooleanValue SHOW_COUNT;
    static {
        ModConfigSpec.Builder b=new ModConfigSpec.Builder();
        b.push("swarm");
        DENSITY=b.comment("Number of visible grains per original nanite flight path. 1 = old density; 8 = default; 32 = stress test.")
            .translation("graymatter.config.density").defineInRange("densityMultiplier",8,1,32);
        MAX_GRAINS=b.comment("Independent active-grain cap; older paths are discarded at this limit. This does not change Minecraft's ordinary particle limit.")
            .translation("graymatter.config.max_grains").defineInRange("maxActiveGrains",64000,1000,200000);
        RANGE=b.comment("Maximum swarm draw distance in blocks. Lower this to reduce rendering cost.")
            .translation("graymatter.config.range").defineInRange("renderDistance",64,16,128);
        SHOW_COUNT=b.comment("Show live nanite grain count in the corner of the screen for performance testing.")
            .translation("graymatter.config.show_count").define("showGrainCount",false);
        b.pop();SPEC=b.build();
    }
    private SwarmConfig(){}
}
