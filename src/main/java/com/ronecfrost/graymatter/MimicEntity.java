package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

public final class MimicEntity extends BlockEntity {
    public static final ModelProperty<BlockState> APPEARANCE=new ModelProperty<>();
    public static final ModelProperty<Boolean> ANIMATING=new ModelProperty<>();
    private boolean visualAnimating;
    private BlockState appearance=GrayMatter.MATERIAL.get().defaultBlockState();
    private long transitionStart=-1;
    private boolean reshape;
    public MimicEntity(BlockPos p,BlockState s){super(GrayMatter.MIMIC_ENTITY.get(),p,s);}
    public BlockState appearance(){return appearance;}
    public long transitionStart(){return transitionStart;}
    public boolean reshape(){return reshape;}
    public boolean visualAnimating(){return visualAnimating;}
    @Override public ModelData getModelData(){return ModelData.builder().with(APPEARANCE,appearance).with(ANIMATING,visualAnimating).build();}
    @Override public void onLoad(){super.onLoad();if(level!=null&&level.isClientSide)com.ronecfrost.graymatter.client.MimicVisuals.changed(this);}
    /** Main-client-thread only: update the immutable model-data snapshot and invalidate chunk geometry. */
    public void refreshClientModel(boolean animating){
        if(level==null||!level.isClientSide)return;
        visualAnimating=animating;
        requestModelDataUpdate();
        level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
    }
    public void setAppearance(BlockState state){setAppearance(state,true);}
    public void setAppearance(BlockState state,boolean animate){
        appearance=state;transitionStart=level==null||!animate?-1:level.getGameTime();
        reshape=level!=null&&!state.isCollisionShapeFullBlock(level,worldPosition);
        setChanged();
        if(level!=null){
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
            level.updateNeighborsAt(worldPosition,getBlockState().getBlock());
            level.getChunkSource().getLightEngine().checkBlock(worldPosition);
        }
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);tag.put("appearance",NbtUtils.writeBlockState(appearance));
        tag.putLong("transitionStart",transitionStart);tag.putBoolean("reshape",reshape);
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);
        if(tag.contains("appearance")){
            BlockState s=NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK),tag.getCompound("appearance"));
            appearance=MimicBlock.supported(s)?s:GrayMatter.MATERIAL.get().defaultBlockState();
        }
        transitionStart=tag.contains("transitionStart")?tag.getLong("transitionStart"):-1;
        reshape=tag.getBoolean("reshape");
        if(level!=null&&level.isClientSide)com.ronecfrost.graymatter.client.MimicVisuals.changed(this);
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){return saveWithoutMetadata(registries);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
