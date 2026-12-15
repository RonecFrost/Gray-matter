package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public final class Movement {
    public static final int MAX_HEIGHT=12;
    private static final String MARKER="graymatter_temporary_flight";
    private static final class Foot {
        Vec3 from,to,point;
        int age,length;
        boolean planted;
        boolean stepping(){return age<length;}
        void begin(Vec3 goal,int ticks,boolean contact){
            from=point;to=goal;age=0;length=ticks;planted=contact;
        }
        void tick(){
            if(!stepping())return;
            double t=(double)++age/length;
            double smooth=t*t*(3-2*t);
            double lift=Math.min(1.35,.32+from.distanceTo(to)*.32)*Math.sin(Math.PI*t);
            point=from.lerp(to,smooth).add(0,lift,0);
        }
    }
    private static final class Session {
        final ServerLevel level;
        final boolean originalMayfly,originalFlying;
        final Foot[] feet={new Foot(),new Foot(),new Foot(),new Foot()};
        Vec3 last,velocity=Vec3.ZERO;
        int nextPair=0;
        boolean initialized;
        Session(ServerPlayer p){
            level=p.serverLevel();originalMayfly=p.getAbilities().mayfly;originalFlying=p.getAbilities().flying;last=p.position();
        }
    }
    private static final Map<UUID,Session> ACTIVE=new HashMap<>();
    private static boolean holding(ServerPlayer p){
        return p.getMainHandItem().getItem() instanceof ControllerItem||p.getOffhandItem().getItem() instanceof ControllerItem;
    }
    public static void start(ServerPlayer p){
        if(ACTIVE.containsKey(p.getUUID())||!holding(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator())return;
        ACTIVE.put(p.getUUID(),new Session(p));
        if(!p.getAbilities().mayfly)p.getPersistentData().putBoolean(MARKER,true);
        p.displayClientMessage(Component.literal("Nanotube movement enabled"),true);
    }
    public static void stop(ServerPlayer p){
        Session s=ACTIVE.remove(p.getUUID());
        if(s==null)return;
        var a=p.getAbilities();
        if(!p.isCreative()&&!p.isSpectator()&&!s.originalMayfly){a.mayfly=false;a.flying=false;}
        else if(!p.isSpectator()){a.mayfly=s.originalMayfly||p.isCreative();a.flying=s.originalFlying&&a.mayfly;}
        p.getPersistentData().remove(MARKER);p.onUpdateAbilities();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new LegPose(p.getId(),false,new Vec3[0]));
    }
    // Probe actual collision geometry, including slabs and stairs, rather than a full block approximation.
    private static Vec3 contact(ServerPlayer p,double x,double z,double above){
        ServerLevel l=p.serverLevel();double y=p.getY();
        if(!l.hasChunkAt(BlockPos.containing(x,y,z)))return null;
        Vec3 top=new Vec3(x,y+above,z),bottom=new Vec3(x,y-MAX_HEIGHT-.08,z);
        BlockHitResult hit=l.clip(new ClipContext(top,bottom,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        if(hit.getType()!=HitResult.Type.BLOCK||hit.getDirection()!=net.minecraft.core.Direction.UP)return null;
        Vec3 v=hit.getLocation().add(0,.025,0);
        return v.y<=y+above&&y-v.y<=MAX_HEIGHT+.04?v:null;
    }
    private static Vec3 desired(ServerPlayer p,Session s,int i,double height){
        double yaw=Math.toRadians(p.getYRot());
        Vec3 forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
        Vec3 right=new Vec3(-forward.z,0,forward.x);
        double side=(i==0||i==3)?-1:1,front=i<2?1:-1;
        double spread=1.65+Math.min(1.35,height*.105);
        Vec3 lead=s.velocity.scale(5.5);
        if(lead.length()>2.2)lead=lead.normalize().scale(2.2);
        Vec3 ideal=p.position().add(right.scale(side*spread)).add(forward.scale(front*spread*.83)).add(lead);
        // Prefer the intended foothold; probe a small inward/outward neighborhood if blocked or above a hole.
        double[][] offsets={{0,0},{-.45,0},{.45,0},{0,.45},{0,-.45},{-.85,0},{0,-.9}};
        for(double[] o:offsets){
            Vec3 c=ideal.add(right.scale(side*o[0])).add(forward.scale(front*o[1]));
            Vec3 foot=contact(p,c.x,c.z,.7);
            if(foot!=null)return foot;
        }
        return null;
    }
    private static Vec3 tucked(ServerPlayer p,int i){
        double a=Math.toRadians(p.getYRot())+Math.PI/4+i*Math.PI/2;
        return p.position().add(Math.cos(a)*1.15,-.25,Math.sin(a)*1.15);
    }
    private static boolean validContact(ServerPlayer p,Foot f){
        if(!f.planted)return false;
        Vec3 v=contact(p,f.to.x,f.to.z,.7);
        return v!=null&&Math.abs(v.y-f.to.y)<.12;
    }
    private static void gait(ServerPlayer p,Session s,Vec3 ground){
        Vec3 d=p.position().subtract(s.last);
        s.last=p.position();
        Vec3 horizontal=new Vec3(d.x,0,d.z);
        boolean teleported=d.length()>5;
        s.velocity=teleported?Vec3.ZERO:s.velocity.lerp(horizontal,.55);
        double height=ground==null?3:Math.max(0,p.getY()-ground.y);
        Vec3[] goals=new Vec3[4];
        for(int i=0;i<4;i++)goals[i]=desired(p,s,i,height);
        if(!s.initialized||teleported){
            for(int i=0;i<4;i++){
                Foot f=s.feet[i];f.point=f.to=goals[i]==null?tucked(p,i):goals[i];f.from=f.point;f.planted=goals[i]!=null;f.age=f.length=0;
            }
            s.initialized=true;return;
        }
        boolean stepping=false;
        for(Foot f:s.feet){f.tick();stepping|=f.stepping();}
        if(stepping)return;
        // Alternating diagonal pairs: front-left/back-right, then front-right/back-left.
        for(int attempt=0;attempt<2;attempt++){
            int pair=(s.nextPair+attempt)%2;
            int[] ids=pair==0?new int[]{0,2}:new int[]{1,3};
            boolean need=false;
            for(int i:ids){
                Foot f=s.feet[i];Vec3 goal=goals[i];
                if(goal==null){if(f.planted||f.point.distanceTo(tucked(p,i))>.7)need=true;}
                else if(!validContact(p,f)||f.point.distanceTo(goal)>1.0+height*.035)need=true;
            }
            if(!need)continue;
            int duration=Math.clamp((int)Math.round(8-s.velocity.length()*6),4,8);
            for(int i:ids){
                Foot f=s.feet[i];Vec3 goal=goals[i];
                if(goal!=null)f.begin(goal,duration,true);
                else if(!validContact(p,f)||f.point.distanceTo(p.position())>MAX_HEIGHT+3)f.begin(tucked(p,i),duration,false);
            }
            s.nextPair=1-pair;break;
        }
    }
    public static void tick(ServerTickEvent.Post e){
        for(UUID id:new ArrayList<>(ACTIVE.keySet())){
            ServerPlayer p=e.getServer().getPlayerList().getPlayer(id);
            if(p==null){ACTIVE.remove(id);continue;}
            Session s=ACTIVE.get(id);
            if(!holding(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator()||p.serverLevel()!=s.level){stop(p);continue;}
            Vec3 ground=contact(p,p.getX(),p.getZ(),.05);
            gait(p,s,ground);
            // Feet can support lift beside a ledge, but never beyond their terrain-relative reach.
            double highest=ground==null?Double.NEGATIVE_INFINITY:ground.y;
            for(Foot f:s.feet)if(validContact(p,f)&&f.to.distanceTo(p.position())<=MAX_HEIGHT+2)
                highest=Math.max(highest,f.to.y);
            boolean supported=Double.isFinite(highest)&&p.getY()-highest<=MAX_HEIGHT+.05;
            var a=p.getAbilities();
            if(supported){
                if(!a.mayfly||!a.flying){a.mayfly=true;a.flying=true;p.onUpdateAbilities();}
                if(!s.originalMayfly&&!p.isCreative())p.getPersistentData().putBoolean(MARKER,true);
                p.fallDistance=0;
                if(p.getY()-highest>=MAX_HEIGHT-.45&&p.getDeltaMovement().y>0){
                    Vec3 v=p.getDeltaMovement();p.setDeltaMovement(v.x,0,v.z);p.hurtMarked=true;
                }
            }else{
                boolean mayfly=s.originalMayfly||p.isCreative();
                if(a.flying||a.mayfly!=mayfly){a.flying=false;a.mayfly=mayfly;p.onUpdateAbilities();}
            }
            if(p.tickCount%2==0){
                Vec3[] feet=new Vec3[4];for(int i=0;i<4;i++)feet[i]=s.feet[i].point;
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new LegPose(p.getId(),true,feet));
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
