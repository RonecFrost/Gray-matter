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

/** Server-owned couriers carry real escrowed stacks. Tubes are virtual, collision-aware connections. */
final class CoreLogistics {
    static final int LIMIT=24;
    record Endpoint(BlockPos pos,Direction face){BlockPos approach(){return pos.relative(face);}}
    static final class Line {
        final int id; final Endpoint from,to; final String filter; final int batch,target,reserve;
        boolean enabled=true,tube;int speed,phase,budget;String status="Waiting";
        BlockPos port;ItemStack cargo=ItemStack.EMPTY;
        List<Vec3> path=List.of(),connection=List.of(); double distance,length;
        Line(int id,Endpoint from,Endpoint to,String filter,int batch,int target,int reserve,boolean tube,int speed){this.id=id;this.from=from;this.to=to;this.filter=filter;this.batch=batch;this.target=target;this.reserve=reserve;this.tube=tube;this.speed=Math.clamp(speed,0,100);}
        float step(){return (tube?.14f:.075f)+(speed/100f)*(tube?.28f:.21f);}
        void journey(List<Vec3> p,int phase){this.path=p;this.phase=phase;distance=0;length=TransportPath.length(p);}
        void stopJourney(){phase=0;path=List.of();distance=length=0;budget=0;port=null;}
    }
    final List<Line> lines=new ArrayList<>();
    UUID owner;int nextId=1,cursor,clock;
    boolean canEdit(UUID player){return owner==null||owner.equals(player);}
    boolean add(UUID player,Endpoint a,Endpoint b,String filter,int batch,int target,int reserve){return add(player,a,b,filter,batch,target,reserve,false,40);}
    boolean add(UUID player,Endpoint a,Endpoint b,String filter,int batch,int target,int reserve,boolean tube,int speed){
        if(!canEdit(player)||lines.size()>=LIMIT||a.pos.equals(b.pos)||batch<1||batch>64||target<0||target>1000000||reserve<0||reserve>1000000)return false;
        if(!filter.equals("*")){ResourceLocation id=ResourceLocation.tryParse(filter);if(id==null||BuiltInRegistries.ITEM.get(id)==Items.AIR)return false;filter=id.toString();}
        if(owner==null)owner=player;lines.add(new Line(nextId++,a,b,filter,batch,target,reserve,tube,speed));return true;
    }
    static boolean range(MachineEntity core,BlockPos p){return MachineEntity.inSignalRange(core.getBlockPos(),p);}
    static IItemHandler handler(MachineEntity core,Endpoint p){
        var l=core.machineLevel();if(l==null||!range(core,p.pos)||!l.hasChunkAt(p.pos))return null;
        return l.getCapability(Capabilities.ItemHandler.BLOCK,p.pos,p.face);
    }
    private static boolean matches(ItemStack s,String filter){return !s.isEmpty()&&(filter.equals("*")||BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(filter));}
    private static int count(IItemHandler h,String filter){
        long n=0;for(int i=0;i<Math.min(h.getSlots(),4096);i++){ItemStack s=h.getStackInSlot(i);if(matches(s,filter))n+=s.getCount();}return (int)Math.min(Integer.MAX_VALUE,n);
    }
    private static List<MachineEntity> ports(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level))return List.of();
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<MachineEntity> ports=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&m.kind()==Industry.Kind.PORT&&range(core,m.getBlockPos())&&m.simulateNanites(1)>0)ports.add(m);
        }
        return ports;
    }
    private record Pick(int slot,int count){}
    private static Pick preview(MachineEntity core,Line line){
        IItemHandler from=handler(core,line.from),to=handler(core,line.to);
        if(from==null||to==null||from==to){line.status="Endpoint unavailable";return null;}
        int amount=Math.min(line.batch,Math.max(0,count(from,line.filter)-line.reserve));
        if(line.target>0)amount=Math.min(amount,Math.max(0,line.target-count(to,line.filter)));
        if(amount<=0){line.status=line.target>0&&count(to,line.filter)>=line.target?"Target satisfied":"No available items";return null;}
        if(!core.creativeCore())amount=Math.min(amount,core.getEnergyStored()/2);
        if(amount<=0){line.status="No power";return null;}
        for(int i=0;i<Math.min(from.getSlots(),4096);i++){
            ItemStack sample=from.extractItem(i,amount,true);if(!matches(sample,line.filter))continue;
            int fit=sample.getCount()-ItemHandlerHelper.insertItemStacked(to,sample.copy(),true).getCount();if(fit>0)return new Pick(i,fit);
        }
        line.status="Destination blocked";return null;
    }
    private static List<Vec3> connection(MachineEntity core,Line line){
        if(handler(core,line.from)==null||handler(core,line.to)==null)return List.of();
        return TransportPath.find(core,line.from.approach(),line.to.approach());
    }
    private static void start(MachineEntity core,Line line){
        if(handler(core,line.from)==null||handler(core,line.to)==null){line.connection=List.of();line.status="Endpoint unavailable";return;}
        if(line.tube||!line.cargo.isEmpty()){
            var route=line.tube&&!line.connection.isEmpty()?line.connection:connection(core,line);if(line.tube)line.connection=route;
            if(route.isEmpty()){line.status="No clear path";return;}
            if(!line.cargo.isEmpty()){line.journey(route,2);line.status="Carrying "+line.cargo.getCount()+" item(s)";return;}
            Pick pick=preview(core,line);if(pick==null)return;
            line.budget=pick.count;pickup(core,line,route);return;
        }
        Pick pick=preview(core,line);if(pick==null)return;
        // Don't dispatch a swarm if the cargo cannot find a route at all.
        var delivery=connection(core,line);if(delivery.isEmpty()){line.status="No clear cargo path";return;}
        var ports=ports(core);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(line.from.pos)));
        int tried=0;for(var port:ports){
            if(tried++>=4)break;
            var route=TransportPath.find(core,port.getBlockPos(),line.from.approach());if(route.isEmpty())continue;
            int n=core.creativeCore()?pick.count:port.withdrawNanites(pick.count);
            if(n<=0)continue;
            line.port=port.getBlockPos();line.budget=n;line.journey(route,1);line.status="Swarm dispatched";return;
        }
        if(core.creativeCore()){
            for(Direction dir:Direction.values()){
                var route=TransportPath.find(core,core.getBlockPos().relative(dir),line.from.approach());if(route.isEmpty())continue;
                line.budget=pick.count;line.journey(route,1);line.status="Creative swarm dispatched";return;
            }
        }
        line.status=ports.isEmpty()?"Need connected nano port":"No path from nano port";
    }
    private static void refund(MachineEntity core,Line line,int n){
        if(n<=0||line.port==null||core.creativeCore())return;
        var l=core.machineLevel();if(l.hasChunkAt(line.port)&&l.getBlockEntity(line.port) instanceof MachineEntity port&&port.kind()==Industry.Kind.PORT)port.insertNanites(n);
    }
    private static void pickup(MachineEntity core,Line line,List<Vec3> route){
        Pick pick=preview(core,line);
        if(pick==null||route.isEmpty()){refund(core,line,line.budget);line.stopJourney();return;}
        IItemHandler from=handler(core,line.from);if(from==null){refund(core,line,line.budget);line.stopJourney();return;}
        int n=Math.min(line.budget,pick.count);ItemStack stack=from.extractItem(pick.slot,n,false);
        if(!matches(stack,line.filter)){if(!stack.isEmpty())returnItem(core,line,stack);refund(core,line,line.budget);line.stopJourney();return;}
        // Escrow is saved with the core. No actual item entity or duplicate copy exists in the world.
        int count=stack.getCount();
        if(!core.takeCoreEnergy(2*count)){returnItem(core,line,stack);refund(core,line,line.budget);line.stopJourney();line.status="No power";return;}
        refund(core,line,Math.max(0,line.budget-count));line.cargo=stack;line.budget=0;line.port=null;line.journey(route,2);line.status="Carrying "+count+" item(s)";core.setChanged();
    }
    private static void deliver(MachineEntity core,Line line){
        IItemHandler to=handler(core,line.to);
        if(to==null){line.status="Waiting for output";line.stopJourney();return;}
        ItemStack stack=line.cargo;int original=stack.getCount();
        int max=line.target==0?original:Math.min(original,Math.max(0,line.target-count(to,line.filter)));
        ItemStack offered=stack.copyWithCount(max);ItemStack rest=max<=0?ItemStack.EMPTY:ItemHandlerHelper.insertItemStacked(to,offered,false);
        int moved=max-rest.getCount();line.cargo=stack.copyWithCount(original-moved);
        if(!line.cargo.isEmpty()){returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;}
        line.stopJourney();line.status=moved>0?"Moved "+moved+" item(s)":"Destination blocked";core.setChanged();
    }
    private static void returnItem(MachineEntity core,Line line,ItemStack stack){
        if(stack.isEmpty())return;IItemHandler from=handler(core,line.from);
        ItemStack rest=from==null?stack:ItemHandlerHelper.insertItemStacked(from,stack,false);
        if(!rest.isEmpty()&&core.machineLevel() instanceof ServerLevel level)Block.popResource(level,core.getBlockPos(),rest);
    }
    void cancel(MachineEntity core,Line line){if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;refund(core,line,line.budget);line.stopJourney();line.connection=List.of();core.setChanged();}
    void remove(MachineEntity core,Line line){cancel(core,line);lines.remove(line);core.setChanged();}
    void dropCargo(MachineEntity core){for(var line:lines)cancel(core,line);}
    void switchMode(MachineEntity core,Line line){cancel(core,line);line.tube=!line.tube;line.status="Waiting";core.setChanged();}
    void tick(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level))return;
        clock++;
        for(Line line:lines){
            if(!line.enabled)continue;
            // Re-evaluate obstructions before advancing. Retain real cargo when a route needs replanning.
            if(clock%10==0){
                if(!line.connection.isEmpty()&&!TransportPath.valid(core,line.connection))line.connection=List.of();
                if(line.phase!=0&&!TransportPath.valid(core,line.path)){refund(core,line,line.budget);line.stopJourney();line.status="Re-routing";}
            }
            if(line.phase!=0){
                double next=Math.min(line.length,line.distance+line.step());
                if(!TransportPath.clear(core,TransportPath.point(line.path,line.distance),TransportPath.point(line.path,next))){refund(core,line,line.budget);line.stopJourney();line.connection=List.of();line.status="Re-routing";continue;}
                line.distance=next;
                if(line.distance>=line.length){
                    if(line.phase==1){var route=connection(core,line);pickup(core,line,route);}
                    else deliver(core,line);
                }
            }
        }
        // Stagger new path searches; never force-load chunks.
        if(!lines.isEmpty()&&clock%10==1){
            for(int i=0;i<lines.size();i++){
                Line line=lines.get(Math.floorMod(cursor++,lines.size()));
                if(line.enabled&&line.phase==0){start(core,line);break;}
            }
        }
        if(clock%5==0&&!lines.isEmpty()){
            List<TransportVisuals.Entry> visual=new ArrayList<>();
            for(var l:lines)if(l.enabled&&(l.phase!=0||l.tube&&!l.connection.isEmpty()))visual.add(new TransportVisuals.Entry(l.id,l.tube,visualConnection(l),l.path,(float)l.distance,l.step(),l.phase,l.cargo.copy()));
            for(var p:level.players())if(p.distanceToSqr(Vec3.atCenterOf(core.getBlockPos()))<=128*128)PacketDistributor.sendToPlayer(p,new TransportVisuals(core.getBlockPos(),visual));
        }
    }
    private static List<Vec3> visualConnection(Line line){
        if(line.connection.isEmpty())return List.of();List<Vec3> out=new ArrayList<>();out.add(Vec3.atCenterOf(line.from.pos).add(Vec3.atLowerCornerOf(line.from.face.getNormal()).scale(.51)));out.addAll(line.connection);out.add(Vec3.atCenterOf(line.to.pos).add(Vec3.atLowerCornerOf(line.to.face.getNormal()).scale(.51)));return out;
    }
    CompoundTag save(HolderLookup.Provider reg){
        CompoundTag tag=new CompoundTag();if(owner!=null)tag.putUUID("Owner",owner);tag.putInt("Next",nextId);ListTag list=new ListTag();
        for(var l:lines){CompoundTag n=new CompoundTag();n.putInt("Id",l.id);n.putLong("From",l.from.pos.asLong());n.putInt("FromFace",l.from.face.get3DDataValue());n.putLong("To",l.to.pos.asLong());n.putInt("ToFace",l.to.face.get3DDataValue());n.putString("Filter",l.filter);n.putInt("Batch",l.batch);n.putInt("Target",l.target);n.putInt("Reserve",l.reserve);n.putBoolean("Enabled",l.enabled);n.putBoolean("Tube",l.tube);n.putInt("Speed",l.speed);n.put("Cargo",l.cargo.saveOptional(reg));list.add(n);}
        tag.put("Lines",list);return tag;
    }
    void load(CompoundTag tag,HolderLookup.Provider reg){
        lines.clear();owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;nextId=Math.max(1,tag.getInt("Next"));ListTag list=tag.getList("Lines",Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(LIMIT,list.size());i++){
            var n=list.getCompound(i);String filter=n.getString("Filter");if(filter.length()>128)continue;
            var l=new Line(n.getInt("Id"),new Endpoint(BlockPos.of(n.getLong("From")),Direction.from3DDataValue(n.getInt("FromFace"))),new Endpoint(BlockPos.of(n.getLong("To")),Direction.from3DDataValue(n.getInt("ToFace"))),filter,Math.clamp(n.getInt("Batch"),1,64),Math.clamp(n.getInt("Target"),0,1000000),Math.clamp(n.getInt("Reserve"),0,1000000),n.getBoolean("Tube"),n.contains("Speed")?n.getInt("Speed"):40);
            if(l.from.pos.equals(l.to.pos))continue;l.enabled=n.getBoolean("Enabled");l.cargo=ItemStack.parseOptional(reg,n.getCompound("Cargo"));lines.add(l);nextId=Math.max(nextId,l.id+1);
        }
    }
}
