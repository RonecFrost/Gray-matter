package com.ronecfrost.graymatter.client;

import java.util.List;
import com.ronecfrost.graymatter.MimicEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.util.TriState;

/** Delegate to the copied state's baked geometry and chunk render layers, not an entity renderer. */
final class MimicBakedModel extends BakedModelWrapper<BakedModel>{
    MimicBakedModel(BakedModel fallback){super(fallback);}
    private BakedModel model(BlockState target){
        return target==null?originalModel:Minecraft.getInstance().getBlockRenderer().getBlockModel(target);
    }
    @Override public List<BakedQuad> getQuads(BlockState state,Direction side,RandomSource random,ModelData data,RenderType layer){
        if(Boolean.TRUE.equals(data.get(MimicEntity.ANIMATING)))return List.of();
        BlockState target=data.get(MimicEntity.APPEARANCE);
        if(target==null)return originalModel.getQuads(state,side,random,ModelData.EMPTY,layer);
        return model(target).getQuads(target,side,random,ModelData.EMPTY,layer);
    }
    @Override public ChunkRenderTypeSet getRenderTypes(BlockState state,RandomSource random,ModelData data){
        BlockState target=data.get(MimicEntity.APPEARANCE);
        return target==null?originalModel.getRenderTypes(state,random,ModelData.EMPTY):model(target).getRenderTypes(target,random,ModelData.EMPTY);
    }
    @Override public TriState useAmbientOcclusion(BlockState state,ModelData data,RenderType renderType){
        BlockState target=data.get(MimicEntity.APPEARANCE);
        return target==null?originalModel.useAmbientOcclusion(state,ModelData.EMPTY,renderType):model(target).useAmbientOcclusion(target,ModelData.EMPTY,renderType);
    }
    @Override public TextureAtlasSprite getParticleIcon(ModelData data){
        BlockState target=data.get(MimicEntity.APPEARANCE);
        return model(target).getParticleIcon(ModelData.EMPTY);
    }
}
