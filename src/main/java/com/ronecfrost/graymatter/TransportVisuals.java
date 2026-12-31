package com.ronecfrost.graymatter;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TransportVisuals(BlockPos core,List<Entry> entries) implements CustomPacketPayload{
    public record Entry(int id,boolean tube,List<Vec3> connection,List<Vec3> journey,float distance,float speed,int phase,ItemStack cargo,int population,List<String> materials,float tint){
        public Entry(int id,boolean tube,List<Vec3> connection,List<Vec3> journey,float distance,float speed,int phase,ItemStack cargo,int population){this(id,tube,connection,journey,distance,speed,phase,cargo,population,List.of(),0);}
    }
    private static List<String> readMaterials(RegistryFriendlyByteBuf b){int count=b.readVarInt();if(count<0||count>8)throw new IllegalArgumentException("Invalid material list");var out=new ArrayList<String>();for(int i=0;i<count;i++)out.add(b.readUtf(256));return List.copyOf(out);}

    public static final Type<TransportVisuals> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"transport_visuals"));
    private static List<Vec3> readPath(RegistryFriendlyByteBuf b){
        int n=b.readVarInt();if(n<0||n>TransportPath.MAX_POINTS+2)throw new IllegalArgumentException("Invalid route path");
        List<Vec3> out=new ArrayList<>(n);for(int i=0;i<n;i++)out.add(new Vec3(b.readDouble(),b.readDouble(),b.readDouble()));return out;
    }
    private static void writePath(RegistryFriendlyByteBuf b,List<Vec3> path){b.writeVarInt(path.size());for(Vec3 p:path){b.writeDouble(p.x);b.writeDouble(p.y);b.writeDouble(p.z);}}
    public static final StreamCodec<RegistryFriendlyByteBuf,TransportVisuals> CODEC=new StreamCodec<>(){
        public TransportVisuals decode(RegistryFriendlyByteBuf b){BlockPos core=b.readBlockPos();int n=b.readVarInt();if(n<0||n>96)throw new IllegalArgumentException("Invalid routes");
            List<Entry> entries=new ArrayList<>(n);for(int i=0;i<n;i++)entries.add(new Entry(b.readVarInt(),b.readBoolean(),readPath(b),readPath(b),b.readFloat(),b.readFloat(),b.readVarInt(),ItemStack.OPTIONAL_STREAM_CODEC.decode(b),b.readVarInt(),readMaterials(b),b.readFloat()));return new TransportVisuals(core,entries);}
        public void encode(RegistryFriendlyByteBuf b,TransportVisuals p){b.writeBlockPos(p.core);b.writeVarInt(p.entries.size());for(var e:p.entries){b.writeVarInt(e.id);b.writeBoolean(e.tube);writePath(b,e.connection);writePath(b,e.journey);b.writeFloat(e.distance);b.writeFloat(e.speed);b.writeVarInt(e.phase);ItemStack.OPTIONAL_STREAM_CODEC.encode(b,e.cargo);b.writeVarInt(e.population);b.writeVarInt(e.materials.size());for(String key:e.materials)b.writeUtf(key,256);b.writeFloat(e.tint);}}
    };
    public Type<TransportVisuals> type(){return TYPE;}
    public static void handle(TransportVisuals p,IPayloadContext ctx){ctx.enqueueWork(()->com.ronecfrost.graymatter.client.TransportRenderer.accept(p));}
}


