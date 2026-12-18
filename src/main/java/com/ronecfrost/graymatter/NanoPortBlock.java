package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

/** A low-profile connector oriented by the face it was placed against. */
public final class NanoPortBlock extends MachineBlock {
    public static final DirectionProperty FACING=BlockStateProperties.FACING;
    NanoPortBlock(Properties p){super(Industry.Kind.PORT,p);registerDefaultState(defaultBlockState().setValue(FACING,Direction.UP));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return super.getStateForPlacement(c).setValue(FACING,c.getClickedFace());}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return switch(s.getValue(FACING)){
        case UP->Block.box(2,0,2,14,3,14);case DOWN->Block.box(2,13,2,14,16,14);
        case NORTH->Block.box(2,2,13,14,14,16);case SOUTH->Block.box(2,2,0,14,14,3);
        case WEST->Block.box(13,2,2,16,14,14);case EAST->Block.box(0,2,2,3,14,14);
    };}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACING)));}
}
