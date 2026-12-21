package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Action 0 apply, 1 reset, 2 rotate clockwise, 3 rotate counterclockwise. */
public record MimicCommand(BlockPos a,BlockPos b,ResourceLocation material,int action,int rotation) implements CustomPacketPayload {
    public static final Type<MimicCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"mimic"));
    public static final ResourceLocation NONE=ResourceLocation.withDefaultNamespace("air");
    public static final StreamCodec<RegistryFriendlyByteBuf,MimicCommand> CODEC=new StreamCodec<>(){
        public MimicCommand decode(RegistryFriendlyByteBuf b){return new MimicCommand(b.readBlockPos(),b.readBlockPos(),b.readResourceLocation(),b.readVarInt(),b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,MimicCommand p){b.writeBlockPos(p.a);b.writeBlockPos(p.b);b.writeResourceLocation(p.material);b.writeVarInt(p.action);b.writeVarInt(p.rotation);}
    };
    public Type<MimicCommand> type(){return TYPE;}
    public static void handle(MimicCommand m,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||m.action<0||m.action>3||m.rotation<0||m.rotation>3)return;
        InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        if(hand!=null&&ControllerItem.ready(p.getItemInHand(hand))&&(m.action>=2?ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.STATE):ResearchProject.canUse(ControllerItem.accessiblePrograms(p,p.getItemInHand(hand)),BuildShape.MIMIC,false,false)))AssemblyJobs.mimic(p,m.a,m.b,m.material,m.action,m.rotation,hand);
    });}
}



