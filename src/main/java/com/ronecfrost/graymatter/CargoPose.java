package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Visual-only list of actual item entities currently surrounded by a swarm. */
public record CargoPose(List<Entry> items) implements CustomPacketPayload {
    public record Entry(int entityId,int phase){}
    public static final Type<CargoPose> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"cargo_pose"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CargoPose> CODEC=new StreamCodec<>(){
        public CargoPose decode(RegistryFriendlyByteBuf b){
            int n=b.readVarInt();if(n<0||n>128)throw new IllegalArgumentException("Invalid cargo count");
            List<Entry> items=new ArrayList<>(n);
            for(int i=0;i<n;i++)items.add(new Entry(b.readVarInt(),b.readUnsignedByte()));
            return new CargoPose(items);
        }
        public void encode(RegistryFriendlyByteBuf b,CargoPose p){
            b.writeVarInt(p.items.size());
            for(Entry e:p.items){b.writeVarInt(e.entityId);b.writeByte(e.phase);}
        }
    };
    public Type<CargoPose> type(){return TYPE;}
    public static void handle(CargoPose p,IPayloadContext ctx){
        ctx.enqueueWork(()->com.ronecfrost.graymatter.client.SwarmRenderer.acceptCargo(p));
    }
}
