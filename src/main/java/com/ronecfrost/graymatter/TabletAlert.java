package com.ronecfrost.graymatter;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Actionable, server-authoritative resource failure. */
public record TabletAlert(String message) implements CustomPacketPayload {
    public static final Type<TabletAlert> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"tablet_alert"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TabletAlert> CODEC=new StreamCodec<>(){
        public TabletAlert decode(RegistryFriendlyByteBuf b){return new TabletAlert(b.readUtf(160));}
        public void encode(RegistryFriendlyByteBuf b,TabletAlert p){b.writeUtf(p.message,160);}
    };
    public Type<TabletAlert> type(){return TYPE;}
    public static void handle(TabletAlert p,IPayloadContext ctx){ctx.enqueueWork(()->com.ronecfrost.graymatter.client.TabletSession.alert(p.message));}
    public static void send(ServerPlayer player,String message){if(player.connection!=null&&player.getServer()!=null&&player.getServer().getPlayerList().getPlayer(player.getUUID())==player)PacketDistributor.sendToPlayer(player,new TabletAlert(message.length()>160?message.substring(0,160):message));}
}
