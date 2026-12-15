package com.ronecfrost.graymatter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtAccounter;
import java.io.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record BlueprintCommand(BlockPos origin,byte[] data,int speed,int request) implements CustomPacketPayload{
    public static final Type<BlueprintCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"blueprint"));
    public static final StreamCodec<RegistryFriendlyByteBuf,BlueprintCommand> CODEC=new StreamCodec<>(){
        public BlueprintCommand decode(RegistryFriendlyByteBuf b){return new BlueprintCommand(b.readBlockPos(),b.readByteArray(30000),b.readVarInt(),b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,BlueprintCommand p){b.writeBlockPos(p.origin);b.writeByteArray(p.data);b.writeVarInt(p.speed);b.writeVarInt(p.request);}
    };
    public static byte[] pack(CompoundTag tag) throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        if(bytes.size()>30000)throw new IllegalArgumentException("Blueprint exceeds 30 KB compressed transfer limit");
        return bytes.toByteArray();
    }
    public Type<BlueprintCommand> type(){return TYPE;}
    public static void handle(BlueprintCommand p,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer player)||p.data==null)return;
        InteractionHand hand=player.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            player.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        boolean accepted=false;
        if(hand!=null){
            try{
                CompoundTag tag=NbtIo.readCompressed(new ByteArrayInputStream(p.data),NbtAccounter.create(4L*1024*1024));
                accepted=AssemblyJobs.blueprint(player,p.origin,tag,Math.clamp(p.speed,0,100),hand);
            }catch(IOException|RuntimeException e){player.displayClientMessage(net.minecraft.network.chat.Component.literal("Invalid blueprint data"),true);}
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,new BlueprintResult(p.request,accepted));
    });}
}
