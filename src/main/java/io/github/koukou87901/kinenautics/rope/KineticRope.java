package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.object.rope.RopeHandle;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.ticket.PhysicsChunkTicketManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * A rope routed through two or more nodes. Node 0 and the last node are anchors; nodes in between are waypoints.
 * Span i runs from node i (START) to node i + 1 (END).
 */
public final class KineticRope {
    final UUID id;
    final List<BlockPos> nodes;
    final List<KineticRopeSpan> spans = new ArrayList<>();
    final Set<UUID> trackingPlayers = new HashSet<>();
    /** Per node: slide speed through it (blocks per tick, positive = from the right span into the left span). */
    double[] slideVelocity;
    /** Per node: low-pass filtered tension difference (left stretch - right stretch). */
    double[] tensionDifference;

    KineticRope(UUID id, List<BlockPos> nodes) {
        this.id = id;
        this.nodes = new ArrayList<>(nodes);
        this.slideVelocity = new double[nodes.size()];
        this.tensionDifference = new double[nodes.size()];
    }

    public UUID id() {
        return this.id;
    }

    public List<BlockPos> nodes() {
        return this.nodes;
    }

    public List<KineticRopeSpan> spans() {
        return this.spans;
    }

    // ---- creation ----

    /**
     * Builds the spans between the nodes' attachment points (world space). {@code shapes.get(i)} holds the world-space
     * shape points span i is laid out through (may be empty); afterwards physics decides where the rope goes.
     */
    static KineticRope create(ServerLevel level, List<BlockPos> nodes, List<List<Vec3>> shapes) {
        KineticRope rope = new KineticRope(UUID.randomUUID(), nodes);
        for (int i = 0; i < nodes.size() - 1; i++) {
            List<Vec3> path = new ArrayList<>();
            path.add(worldAttachmentPoint(level, nodes.get(i)));
            if (i < shapes.size()) {
                path.addAll(shapes.get(i));
            }
            path.add(worldAttachmentPoint(level, nodes.get(i + 1)));
            rope.spans.add(pathSpan(level, rope, i, path, java.util.Set.of(nodes.get(i), nodes.get(i + 1))));
        }
        return rope;
    }

    /** Length of a polyline. */
    static double pathLength(List<Vec3> path) {
        double total = 0.0;
        for (int i = 0; i < path.size() - 1; i++) {
            total += path.get(i).distanceTo(path.get(i + 1));
        }
        return total;
    }

    /** Point at the given distance along a polyline. */
    private static Vec3 along(List<Vec3> path, double distance) {
        double left = distance;
        for (int i = 0; i < path.size() - 1; i++) {
            Vec3 a = path.get(i);
            Vec3 b = path.get(i + 1);
            double piece = a.distanceTo(b);
            if (left <= piece || i == path.size() - 2) {
                return piece > 1.0E-9 ? a.add(b.subtract(a).scale(Math.min(1.0, left / piece))) : b;
            }
            left -= piece;
        }
        return path.get(path.size() - 1);
    }

    /**
     * Lays a span along the path: a short first segment at the START, then full segments. The rest length equals the
     * path length, so a rope laid around a corner keeps that much slack once physics straightens it.
     */
    private static KineticRopeSpan pathSpan(ServerLevel level, KineticRope rope, int startNode, List<Vec3> path,
                                            java.util.Set<BlockPos> ignore) {
        double distance = pathLength(path);
        int fullSegments = (int) Math.floor(distance / KineticRopeSpan.SEGMENT_LENGTH);
        double first = distance - fullSegments * KineticRopeSpan.SEGMENT_LENGTH;
        if (first < KineticRopeSpan.MIN_FIRST_SEGMENT) {
            if (fullSegments > 0) {
                fullSegments--;
                first += KineticRopeSpan.SEGMENT_LENGTH;
            } else {
                first = KineticRopeSpan.MIN_FIRST_SEGMENT;
            }
        }
        List<Vector3d> points = new ArrayList<>();
        points.add(JOMLConversion.toJOML(path.get(0)));
        for (int k = 0; k <= fullSegments; k++) {
            Vec3 p = along(path, first + k * KineticRopeSpan.SEGMENT_LENGTH);
            if (k < fullSegments) {
                // Interior points that graze a block start just outside it (the end point is the END node).
                p = RopeClearance.pushOut(level, p, ignore);
            }
            points.add(JOMLConversion.toJOML(p));
        }
        return new KineticRopeSpan(rope, startNode, points, first);
    }

    // ---- node helpers ----

