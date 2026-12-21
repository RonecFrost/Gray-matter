package com.ronecfrost.graymatter;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/** A repurposed nanomaterial cube. One directed intake; all other faces are fluid outlets. */
public final class NanoPumpBlock extends NaniteBlock {
    public static final DirectionProperty INTAKE=DirectionProperty.create("intake");
    public NanoPumpBlock(Properties properties){
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PAID,false).setValue(INTAKE,Direction.DOWN));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        super.createBlockStateDefinition(builder);builder.add(INTAKE);
    }
    public static BlockState form(BlockState cube,Direction intake){
        return GrayMatter.PUMP.get().defaultBlockState().setValue(PAID,cube.getValue(PAID)).setValue(INTAKE,intake);
    }
}
