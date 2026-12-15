package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Inert nanomaterial with the geometry of an ordinary baked block model. */
public final class MimicBlock extends NaniteBlock implements EntityBlock {
    public MimicBlock(Properties p){super(p);}
    public static boolean supported(BlockState state){
        return !state.isAir()&&!NaniteBlock.isMaterial(state)&&state.getBlock().defaultBlockState().getFluidState().isEmpty()
            &&state.getRenderShape()==RenderShape.MODEL&&state.getBlock().asItem() instanceof BlockItem;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new MimicEntity(pos,state);}
    @Override protected RenderShape getRenderShape(BlockState state){return RenderShape.INVISIBLE;}
    private BlockState appearance(BlockGetter level,BlockPos pos){
        return level.getBlockEntity(pos) instanceof MimicEntity e?e.appearance():GrayMatter.MATERIAL.get().defaultBlockState();
    }
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        BlockState target=appearance(level,pos);
        if(NaniteBlock.isMaterial(target))return Shapes.block();
        try{return target.getShape(level,pos,context);}catch(RuntimeException e){return Shapes.block();}
    }
    @Override protected VoxelShape getCollisionShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){
        BlockState target=appearance(level,pos);
        if(NaniteBlock.isMaterial(target))return Shapes.block();
        try{return target.getCollisionShape(level,pos,context);}catch(RuntimeException e){return Shapes.block();}
    }
}
