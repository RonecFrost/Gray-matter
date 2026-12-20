package com.ronecfrost.graymatter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;
public record LogisticsSnapshot(String core,int energy,boolean editable,List<Entry> entries,String status,RouteDraft draft,boolean tubeUnlocked,boolean requestUnlocked) implements CustomPacketPayload{
    public record Entry(int id,BlockPos from,BlockPos to,String filter,int batch,int target,int reserve,boolean enabled,String status,boolean tube,int speed,boolean request){}
    public static final Type<LogisticsSnapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"logistics_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LogisticsSnapshot> CODEC=new StreamCodec<>(){
        public LogisticsSnapshot decode(RegistryFriendlyByteBuf b){
            String core=b.readUtf(24);int energy=b.readVarInt();boolean edit=b.readBoolean();String status=b.readUtf(180);int n=b.readVarInt();if(n<0||n>24)throw new IllegalArgumentException("Invalid routes");
            List<Entry> entries=new ArrayList<>();for(int i=0;i<n;i++)entries.add(new Entry(b.readVarInt(),b.readBlockPos(),b.readBlockPos(),b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUtf(80),b.readBoolean(),b.readVarInt(),b.readBoolean()));
            return new LogisticsSnapshot(core,energy,edit,entries,status,RouteDraft.load(b.readNbt()),b.readBoolean(),b.readBoolean());
        }
        public void encode(RegistryFriendlyByteBuf b,LogisticsSnapshot p){
            b.writeUtf(p.core,24);b.writeVarInt(p.energy);b.writeBoolean(p.editable);b.writeUtf(p.status,180);b.writeVarInt(p.entries.size());
            for(var e:p.entries){b.writeVarInt(e.id);b.writeBlockPos(e.from);b.writeBlockPos(e.to);b.writeUtf(e.filter,128);b.writeVarInt(e.batch);b.writeVarInt(e.target);b.writeVarInt(e.reserve);b.writeBoolean(e.enabled);b.writeUtf(e.status,80);b.writeBoolean(e.tube);b.writeVarInt(e.speed);b.writeBoolean(e.request);}
            b.writeNbt(p.draft.save());b.writeBoolean(p.tubeUnlocked);b.writeBoolean(p.requestUnlocked);
        }
    };
    public Type<LogisticsSnapshot> type(){return TYPE;}
    public static void handle(LogisticsSnapshot msg,IPayloadContext c){c.enqueueWork(()->com.ronecfrost.graymatter.client.LogisticsScreen.receive(msg));}
}
