package io.github.koukou87901.kinenautics.rope;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block a Kinenautics rope can be tied to or routed through. */
public class RopeNodeBlock extends Block implements BlockSubLevelAssemblyListener {
    private final RopeNodeKind kind;
    private final VoxelShape shape;
    private final Vec3 attachmentOffset;

    public RopeNodeBlock(Properties properties, RopeNodeKind kind, VoxelShape shape, Vec3 attachmentOffset) {
        super(properties);
        this.kind = kind;
        this.shape = shape;
        this.attachmentOffset = attachmentOffset;
    }

    public RopeNodeKind kind() {
        return this.kind;
    }

    /** Where the rope is tied, in block space of the level the block is in (plot coordinates on a sub-level). */
    public Vec3 attachmentPoint(BlockPos pos) {
        return Vec3.atLowerCornerOf(pos).add(this.attachmentOffset);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return this.shape;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock()) && !movedByPiston && level instanceof ServerLevel serverLevel) {
            KineticRopeManager.get(serverLevel).onNodeRemoved(pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void afterMove(ServerLevel originLevel, ServerLevel resultingLevel, BlockState state, BlockPos oldPos, BlockPos newPos) {
        // Sub-level assembly and splits move blocks to a new plot position; keep the rope on the block.
        KineticRopeManager.get(resultingLevel).onNodeMoved(oldPos, newPos);
    }
}
