package com.ronecfrost.graymatter;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Air and free liquid volumes may be displaced by construction; waterlogged solids may not. */
public final class ConstructionSpace {
    private ConstructionSpace(){}
    public static boolean open(BlockState state){
        return state.isAir()||state.getBlock() instanceof LiquidBlock||state.is(Blocks.BUBBLE_COLUMN);
    }
}