    @Nullable
    static RopeNodeBlock nodeBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof RopeNodeBlock node ? node : null;
    }

    /** Attachment point in the block's own space (plot coordinates on a sub-level). */
    static Vec3 localAttachmentPoint(ServerLevel level, BlockPos pos) {
        RopeNodeBlock block = nodeBlock(level, pos);
        return block != null ? block.attachmentPoint(pos) : pos.getCenter();
    }

    static Vec3 worldAttachmentPoint(ServerLevel level, BlockPos pos) {
        return Sable.HELPER.projectOutOfSubLevel(level, localAttachmentPoint(level, pos));
    }

    @Nullable
    static ServerSubLevel subLevelAt(ServerLevel level, BlockPos pos) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, pos);
        return subLevel instanceof ServerSubLevel server && !server.isRemoved() ? server : null;
    }

    /**
     * Whether the node can take part in physics now: its sub-level exists, or for a world block its chunk is
     * loaded enough for physics. Plot positions with no sub-level (unloaded or gone) count as not loaded.
     */
    static boolean nodeLoaded(ServerLevel level, BlockPos pos) {
        if (Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel subLevel) {
            return !subLevel.isRemoved();
        }
        if (isPlotPosition(level, pos)) {
            return false;
        }
        return PhysicsChunkTicketManager.isChunkLoadedEnough(level, pos.getX() >> 4, pos.getZ() >> 4);
    }

    /** Whether the position lies in Sable's sub-level plot area rather than the normal world. */
    static boolean isPlotPosition(ServerLevel level, BlockPos pos) {
        dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer container = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level);
        return container != null && container.inBounds(pos);
    }

    void applyAttachments(ServerLevel level, KineticRopeSpan span) {
        BlockPos start = this.nodes.get(span.startNode);
        BlockPos end = this.nodes.get(span.startNode + 1);
        span.attach(RopeHandle.AttachmentPoint.START, JOMLConversion.toJOML(localAttachmentPoint(level, start)), subLevelAt(level, start));
        span.attach(RopeHandle.AttachmentPoint.END, JOMLConversion.toJOML(localAttachmentPoint(level, end)), subLevelAt(level, end));
    }

    double totalRestLength() {
        double total = 0.0;
        for (KineticRopeSpan span : this.spans) {
            total += span.restLength();
        }
        return total;
    }

    // ---- save / load ----

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", this.id);
        ListTag nodeList = new ListTag();
        for (BlockPos node : this.nodes) {
            nodeList.add(NbtUtils.writeBlockPos(node));
        }
        tag.put("nodes", nodeList);
        ListTag spanList = new ListTag();
        for (KineticRopeSpan span : this.spans) {
            CompoundTag spanTag = new CompoundTag();
            spanTag.putDouble("first", span.firstSegmentLength);
            ListTag points = new ListTag();
            for (Vector3d p : span.pointsView()) {
                ListTag xyz = new ListTag();
                xyz.add(DoubleTag.valueOf(p.x));
                xyz.add(DoubleTag.valueOf(p.y));
                xyz.add(DoubleTag.valueOf(p.z));
                points.add(xyz);
            }
            spanTag.put("points", points);
            spanList.add(spanTag);
        }
        tag.put("spans", spanList);
        return tag;
    }

    @Nullable
    static KineticRope load(CompoundTag tag) {
        if (!tag.hasUUID("id")) {
            return null;
        }
        List<BlockPos> nodes = new ArrayList<>();
        ListTag nodeList = tag.getList("nodes", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < nodeList.size(); i++) {
            int[] xyz = nodeList.getIntArray(i);
            if (xyz.length == 3) {
                nodes.add(new BlockPos(xyz[0], xyz[1], xyz[2]));
            }
        }
        ListTag spanList = tag.getList("spans", Tag.TAG_COMPOUND);
        if (nodes.size() < 2 || spanList.size() != nodes.size() - 1) {
            return null;
        }
        KineticRope rope = new KineticRope(tag.getUUID("id"), nodes);
        for (int i = 0; i < spanList.size(); i++) {
            CompoundTag spanTag = spanList.getCompound(i);
            ListTag pointList = spanTag.getList("points", Tag.TAG_LIST);
            List<Vector3d> points = new ArrayList<>();
            for (int k = 0; k < pointList.size(); k++) {
                ListTag xyz = pointList.getList(k);
                points.add(new Vector3d(xyz.getDouble(0), xyz.getDouble(1), xyz.getDouble(2)));
            }
            if (points.size() < 2) {
                return null;
            }
            rope.spans.add(new KineticRopeSpan(rope, i, points, spanTag.getDouble("first")));
        }
        return rope;
    }
}
