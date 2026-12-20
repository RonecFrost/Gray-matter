package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.*;
import java.util.*;

/** Each paid tube cell has a small solid rectangular collision shape and two ports. */
public final class TubeSegmentBlock extends Block implements EntityBlock {
    static final EnumMap<Direction,BooleanProperty> SIDES=new EnumMap<>(Direction.class);
    static final VoxelShape[] SHAPES=new VoxelShape[64];
    static{
        for(Direction d:Direction.values())SIDES.put(d,BooleanProperty.create(d.getName()));
        for(int mask=0;mask<64;mask++){
            VoxelShape s=Block.box(4.5,4.5,4.5,11.5,11.5,11.5);
            for(Direction d:Direction.values())if((mask&(1<<d.get3DDataValue()))!=0)s=Shapes.or(s,switch(d){
                case WEST->Block.box(0,4.5,4.5,8,11.5,11.5);case EAST->Block.box(8,4.5,4.5,16,11.5,11.5);
                case DOWN->Block.box(4.5,0,4.5,11.5,8,11.5);case UP->Block.box(4.5,8,4.5,11.5,16,11.5);
                case NORTH->Block.box(4.5,4.5,0,11.5,11.5,8);case SOUTH->Block.box(4.5,4.5,8,11.5,11.5,16);
            });
            SHAPES[mask]=s.optimize();
        }
    }
    TubeSegmentBlock(Properties props){super(props);BlockState s=stateDefinition.any();for(var prop:SIDES.values())s=s.setValue(prop,false);registerDefaultState(s);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){for(var prop:SIDES.values())b.add(prop);}
    public static List<Direction> directions(BlockState state){List<Direction> dirs=new ArrayList<>(2);for(Direction d:Direction.values())if(state.getValue(SIDES.get(d)))dirs.add(d);return dirs;}
    BlockState connected(Direction a,Direction b){return defaultBlockState().setValue(SIDES.get(a),true).setValue(SIDES.get(b),true);}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){int mask=0;for(Direction d:directions(state))mask|=1<<d.get3DDataValue();return SHAPES[mask];}
    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return getShape(state,level,pos,context);}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new TubeSegmentEntity(pos,state);}
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random){
        if(!(level.getBlockEntity(pos) instanceof TubeSegmentEntity segment))return;
        if(segment.orphaned(level)){level.removeBlock(pos,false);return;}
        level.scheduleTick(pos,this,100);
    }
}
