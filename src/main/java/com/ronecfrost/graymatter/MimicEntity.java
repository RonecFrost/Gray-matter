package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class MimicEntity extends BlockEntity {
    private BlockState appearance=GrayMatter.MATERIAL.get().defaultBlockState();
    public MimicEntity(BlockPos p,BlockState s){super(GrayMatter.MIMIC_ENTITY.get(),p,s);}
    public BlockState appearance(){return appearance;}
    public void setAppearance(BlockState state){
        appearance=state;setChanged();
        if(level!=null)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
    }
    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.saveAdditional(tag,registries);tag.put("appearance",NbtUtils.writeBlockState(appearance));
    }
    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider registries){
        super.loadAdditional(tag,registries);
        if(tag.contains("appearance"))appearance=NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK),tag.getCompound("appearance"));
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries){return saveWithoutMetadata(registries);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
}
