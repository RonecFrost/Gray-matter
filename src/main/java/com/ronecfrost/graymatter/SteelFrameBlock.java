package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Decorative 2-pixel steel cage. Openings are 12/16 block wide. */
public final class SteelFrameBlock extends Block {
    private static final VoxelShape POSTS=Shapes.or(
        box(0,0,0,2,16,2), box(14,0,0,16,16,2),
        box(0,0,14,2,16,16), box(14,0,14,16,16,16));
    private static VoxelShape ring(int y){
        return Shapes.or(
            box(2,y,0,14,y+2,2),box(2,y,14,14,y+2,16),
            box(0,y,2,2,y+2,14),box(14,y,2,16,y+2,14));
    }
    static final VoxelShape TOP=ring(14);
    static final VoxelShape WALK_THROUGH=Shapes.or(POSTS,ring(0)).optimize();
    static final VoxelShape CAGE=Shapes.or(WALK_THROUGH,TOP).optimize();

    public SteelFrameBlock(Properties props){super(props);}

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return CAGE;
    }

    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        // A full top rail would stop a standing player even in a centered side opening.
        // Keep the rail solid when approached from above, but permit walking under/through it
        // from below. The corner posts and 1/8-block step remain solid at all times.
        return context.isAbove(TOP,pos,true)?CAGE:WALK_THROUGH;
    }
}
