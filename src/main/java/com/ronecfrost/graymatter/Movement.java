package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

public final class Movement {
    public static final int MAX_HEIGHT=12;
    private static final String MARKER="graymatter_temporary_flight";
    private record Session(ServerLevel level,boolean originalMayfly,boolean originalFlying){}
    private static final Map<UUID,Session> ACTIVE=new HashMap<>();
    private static boolean holding(ServerPlayer p){
        return p.getMainHandItem().getItem() instanceof ControllerItem||p.getOffhandItem().getItem() instanceof ControllerItem;
    }
    public static void start(ServerPlayer p){
        if(ACTIVE.containsKey(p.getUUID()))return;
        if(!holding(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator())return;
        var a=p.getAbilities();
        ACTIVE.put(p.getUUID(),new Session(p.serverLevel(),a.mayfly,a.flying));
        if(!a.mayfly)p.getPersistentData().putBoolean(MARKER,true);
        p.displayClientMessage(Component.literal("Movement: Space / Shift • 12-block support range"),true);
    }
    public static void stop(ServerPlayer p){
        Session s=ACTIVE.remove(p.getUUID());
        if(s==null)return;
        var a=p.getAbilities();
        if(!p.isCreative()&&!p.isSpectator()&&!s.originalMayfly){
            a.mayfly=false;a.flying=false;
        }else if(!p.isSpectator()){a.mayfly=s.originalMayfly||p.isCreative();a.flying=s.originalFlying&&a.mayfly;}
        p.getPersistentData().remove(MARKER);p.onUpdateAbilities();
    }
    private static double surface(ServerLevel l,double x,double y,double z){
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        for(int i=0;i<=MAX_HEIGHT+1;i++){
            pos.set((int)Math.floor(x),(int)Math.floor(y-.05)-i,(int)Math.floor(z));
            if(l.isOutsideBuildHeight(pos)||!l.hasChunkAt(pos))continue;
            var shape=l.getBlockState(pos).getCollisionShape(l,pos);
            if(!shape.isEmpty()){
                double top=pos.getY()+shape.max(net.minecraft.core.Direction.Axis.Y);
                if(top<=y+.15&&y-top<=MAX_HEIGHT+.01)return top;
            }
        }
        return Double.NaN;
    }
    public static void tick(ServerTickEvent.Post e){
        for(UUID id:new ArrayList<>(ACTIVE.keySet())){
            ServerPlayer p=e.getServer().getPlayerList().getPlayer(id);
            if(p==null){ACTIVE.remove(id);continue;}
            Session s=ACTIVE.get(id);
            if(!holding(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator()||p.serverLevel()!=s.level){stop(p);continue;}
            double ground=surface(p.serverLevel(),p.getX(),p.getY(),p.getZ());
            var a=p.getAbilities();
            boolean supported=Double.isFinite(ground);
            // Vanilla flight packets retain client prediction. Revoke lift beyond support range.
            if(supported){
                if(!a.mayfly||!a.flying){a.mayfly=true;a.flying=true;p.onUpdateAbilities();}
                if(!s.originalMayfly&&!p.isCreative())p.getPersistentData().putBoolean(MARKER,true);
                p.fallDistance=0;
                if(p.getY()-ground>=MAX_HEIGHT-.45&&p.getDeltaMovement().y>0){
                    Vec3 v=p.getDeltaMovement();p.setDeltaMovement(v.x,0,v.z);p.hurtMarked=true;
                }
            }else{
                boolean mayfly=s.originalMayfly||p.isCreative();
                if(a.flying||a.mayfly!=mayfly){a.flying=false;a.mayfly=mayfly;p.onUpdateAbilities();}
            }
            if(supported&&p.tickCount%3==0)render(p,ground);
        }
    }
    private static void render(ServerPlayer p,double ground){
        ServerLevel l=p.serverLevel();
        double yaw=Math.toRadians(p.getYRot()),base=p.getY()+.85;
        Vec3 root=new Vec3(p.getX(),base,p.getZ());
        for(int arm=0;arm<4;arm++){
            double angle=yaw+Math.PI/4+arm*Math.PI/2;
            double gait=Math.sin(p.tickCount*.3+arm*Math.PI)*.45;
            double reach=1.5+Math.min(2.0,(p.getY()-ground)*.15)+gait;
            double x=p.getX()+Math.cos(angle)*reach,z=p.getZ()+Math.sin(angle)*reach;
            double foot=surface(l,x,p.getY(),z);
            if(!Double.isFinite(foot)){x=p.getX()+Math.cos(angle)*.5;z=p.getZ()+Math.sin(angle)*.5;foot=surface(l,x,p.getY(),z);}
            if(!Double.isFinite(foot)){x=p.getX();z=p.getZ();foot=ground;}
            Vec3 tip=new Vec3(x,foot+.08,z);
            int segments=Math.clamp((int)Math.ceil(root.distanceTo(tip)*4),12,52);
            for(int i=0;i<=segments;i++){
                double t=(double)i/segments;
                double bow=Math.sin(Math.PI*t)*(.65+.04*(base-foot));
                Vec3 v=root.lerp(tip,t).add(Math.cos(angle)*bow,Math.sin(Math.PI*t)*.5,Math.sin(angle)*bow);
                l.sendParticles(GrayMatter.TENDRIL.get(),v.x,v.y,v.z,0,0,0,0,0);
            }
        }
    }
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e){if(e.getEntity() instanceof ServerPlayer p)stop(p);}
    public static void login(PlayerEvent.PlayerLoggedInEvent e){
        if(e.getEntity() instanceof ServerPlayer p&&p.getPersistentData().getBoolean(MARKER)){
            if(!p.isCreative()&&!p.isSpectator()){p.getAbilities().mayfly=false;p.getAbilities().flying=false;p.onUpdateAbilities();}
            p.getPersistentData().remove(MARKER);
        }
    }
    public static void shutdown(ServerStoppingEvent e){for(ServerPlayer p:e.getServer().getPlayerList().getPlayers())stop(p);ACTIVE.clear();}
}
