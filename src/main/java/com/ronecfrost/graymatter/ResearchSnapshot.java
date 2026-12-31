package com.ronecfrost.graymatter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

public record ResearchSnapshot(int menu,long completed,long active,int[] progress,int cpu,int capacity,int used,int racks,boolean instant,boolean unlimited,long tablet,boolean hasTablet,String status,List<DriveInfo> drives,long tabletCapacity,List<String> materials,int installedCpu,int pausedCpu,int unpoweredCpu,int brokenCpu,int lastWork,int fractionalWork,long blocked,long corrupted,BlockPos owner,boolean scheduler) implements CustomPacketPayload{
    public record DriveInfo(String id,String name,int capacity,int used,boolean unlimited,long files,long completed,long active,BlockPos rack,int slot,long corrupted){}
    public static final Type<ResearchSnapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"research_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ResearchSnapshot> CODEC=new StreamCodec<>(){
        public ResearchSnapshot decode(RegistryFriendlyByteBuf b){
            int menu=b.readVarInt();long completed=b.readLong(),active=b.readLong();int[] progress=new int[ResearchProject.values().length];
            for(int i=0;i<progress.length;i++)progress[i]=b.readVarInt();
            int cpu=b.readVarInt(),capacity=b.readVarInt(),used=b.readVarInt(),racks=b.readVarInt();boolean instant=b.readBoolean(),unlimited=b.readBoolean();long tablet=b.readLong();boolean has=b.readBoolean();String status=b.readUtf(180);long tabletCapacity=b.readLong();
            int count=b.readVarInt();if(count<0||count>2048)throw new IllegalArgumentException("Invalid drive count");List<DriveInfo> drives=new ArrayList<>();
            for(int i=0;i<count;i++)drives.add(new DriveInfo(b.readUtf(36),b.readUtf(24),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readLong(),b.readLong(),b.readLong(),b.readBlockPos(),b.readVarInt(),b.readLong()));
            int materialCount=b.readVarInt();if(materialCount<0||materialCount>1024)throw new IllegalArgumentException("Invalid material count");List<String> materials=new ArrayList<>();for(int i=0;i<materialCount;i++)materials.add(b.readUtf(180));
            return new ResearchSnapshot(menu,completed,active,progress,cpu,capacity,used,racks,instant,unlimited,tablet,has,status,List.copyOf(drives),tabletCapacity,List.copyOf(materials),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readLong(),b.readLong(),b.readBlockPos(),b.readBoolean());
        }
        public void encode(RegistryFriendlyByteBuf b,ResearchSnapshot p){
            b.writeVarInt(p.menu);b.writeLong(p.completed);b.writeLong(p.active);
            for(int n:p.progress)b.writeVarInt(n);
            b.writeVarInt(p.cpu);b.writeVarInt(p.capacity);b.writeVarInt(p.used);b.writeVarInt(p.racks);b.writeBoolean(p.instant);b.writeBoolean(p.unlimited);b.writeLong(p.tablet);b.writeBoolean(p.hasTablet);b.writeUtf(p.status,180);b.writeLong(p.tabletCapacity);
            b.writeVarInt(p.drives.size());for(var d:p.drives){b.writeUtf(d.id(),36);b.writeUtf(d.name(),24);b.writeVarInt(d.capacity());b.writeVarInt(d.used());b.writeBoolean(d.unlimited());b.writeLong(d.files());b.writeLong(d.completed());b.writeLong(d.active());b.writeBlockPos(d.rack());b.writeVarInt(d.slot());b.writeLong(d.corrupted());}
            b.writeVarInt(p.materials.size());for(String id:p.materials)b.writeUtf(id,180);
            b.writeVarInt(p.installedCpu);b.writeVarInt(p.pausedCpu);b.writeVarInt(p.unpoweredCpu);b.writeVarInt(p.brokenCpu);b.writeVarInt(p.lastWork);b.writeVarInt(p.fractionalWork);b.writeLong(p.blocked);b.writeLong(p.corrupted);b.writeBlockPos(p.owner);b.writeBoolean(p.scheduler);
        }
    };
    public Type<ResearchSnapshot> type(){return TYPE;}
    public static void handle(ResearchSnapshot p,IPayloadContext ctx){ctx.enqueueWork(()->{com.ronecfrost.graymatter.client.ResearchScreen.receive(p);com.ronecfrost.graymatter.client.DriveScreen.receive(p);});}
}

