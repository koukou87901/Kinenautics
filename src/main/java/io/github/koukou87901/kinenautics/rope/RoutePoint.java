package io.github.koukou87901.kinenautics.rope;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

/**
 * One click of a rope route.
 * <ul>
 *   <li>{@code node = true}: the rope is tied to (anchor) or runs through (guide) the node block at {@code pos}.</li>
 *   <li>{@code node = false}: a shape point. It only sets where the new rope is laid out; nothing holds the rope
 *       there afterwards and physics takes over. {@code point} is in the clicked block's own space
 *       (plot coordinates when the block is on a sub-level).</li>
 * </ul>
 */
public record RoutePoint(BlockPos pos, boolean node, Vec3 point) {
    public static final Codec<RoutePoint> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("pos").forGetter(RoutePoint::pos),
            Codec.BOOL.fieldOf("node").forGetter(RoutePoint::node),
            Vec3.CODEC.fieldOf("point").forGetter(RoutePoint::point)
    ).apply(i, RoutePoint::new));

    private static final StreamCodec<ByteBuf, Vec3> VEC3_STREAM = StreamCodec.of(
            (buf, v) -> {
                buf.writeDouble(v.x);
                buf.writeDouble(v.y);
                buf.writeDouble(v.z);
            },
            buf -> new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));

    public static final StreamCodec<ByteBuf, RoutePoint> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RoutePoint::pos,
            ByteBufCodecs.BOOL, RoutePoint::node,
            VEC3_STREAM, RoutePoint::point,
            RoutePoint::new);

    public static RoutePoint node(BlockPos pos) {
        return new RoutePoint(pos.immutable(), true, pos.getCenter());
    }

    public static RoutePoint shape(BlockPos pos, Vec3 point) {
        return new RoutePoint(pos.immutable(), false, point);
    }
}
