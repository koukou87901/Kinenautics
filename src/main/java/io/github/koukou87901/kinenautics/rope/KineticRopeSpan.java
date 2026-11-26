package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.api.physics.object.rope.RopeHandle;
import dev.ryanhcode.sable.api.physics.object.rope.RopePhysicsObject;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.util.Mth;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * One physics rope between two neighbouring nodes of a {@link KineticRope}.
 * <p>
 * Points run from the START node (index 0) to the END node. Every segment is {@link #SEGMENT_LENGTH} long except the
 * first, whose length is {@link #firstSegmentLength}. Length can only change at the START, which is how rope slides
 * through a node: one span grows at its start while a neighbour shrinks at its start.
 */
public final class KineticRopeSpan extends RopePhysicsObject {
    public static final double SEGMENT_LENGTH = 1.0;
    public static final double COLLISION_RADIUS = 0.1875;
    /** Shortest first segment before a point is removed or the span stops shrinking. */
    public static final double MIN_FIRST_SEGMENT = 0.05;

    final KineticRope rope;
    /** Index of the START node in the rope's node list; END is the next node. */
    final int startNode;
    double firstSegmentLength;
    private final List<Vector3d> lastSynced = new ArrayList<>();
    boolean syncedOnce;
    /** Set when a node moved; attachments are re-applied on the next tick. */
    boolean reattach;

    KineticRopeSpan(KineticRope rope, int startNode, Collection<Vector3d> points, double firstSegmentLength) {
        super(points, COLLISION_RADIUS);
        this.rope = rope;
        this.startNode = startNode;
        this.firstSegmentLength = firstSegmentLength;
    }

    @Override
    public void onAddition(SubLevelPhysicsSystem physicsSystem) {
        super.onAddition(physicsSystem);
        this.setFirstSegmentLength(this.firstSegmentLength);
        this.rope.applyAttachments(physicsSystem.getLevel(), this);
    }

    /** Length the rope would have with no stretch. */
    public double restLength() {
        return this.firstSegmentLength + Math.max(0, this.points.size() - 2) * SEGMENT_LENGTH;
    }

    /** Length along the current points. */
    public double currentLength() {
        double total = 0.0;
        for (int i = 0; i < this.points.size() - 1; i++) {
            total += this.points.get(i).distance(this.points.get(i + 1));
        }
        return total;
    }

    /** Current length / rest length; above 1 the span is under tension. */
    public double stretch() {
        double rest = this.restLength();
        return rest > 1.0E-6 ? this.currentLength() / rest : 1.0;
    }

    /**
     * Shortens the span at its START by up to {@code amount} (positive), keeping at least two points and the
     * minimum first segment.
     *
     * @return how much it actually shortened
     */
    double shorten(double amount) {
        double applied = 0.0;
        double remaining = amount;
        while (remaining > 1.0E-9) {
            double available = this.firstSegmentLength - MIN_FIRST_SEGMENT;
            if (remaining <= available) {
                this.firstSegmentLength -= remaining;
                applied += remaining;
                break;
            }
            if (this.points.size() <= 2) {
                this.firstSegmentLength -= Math.max(0.0, available);
                applied += Math.max(0.0, available);
                break;
            }
            // Drop the first point: the old second segment (full length) becomes the first one.
            applied += this.firstSegmentLength;
            remaining -= this.firstSegmentLength;
            this.removeFirstPoint();
            this.firstSegmentLength = SEGMENT_LENGTH;
        }
        this.pushFirstSegmentLength();
        return applied;
    }

    /** Lengthens the span at its START by {@code amount} (positive), adding points at {@code startPoint} as needed. */
    void lengthen(double amount, Vector3dc startPoint) {
        this.firstSegmentLength += amount;
        while (this.firstSegmentLength > SEGMENT_LENGTH) {
            this.addPoint(startPoint);
            this.firstSegmentLength -= SEGMENT_LENGTH;
        }
        this.firstSegmentLength = Mth.clamp(this.firstSegmentLength, MIN_FIRST_SEGMENT, SEGMENT_LENGTH);
        this.pushFirstSegmentLength();
    }

    private void pushFirstSegmentLength() {
        if (this.isActive()) {
            this.setFirstSegmentLength(this.firstSegmentLength);
        }
    }

    void attach(RopeHandle.AttachmentPoint point, Vector3dc location, dev.ryanhcode.sable.sublevel.ServerSubLevel subLevel) {
        this.setAttachment(point, location, subLevel);
    }

    /** Whether the points moved enough since the last sync to send them again. */
    boolean needsSync() {
        if (!this.syncedOnce || this.lastSynced.size() != this.points.size()) {
            return true;
        }
        double threshold = 0.00625 * 0.00625;
        for (int i = 0; i < this.points.size(); i++) {
            if (this.points.get(i).distanceSquared(this.lastSynced.get(i)) > threshold) {
                return true;
            }
        }
        return false;
    }

    void markSynced() {
        this.syncedOnce = true;
        this.lastSynced.clear();
        for (Vector3d point : this.points) {
            this.lastSynced.add(new Vector3d(point));
        }
    }

    public List<Vector3d> pointsView() {
        return this.getPoints();
    }
}
