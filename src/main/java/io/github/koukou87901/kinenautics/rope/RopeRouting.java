package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.index.SimDataComponents;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import io.github.koukou87901.kinenautics.registry.KinenauticsRegistry;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Route mode of Simulated's rope item.
 * <ol>
 *   <li>Click a Rope Anchor to start.</li>
 *   <li>Click Rope Guides to route through them (the rope stays on them and slides), and/or click any other block to
 *       add a shape point: the new rope is laid out through it, then left to physics.</li>
 *   <li>Click another Rope Anchor to finish. Sneak-click removes the last point.</li>
 * </ol>
 * Returns {@code null} when the click is not ours, so Simulated's own handling runs.
 */
public final class RopeRouting {
    /** Shape points sit this far off the clicked face so the new rope does not start inside the block. */
    private static final double SHAPE_POINT_LIFT = KineticRopeSpan.COLLISION_RADIUS + 0.05;
    private static final int MAX_ROUTE_POINTS = 64;

    private RopeRouting() {
    }

    @Nullable
    public static InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos().immutable();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        List<RoutePoint> route = stack.get(KinenauticsRegistry.ROPE_ROUTE.get());
        RopeNodeBlock node = level.getBlockState(pos).getBlock() instanceof RopeNodeBlock n ? n : null;
        boolean sneaking = player != null && player.isShiftKeyDown();
        boolean client = level.isClientSide;

        if (route == null || route.isEmpty()) {
            if (node == null || sneaking) {
                return null;
            }
            if (node.kind() != RopeNodeKind.ANCHOR) {
                message(player, "start_on_anchor");
                return InteractionResult.FAIL;
            }
            if (level instanceof ServerLevel serverLevel && KineticRopeManager.get(serverLevel).isNodeUsed(pos)) {
                message(player, "node_in_use");
                return InteractionResult.FAIL;
            }
            stack.remove(SimDataComponents.ROPE_FIRST_CONNECTION);
            stack.set(KinenauticsRegistry.ROPE_ROUTE.get(), List.of(RoutePoint.node(pos)));
            return InteractionResult.sidedSuccess(client);
        }

        if (sneaking) {
            List<RoutePoint> shorter = new ArrayList<>(route.subList(0, route.size() - 1));
            if (shorter.isEmpty()) {
                stack.remove(KinenauticsRegistry.ROPE_ROUTE.get());
            } else {
                stack.set(KinenauticsRegistry.ROPE_ROUTE.get(), shorter);
            }
            return InteractionResult.sidedSuccess(client);
        }
        if (route.size() >= MAX_ROUTE_POINTS) {
            message(player, "too_many_points");
            return InteractionResult.FAIL;
        }

        RoutePoint last = route.get(route.size() - 1);
        RoutePoint next;
        if (node != null) {
            if (last.node() && last.pos().equals(pos)) {
                return InteractionResult.sidedSuccess(client);
            }
            for (RoutePoint point : route) {
                if (point.node() && point.pos().equals(pos)) {
                    message(player, "already_on_route");
                    return InteractionResult.FAIL;
                }
            }
            if (level instanceof ServerLevel serverLevel && KineticRopeManager.get(serverLevel).isNodeUsed(pos)) {
                message(player, "node_in_use");
                return InteractionResult.FAIL;
            }
            next = RoutePoint.node(pos);
        } else {
            Direction face = context.getClickedFace();
            Vec3 point = context.getClickLocation().add(Vec3.atLowerCornerOf(face.getNormal()).scale(SHAPE_POINT_LIFT));
            next = RoutePoint.shape(pos, point);
        }

        Vec3 from = worldPoint(level, last);
        Vec3 to = worldPoint(level, next);
        if (from.distanceTo(to) > KinenauticsConfig.maxSpanLength()) {
            message(player, "too_far");
            return InteractionResult.FAIL;
        }
        // Refuse a straight piece that runs through blocks; shallow overlaps are pushed out when the rope is built.
        RopeClearance.SegmentCheck check = RopeClearance.checkSegment(level, from, to, ignoredBlocks(last, next));
        if (check.max() >= KinenauticsConfig.placementMaxOverlap() || check.meanRatio() >= KinenauticsConfig.placementMeanOverlapRatio()) {
            message(player, "blocked");
            return InteractionResult.FAIL;
        }

        List<RoutePoint> extended = new ArrayList<>(route);
        extended.add(next);
        if (node == null || node.kind() != RopeNodeKind.ANCHOR) {
            stack.set(KinenauticsRegistry.ROPE_ROUTE.get(), extended);
            return InteractionResult.sidedSuccess(client);
        }

        // An anchor ends the route: build the rope.
        List<BlockPos> nodes = new ArrayList<>();
        List<List<Vec3>> shapes = new ArrayList<>();
        List<Vec3> currentShape = new ArrayList<>();
        List<Double> spanLengths = new ArrayList<>();
        Vec3 previous = null;
        double spanLength = 0.0;
        for (RoutePoint point : extended) {
            Vec3 world = worldPoint(level, point);
            if (previous != null) {
                spanLength += previous.distanceTo(world);
            }
            previous = world;
            if (point.node()) {
                if (!nodes.isEmpty()) {
                    shapes.add(currentShape);
                    spanLengths.add(spanLength);
                }
                nodes.add(point.pos());
                currentShape = new ArrayList<>();
                spanLength = 0.0;
            } else {
                currentShape.add(world);
            }
        }

        int cost = cost(spanLengths);
        boolean creative = player != null && player.hasInfiniteMaterials();
        if (!creative && stack.getCount() < cost) {
            message(player, "not_enough_rope", cost);
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel serverLevel) {
            KineticRope rope = KineticRopeManager.get(serverLevel).createRope(nodes, shapes);
            if (rope == null) {
                message(player, "cannot_build");
                return InteractionResult.FAIL;
            }
            serverLevel.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.5F, 1.0F);
            if (!creative) {
                stack.shrink(cost);
            }
        }
        stack.remove(KinenauticsRegistry.ROPE_ROUTE.get());
        return InteractionResult.sidedSuccess(client);
    }

    /** Node blocks at either end of a piece are where the rope is tied, so they don't count as obstacles. */
    private static java.util.Set<BlockPos> ignoredBlocks(RoutePoint a, RoutePoint b) {
        java.util.Set<BlockPos> ignore = new java.util.HashSet<>();
        if (a.node()) {
            ignore.add(a.pos());
        }
        if (b.node()) {
            ignore.add(b.pos());
        }
        return ignore;
    }

    /** One rope item per started {@code maxSpanLength} blocks of each span (one per span for normal lengths). */
    public static int cost(List<Double> spanLengths) {
        double unit = KinenauticsConfig.maxSpanLength();
        int cost = 0;
        for (double length : spanLengths) {
            cost += Math.max(1, Mth.ceil(length / unit));
        }
        return cost;
    }

    /** World-space position of a route point (node attachment point, or the shape point). */
    public static Vec3 worldPoint(Level level, RoutePoint point) {
        Vec3 local;
        if (point.node()) {
            local = level.getBlockState(point.pos()).getBlock() instanceof RopeNodeBlock node
                    ? node.attachmentPoint(point.pos()) : point.pos().getCenter();
        } else {
            local = point.point();
        }
        return Sable.HELPER.projectOutOfSubLevel(level, local);
    }

    private static void message(@Nullable Player player, String key, Object... args) {
        if (player != null && !player.level().isClientSide) {
            player.displayClientMessage(Component.translatable("message.kinenautics.rope." + key, args), true);
        }
    }
}
