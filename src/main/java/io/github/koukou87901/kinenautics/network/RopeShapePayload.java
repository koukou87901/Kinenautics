package io.github.koukou87901.kinenautics.network;

import io.github.koukou87901.kinenautics.Kinenautics;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3d;

/**
 * Server to client: the points of every span of one rope at a Sable interpolation tick.
 * Spans are sent whole; the client interpolates between snapshots.
 */
public record RopeShapePayload(UUID ropeId, int interpolationTick, List<List<Vector3d>> spans) implements CustomPacketPayload {
    public static final Type<RopeShapePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Kinenautics.MOD_ID, "rope_shape"));
    public static final StreamCodec<FriendlyByteBuf, RopeShapePayload> CODEC = StreamCodec.of(RopeShapePayload::write, RopeShapePayload::read);

    private static void write(FriendlyByteBuf buf, RopeShapePayload payload) {
        buf.writeUUID(payload.ropeId);
        buf.writeVarInt(payload.interpolationTick);
        buf.writeVarInt(payload.spans.size());
        for (List<Vector3d> span : payload.spans) {
            buf.writeVarInt(span.size());
            for (Vector3d p : span) {
                buf.writeDouble(p.x);
                buf.writeDouble(p.y);
                buf.writeDouble(p.z);
            }
        }
    }

    private static RopeShapePayload read(FriendlyByteBuf buf) {
        UUID id = buf.readUUID();
        int tick = buf.readVarInt();
        int spanCount = buf.readVarInt();
        List<List<Vector3d>> spans = new ArrayList<>(spanCount);
        for (int s = 0; s < spanCount; s++) {
            int count = buf.readVarInt();
            List<Vector3d> points = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                points.add(new Vector3d(buf.readDouble(), buf.readDouble(), buf.readDouble()));
            }
            spans.add(points);
        }
        return new RopeShapePayload(id, tick, spans);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
