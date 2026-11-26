package io.github.koukou87901.kinenautics.client;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import io.github.koukou87901.kinenautics.network.RopeRemovePayload;
import io.github.koukou87901.kinenautics.network.RopeShapePayload;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Vector3d;

/** Client copies of Kinenautics ropes, interpolated on Sable's interpolation clock. */
public final class ClientKineticRopes {
    /** How far behind the newest snapshot we render, like Simulated's ropes. */
    private static final double BUFFER_TICKS = 6.0;

    private static final Map<UUID, ClientRope> ROPES = new HashMap<>();
    private static ClientLevel ropesLevel;

    private ClientKineticRopes() {
    }

    public static Collection<ClientRope> ropes() {
        return ROPES.values();
    }

    public static void handleShape(RopeShapePayload payload) {
        checkLevel();
        ClientRope rope = ROPES.computeIfAbsent(payload.ropeId(), id -> new ClientRope());
        rope.addSnapshot(payload.interpolationTick(), payload.spans());
    }

    public static void handleRemove(RopeRemovePayload payload) {
        ROPES.remove(payload.ropeId());
    }

    /** Client tick: advance every rope to the current interpolation tick. */
    public static void tick() {
        checkLevel();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || ROPES.isEmpty()) {
            return;
        }
        ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        double tick = container.getInterpolation().getTickPointer();
        for (ClientRope rope : ROPES.values()) {
            rope.interpolate(tick);
        }
    }

    private static void checkLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != ropesLevel) {
            ROPES.clear();
            ropesLevel = level;
        }
    }

    record Snapshot(double tick, List<List<Vector3d>> spans) {
    }

    /** One rope: the snapshot buffer plus the previous and current interpolated span points. */
    public static final class ClientRope {
        private final Deque<Snapshot> snapshots = new ArrayDeque<>();
        private List<List<Vector3d>> previous = List.of();
        private List<List<Vector3d>> current = List.of();
        private boolean hasCurrent;

        void addSnapshot(int tick, List<List<Vector3d>> spans) {
            this.snapshots.addLast(new Snapshot(tick, spans));
            while (this.snapshots.size() > 32) {
                this.snapshots.removeFirst();
            }
            if (!this.hasCurrent) {
                this.current = copy(spans);
                this.previous = copy(spans);
                this.hasCurrent = true;
            }
        }

        void interpolate(double gameTick) {
            double target = gameTick - BUFFER_TICKS + 1.0;
            while (this.snapshots.size() > 2) {
                java.util.Iterator<Snapshot> it = this.snapshots.iterator();
                it.next();
                if (it.next().tick() <= target) {
                    this.snapshots.removeFirst();
                } else {
                    break;
                }
            }
            Snapshot before = null;
            Snapshot after = null;
            for (Snapshot snapshot : this.snapshots) {
                if (snapshot.tick() <= target) {
                    before = snapshot;
                } else {
                    after = snapshot;
                    break;
                }
            }
            List<List<Vector3d>> next;
            if (before != null && after != null) {
                double f = (target - before.tick()) / Math.max(1.0E-6, after.tick() - before.tick());
                next = lerp(before.spans(), after.spans(), f);
            } else if (before != null) {
                next = copy(before.spans());
            } else if (after != null) {
                next = copy(after.spans());
            } else {
                return;
            }
            this.previous = this.current;
            this.current = next;
        }

        /** Points of each span at the given partial tick. */
        public List<List<Vector3d>> renderSpans(float partialTick) {
            return lerp(this.previous, this.current, partialTick);
        }

        private static List<List<Vector3d>> copy(List<List<Vector3d>> spans) {
            List<List<Vector3d>> out = new ArrayList<>(spans.size());
            for (List<Vector3d> span : spans) {
                List<Vector3d> points = new ArrayList<>(span.size());
                for (Vector3d p : span) {
                    points.add(new Vector3d(p));
                }
                out.add(points);
            }
            return out;
        }

        /**
         * Interpolates span by span. Points are added and removed at a span's START, so when the point counts differ
         * they are matched from the END and the extra start points of {@code b} are taken as they are.
         */
        private static List<List<Vector3d>> lerp(List<List<Vector3d>> a, List<List<Vector3d>> b, double f) {
            if (a.size() != b.size()) {
                return copy(b);
            }
            List<List<Vector3d>> out = new ArrayList<>(b.size());
            for (int s = 0; s < b.size(); s++) {
                List<Vector3d> pa = a.get(s);
                List<Vector3d> pb = b.get(s);
                List<Vector3d> points = new ArrayList<>(pb.size());
                int offset = pb.size() - pa.size();
                for (int i = 0; i < pb.size(); i++) {
                    int ia = i - offset;
                    Vector3d q = new Vector3d(pb.get(i));
                    if (ia >= 0 && ia < pa.size()) {
                        pa.get(ia).lerp(pb.get(i), f, q);
                    }
                    points.add(q);
                }
                out.add(points);
            }
            return out;
        }
    }
}
