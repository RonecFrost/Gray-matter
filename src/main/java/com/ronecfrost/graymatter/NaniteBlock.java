package com.ronecfrost.graymatter;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class NaniteBlock extends Block {
    public static final BooleanProperty PAID = BooleanProperty.create("paid");
    public NaniteBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PAID, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PAID);
    }
}
