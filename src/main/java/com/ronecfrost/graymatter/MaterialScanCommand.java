package com.ronecfrost.graymatter;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.List;

public record MaterialScanCommand(int slot) implements CustomPacketPayload {
    public static final Type<MaterialScanCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"material_scan"));
    public static final StreamCodec<RegistryFriendlyByteBuf,MaterialScanCommand> CODEC=new StreamCodec<>(){
        public MaterialScanCommand decode(RegistryFriendlyByteBuf b){return new MaterialScanCommand(b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,MaterialScanCommand c){b.writeVarInt(c.slot);}
    };
    public Type<MaterialScanCommand> type(){return TYPE;}
    public static void handle(MaterialScanCommand c,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||p.isSpectator())return;
        ItemStack tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        if(!ControllerItem.ready(tablet))return;
        ItemStack sample;String detail="";
        if(c.slot==-1){
            if(!(p.pick(5,0,false) instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||!p.level().hasChunkAt(hit.getBlockPos()))return;
            var state=p.level().getBlockState(hit.getBlockPos());sample=new ItemStack(state.getBlock().asItem());
            detail=" | hardness "+state.getDestroySpeed(p.level(),hit.getBlockPos());
        }else if(c.slot>=0&&c.slot<36)sample=p.getInventory().getItem(c.slot);
        else return;
        if(sample.isEmpty())return;
        String id=MaterialScans.identify(sample);
        if(MaterialScans.entries(tablet).contains(id)){p.displayClientMessage(Component.literal("Already scanned: "+id+detail),true);return;}
        if(MaterialScans.entries(tablet).size()>=MaterialScans.MAX){p.displayClientMessage(Component.literal("Material catalog is full"),true);return;}
        if(!p.isCreative()&&!ControllerItem.spend(tablet,1))return;
        MaterialScans.merge(tablet,List.of(id));p.getInventory().setChanged();
        p.displayClientMessage(Component.literal("Discovered: "+id+detail),true);
    });}
}
