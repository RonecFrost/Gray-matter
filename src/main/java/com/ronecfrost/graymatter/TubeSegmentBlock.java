package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Each paid tube cell has a small solid rectangular collision shape and two ports. */
public final class TubeSegmentBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {
    public static final BooleanProperty WATERLOGGED=net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
    static final EnumMap<Direction,BooleanProperty> SIDES=new EnumMap<>(Direction.class);
    public static final BooleanProperty BUNDLED=BooleanProperty.create("bundled");
    public static final EnumProperty<ConduitType> TYPE=EnumProperty.create("conduit",ConduitType.class);
    static final VoxelShape[][] SHAPES=new VoxelShape[ConduitType.values().length][64];
    static{
        for(Direction d:Direction.values())SIDES.put(d,BooleanProperty.create(d.getName()));
        for(ConduitType type:ConduitType.values())for(int mask=0;mask<64;mask++){
            // Collision stays within the cell, with a slight allowance for the clipped corner.
            double r=type.radius*16+.3,lo=8-r,hi=8+r;
            VoxelShape s=Block.box(lo,lo,lo,hi,hi,hi);
            for(Direction d:Direction.values())if((mask&(1<<d.get3DDataValue()))!=0)s=Shapes.or(s,switch(d){
                case WEST->Block.box(0,lo,lo,8,hi,hi);case EAST->Block.box(8,lo,lo,16,hi,hi);
                case DOWN->Block.box(lo,0,lo,hi,8,hi);case UP->Block.box(lo,8,lo,hi,16,hi);
                case NORTH->Block.box(lo,lo,0,hi,hi,8);case SOUTH->Block.box(lo,lo,8,hi,hi,16);
            });
            SHAPES[type.ordinal()][mask]=s.optimize();
        }
    }
    TubeSegmentBlock(Properties props){super(props);BlockState s=stateDefinition.any();for(var prop:SIDES.values())s=s.setValue(prop,false);registerDefaultState(s.setValue(TYPE,ConduitType.ITEMS).setValue(BUNDLED,false).setValue(WATERLOGGED,false));}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){for(var prop:SIDES.values())b.add(prop);b.add(TYPE,BUNDLED,WATERLOGGED);}
    public static List<Direction> directions(BlockState state){List<Direction> dirs=new ArrayList<>(2);for(Direction d:Direction.values())if(state.getValue(SIDES.get(d)))dirs.add(d);return dirs;}
    BlockState connected(Direction a,Direction b){return connected(a,b,ConduitType.ITEMS);}
    BlockState connected(Direction a,Direction b,ConduitType type){return connectedMask((1<<a.get3DDataValue())|(1<<b.get3DDataValue()),type,false);}
    BlockState connectedMask(int mask,ConduitType type,boolean bundled){
        BlockState s=defaultBlockState().setValue(TYPE,type).setValue(BUNDLED,bundled);
        for(Direction d:Direction.values())s=s.setValue(SIDES.get(d),(mask&(1<<d.get3DDataValue()))!=0);return s;
    }
    public static int mask(BlockState state){int mask=0;for(Direction d:directions(state))mask|=1<<d.get3DDataValue();return mask;}

    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){int mask=0;for(Direction d:directions(state))mask|=1<<d.get3DDataValue();return SHAPES[state.getValue(TYPE).ordinal()][mask];}
    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return getShape(state,level,pos,context);}
    @Override protected net.minecraft.world.level.material.FluidState getFluidState(BlockState state){return state.getValue(WATERLOGGED)?net.minecraft.world.level.material.Fluids.WATER.getSource(false):super.getFluidState(state);}
    @Override protected BlockState updateShape(BlockState state,Direction direction,BlockState other,LevelAccessor level,BlockPos pos,BlockPos otherPos){if(state.getValue(WATERLOGGED))level.scheduleTick(pos,net.minecraft.world.level.material.Fluids.WATER,net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));return super.updateShape(state,direction,other,level,pos,otherPos);}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new TubeSegmentEntity(pos,state);}
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        if(!(level.getBlockEntity(pos) instanceof TubeSegmentEntity segment))return;
        if(segment.orphaned(level)){level.removeBlock(pos,false);return;}
        level.scheduleTick(pos,this,100);
    }
}

