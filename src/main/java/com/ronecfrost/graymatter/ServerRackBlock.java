package com.ronecfrost.graymatter;

import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;

/** The open rack face is local north; occupancy remains four stable, orientation-independent bits. */
public final class ServerRackBlock extends MachineBlock {
    public static final IntegerProperty THERMAL=IntegerProperty.create("thermal",0,4);
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    ServerRackBlock(Properties p){super(Industry.Kind.RACK,p);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(THERMAL,0));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(FACING,THERMAL);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return super.getStateForPlacement(c).setValue(FACING,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return s.setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return rotate(s,m.getRotation(s.getValue(FACING)));}
}
