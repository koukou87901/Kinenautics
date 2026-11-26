package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.simulated_team.simulated.index.SimItems;
import io.github.koukou87901.kinenautics.Kinenautics;
import io.github.koukou87901.kinenautics.config.KinenauticsConfig;
import io.github.koukou87901.kinenautics.network.RopeRemovePayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/** All Kinenautics ropes of one dimension: storage, physics lifecycle and sliding. */
public final class KineticRopeManager extends SavedData {
    private static final String DATA_NAME = "kinenautics_ropes";

    private final ServerLevel level;
    private final Map<UUID, KineticRope> ropes = new LinkedHashMap<>();
    private final Long2ObjectOpenHashMap<UUID> ropeByNode = new Long2ObjectOpenHashMap<>();
    private int dirtyTimer;

    private KineticRopeManager(ServerLevel level) {
        this.level = level;
    }

    public static KineticRopeManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(() -> new KineticRopeManager(level), (tag, registries) -> load(level, tag), null),
                DATA_NAME);
    }

    public Collection<KineticRope> ropes() {
        return this.ropes.values();
    }

    public boolean isNodeUsed(BlockPos pos) {
        return this.ropeByNode.containsKey(pos.asLong());
    }

    @Nullable
    public KineticRope ropeAt(BlockPos pos) {
        UUID id = this.ropeByNode.get(pos.asLong());
        return id != null ? this.ropes.get(id) : null;
    }

    // ---- creation / removal ----

    @Nullable
    public KineticRope createRope(List<BlockPos> nodes) {
        return this.createRope(nodes, List.of());
    }

    /** {@code shapes.get(i)}: world-space shape points span i is first laid out through. */
    @Nullable
    public KineticRope createRope(List<BlockPos> nodes, List<List<Vec3>> shapes) {
        if (nodes.size() < 2) {
            return null;
        }
        for (BlockPos node : nodes) {
            if (this.isNodeUsed(node) || KineticRope.nodeBlock(this.level, node) == null) {
                return null;
            }
        }
        KineticRope rope = KineticRope.create(this.level, nodes, shapes);
        this.add(rope);
        this.setDirty();
        return rope;
    }

    private void add(KineticRope rope) {
        this.ropes.put(rope.id, rope);
        for (BlockPos node : rope.nodes) {
            this.ropeByNode.put(node.asLong(), rope.id);
        }
    }

    /** Removes the rope, its physics and its client copies; drops one rope item per span if asked. */
    public void destroyRope(KineticRope rope, @Nullable Vec3 dropAt, boolean drop) {
        this.ropes.remove(rope.id);
        for (BlockPos node : rope.nodes) {
            this.ropeByNode.remove(node.asLong(), rope.id);
        }
        SubLevelPhysicsSystem physics = this.physics();
        for (KineticRopeSpan span : rope.spans) {
            if (span.isActive() && physics != null) {
                physics.removeObject(span);
            }
        }
        RopeRemovePayload payload = new RopeRemovePayload(rope.id);
        for (UUID playerId : rope.trackingPlayers) {
            ServerPlayer player = this.level.getServer().getPlayerList().getPlayer(playerId);
            if (player != null) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
        rope.trackingPlayers.clear();
        if (drop && dropAt != null && this.level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            ItemStack stack = new ItemStack(SimItems.ROPE_COUPLING.get(), rope.spans.size());
            ItemEntity item = new ItemEntity(this.level, dropAt.x, dropAt.y, dropAt.z, stack);
            item.setDefaultPickUpDelay();
            this.level.addFreshEntity(item);
        }
        this.setDirty();
    }

    /** A node block was broken (not moved): the rope comes down. */
    public void onNodeRemoved(BlockPos pos) {
        KineticRope rope = this.ropeAt(pos);
        if (rope != null) {
            this.destroyRope(rope, KineticRope.worldAttachmentPoint(this.level, pos), true);
        }
    }

    /** A node block moved to a new position (sub-level assembly or split). */
    public void onNodeMoved(BlockPos oldPos, BlockPos newPos) {
        KineticRope rope = this.ropeAt(oldPos);
        if (rope == null) {
            return;
        }
        for (int i = 0; i < rope.nodes.size(); i++) {
            if (rope.nodes.get(i).equals(oldPos)) {
                rope.nodes.set(i, newPos.immutable());
            }
        }
        this.ropeByNode.remove(oldPos.asLong());
        this.ropeByNode.put(newPos.asLong(), rope.id);
        // Re-attach the spans that touch this node once the block is in place (next tick).
        for (KineticRopeSpan span : rope.spans) {
            span.reattach = true;
        }
        this.setDirty();
    }

    @Nullable
    private SubLevelPhysicsSystem physics() {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(this.level);
        return container != null ? container.physicsSystem() : null;
    }

    // ---- ticking ----

    /** Server level tick: validation, physics lifecycle, pose read-back and sliding. */
    public void tick() {
        if (this.ropes.isEmpty()) {
            return;
        }
        SubLevelPhysicsSystem physics = this.physics();
        if (physics == null) {
            return;
        }
        boolean anyActive = false;
        for (KineticRope rope : new ArrayList<>(this.ropes.values())) {
            if (!this.validate(rope)) {
                continue;
            }
            for (KineticRopeSpan span : rope.spans) {
                BlockPos start = rope.nodes.get(span.startNode);
                BlockPos end = rope.nodes.get(span.startNode + 1);
                boolean loaded = KineticRope.nodeLoaded(this.level, start) && KineticRope.nodeLoaded(this.level, end);
                if (!span.isActive()) {
                    if (loaded && physics.getTicketManager().wouldBeLoaded(this.level, span)) {
                        physics.addObject(span);
                        span.reattach = false;
                    }
                } else if (!loaded) {
                    physics.removeObject(span);
                } else {
                    if (span.reattach) {
                        rope.applyAttachments(this.level, span);
                        span.reattach = false;
                    }
                    span.updatePose();
                    anyActive = true;
                }
            }
            this.slide(rope);
        }
        if (anyActive && ++this.dirtyTimer >= 100) {
            this.dirtyTimer = 0;
            this.setDirty();
        }
    }

    /** Drops the rope if a loaded node is no longer a node block. */
    private boolean validate(KineticRope rope) {
        for (BlockPos node : rope.nodes) {
            if (KineticRope.nodeLoaded(this.level, node) && this.level.isLoaded(node) && KineticRope.nodeBlock(this.level, node) == null) {
                Kinenautics.LOGGER.debug("Rope {} lost its node at {}", rope.id, node);
                this.destroyRope(rope, KineticRope.worldAttachmentPoint(this.level, node), true);
                return false;
            }
        }
        return true;
    }

    /**
     * Moves rope through sliding nodes from the slack side to the taut side.
     * Through node i the left span (i - 1) and the right span (i) trade length; each changes at its own START.
     * <p>
     * The slide speed is a damped state per node (like a pulley wheel with inertia and friction), driven by the
     * filtered tension difference, so stretch noise does not pump energy into the rope.
     */
    private void slide(KineticRope rope) {
        double gain = KinenauticsConfig.guideSlideGain();
        double maxStep = KinenauticsConfig.guideMaxSlidePerTick();
        double friction = KinenauticsConfig.guideFriction();
        for (int i = 1; i < rope.nodes.size() - 1; i++) {
            RopeNodeBlock block = KineticRope.nodeBlock(this.level, rope.nodes.get(i));
            KineticRopeSpan left = rope.spans.get(i - 1);
            KineticRopeSpan right = rope.spans.get(i);
            if (block == null || !block.kind().slides() || !left.isActive() || !right.isActive()) {
                rope.slideVelocity[i] = 0.0;
                continue;
            }
            // Very short spans give spiky stretch ratios; clip single-tick spikes before filtering.
            double raw = Math.max(-0.2, Math.min(0.2, left.stretch() - right.stretch()));
            double filtered = rope.tensionDifference[i] += (raw - rope.tensionDifference[i]) * FILTER;
            double velocity = rope.slideVelocity[i] * DAMPING + filtered * gain * ACCELERATION;
            if (Math.abs(filtered) <= friction && Math.abs(velocity) < STICK_SPEED) {
                velocity = 0.0;
            }
            velocity = Math.max(-maxStep, Math.min(maxStep, velocity));
            double moved;
            if (velocity > 0) {
                // Left is tighter: rope moves from the right span into the left one.
                moved = right.shorten(velocity);
                if (moved > 0) {
                    left.lengthen(moved, this.startPoint(rope, left));
                }
            } else if (velocity < 0) {
                moved = left.shorten(-velocity);
                if (moved > 0) {
                    right.lengthen(moved, this.startPoint(rope, right));
                }
            } else {
                moved = 0.0;
            }
            // A span that ran out of rope stops the wheel.
            rope.slideVelocity[i] = moved + 1.0E-9 < Math.abs(velocity) ? 0.0 : velocity;
        }
    }

    private static final double FILTER = 0.25;
    private static final double DAMPING = 0.85;
    private static final double ACCELERATION = 0.05;
    private static final double STICK_SPEED = 0.002;

    private Vector3d startPoint(KineticRope rope, KineticRopeSpan span) {
        return JOMLConversion.toJOML(KineticRope.worldAttachmentPoint(this.level, rope.nodes.get(span.startNode)));
    }

    // ---- persistence ----

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (KineticRope rope : this.ropes.values()) {
            list.add(rope.save());
        }
        tag.put("ropes", list);
        return tag;
    }

    private static KineticRopeManager load(ServerLevel level, CompoundTag tag) {
        KineticRopeManager manager = new KineticRopeManager(level);
        ListTag list = tag.getList("ropes", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            KineticRope rope = KineticRope.load(list.getCompound(i));
            if (rope != null) {
                manager.add(rope);
            } else {
                Kinenautics.LOGGER.warn("Skipping a broken rope entry in {}", DATA_NAME);
            }
        }
        return manager;
    }

    ServerLevel level() {
        return this.level;
    }
}
