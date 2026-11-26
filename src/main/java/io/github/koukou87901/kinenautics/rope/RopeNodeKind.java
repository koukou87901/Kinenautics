package io.github.koukou87901.kinenautics.rope;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** What a rope node does with the rope that reaches it. */
public enum RopeNodeKind implements StringRepresentable {
    /** Fixed end (or fixed pin). The rope does not slide here. */
    ANCHOR("anchor"),
    /** The rope passes through and slides freely, driven by the tension on both sides. */
    GUIDE("guide");

    public static final Codec<RopeNodeKind> CODEC = StringRepresentable.fromEnum(RopeNodeKind::values);

    private final String name;

    RopeNodeKind(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }

    public boolean slides() {
        return this == GUIDE;
    }
}
