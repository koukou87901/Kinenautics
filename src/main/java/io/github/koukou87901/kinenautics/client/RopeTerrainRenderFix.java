package io.github.koukou87901.kinenautics.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.simulated_team.simulated.content.blocks.rope.strand.client.RopeStrandRenderer.RopeRenderPoint;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * Keeps drawn ropes out of terrain and out of sub-level blocks.
 * <p>
 * Simulated's rope physics only collides at its points, which sit one block apart, so a straight segment
 * between two points can cut through a block edge, and the rope is drawn thicker than its collider.
 * This moves interior render points out of block collision shapes and inserts extra bend points where a
 * segment passes through a block. It only changes rendering; the rope ends (at their holder blocks) are left alone.
 */
public final class RopeTerrainRenderFix {
    /** Drawn rope radius in Simulated's renderer, plus a small gap against z-fighting. */
    private static final double RADIUS = 0.1875 + 0.01;
    private static final double[] SAMPLES = {0.25, 0.5, 0.75};
    private static final int PUSH_ITERATIONS = 3;
    private static final int MAX_INSERTED = 256;

    private RopeTerrainRenderFix() {
    }

    public static ObjectArrayList<RopeRenderPoint> apply(ObjectArrayList<RopeRenderPoint> input) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return input;
        }
        int count = input.size();
        Vector3d first = input.get(0).position();
        Vector3d last = input.get(count - 1).position();
        BlockPos startBlock = BlockPos.containing(first.x, first.y, first.z);
        BlockPos endBlock = BlockPos.containing(last.x, last.y, last.z);

        List<Vector3d> positions = new ObjectArrayList<>(count);
        boolean moved = false;
        for (int i = 0; i < count; i++) {
            Vector3d p = new Vector3d(input.get(i).position());
            if (i != 0 && i != count - 1 && pushOutAll(level, p, first, last, startBlock, endBlock)) {
                moved = true;
            }
            positions.add(p);
        }

        List<Vector3d> result = new ObjectArrayList<>(count + 8);
        int inserted = 0;
        Vector3d sample = new Vector3d();
        for (int i = 0; i < count; i++) {
            Vector3d a = positions.get(i);
            result.add(a);
            if (i == count - 1 || inserted >= MAX_INSERTED) {
                continue;
            }
            Vector3d b = positions.get(i + 1);
            for (double t : SAMPLES) {
                a.lerp(b, t, sample);
                Vector3d pushed = new Vector3d(sample);
                if (pushOutAll(level, pushed, first, last, startBlock, endBlock)) {
                    result.add(pushed);
                    inserted++;
                }
            }
        }

        if (!moved && inserted == 0) {
            return input;
        }
        return withOrientations(result, input.get(count - 1).orientation());
    }

    /** Same orientation rule as Simulated's renderer: segment direction from +Y, or from -Y (flipped) when pointing down. */
    public static ObjectArrayList<RopeRenderPoint> withOrientations(List<Vector3d> positions, Quaternionf lastOrientation) {
        ObjectArrayList<RopeRenderPoint> out = new ObjectArrayList<>(positions.size());
        Quaternionf running = new Quaternionf(lastOrientation);
        Vector3d dir = new Vector3d();
        for (int i = 0; i < positions.size(); i++) {
            if (i < positions.size() - 1) {
                positions.get(i + 1).sub(positions.get(i), dir);
                if (dir.lengthSquared() > 1.0E-12) {
                    dir.normalize();
                    double downLimit = i == 0 ? 0.0 : -0.15;
                    if (dir.y < downLimit) {
                        running.rotationTo(0.0F, -1.0F, 0.0F, (float) dir.x, (float) dir.y, (float) dir.z);
                        running.rotateZ((float) Math.PI);
                    } else {
                        running.rotationTo(0.0F, 1.0F, 0.0F, (float) dir.x, (float) dir.y, (float) dir.z);
                    }
                }
            }
            out.add(new RopeRenderPoint(new Quaternionf(running), positions.get(i)));
        }
        return out;
    }

    /**
     * Pushes a world-space point out of world blocks and out of the blocks of nearby sub-levels (checked in each
     * sub-level's plot space at its render pose). The blocks holding the rope ends are skipped in every space.
     */
    private static boolean pushOutAll(ClientLevel level, Vector3d p, Vector3d first, Vector3d last, BlockPos startBlock, BlockPos endBlock) {
        boolean moved = pushOut(level, p, startBlock, endBlock);
        double r = RADIUS + 0.5;
        for (SubLevel subLevel : Sable.HELPER.getAllIntersecting(level,
                new BoundingBox3d(p.x - r, p.y - r, p.z - r, p.x + r, p.y + r, p.z + r))) {
            Pose3dc pose = subLevel instanceof ClientSubLevel client ? client.renderPose() : subLevel.logicalPose();
            Vector3d local = pose.transformPositionInverse(p, new Vector3d());
            Vector3d localFirst = pose.transformPositionInverse(first, new Vector3d());
            Vector3d localLast = pose.transformPositionInverse(last, new Vector3d());
            if (pushOut(level, local, BlockPos.containing(localFirst.x, localFirst.y, localFirst.z),
                    BlockPos.containing(localLast.x, localLast.y, localLast.z))) {
                pose.transformPosition(local, p);
                moved = true;
            }
        }
        return moved;
    }

    /**
     * Moves {@code p} so a sphere of {@link #RADIUS} around it no longer overlaps block collision boxes.
     *
     * @return whether the point was moved
     */
    private static boolean pushOut(ClientLevel level, Vector3d p, BlockPos ignoreA, BlockPos ignoreB) {
        boolean moved = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int iteration = 0; iteration < PUSH_ITERATIONS; iteration++) {
            boolean movedThisPass = false;
            int minX = Mth.floor(p.x - RADIUS);
            int maxX = Mth.floor(p.x + RADIUS);
            int minY = Mth.floor(p.y - RADIUS);
            int maxY = Mth.floor(p.y + RADIUS);
            int minZ = Mth.floor(p.z - RADIUS);
            int maxZ = Mth.floor(p.z + RADIUS);
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        pos.set(x, y, z);
                        if (pos.equals(ignoreA) || pos.equals(ignoreB) || !level.isLoaded(pos)) {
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
                            if (pushOutOfBox(p, local.move(x, y, z))) {
                                movedThisPass = true;
                            }
                        }
                    }
                }
            }
            if (!movedThisPass) {
                break;
            }
            moved = true;
        }
        return moved;
    }

    private static boolean pushOutOfBox(Vector3d p, AABB box) {
        boolean inside = p.x > box.minX && p.x < box.maxX
                && p.y > box.minY && p.y < box.maxY
                && p.z > box.minZ && p.z < box.maxZ;
        if (inside) {
            // Leave through the nearest face.
            double best = p.x - box.minX;
            int axis = 0;
            double sign = -1;
            double d = box.maxX - p.x;
            if (d < best) {
                best = d;
                sign = 1;
            }
            d = p.y - box.minY;
            if (d < best) {
                best = d;
                axis = 1;
                sign = -1;
            }
            d = box.maxY - p.y;
            if (d < best) {
                best = d;
                axis = 1;
                sign = 1;
            }
            d = p.z - box.minZ;
            if (d < best) {
                best = d;
                axis = 2;
                sign = -1;
            }
            d = box.maxZ - p.z;
            if (d < best) {
                best = d;
                axis = 2;
                sign = 1;
            }
            double move = (best + RADIUS) * sign;
            switch (axis) {
                case 0 -> p.x += move;
                case 1 -> p.y += move;
                default -> p.z += move;
            }
            return true;
        }
        double cx = Mth.clamp(p.x, box.minX, box.maxX);
        double cy = Mth.clamp(p.y, box.minY, box.maxY);
        double cz = Mth.clamp(p.z, box.minZ, box.maxZ);
        double dx = p.x - cx;
        double dy = p.y - cy;
        double dz = p.z - cz;
        double distSq = dx * dx + dy * dy + dz * dz;
        if (distSq >= RADIUS * RADIUS || distSq < 1.0E-12) {
            return false;
        }
        double dist = Math.sqrt(distSq);
        double scale = (RADIUS - dist) / dist;
        p.add(dx * scale, dy * scale, dz * scale);
        return true;
    }
}
