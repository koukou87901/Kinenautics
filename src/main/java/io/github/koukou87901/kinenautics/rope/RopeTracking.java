package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.api.sublevel.SubLevelTrackingPlugin;
import io.github.koukou87901.kinenautics.network.RopeRemovePayload;
import io.github.koukou87901.kinenautics.network.RopeShapePayload;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * Sends rope shapes to nearby players on Sable's tracking schedule, so ropes interpolate on the same clock as the
 * sub-levels they hang from.
 */
public final class RopeTracking implements SubLevelTrackingPlugin {
    private final ServerLevel level;

    public RopeTracking(ServerLevel level) {
        this.level = level;
    }

    @Override
    public Iterable<UUID> neededPlayers() {
        Set<UUID> players = new HashSet<>();
        for (KineticRope rope : KineticRopeManager.get(this.level).ropes()) {
            for (ServerPlayer player : this.playersInRange(rope)) {
                players.add(player.getUUID());
            }
        }
        return players;
    }

    @Override
    public void sendTrackingData(int interpolationTick) {
        for (KineticRope rope : KineticRopeManager.get(this.level).ropes()) {
            List<ServerPlayer> inRange = this.playersInRange(rope);
            Set<UUID> inRangeIds = new HashSet<>();
            boolean changed = false;
            for (KineticRopeSpan span : rope.spans) {
                if (span.needsSync()) {
                    changed = true;
                    break;
                }
            }
            RopeShapePayload payload = null;
            for (ServerPlayer player : inRange) {
                inRangeIds.add(player.getUUID());
                boolean fresh = rope.trackingPlayers.add(player.getUUID());
                if (fresh || changed) {
                    if (payload == null) {
                        payload = shape(rope, interpolationTick);
                    }
                    PacketDistributor.sendToPlayer(player, payload);
                }
            }
            if (changed) {
                for (KineticRopeSpan span : rope.spans) {
                    span.markSynced();
                }
            }
            // Players that walked away forget the rope.
            rope.trackingPlayers.removeIf(id -> {
                if (inRangeIds.contains(id)) {
                    return false;
                }
                ServerPlayer player = this.level.getServer().getPlayerList().getPlayer(id);
                if (player != null) {
                    PacketDistributor.sendToPlayer(player, new RopeRemovePayload(rope.id));
                }
                return true;
            });
        }
    }

    private static RopeShapePayload shape(KineticRope rope, int interpolationTick) {
        List<List<Vector3d>> spans = new ArrayList<>(rope.spans.size());
        for (KineticRopeSpan span : rope.spans) {
            List<Vector3d> points = new ArrayList<>(span.pointsView().size());
            for (Vector3d p : span.pointsView()) {
                points.add(new Vector3d(p));
            }
            spans.add(points);
        }
        return new RopeShapePayload(rope.id, interpolationTick, spans);
    }

    private List<ServerPlayer> playersInRange(KineticRope rope) {
        AABB bounds = null;
        for (KineticRopeSpan span : rope.spans) {
            for (Vector3d p : span.pointsView()) {
                AABB point = new AABB(p.x, p.y, p.z, p.x, p.y, p.z);
                bounds = bounds == null ? point : bounds.minmax(point);
            }
        }
        List<ServerPlayer> result = new ArrayList<>();
        if (bounds == null) {
            return result;
        }
        double range = (this.level.getServer().getPlayerList().getViewDistance() + 1) * 16.0;
        AABB area = bounds.inflate(range);
        for (ServerPlayer player : this.level.players()) {
            if (area.contains(player.position())) {
                result.add(player);
            }
        }
        return result;
    }
}
