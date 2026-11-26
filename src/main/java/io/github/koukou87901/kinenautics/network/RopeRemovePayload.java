package io.github.koukou87901.kinenautics.network;

import io.github.koukou87901.kinenautics.Kinenautics;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: the rope is gone (destroyed or out of range). */
public record RopeRemovePayload(UUID ropeId) implements CustomPacketPayload {
    public static final Type<RopeRemovePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Kinenautics.MOD_ID, "rope_remove"));
    public static final StreamCodec<ByteBuf, RopeRemovePayload> CODEC =
            UUIDUtil.STREAM_CODEC.map(RopeRemovePayload::new, RopeRemovePayload::ropeId);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
