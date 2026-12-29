package com.rae.crowns.content.thermodynamics.turbine;

import com.rae.crowns.init.misc.BlockEntityInit;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.block.WrenchableDirectionalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.system.NonnullDefault;

@NonnullDefault
public class SteamInputBlock extends WrenchableDirectionalBlock implements IBE<SteamInputBlockEntity> {

    public SteamInputBlock(Properties pProperties) {
        super(pProperties);
    }

    @Override
    public Class<SteamInputBlockEntity> getBlockEntityClass() {
        return SteamInputBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends SteamInputBlockEntity> getBlockEntityType() {
        return BlockEntityInit.STEAM_INPUT.get();
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, world, pos, newState);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        BlockState rotated = getRotatedBlockState(state, context.getClickedFace());
        Level      level   = context.getLevel();
        BlockPos   pos     = context.getClickedPos();

        if (rotated.hasProperty(DirectionalBlock.FACING) && state.hasProperty(DirectionalBlock.FACING)
                && state.getValue(DirectionalBlock.FACING) == rotated.getValue(DirectionalBlock.FACING)) {
            withBlockEntityDo(level, pos, be -> {
                        if (be.steamCurrent != null) be.steamCurrent.invalidate();
                    }
            );//kill the stream that is facing. rebuild one next tick.
        }

        return super.onWrenched(state, context);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        super.onBlockStateChange(level, pos, oldState, newState);
        if (level.getBlockEntity(pos) instanceof SteamInputBlockEntity be) {
            be.updateSteamFlow = true;
        }
    }
}