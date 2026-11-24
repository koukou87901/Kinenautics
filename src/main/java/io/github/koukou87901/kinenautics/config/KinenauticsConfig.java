package io.github.koukou87901.kinenautics.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class KinenauticsConfig {
    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    /** Smallest collision radius given to Simulated rope strands. 0 leaves Simulated's own radius. */
    public static final ModConfigSpec.DoubleValue MIN_ROPE_COLLISION_RADIUS;
    /** Push rendered rope points out of terrain so ropes lying on the ground don't sink into it. */
    public static final ModConfigSpec.BooleanValue ROPE_TERRAIN_RENDER_FIX;

    static {
        ModConfigSpec.Builder common = new ModConfigSpec.Builder();
        MIN_ROPE_COLLISION_RADIUS = common
                .comment("Smallest collision radius (in blocks) for Simulated rope strands.",
                        "Simulated uses 0.125 while the rope is drawn 0.1875 thick, so ropes resting on the ground look sunk in.",
                        "Set to 0 to keep Simulated's radius. Applies to ropes created or loaded after the change.")
                .defineInRange("minRopeCollisionRadius", 0.1875, 0.0, 0.5);
        COMMON_SPEC = common.build();

        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
        ROPE_TERRAIN_RENDER_FIX = client
                .comment("Push rendered rope points out of blocks, and add bend points where a rope segment cuts through a block edge.",
                        "Only changes how ropes are drawn, not their physics.")
                .define("ropeTerrainRenderFix", true);
        CLIENT_SPEC = client.build();
    }

    private KinenauticsConfig() {
    }

    public static double minRopeCollisionRadius() {
        return COMMON_SPEC.isLoaded() ? MIN_ROPE_COLLISION_RADIUS.get() : MIN_ROPE_COLLISION_RADIUS.getDefault();
    }

    public static boolean ropeTerrainRenderFix() {
        return CLIENT_SPEC.isLoaded() ? ROPE_TERRAIN_RENDER_FIX.get() : ROPE_TERRAIN_RENDER_FIX.getDefault();
    }
}
