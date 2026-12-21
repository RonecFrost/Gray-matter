package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Bounded union of regions. Overlap never applies an operation twice. */
public record RegionCommand(List<Region> regions,int action,ResourceLocation material,int rotation,String property,int speed,boolean autoGather) implements CustomPacketPayload {
    public record Region(BlockPos a,BlockPos b){}
    public static final Type<RegionCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"regions"));
    public static final StreamCodec<RegistryFriendlyByteBuf,RegionCommand> CODEC=new StreamCodec<>(){
        public RegionCommand decode(RegistryFriendlyByteBuf b){
            int n=b.readVarInt();if(n<1||n>128)throw new IllegalArgumentException("Invalid region count");
            List<Region> list=new ArrayList<>();for(int i=0;i<n;i++)list.add(new Region(b.readBlockPos(),b.readBlockPos()));
            return new RegionCommand(list,b.readVarInt(),b.readResourceLocation(),b.readVarInt(),b.readUtf(256),b.readVarInt(),b.readBoolean());
        }
        public void encode(RegistryFriendlyByteBuf b,RegionCommand p){
            b.writeVarInt(p.regions.size());for(Region r:p.regions){b.writeBlockPos(r.a);b.writeBlockPos(r.b);}
            b.writeVarInt(p.action);b.writeResourceLocation(p.material);b.writeVarInt(p.rotation);b.writeUtf(p.property,256);b.writeVarInt(p.speed);b.writeBoolean(p.autoGather);
        }
    };
    public Type<RegionCommand> type(){return TYPE;}
    public static void handle(RegionCommand m,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||m.action<0||m.action>8||m.rotation<0||m.rotation>3)return;
        InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        if(hand!=null&&ControllerItem.ready(p.getItemInHand(hand))&&ControllerItem.allows(p,p.getItemInHand(hand),m.action==6?ResearchProject.BUILD:m.action==7?ResearchProject.MINING:m.action>=2?ResearchProject.STATE:ResearchProject.APPEARANCE)&&(m.action>=2||ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.BUILD)))AssemblyJobs.regions(p,m,hand);
    });}
}



