package io.github.koukou87901.kinenautics.debug;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import dev.simulated_team.simulated.content.blocks.rope.RopeStrandHolderBehavior;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.RopeAttachment;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerLevelRopeManager;
import dev.simulated_team.simulated.content.blocks.rope.strand.server.ServerRopeStrand;
import io.github.koukou87901.kinenautics.rope.KineticRope;
import io.github.koukou87901.kinenautics.rope.KineticRopeManager;
import io.github.koukou87901.kinenautics.rope.KineticRopeSpan;
import io.github.koukou87901.kinenautics.rope.RopeClearance;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/**
 * Debug commands (op level 2):
 * {@code /kinenautics ropes} lists Simulated rope strands, {@code /kinenautics kropes} lists Kinenautics ropes,
 * {@code /kinenautics link x y z;s x y z;x y z} builds a Kinenautics rope through the given node blocks
 * ({@code s x y z} = world-space shape point the rope is first laid through).
 */
public final class RopeDebugCommand {
    private RopeDebugCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("kinenautics")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("ropes").executes(ctx -> listSimulated(ctx.getSource())))
                .then(Commands.literal("kropes").executes(ctx -> listKinetic(ctx.getSource())))
                .then(Commands.literal("clearance").then(Commands.argument("from", Vec3Argument.vec3(false))
                        .then(Commands.argument("to", Vec3Argument.vec3(false)).executes(ctx -> {
                            Vec3 from = Vec3Argument.getVec3(ctx, "from");
                            Vec3 to = Vec3Argument.getVec3(ctx, "to");
                            RopeClearance.SegmentCheck check = RopeClearance.checkSegment(ctx.getSource().getLevel(), from, to, java.util.Set.of());
                            boolean refused = check.max() >= KinenauticsConfig.placementMaxOverlap()
                                    || check.meanRatio() >= KinenauticsConfig.placementMeanOverlapRatio();
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format("max=%.4f meanRatio=%.4f -> %s",
                                    check.max(), check.meanRatio(), refused ? "refused" : "allowed")), false);
                            return refused ? 0 : 1;
                        }))))
                .then(Commands.literal("link").then(Commands.argument("nodes", StringArgumentType.greedyString())
                        .executes(ctx -> link(ctx.getSource(), StringArgumentType.getString(ctx, "nodes"))))));
    }

    private static int link(CommandSourceStack source, String text) {
        List<BlockPos> nodes = new ArrayList<>();
        List<List<Vec3>> shapes = new ArrayList<>();
        List<Vec3> shape = new ArrayList<>();
        for (String part : text.split(";")) {
            String[] xyz = part.trim().split("\\s+");
            boolean shapePoint = xyz.length == 4 && xyz[0].equals("s");
            if (xyz.length != 3 && !shapePoint) {
                source.sendFailure(Component.literal("bad point: " + part + " (node: x y z, shape point: s x y z)"));
                return 0;
            }
            if (shapePoint) {
                shape.add(new Vec3(Double.parseDouble(xyz[1]), Double.parseDouble(xyz[2]), Double.parseDouble(xyz[3])));
                continue;
            }
            if (!nodes.isEmpty()) {
                shapes.add(shape);
                shape = new ArrayList<>();
            }
            nodes.add(new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2])));
        }
        KineticRope rope = KineticRopeManager.get(source.getLevel()).createRope(nodes, shapes);
        if (rope == null) {
            source.sendFailure(Component.literal("could not build the rope (node missing or in use)"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("rope " + rope.id()), false);
        return 1;
    }

    private static int listKinetic(CommandSourceStack source) {
        KineticRopeManager manager = KineticRopeManager.get(source.getLevel());
        if (manager.ropes().isEmpty()) {
            source.sendSuccess(() -> Component.literal("no kinenautics ropes"), false);
            return 0;
        }
        for (KineticRope rope : manager.ropes()) {
            StringBuilder line = new StringBuilder("rope ").append(rope.id()).append(" nodes=");
            for (BlockPos node : rope.nodes()) {
                line.append('(').append(node.toShortString()).append(')');
            }
            for (KineticRopeSpan span : rope.spans()) {
                List<Vector3d> points = span.pointsView();
                Vector3d a = points.getFirst();
                Vector3d b = points.getLast();
                line.append(String.format(" | active=%s n=%d rest=%.2f len=%.2f stretch=%.4f (%.2f %.2f %.2f)->(%.2f %.2f %.2f)",
                        span.isActive(), points.size(), span.restLength(), span.currentLength(), span.stretch(),
                        a.x, a.y, a.z, b.x, b.y, b.z));
            }
            String text = line.toString();
            source.sendSuccess(() -> Component.literal(text), false);
        }
        return manager.ropes().size();
    }

    private static int listSimulated(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        ServerLevelRopeManager manager = ServerLevelRopeManager.getOrCreate(level);
        if (manager == null || manager.getAllStrands().isEmpty()) {
            source.sendSuccess(() -> Component.literal("no rope strands"), false);
            return 0;
        }
        int count = 0;
        for (ServerRopeStrand strand : manager.getAllStrands()) {
            count++;
            StringBuilder line = new StringBuilder();
            line.append("strand ").append(strand.getUUID()).append(" active=").append(strand.isActive())
                    .append(" points=").append(strand.getPoints().size())
                    .append(String.format(" length=%.2f goal=%.2f", strand.getCurrentExtension(), strand.getExtension()));
            if (!strand.getPoints().isEmpty()) {
                Vector3d a = strand.getPoints().getFirst();
                Vector3d b = strand.getPoints().getLast();
                line.append(String.format(" first=(%.2f %.2f %.2f) last=(%.2f %.2f %.2f)", a.x, a.y, a.z, b.x, b.y, b.z));
            }
            for (RopeAttachment attachment : strand.getAttachments()) {
                boolean holder = level.getBlockEntity(attachment.blockAttachment()) instanceof SmartBlockEntity be
                        && be.getBehaviour(RopeStrandHolderBehavior.TYPE) != null;
                line.append(" | ").append(attachment.point()).append(" pos=").append(attachment.blockAttachment().toShortString())
                        .append(" sub=").append(attachment.subLevelID()).append(" holder=").append(holder);
            }
            String text = line.toString();
            source.sendSuccess(() -> Component.literal(text), false);
        }
        return count;
    }
}
