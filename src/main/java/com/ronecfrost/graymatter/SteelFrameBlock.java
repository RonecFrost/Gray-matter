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
    static final VoxelShape CAGE=Shapes.or(POSTS,ring(0),ring(14)).optimize();
    // A continuous hollow square tube for collision: solid walls, open top and bottom.
    static final VoxelShape WALLS=Shapes.or(
        box(0,0,0,16,16,2),box(0,0,14,16,16,16),
        box(0,0,2,2,16,14),box(14,0,2,16,16,14)).optimize();

    public SteelFrameBlock(Properties props){super(props);}

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return CAGE;
    }

    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        return WALLS;
    }
}
