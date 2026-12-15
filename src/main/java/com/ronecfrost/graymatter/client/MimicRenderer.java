package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.MimicEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
public final class MimicRenderer implements BlockEntityRenderer<MimicEntity>{
    private final BlockEntityRendererProvider.Context ctx;
    public MimicRenderer(BlockEntityRendererProvider.Context ctx){this.ctx=ctx;}
    @Override public void render(MimicEntity e,float tick,PoseStack pose,MultiBufferSource buffer,int light,int overlay){
        ctx.getBlockRenderDispatcher().renderSingleBlock(e.appearance(),pose,buffer,light,overlay);
    }
}
