package io.github.koukou87901.kinenautics.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class KinenauticsConfig {
    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    /** Smallest collision radius given to Simulated rope strands. 0 leaves Simulated's own radius. */
    public static final ModConfigSpec.DoubleValue MIN_ROPE_COLLISION_RADIUS;
    /** Push rendered rope points out of terrain so ropes lying on the ground don't sink into it. */
    public static final ModConfigSpec.BooleanValue ROPE_TERRAIN_RENDER_FIX;
    public static final ModConfigSpec.DoubleValue MAX_SPAN_LENGTH;
    public static final ModConfigSpec.DoubleValue GUIDE_SLIDE_GAIN;
    public static final ModConfigSpec.DoubleValue GUIDE_MAX_SLIDE;
    public static final ModConfigSpec.DoubleValue GUIDE_FRICTION;
    public static final ModConfigSpec.DoubleValue PLACEMENT_MAX_OVERLAP;
    public static final ModConfigSpec.DoubleValue PLACEMENT_MEAN_OVERLAP;

    static {
        ModConfigSpec.Builder common = new ModConfigSpec.Builder();
        MIN_ROPE_COLLISION_RADIUS = common
                .comment("Smallest collision radius (in blocks) for Simulated rope strands.",
                        "Simulated uses 0.125 while the rope is drawn 0.1875 thick, so ropes resting on the ground look sunk in.",
                        "Set to 0 to keep Simulated's radius. Applies to ropes created or loaded after the change.")
                .defineInRange("minRopeCollisionRadius", 0.1875, 0.0, 0.5);
        common.push("ropes");
        MAX_SPAN_LENGTH = common
                .comment("Longest straight piece (in blocks) between two nodes of a Kinenautics rope.")
                .defineInRange("maxSpanLength", 40.0, 2.0, 256.0);
        GUIDE_SLIDE_GAIN = common
                .comment("How fast rope slides through a guide per unit of tension difference.")
                .defineInRange("guideSlideGain", 4.0, 0.0, 100.0);
        GUIDE_MAX_SLIDE = common
                .comment("Most rope (in blocks) that may slide through one guide per tick.")
                .defineInRange("guideMaxSlidePerTick", 0.25, 0.0, 1.0);
        GUIDE_FRICTION = common
                .comment("Tension difference (stretch ratio) a guide holds before the rope starts to slide.")
                .defineInRange("guideFriction", 0.002, 0.0, 1.0);
        PLACEMENT_MAX_OVERLAP = common
                .comment("A new rope piece is refused when it would sink this deep (in blocks) into a block anywhere along it.",
                        "Default: the rope radius, i.e. the rope's centre line would touch the block.")
                .defineInRange("placementMaxOverlap", 0.1875, 0.0, 2.0);
        PLACEMENT_MEAN_OVERLAP = common
                .comment("A new rope piece is also refused when its overlap depth, averaged over the whole piece",
                        "(clear parts count as 0), reaches this fraction of the rope radius. 0.25 = 25%.",
                        "Smaller overlaps are allowed; the rope is laid out just outside the blocks.")
                .defineInRange("placementMeanOverlapRatio", 0.25, 0.0, 10.0);
        common.pop();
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

    private static double common(ModConfigSpec.DoubleValue value) {
        return COMMON_SPEC.isLoaded() ? value.get() : value.getDefault();
    }

    public static double maxSpanLength() {
        return common(MAX_SPAN_LENGTH);
    }

    public static double guideSlideGain() {
        return common(GUIDE_SLIDE_GAIN);
    }

    public static double guideMaxSlidePerTick() {
        return common(GUIDE_MAX_SLIDE);
    }

    public static double guideFriction() {
        return common(GUIDE_FRICTION);
    }

    public static double placementMaxOverlap() {
        return common(PLACEMENT_MAX_OVERLAP);
    }

    public static double placementMeanOverlapRatio() {
        return common(PLACEMENT_MEAN_OVERLAP);
    }

    public static boolean ropeTerrainRenderFix() {
        return CLIENT_SPEC.isLoaded() ? ROPE_TERRAIN_RENDER_FIX.get() : ROPE_TERRAIN_RENDER_FIX.getDefault();
    }
}
