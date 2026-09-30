package com.rae.crowns.content.nuclear.rod;

import com.rae.crowns.content.nuclear.IHaveNeutronImpact;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import org.antlr.v4.runtime.atn.BlockEndState;
import org.jetbrains.annotations.Nullable;

/**
 * Interfaces for block able to hold a rod through them, the block entity will be responsible for storing what the rod is,
 * and it's position.
 */
public interface IRodContainerBlockEntity extends IHaveNeutronImpact {

    /**
     * Resolves at most one hand-off to the neighboring container when this rod's
     * offset has left [-0.5, 0.5]. Any further cascade
     * (e.g. a row of touching rods) is picked up by the neighbor on its own next
     * tick, not synchronously in this call.
     */
    default void checkValidity(SmartBlockEntity blockEntity) {
        Level level = blockEntity.getLevel();
        assert level != null;
        if (level.isClientSide) return; // block placement must stay server-authoritative
        if (getRodContained() == null) return;
        float    offset      = getOffset();
        int      relativePos = offset > 0 ? 1 : -1;
        BlockPos pos         = blockEntity.getBlockPos().relative(getAxis(), relativePos);
        Direction facing = Direction.get(
                offset < 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE,
                getAxis());

        if (level.getBlockEntity(pos) instanceof IRodContainerBlockEntity neighbour) {
            InsertionResult result = neighbour.tryInsertRod(getRodContained(), facing, offset);
            if (result.removeBlock()) {//collision should be
                neighbour.setRod(getRodContained());
                neighbour.setOffset(result.offset() - relativePos);
                setRod(null);
                //this.setOffset(0); please don't.
            } else {
                this.setOffset(result.offset());
            }
        } else if (level.getBlockState(pos).canBeReplaced()) {
            if (offset <= 0.5f && offset >= -0.5f) return;//if it doesn't need to move don't move it
            FluidState state       = level.getFluidState(pos);
            boolean    waterlogged = state.is(FluidTags.WATER);
            level.setBlock(pos, getRodContained().defaultBlockState()
                            .trySetValue(RodBlock.AXIS, getAxis())
                            .trySetValue(RodBlock.WATERLOGGED, waterlogged)
                    , 11);
            if (level.getBlockEntity(pos) instanceof IRodContainerBlockEntity neighbour) {
                neighbour.setRod(getRodContained());
                neighbour.setOffset(offset - relativePos);
            }
            setRod(null);
            this.setOffset(0);
        } else {
            // blocked by a solid, non-container block.
            this.setOffset(0);
        }
        blockEntity.sendData();
    }

    /**
     * @return The Rod contained, null if none
     */
    @Nullable RodBlock getRodContained();

    /**
     *
     * @return the position of the rod contained [-0.5, 0.5]
     */
    float getOffset();

    Direction.Axis getAxis();

    /**
     *
     * @param rod       The rod inserted
     * @param facing    The face from which it's inserted
     * @param newOffset The offset relative to the Block inserting
     * @return The result
     */
    default InsertionResult tryInsertRod(RodBlock rod, Direction facing, float newOffset) {
        if (getRodContained() == null) {
            boolean shouldRemoveBlock = newOffset > 0.5 || newOffset < -0.5;
            if (shouldRemoveBlock) setRod(rod);
            return new InsertionResult(shouldRemoveBlock, newOffset);
        }

        Direction.AxisDirection direction = facing.getAxisDirection();
        Direction.Axis          axis      = facing.getAxis();
        if (axis != getAxis())
            return new InsertionResult(false, 0);

        //First clamp to the maximum
        float clampedOffset;
        if (direction == Direction.AxisDirection.NEGATIVE) {
            clampedOffset = Math.min(getOffset(), newOffset);
        } else {
            clampedOffset = Math.max(getOffset(), newOffset);
        }

        if (clampedOffset > 0.5 || clampedOffset < -0.5) {
            return new InsertionResult(true, clampedOffset);
        } else {
            return new InsertionResult(false, clampedOffset);
        }
    }

    void setRod(RodBlock rod);

    void setOffset(float offset);

    float getInterpolatedOffset(float partialTicks);

    /**
     *
     * @return the percentage of incoming radiation moderated
     */
    float getAbsorption();

    /**
     *
     * @return the percentage of incoming radiation moderated
     */
    float getModeration();

    /**
     * unused, for future radiation computation.
     *
     * @return the percentage of incoming radiation reflected
     */
    float getReflection();

    record InsertionResult(boolean removeBlock, float offset) {

    }

    /**
     * Called when a ray meets this container's own cell (no position known).
     */
    @Override
    default Couple<Float> absorbNeutrons(Couple<Float> radiationFlux) {
        if (this instanceof BlockEntity be) {
            return absorbNeutrons(radiationFlux, be.getBlockPos());
        }
        throw new UnsupportedOperationException("this methode isn't implemented for non BE class");
    }

    /**
     * A rod occupies its own cell and overhangs by |offset| into the neighbour on the side its offset points to.
     * The flux only interacts if the ray cell is one of those two cells, otherwise it goes through untouched.
     *
     * @param radiationFlux the incoming flux (fast, thermal)
     * @param rayPos        the cell of the ray where this container was registered
     */
    @Override
    default Couple<Float> absorbNeutrons(Couple<Float> radiationFlux, BlockPos rayPos) {
        RodBlock rod = getRodContained();
        if (rod == null) return radiationFlux;

        if (this instanceof BlockEntity be) {
            BlockPos self = be.getBlockPos();
            float    moderation;
            float    absorption;

            if (rayPos.equals(self)) {
                moderation = getModeration();
                absorption = getAbsorption();
            } else {
                float offset = getOffset();
                if (offset == 0f) return radiationFlux;

                Direction overhangDir = Direction.get(
                        offset > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE,
                        getAxis());
                if (!rayPos.equals(self.relative(overhangDir))) {
                    return radiationFlux; // rod doesn't reach this cell (it points the other way)
                }

                float occupiedInserted = Math.abs(offset);
                moderation = occupiedInserted * rod.getMaterialModeration();
                absorption = occupiedInserted * rod.getMaterialAbsorption();
            }

            float fast    = radiationFlux.getFirst();
            float thermal = radiationFlux.getSecond();

            if (moderation > 0f) {
                float slowed = fast * moderation;
                fast -= slowed;
                thermal += slowed;
            }
            if (absorption > 0f) {
                fast -= fast * absorption;
                thermal -= thermal * absorption;
            }
            return Couple.create(fast, thermal);
        }
        throw new UnsupportedOperationException("this methode isn't implemented for non BE class");
    }

    /** A rod isn't fissile. */
    @Override
    default float getEffectiveK() {
        return 0f;
    }
}