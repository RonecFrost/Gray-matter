package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/** Short-lived server-owned deployment. Ten are escrowed, one is consumed only when the hardware upgrade succeeds. */
final class TabletUpgrade {
    static final int DEPLOYED=10,LOSS=1;
    private static final Map<UUID,Job> jobs=new HashMap<>();
    record Supply(BlockPos port,boolean creative,List<Vec3> path){}
    private static final class Job {
        final ServerPlayer owner;final ServerLevel level;final BlockPos core;final Supply supply;final ItemStack tablet;final ResearchProject project;
        List<Vec3> path;Vec3 pos;double distance;int age,work,phase;boolean installed;
        Job(ServerPlayer p,MachineEntity c,Supply s,ItemStack tablet,ResearchProject project){
            owner=p;level=p.serverLevel();core=c.getBlockPos();supply=s;this.tablet=tablet;this.project=project;
            path=s.path();pos=path.getFirst();
        }
        void path(List<Vec3> next){path=next;distance=0;}
    }
    static Supply reserve(MachineEntity core,BlockPos target){
        if(core.creativeCore()){
            for(Direction d:Direction.values()){
                var from=core.getBlockPos().relative(d);var path=TransportPath.find(core,from,target);
                if(!path.isEmpty())return new Supply(from,true,path);
            }
            return null;
        }
        var ports=CoreLogistics.ports(core,true);ports.sort(Comparator.comparingDouble(port->port.getBlockPos().distSqr(target)));
        for(var port:ports){
            if(port.simulateNanites(DEPLOYED)<DEPLOYED)continue;
            var path=TransportPath.find(core,port.getBlockPos(),target);if(path.isEmpty())continue;
            int n=port.withdrawNanites(DEPLOYED);
            if(n==DEPLOYED)return new Supply(port.getBlockPos(),false,path);
            if(n>0)port.returnNanites(n,false);
        }
        return null;
    }
    static int restore(MachineEntity core,Supply supply,boolean installed){
        if(supply.creative())return 0;
        int n=DEPLOYED-(installed?LOSS:0);var home=CoreLogistics.portAt(core,supply.port());
        if(home!=null)n-=home.returnNanites(n,false);
        if(n>0)for(var port:CoreLogistics.ports(core,false)){n-=port.returnNanites(n,false);if(n<=0)break;}
        return n;
    }
    private static MachineEntity core(Job j){
        return j.level.hasChunkAt(j.core)&&j.level.getBlockEntity(j.core) instanceof MachineEntity m&&m.isCore()?m:null;
    }
    private static BlockPos target(ServerPlayer p){return BlockPos.containing(p.getEyePosition());}
    private static Vec3 tabletPos(ServerPlayer p){return p.getEyePosition().add(p.getLookAngle().scale(.4)).add(0,-.38,0);}
    static String start(ServerPlayer p,ItemStack tablet,ResearchProject project){
        if(project==null||project.tabletTier()==0||ControllerItem.nextUpgrade(tablet)!=project)return "Install the previous tablet tier first (or already upgraded)";
        if(!ControllerItem.ready(tablet))return "Carry a charged normal tablet";
        if(jobs.containsKey(p.getUUID()))return "A tablet upgrade is already in progress";
        var core=ControllerItem.linkedCore(p,tablet);
        if(core==null)return "Link the tablet to a nearby core first";
        var supply=reserve(core,target(p));
        if(supply==null)return "Need 10 nanites at an accessible network port";
        jobs.put(p.getUUID(),new Job(p,core,supply,tablet,project));
        return "Upgrade swarm dispatched | 10 nanites";
    }
    private static boolean carried(Job j){
        for(int i=0;i<j.owner.getInventory().getContainerSize();i++)if(j.owner.getInventory().getItem(i)==j.tablet)return true;
        return false;
    }
    private static void message(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    private static void refund(Job j){
        if(j.supply.creative())return;
        var core=core(j);int n;
        if(core!=null)n=restore(core,j.supply,j.installed);
        else{
            n=DEPLOYED-(j.installed?LOSS:0);
            if(j.level.hasChunkAt(j.supply.port())&&j.level.getBlockEntity(j.supply.port()) instanceof MachineEntity port&&port.kind()==Industry.Kind.PORT)n-=port.returnNanites(n,false);
        }
        if(n>0){
            var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,n);
            j.owner.getInventory().add(tank);if(!tank.isEmpty())j.owner.drop(tank,false);
            j.owner.getInventory().setChanged();
        }
    }
    private static boolean step(Job j){
        var p=j.owner;var core=core(j);
        if(core==null||!p.isAlive()||p.isSpectator()||p.serverLevel()!=j.level||++j.age>600)return true;
        if(!j.installed&&(!carried(j)||!ControllerItem.ready(j.tablet)||ControllerItem.linkedCore(p,j.tablet)!=core))return true;
        if(j.phase==0){
            // Replan toward a moving player, using the same obstruction-aware routes as couriers.
            if(j.age%10==0&&!BlockPos.containing(j.path.getLast()).equals(target(p))){
                var route=TransportPath.find(core,BlockPos.containing(j.pos),target(p));if(route.isEmpty())return true;
                var next=new ArrayList<Vec3>();next.add(j.pos);next.addAll(route);j.path(List.copyOf(next));
            }
            j.distance+=.60;j.pos=TransportPath.point(j.path,j.distance);
            if(j.distance>=TransportPath.length(j.path)){
                if(j.pos.distanceTo(p.getEyePosition())>1.6)return true;
                j.phase=1;j.work=0;
            }
        }else if(j.phase==1){
            j.pos=tabletPos(p);
            if(++j.work>=24){
                if(!ControllerItem.applyUpgrade(j.tablet,j.project))return true;
                j.installed=true;p.getInventory().setChanged();
                message(p,"Tablet upgraded to "+MemorySize.format(ControllerItem.storageCapacity(j.tablet))+" | returning 9 nanites");
                var route=TransportPath.find(core,target(p),j.supply.port());
                if(route.isEmpty())return true;
                var next=new ArrayList<Vec3>();next.add(j.pos);next.addAll(route);j.path(List.copyOf(next));j.phase=2;
            }
        }else{
            j.distance+=.60;j.pos=TransportPath.point(j.path,j.distance);
            if(j.distance>=TransportPath.length(j.path))return true;
        }
        // A visible, dense miniature cloud, without creating any extra entities.
        double spread=j.phase==1?.14:.065;
        j.level.sendParticles(GrayMatter.SWARM.get(),j.pos.x,j.pos.y,j.pos.z,6,spread,spread,spread,.015);
        return false;
    }
    static void tick(ServerTickEvent.Post e){
        var iterator=jobs.values().iterator();
        while(iterator.hasNext()){
            var j=iterator.next();if(step(j)){refund(j);if(!j.installed)message(j.owner,"Upgrade cancelled | nanites recovered");iterator.remove();}
        }
    }
    static void logout(PlayerEvent.PlayerLoggedOutEvent e){var j=jobs.remove(e.getEntity().getUUID());if(j!=null)refund(j);}
    static void stopping(ServerStoppingEvent e){jobs.values().forEach(TabletUpgrade::refund);jobs.clear();}
}
