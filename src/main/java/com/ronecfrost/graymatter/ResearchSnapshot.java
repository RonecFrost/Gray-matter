package com.ronecfrost.graymatter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ResearchSnapshot(int menu,long completed,long active,int[] progress,int cpu,int capacity,int used,int racks,boolean instant,boolean unlimited,long tablet,boolean hasTablet,String status) implements CustomPacketPayload{
    public static final Type<ResearchSnapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"research_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ResearchSnapshot> CODEC=new StreamCodec<>(){
        public ResearchSnapshot decode(RegistryFriendlyByteBuf b){
            int menu=b.readVarInt();long completed=b.readLong(),active=b.readLong();int[] progress=new int[ResearchProject.values().length];
            for(int i=0;i<progress.length;i++)progress[i]=b.readVarInt();
            return new ResearchSnapshot(menu,completed,active,progress,b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readBoolean(),b.readLong(),b.readBoolean(),b.readUtf(180));
        }
        public void encode(RegistryFriendlyByteBuf b,ResearchSnapshot p){
            b.writeVarInt(p.menu);b.writeLong(p.completed);b.writeLong(p.active);
            for(int n:p.progress)b.writeVarInt(n);
            b.writeVarInt(p.cpu);b.writeVarInt(p.capacity);b.writeVarInt(p.used);b.writeVarInt(p.racks);b.writeBoolean(p.instant);b.writeBoolean(p.unlimited);b.writeLong(p.tablet);b.writeBoolean(p.hasTablet);b.writeUtf(p.status,180);
        }
    };
    public Type<ResearchSnapshot> type(){return TYPE;}
    public static void handle(ResearchSnapshot p,IPayloadContext ctx){ctx.enqueueWork(()->com.ronecfrost.graymatter.client.ResearchScreen.receive(p));}
}
