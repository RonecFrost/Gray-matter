package com.ronecfrost.graymatter;

import java.io.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Ordered, bounded upload fragments. No single large custom payload and no server-side file paths. */
public record BlueprintCommand(BlockPos origin,int speed,int request,int total,int offset,int mode,byte[] data) implements CustomPacketPayload{
    public static final int CHUNK_BYTES=24*1024,MAX_BYTES=16*1024*1024;
    private static final int GLOBAL_BYTES=64*1024*1024,IDLE_TICKS=600;
    private static final Map<UUID,Upload> UPLOADS=new HashMap<>();
    private static int reserved;
    private static final class Upload{
        final ServerLevel level;final BlockPos origin;final int speed,request,mode;final byte[] bytes;
        int received,lastTick;
        Upload(ServerPlayer p,BlueprintCommand msg){level=p.serverLevel();origin=msg.origin;speed=msg.speed;request=msg.request;mode=msg.mode;bytes=new byte[msg.total];lastTick=p.getServer().getTickCount();}
    }
    public static final Type<BlueprintCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"blueprint"));
    public static final StreamCodec<RegistryFriendlyByteBuf,BlueprintCommand> CODEC=new StreamCodec<>(){
        public BlueprintCommand decode(RegistryFriendlyByteBuf b){return new BlueprintCommand(b.readBlockPos(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readByteArray(CHUNK_BYTES));}
        public void encode(RegistryFriendlyByteBuf b,BlueprintCommand p){b.writeBlockPos(p.origin);b.writeVarInt(p.speed);b.writeVarInt(p.request);b.writeVarInt(p.total);b.writeVarInt(p.offset);b.writeVarInt(p.mode);b.writeByteArray(p.data);}
    };
    public static byte[] pack(BlueprintData.Plan plan) throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(BlueprintData.compact(plan),bytes);
        if(bytes.size()>MAX_BYTES)throw new IllegalArgumentException("Blueprint exceeds 16 MiB compressed transfer limit");
        return bytes.toByteArray();
    }
    public Type<BlueprintCommand> type(){return TYPE;}
    private static Upload remove(UUID id){Upload u=UPLOADS.remove(id);if(u!=null)reserved-=u.bytes.length;return u;}
    private static void reply(ServerPlayer p,int request,boolean accepted){PacketDistributor.sendToPlayer(p,new BlueprintResult(request,accepted));}
    private static void reject(ServerPlayer p,int request,String reason){
        p.displayClientMessage(Component.literal(reason),true);reply(p,request,false);
    }
    public static void handle(BlueprintCommand msg,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p))return;
        UUID id=p.getUUID();Upload u=UPLOADS.get(id);
        InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        if(hand==null||!ControllerItem.ready(p.getItemInHand(hand))||!ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.BLUEPRINTS)||p.isSpectator()||!p.isAlive()||msg.request==0||msg.mode>0&&!ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.DESTRUCTIVE)||msg.mode<0||msg.mode>2||msg.total<=0||msg.total>MAX_BYTES||msg.offset<0||msg.offset>=msg.total||
            msg.data==null||msg.data.length!=Math.min(CHUNK_BYTES,msg.total-msg.offset)){
            if(u!=null&&u.request==msg.request)remove(id);
            reject(p,msg.request,"Invalid blueprint upload");return;
        }
        if(msg.offset==0){
            if(u!=null){reject(p,msg.request,"Another blueprint upload is active");return;}
            if(!AssemblyJobs.canStartBlueprint(p,msg.origin)||reserved>GLOBAL_BYTES-msg.total){
                reject(p,msg.request,"Blueprint unavailable: stay near its origin, hold supplies, or wait for current work");return;
            }
            u=new Upload(p,msg);UPLOADS.put(id,u);reserved+=msg.total;
        }
        if(u==null||u.request!=msg.request||u.received!=msg.offset||u.bytes.length!=msg.total||!u.origin.equals(msg.origin)||u.speed!=msg.speed||u.mode!=msg.mode||u.level!=p.serverLevel()){
            if(u!=null&&u.request==msg.request)remove(id);
            reject(p,msg.request,"Blueprint upload out of sequence");return;
        }
        System.arraycopy(msg.data,0,u.bytes,u.received,msg.data.length);
        u.received+=msg.data.length;u.lastTick=p.getServer().getTickCount();
        if(u.received!=u.bytes.length)return;
        remove(id);
        boolean accepted=false;
        try{
            CompoundTag tag=NbtIo.readCompressed(new ByteArrayInputStream(u.bytes),NbtAccounter.create(64L*1024*1024));
            BlueprintData.Plan plan=BlueprintData.parseCompact(tag,p.serverLevel().registryAccess().lookupOrThrow(Registries.BLOCK));
            accepted=AssemblyJobs.blueprint(p,u.origin,plan,Math.clamp(u.speed,0,100),hand,u.mode);
        }catch(IOException|RuntimeException e){p.displayClientMessage(Component.literal("Invalid blueprint data: "+e.getMessage()),true);}
        reply(p,msg.request,accepted);
    });}
    static void tick(MinecraftServer server){
        var it=UPLOADS.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();Upload u=entry.getValue();ServerPlayer p=server.getPlayerList().getPlayer(entry.getKey());
            if(p==null||p.serverLevel()!=u.level||server.getTickCount()-u.lastTick>IDLE_TICKS){
                reserved-=u.bytes.length;it.remove();
                if(p!=null&&p.serverLevel()==u.level)reject(p,u.request,"Blueprint upload timed out");
            }
        }
    }
    static void cancel(ServerPlayer p){Upload u=remove(p.getUUID());if(u!=null)reject(p,u.request,"Blueprint upload cancelled");}
    static void stop(){UPLOADS.clear();reserved=0;}
}



