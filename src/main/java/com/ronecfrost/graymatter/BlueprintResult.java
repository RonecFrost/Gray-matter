package com.ronecfrost.graymatter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
public record BlueprintResult(int request,boolean accepted) implements CustomPacketPayload{
    public static final Type<BlueprintResult> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"blueprint_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf,BlueprintResult> CODEC=new StreamCodec<>(){
        public BlueprintResult decode(RegistryFriendlyByteBuf b){return new BlueprintResult(b.readVarInt(),b.readBoolean());}
        public void encode(RegistryFriendlyByteBuf b,BlueprintResult p){b.writeVarInt(p.request);b.writeBoolean(p.accepted);}
    };
    public Type<BlueprintResult> type(){return TYPE;}
    public static void handle(BlueprintResult p,IPayloadContext ctx){ctx.enqueueWork(()->com.ronecfrost.graymatter.client.BlueprintFeedback.accept(p.request,p.accepted));}
}
