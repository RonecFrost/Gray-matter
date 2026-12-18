package com.ronecfrost.graymatter;

import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Small persistent transport scheduler. Loaded, in-range inventories only. */
final class CoreLogistics {
    static final int LIMIT=24;
    record Endpoint(BlockPos pos,Direction face){}
    static final class Line {
        final int id;final Endpoint from,to;final String filter;final int batch,target,reserve;
        boolean enabled=true;String status="Waiting";
        Line(int id,Endpoint from,Endpoint to,String filter,int batch,int target,int reserve){this.id=id;this.from=from;this.to=to;this.filter=filter;this.batch=batch;this.target=target;this.reserve=reserve;}
    }
    final List<Line> lines=new ArrayList<>();
    UUID owner;int nextId=1,cursor;
    boolean canEdit(UUID player){return owner==null||owner.equals(player);}
    boolean add(UUID player,Endpoint a,Endpoint b,String filter,int batch,int target,int reserve){
        if(!canEdit(player)||lines.size()>=LIMIT||a.pos.equals(b.pos)||batch<1||batch>64||target<0||target>1000000||reserve<0||reserve>1000000)return false;
        if(!filter.equals("*")){
            ResourceLocation id=ResourceLocation.tryParse(filter);
            if(id==null||BuiltInRegistries.ITEM.get(id)==Items.AIR)return false;
            filter=id.toString();
        }
        if(owner==null)owner=player;
        lines.add(new Line(nextId++,a,b,filter,batch,target,reserve));return true;
    }
    static boolean range(MachineEntity core,BlockPos p){return core.getBlockPos().distSqr(p)<=MachineEntity.SIGNAL_RANGE*MachineEntity.SIGNAL_RANGE;}
    static IItemHandler handler(MachineEntity core,Endpoint p){
        var l=core.machineLevel();
        if(l==null||!range(core,p.pos)||!l.hasChunkAt(p.pos))return null;
        return l.getCapability(Capabilities.ItemHandler.BLOCK,p.pos,p.face);
    }
    private static boolean matches(ItemStack s,String filter){return !s.isEmpty()&&(filter.equals("*")||BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(filter));}
    private static int count(IItemHandler h,String filter){
        long n=0;for(int i=0;i<Math.min(h.getSlots(),4096);i++){ItemStack s=h.getStackInSlot(i);if(matches(s,filter))n+=s.getCount();}
        return (int)Math.min(Integer.MAX_VALUE,n);
    }
    private static List<MachineEntity> ports(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level))return List.of();
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<MachineEntity> ports=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&m.kind()==Industry.Kind.PORT&&range(core,m.getBlockPos()))ports.add(m);
        }
        ports.sort(Comparator.comparingDouble(m->core.getBlockPos().distSqr(m.getBlockPos())));return ports;
    }
    void tick(MachineEntity core){
        if(lines.isEmpty()||!(core.machineLevel() instanceof ServerLevel level))return;
        // One line per second per tier-one core, round robin, never force a chunk load.
        Line line=null;for(int i=0;i<lines.size();i++){Line test=lines.get(Math.floorMod(cursor++,lines.size()));if(test.enabled){line=test;break;}}
        if(line==null)return;
        IItemHandler from=handler(core,line.from),to=handler(core,line.to);
        if(from==null||to==null){line.status="Endpoint unavailable";return;}
        if(from==to){line.status="Same inventory";return;}
        int amount=Math.min(line.batch,Math.max(0,count(from,line.filter)-line.reserve));
        if(line.target>0)amount=Math.min(amount,Math.max(0,line.target-count(to,line.filter)));
        if(amount<=0){line.status=line.target>0&&count(to,line.filter)>=line.target?"Target satisfied":"No available items";return;}
        if(!core.creativeCore())amount=Math.min(amount,core.getEnergyStored()/2);
        if(amount<=0){line.status="No power";return;}
        List<MachineEntity> ports=core.creativeCore()?List.of():ports(core);
        int moved=0;
        for(int i=0;i<Math.min(from.getSlots(),4096)&&moved<amount;i++){
            ItemStack preview=from.extractItem(i,amount-moved,true);
            if(!matches(preview,line.filter))continue;
            int fit=preview.getCount()-ItemHandlerHelper.insertItemStacked(to,preview.copy(),true).getCount();
            if(fit<=0)continue;
            MachineEntity port=null;
            if(!core.creativeCore()){
                int best=0;
                for(var p:ports){int available=p.simulateNanites(fit);if(available>best){port=p;best=available;}if(best>=fit)break;}
                fit=Math.min(fit,best);if(fit<=0)break;
                if(port.withdrawNanites(fit)!=fit){line.status="Nanites unavailable";break;}
            }
            ItemStack extracted=from.extractItem(i,fit,false);
            if(!matches(extracted,line.filter)){
                if(!extracted.isEmpty())returnItem(level,line.from.pos,from,extracted);
                if(port!=null)port.insertNanites(fit);continue;
            }
            int extractedCount=extracted.getCount();
            ItemStack rest=ItemHandlerHelper.insertItemStacked(to,extracted,false);
            int n=extractedCount-rest.getCount();
            if(!rest.isEmpty())returnItem(level,line.from.pos,from,rest);
            if(port!=null&&fit>n)port.insertNanites(fit-n);
            if(n>0){core.takeCoreEnergy(2*n);moved+=n;}
        }
        if(moved>0){
            line.status="Moved "+moved+" item(s)";
            var route=new SwarmRoutes(List.of(new SwarmRoutes.Route(Vec3.atCenterOf(line.from.pos),Vec3.atCenterOf(line.to.pos),20)));
            for(var p:level.players())if(p.distanceToSqr(Vec3.atCenterOf(core.getBlockPos()))<=128*128)PacketDistributor.sendToPlayer(p,route);
        }else line.status=!core.creativeCore()&&ports.stream().noneMatch(p->p.simulateNanites(1)>0)?"Need nanites at a port":"Destination blocked";
    }
    private static void returnItem(ServerLevel level,BlockPos pos,IItemHandler handler,ItemStack stack){
        ItemStack rest=ItemHandlerHelper.insertItemStacked(handler,stack,false);
        if(!rest.isEmpty())Block.popResource(level,pos,rest);
    }
    CompoundTag save(){
        CompoundTag tag=new CompoundTag();if(owner!=null)tag.putUUID("Owner",owner);tag.putInt("Next",nextId);
        ListTag list=new ListTag();
        for(var l:lines){CompoundTag n=new CompoundTag();n.putInt("Id",l.id);n.putLong("From",l.from.pos.asLong());n.putInt("FromFace",l.from.face.get3DDataValue());n.putLong("To",l.to.pos.asLong());n.putInt("ToFace",l.to.face.get3DDataValue());n.putString("Filter",l.filter);n.putInt("Batch",l.batch);n.putInt("Target",l.target);n.putInt("Reserve",l.reserve);n.putBoolean("Enabled",l.enabled);list.add(n);}
        tag.put("Lines",list);return tag;
    }
    void load(CompoundTag tag){
        lines.clear();owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;nextId=Math.max(1,tag.getInt("Next"));
        ListTag list=tag.getList("Lines",Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(LIMIT,list.size());i++){
            var n=list.getCompound(i);String filter=n.getString("Filter");if(filter.length()>128)continue;
            var l=new Line(n.getInt("Id"),new Endpoint(BlockPos.of(n.getLong("From")),Direction.from3DDataValue(n.getInt("FromFace"))),new Endpoint(BlockPos.of(n.getLong("To")),Direction.from3DDataValue(n.getInt("ToFace"))),filter,Math.clamp(n.getInt("Batch"),1,64),Math.clamp(n.getInt("Target"),0,1000000),Math.clamp(n.getInt("Reserve"),0,1000000));
            if(l.from.pos.equals(l.to.pos))continue;l.enabled=n.getBoolean("Enabled");lines.add(l);nextId=Math.max(nextId,l.id+1);
        }
    }
}
