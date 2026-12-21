package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record InventoryPlaceCommand(ResourceLocation item,int shape,BlockPos a,BlockPos b,int speed,boolean hollow,Direction face) implements CustomPacketPayload{
    public static final Type<InventoryPlaceCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"inventory_place"));
    public static final StreamCodec<RegistryFriendlyByteBuf,InventoryPlaceCommand> CODEC=new StreamCodec<>(){
        public InventoryPlaceCommand decode(RegistryFriendlyByteBuf buf){
            return new InventoryPlaceCommand(buf.readResourceLocation(),buf.readVarInt(),buf.readBlockPos(),buf.readBlockPos(),buf.readVarInt(),buf.readBoolean(),Direction.from3DDataValue(buf.readUnsignedByte()));
        }
        public void encode(RegistryFriendlyByteBuf buf,InventoryPlaceCommand p){
            buf.writeResourceLocation(p.item);buf.writeVarInt(p.shape);buf.writeBlockPos(p.a);buf.writeBlockPos(p.b);buf.writeVarInt(p.speed);buf.writeBoolean(p.hollow);buf.writeByte(p.face.get3DDataValue());
        }
    };
    public Type<InventoryPlaceCommand> type(){return TYPE;}
    public static void handle(InventoryPlaceCommand m,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||m.shape<0||m.shape>=BuildShape.values().length)return;
        BuildShape shape=BuildShape.values()[m.shape];if(!shape.placement())return;
        InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        if(hand!=null&&ControllerItem.ready(p.getItemInHand(hand))&&ResearchProject.canUse(ControllerItem.accessiblePrograms(p,p.getItemInHand(hand)),shape,true,m.hollow))AssemblyJobs.inventoryPlacement(p,m.item,shape,m.a,m.b,hand,Math.clamp(m.speed,0,100),m.hollow,m.face);
    });}
}



