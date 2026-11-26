package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How far a rope of radius {@link KineticRopeSpan#COLLISION_RADIUS} would overlap block collision shapes, and moving
 * points out of them. Points are world-space; blocks of the world and of every sub-level near the point count.
 * Sub-level blocks are checked in the sub-level's own plot space (the rope is a sphere, so the rigid pose does not
 * change the distances).
 */
public final class RopeClearance {
    public static final double RADIUS = KineticRopeSpan.COLLISION_RADIUS;
    private static final double SAMPLE_STEP = 0.1;

    private RopeClearance() {
    }

    /**
     * Result of checking a straight piece of rope: the deepest overlap, and the overlap depth averaged over the whole
     * piece (clear samples count as 0) divided by the rope radius.
     */
    public record SegmentCheck(double max, double meanRatio) {
    }

    /**
     * Overlap depth at one point: 0 when the rope there is clear, {@code RADIUS - distance} when it touches a block,
     * and {@code RADIUS + depth} when its centre line is inside a block.
     */
    static double overlapLocal(Level level, Vec3 p, Set<BlockPos> ignore) {
        double worst = 0.0;
        int minX = Mth.floor(p.x - RADIUS);
        int maxX = Mth.floor(p.x + RADIUS);
        int minY = Mth.floor(p.y - RADIUS);
        int maxY = Mth.floor(p.y + RADIUS);
        int minZ = Mth.floor(p.z - RADIUS);
        int maxZ = Mth.floor(p.z + RADIUS);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    if (ignore.contains(pos) || !level.isLoaded(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) {
                        continue;
                    }
                    VoxelShape shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    for (AABB local : shape.toAabbs()) {
                        worst = Math.max(worst, overlapBox(p, local.move(x, y, z)));
                    }
                }
            }
        }
        return worst;
    }

    /** Deepest overlap at a world-space point, against world blocks and nearby sub-levels. */
    public static double overlap(Level level, Vec3 p, Set<BlockPos> ignore) {
        double worst = overlapLocal(level, p, ignore);
        for (SubLevel subLevel : nearbySubLevels(level, p)) {
            worst = Math.max(worst, overlapLocal(level, subLevel.logicalPose().transformPositionInverse(p), ignore));
        }
        return worst;
    }

    /** Moves a world-space point out of world blocks and nearby sub-level blocks. */
    public static Vec3 pushOut(Level level, Vec3 start, Set<BlockPos> ignore) {
        Vec3 p = pushOutLocal(level, start, ignore);
        for (SubLevel subLevel : nearbySubLevels(level, p)) {
            Vec3 local = subLevel.logicalPose().transformPositionInverse(p);
            Vec3 moved = pushOutLocal(level, local, ignore);
            if (moved.distanceToSqr(local) > 1.0E-12) {
                p = subLevel.logicalPose().transformPosition(moved);
            }
        }
        return p;
    }

    private static Iterable<SubLevel> nearbySubLevels(Level level, Vec3 p) {
        double r = RADIUS + 0.5;
        return Sable.HELPER.getAllIntersecting(level, new BoundingBox3d(p.x - r, p.y - r, p.z - r, p.x + r, p.y + r, p.z + r));
    }

    private static double overlapBox(Vec3 p, AABB box) {
        boolean inside = p.x > box.minX && p.x < box.maxX && p.y > box.minY && p.y < box.maxY && p.z > box.minZ && p.z < box.maxZ;
        if (inside) {
            double depth = Math.min(Math.min(Math.min(p.x - box.minX, box.maxX - p.x), Math.min(p.y - box.minY, box.maxY - p.y)),
                    Math.min(p.z - box.minZ, box.maxZ - p.z));
            return RADIUS + depth;
        }
        double dx = p.x - Mth.clamp(p.x, box.minX, box.maxX);
        double dy = p.y - Mth.clamp(p.y, box.minY, box.maxY);
        double dz = p.z - Mth.clamp(p.z, box.minZ, box.maxZ);
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return dist < RADIUS ? RADIUS - dist : 0.0;
    }

    /** Samples the straight piece a-b every {@value #SAMPLE_STEP} blocks. */
    public static SegmentCheck checkSegment(Level level, Vec3 a, Vec3 b, Set<BlockPos> ignore) {
        double length = a.distanceTo(b);
        int samples = Math.max(1, (int) Math.ceil(length / SAMPLE_STEP));
        double max = 0.0;
        double sum = 0.0;
        for (int i = 0; i <= samples; i++) {
            Vec3 p = a.lerp(b, (double) i / samples);
            double o = overlap(level, p, ignore);
            max = Math.max(max, o);
            sum += o;
        }
        return new SegmentCheck(max, sum / (samples + 1) / RADIUS);
    }

    /** Moves the point out of overlapping block boxes of one block space (a few passes). */
    static Vec3 pushOutLocal(Level level, Vec3 start, Set<BlockPos> ignore) {
        double x = start.x;
        double y = start.y;
        double z = start.z;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            for (int bx = Mth.floor(x - RADIUS); bx <= Mth.floor(x + RADIUS); bx++) {
                for (int by = Mth.floor(y - RADIUS); by <= Mth.floor(y + RADIUS); by++) {
                    for (int bz = Mth.floor(z - RADIUS); bz <= Mth.floor(z + RADIUS); bz++) {
                        pos.set(bx, by, bz);
                        if (ignore.contains(pos) || !level.isLoaded(pos)) {
                            continue;
                        }
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir()) {
                            continue;
                        }
                        VoxelShape shape = state.getCollisionShape(level, pos);
                        for (AABB local : shape.toAabbs()) {
                            AABB box = local.move(bx, by, bz);
                            double cx = Mth.clamp(x, box.minX, box.maxX);
                            double cy = Mth.clamp(y, box.minY, box.maxY);
                            double cz = Mth.clamp(z, box.minZ, box.maxZ);
                            double dx = x - cx;
                            double dy = y - cy;
                            double dz = z - cz;
                            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                            if (dist > 1.0E-6 && dist < RADIUS) {
                                double scale = (RADIUS + 0.01 - dist) / dist;
                                x += dx * scale;
                                y += dy * scale;
                                z += dz * scale;
                                moved = true;
                            } else if (dist <= 1.0E-6) {
                                // Centre on or inside the box: leave through the nearest face.
                                double[] exits = {x - box.minX, box.maxX - x, y - box.minY, box.maxY - y, z - box.minZ, box.maxZ - z};
                                int best = 0;
                                for (int k = 1; k < 6; k++) {
                                    if (exits[k] < exits[best]) {
                                        best = k;
                                    }
                                }
                                double move = exits[best] + RADIUS + 0.01;
                                switch (best) {
                                    case 0 -> x -= move;
                                    case 1 -> x += move;
                                    case 2 -> y -= move;
                                    case 3 -> y += move;
                                    case 4 -> z -= move;
                                    default -> z += move;
                                }
                                moved = true;
                            }
                        }
                    }
                }
            }
            if (!moved) {
                break;
            }
        }
        return new Vec3(x, y, z);
    }
}
