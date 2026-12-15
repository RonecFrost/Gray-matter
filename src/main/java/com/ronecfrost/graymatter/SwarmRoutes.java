package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** One visual packet per nearby player per tick, not one packet per rendered grain. */
public record SwarmRoutes(List<Route> routes) implements CustomPacketPayload {
    public record Route(Vec3 from,Vec3 to,int travel){}
    public static final int MAX_ROUTES=1000;
    public static final Type<SwarmRoutes> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"swarm_routes"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SwarmRoutes> CODEC=new StreamCodec<>(){
        private Vec3 read(RegistryFriendlyByteBuf b){return new Vec3(b.readDouble(),b.readDouble(),b.readDouble());}
        private void write(RegistryFriendlyByteBuf b,Vec3 v){b.writeDouble(v.x);b.writeDouble(v.y);b.writeDouble(v.z);}
        public SwarmRoutes decode(RegistryFriendlyByteBuf b){
            int n=b.readVarInt();if(n<0||n>MAX_ROUTES)throw new IllegalArgumentException("Invalid swarm route count");
            List<Route> paths=new ArrayList<>(n);
            for(int i=0;i<n;i++){Vec3 from=read(b),to=read(b);int travel=b.readUnsignedByte();paths.add(new Route(from,to,travel));}
            return new SwarmRoutes(paths);
        }
        public void encode(RegistryFriendlyByteBuf b,SwarmRoutes m){
            b.writeVarInt(m.routes.size());
            for(Route route:m.routes){write(b,route.from);write(b,route.to);b.writeByte(route.travel);}
        }
    };
    public Type<SwarmRoutes> type(){return TYPE;}
    public static void handle(SwarmRoutes p,IPayloadContext ctx){ctx.enqueueWork(()->com.ronecfrost.graymatter.client.SwarmRenderer.accept(p));}
    private static final Map<ServerLevel,List<Route>> PENDING=new HashMap<>();
    static void begin(){PENDING.clear();}
    static void add(ServerLevel level,Vec3 from,Vec3 to,int travel){
        var paths=PENDING.computeIfAbsent(level,k->new ArrayList<>());
        if(paths.size()<MAX_ROUTES)paths.add(new Route(from,to,travel));
    }
    static void flush(){
        for(var entry:PENDING.entrySet()){
            for(var player:entry.getKey().players()){
                Vec3 p=player.position();List<Route> nearby=new ArrayList<>();
                for(Route path:entry.getValue()){
                    if(p.distanceToSqr(path.from)<=160*160||p.distanceToSqr(path.to)<=160*160)nearby.add(path);
                }
                if(!nearby.isEmpty())PacketDistributor.sendToPlayer(player,new SwarmRoutes(nearby));
            }
        }
        PENDING.clear();
    }
}
