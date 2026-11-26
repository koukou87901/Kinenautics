package io.github.koukou87901.kinenautics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllBlocks;
import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.rope.strand.client.RopeStrandRenderer.RopeRenderPoint;
import dev.simulated_team.simulated.index.SimItems;
import dev.simulated_team.simulated.index.SimPartialModels;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import io.github.koukou87901.kinenautics.registry.KinenauticsRegistry;
import io.github.koukou87901.kinenautics.rope.RopeNodeBlock;
import io.github.koukou87901.kinenautics.rope.RopeRouting;
import io.github.koukou87901.kinenautics.rope.RoutePoint;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.ArrayList;
import java.util.List;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Draws Kinenautics ropes with Simulated's rope models, and the route preview while placing one. */
public final class KineticRopeRenderer {
    private KineticRopeRenderer() {
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack ps = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        if (!ClientKineticRopes.ropes().isEmpty()) {
            SuperByteBuffer middle = CachedBuffers.partialFacing(SimPartialModels.ROPE, AllBlocks.ROPE.getDefaultState(), Direction.NORTH);
            SuperByteBuffer knot = CachedBuffers.partialFacing(SimPartialModels.ROPE_KNOT, AllBlocks.ROPE.getDefaultState(), Direction.NORTH);
            VertexConsumer vb = buffers.getBuffer(RenderType.solid());
            boolean terrainFix = KinenauticsConfig.ropeTerrainRenderFix();
            for (ClientKineticRopes.ClientRope rope : ClientKineticRopes.ropes()) {
                for (List<Vector3d> span : rope.renderSpans(partialTick)) {
                    if (span.size() < 2) {
                        continue;
                    }
                    ObjectArrayList<RopeRenderPoint> points = RopeTerrainRenderFix.withOrientations(span, new Quaternionf());
                    if (terrainFix) {
                        points = RopeTerrainRenderFix.apply(points);
                    }
                    drawSpan(level, ps, vb, middle, knot, points, camera);
                }
            }
            buffers.endBatch(RenderType.solid());
        }

        drawRoutePreview(mc, level, ps, buffers, camera);
    }

    private static void drawSpan(ClientLevel level, PoseStack ps, VertexConsumer vb, SuperByteBuffer middle, SuperByteBuffer knot,
                                 List<RopeRenderPoint> points, Vec3 camera) {
        for (int i = 1; i < points.size(); i++) {
            RopeRenderPoint p0 = points.get(i - 1);
            RopeRenderPoint p1 = points.get(i);
            double length = p1.position().distance(p0.position());
            Vector3d pos = p0.position();
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(pos.x, pos.y, pos.z));
            ps.pushPose();
            ps.translate(pos.x - camera.x, pos.y - camera.y, pos.z - camera.z);
            ps.mulPose(p0.orientation());
            ps.translate(-0.5, -0.5, -0.5);
            if (i > 1) {
                knot.light(light).renderInto(ps, vb);
            }
            ps.translate(0.0, 0.5, 0.0);
            ps.scale(1.0F, (float) length, 1.0F);
            middle.light(light).renderInto(ps, vb);
            ps.popPose();
        }
    }

    /** Lines through the waypoints picked so far and on to the block under the crosshair. */
    private static void drawRoutePreview(Minecraft mc, ClientLevel level, PoseStack ps, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        if (mc.player == null) {
            return;
        }
        ItemStack stack = mc.player.getMainHandItem();
        if (!stack.is(SimItems.ROPE_COUPLING.get())) {
            return;
        }
        List<RoutePoint> route = stack.get(KinenauticsRegistry.ROPE_ROUTE.get());
        if (route == null || route.isEmpty()) {
            return;
        }
        List<Vec3> points = new ArrayList<>();
        for (RoutePoint point : route) {
            points.add(RopeRouting.worldPoint(level, point));
        }
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            points.add(level.getBlockState(blockHit.getBlockPos()).getBlock() instanceof RopeNodeBlock
                    ? worldAttachmentPoint(level, blockHit.getBlockPos())
                    : Sable.HELPER.projectOutOfSubLevel(level, hit.getLocation()));
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f pose = ps.last().pose();
        for (int i = 0; i < points.size() - 1; i++) {
            Vec3 a = points.get(i).subtract(camera);
            Vec3 b = points.get(i + 1).subtract(camera);
            Vec3 n = b.subtract(a).normalize();
            boolean last = i == points.size() - 2 && points.size() > route.size();
            float g = last ? 0.6F : 0.9F;
            lines.addVertex(pose, (float) a.x, (float) a.y, (float) a.z).setColor(1.0F, g, 0.3F, 1.0F)
                    .setNormal(ps.last(), (float) n.x, (float) n.y, (float) n.z);
            lines.addVertex(pose, (float) b.x, (float) b.y, (float) b.z).setColor(1.0F, g, 0.3F, 1.0F)
                    .setNormal(ps.last(), (float) n.x, (float) n.y, (float) n.z);
        }
        buffers.endBatch(RenderType.lines());
    }

    static Vec3 worldAttachmentPoint(ClientLevel level, BlockPos pos) {
        Vec3 local = level.getBlockState(pos).getBlock() instanceof RopeNodeBlock node ? node.attachmentPoint(pos) : pos.getCenter();
        return Sable.HELPER.projectOutOfSubLevel(level, local);
    }
}
