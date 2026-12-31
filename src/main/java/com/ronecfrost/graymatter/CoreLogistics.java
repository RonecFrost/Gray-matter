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
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Persistent, server-owned swarm jobs. Grain rendering is client-side; material and cargo are conserved here. */
final class CoreLogistics {
    static final int TUBE_STACK_WEAR=5, LIMIT=128, INITIAL_POPULATION=200, NANITES_PER_ITEM=50, REINFORCE_AT=100, REINFORCE_AMOUNT=100, DECAY_TICKS=40, DECAY_AMOUNT=5;
    static final int IDLE=0, OUTBOUND=1, CARRYING=2, SHUTTLE=3, HOME=4, REINFORCING=5;
    record Endpoint(BlockPos pos,Direction face,int slot,boolean pump){
        Endpoint(BlockPos pos,Direction face,int slot){this(pos,face,slot,false);}
        Endpoint(BlockPos pos,Direction face){this(pos,face,-1);}
        Endpoint(RouteDraft.Port p){this(p.pos(),p.face(),p.slot(),p.pump());}
        RouteDraft.Port draft(){return new RouteDraft.Port(pos,face,slot,pump);}
        BlockPos approach(){return pos.relative(face);}
    }
    static final class Line {
        final int id; final FluidTank pumpBuffer=new FluidTank(1000);int pumpOutputCursor; Endpoint from,to; List<Endpoint> inputs,outputs;boolean isolated,bundling;int pairCursor,waypointCursor;List<BlockPos> waypoints=List.of();Map<BlockPos,Integer> tubeMasks=Map.of();String filter; int batch,target,reserve; String name="";int folder;RouteDraft pendingEdit;
        String displayName(){return name.isBlank()?"Route #"+id:name;}
        boolean enabled=true,tube,request,deleting,switching;int speed,phase,workers,recruits,workerAge,recruitAge;String status="Waiting";
        BlockPos port,tubePort,materialReturnPort;UUID tubeToken=UUID.randomUUID();int tubePaid,materialPaid,legacyCells,tubeStage,tubeIndex,tubeStep,materialStopIndex;List<BlockPos> materialStops=List.of();List<Vec3> tubeFlight=List.of();double tubeFlightDistance,tubeFlightLength;Vec3 tubeEffectPosition;List<BlockPos> tubeCells=List.of();Vec3 position,recruitPosition;ItemStack cargo=ItemStack.EMPTY;String bulkCargoKey="";int bulkCargo;
        List<Vec3> path=List.of(),connection=List.of(),recruitPath=List.of();double distance,length,recruitDistance,recruitLength;
        Line(int id,Endpoint from,Endpoint to,String filter,int batch,int target,int reserve,boolean tube,int speed){this.id=id;this.from=from;this.to=to;this.inputs=List.of(from);this.outputs=List.of(to);this.filter=filter;this.batch=batch;this.target=target;this.reserve=reserve;this.tube=tube;this.speed=Math.clamp(speed,0,100);}
        int pairs(){return Math.max(1,inputs.size())*outputs.size();}
        void choosePair(int index){
            int n=Math.floorMod(index,pairs());to=outputs.get(n%outputs.size());
            if(!request)from=inputs.get(n/outputs.size());
        }
        boolean multi(){return inputs.size()>1||outputs.size()>1;}
        float step(){return (tube?.14f:.11f)+(speed/100f)*.28f;}
        int desired(){return INITIAL_POPULATION;}
        int carryingCapacity(){return workers/NANITES_PER_ITEM*(CourierMaterial.isBulk(filter)?CourierMaterial.UNITS_PER_ITEM:1);}
        boolean hasCargo(){return !cargo.isEmpty()||bulkCargo>0;}
        boolean working(){return enabled&&!deleting&&!switching&&pendingEdit==null;}
        void journey(List<Vec3> p,int phase){this.path=p;this.phase=phase;distance=0;length=TransportPath.length(p);if(!p.isEmpty())position=p.getFirst();}
        void clearPath(){path=List.of();distance=length=0;}
        void stopJourney(){waypointCursor=0;phase=IDLE;clearPath();port=null;position=null;workers=0;recruits=0;workerAge=recruitAge=0;recruitPosition=null;recruitPath=List.of();recruitDistance=recruitLength=0;}
        void reinforce(List<Vec3> p,int n){recruits=n;recruitAge=0;recruitPath=p;recruitDistance=0;recruitLength=TransportPath.length(p);recruitPosition=p.getFirst();}
    }
    static void error(MachineEntity core,Line line,String message){
        String status="Error: "+message;
        if(!status.equals(line.status)){
            line.status=status;core.setChanged();
            if(core.machineLevel() instanceof ServerLevel level&&core.logistics.owner!=null){
                var player=level.getServer().getPlayerList().getPlayer(core.logistics.owner);
                if(player!=null&&player.serverLevel()==level)TabletAlert.send(player,status);
            }
        }
    }
    final List<Line> lines=new ArrayList<>();
    final ProgramFolders folders=new ProgramFolders();
    UUID owner;int nextId=1,cursor,clock;boolean hadVisual;
    boolean ownsTube(UUID token,BlockPos pos){for(Line line:lines)if(line.tube&&line.tubeToken.equals(token)&&line.tubeCells.contains(pos))return true;return false;}
    boolean canEdit(UUID player){return owner==null||owner.equals(player);}
    boolean add(UUID player,Endpoint a,Endpoint b,String filter,int batch,int target,int reserve){return add(player,a,b,filter,batch,target,reserve,false,40);}
    boolean add(UUID player,Endpoint a,Endpoint b,String filter,int batch,int target,int reserve,boolean tube,int speed){
        if(!canEdit(player)||lines.size()>=LIMIT||a.pos.equals(b.pos)&&a.face==b.face||batch<1||batch>CourierMaterial.maxBatch(filter)||target<0||target>1000000||reserve<0||reserve>1000000)return false;
        if(ConduitType.of(filter)!=ConduitType.ITEMS){if(!tube)return false;}else if(!CourierMaterial.valid(filter)||tube&&CourierMaterial.isBulk(filter))return false;
        if(owner==null)owner=player;lines.add(new Line(nextId++,a,b,filter,batch,target,reserve,tube,speed));return true;
    }
    boolean addRequest(UUID player,Endpoint to,String filter,int batch,int target,int reserve,int speed){
        if(!canEdit(player)||lines.size()>=LIMIT||batch<1||batch>CourierMaterial.maxBatch(filter)||target<1||target>1000000||reserve<0||reserve>1000000)return false;
        if(!CourierMaterial.valid(filter)||!CourierMaterial.specific(filter)||ConduitType.of(filter)!=ConduitType.ITEMS)return false;
        if(owner==null)owner=player;Line line=new Line(nextId++,to,to,filter,batch,target,reserve,false,speed);line.request=true;line.inputs=List.of();lines.add(line);return true;
    }
    Line line(int id){for(var l:lines)if(l.id==id)return l;return null;}
    private static List<Endpoint> endpoints(List<RouteDraft.Port> ports){return ports.stream().map(Endpoint::new).toList();}
    private static List<RouteDraft.Port> portDrafts(List<Endpoint> ports){return ports.stream().map(Endpoint::draft).toList();}
    private static boolean validDraft(RouteDraft d){return validDraft(d,false);}
    private static boolean validDraft(RouteDraft d,boolean legacy){
        if(d.outputs().isEmpty()||!d.request()&&d.inputs().isEmpty()||!d.validEndpointCounts()&&!legacy)return false;
        var positions=new HashSet<RouteDraft.Face>();for(var p:d.inputs())if(!positions.add(new RouteDraft.Face(p.pos(),p.face()))||p.pump()&&(!d.tube()||ConduitType.of(d.filter())!=ConduitType.LIQUID))return false;for(var p:d.outputs())if(!positions.add(new RouteDraft.Face(p.pos(),p.face()))||p.pump())return false;
        return true;
    }
    boolean addDraft(UUID player,RouteDraft d){
        if(!validDraft(d))return false;
        Endpoint to=new Endpoint(d.outputs().getFirst()),from=d.request()?to:new Endpoint(d.inputs().getFirst());
        boolean added=d.request()?addRequest(player,to,d.filter(),d.batch(),d.target(),d.reserve(),d.speed()):add(player,from,to,d.filter(),d.batch(),d.target(),d.reserve(),d.tube(),d.speed());
        if(added){Line l=lines.getLast();l.inputs=endpoints(d.inputs());l.outputs=endpoints(d.outputs());l.isolated=d.isolated();l.waypoints=d.waypoints();l.name=d.name();l.folder=d.folder();}
        return added;
    }
    RouteDraft editDraft(Line l){return new RouteDraft(portDrafts(l.inputs),portDrafts(l.outputs),l.filter,l.batch,l.target,l.reserve,l.tube,l.speed,l.request,l.id,l.name,l.folder,l.isolated,l.waypoints);}
    private record Geometry(BlockPos pos,Direction face,boolean pump){}
    private static Set<Geometry> geometry(List<Endpoint> p){var set=new HashSet<Geometry>();for(var e:p)set.add(new Geometry(e.pos(),e.face(),e.pump()));return set;}
    private static boolean sameGeometry(Line l,RouteDraft d){return l.waypoints.equals(d.waypoints())&&l.isolated==d.isolated()&&geometry(l.inputs).equals(geometry(endpoints(d.inputs())))&&geometry(l.outputs).equals(geometry(endpoints(d.outputs())));}
    private static boolean sameEndpoints(List<Endpoint> a,List<Endpoint> b){return a.size()==b.size()&&new HashSet<>(a).equals(new HashSet<>(b));}
    private static boolean reclaimForEdit(Line l){var d=l.pendingEdit;return d!=null&&l.tube&&(!d.tube()||ConduitType.of(l.filter)!=ConduitType.of(d.filter())||!sameGeometry(l,d));}
    boolean queueEdit(MachineEntity core,UUID player,RouteDraft d){
        var l=line(d.editingId());if(l==null||!canEdit(player)||l.deleting||l.switching||l.pendingEdit!=null||!validDraft(d,!l.tube&&!d.tube()&&l.outputs.size()>1&&d.outputs().size()<=l.outputs.size()&&d.inputs().size()<=RouteDraft.MAX_PORTS)||!folders.exists(d.folder()))return false;
        if(d.request()&&(d.target()<=0||!CourierMaterial.specific(d.filter())))return false;
        if(ConduitType.of(d.filter())!=ConduitType.ITEMS){if(!d.tube()||d.request())return false;}else if(!CourierMaterial.valid(d.filter())||d.tube()&&CourierMaterial.isBulk(d.filter()))return false;
        if(l.tube&&(!d.tube()||ConduitType.of(l.filter)!=ConduitType.of(d.filter())||!sameGeometry(l,d))&&!TubeNetwork.canReclaim(core,l))return false;
        l.name=d.name();l.folder=d.folder();
        boolean same=l.waypoints.equals(d.waypoints())&&l.request==d.request()&&l.tube==d.tube()&&l.isolated==d.isolated()&&sameEndpoints(l.inputs,endpoints(d.inputs()))&&sameEndpoints(l.outputs,endpoints(d.outputs()))&&l.filter.equals(d.filter())&&l.batch==d.batch()&&l.target==d.target()&&l.reserve==d.reserve()&&l.speed==d.speed();
        if(!same){l.pendingEdit=d;l.status="Edit queued";}
        core.setChanged();return true;
    }
    private static void applyEdit(MachineEntity core,Line l){
        RouteDraft d=l.pendingEdit;
        if(ConduitType.of(d.filter())!=ConduitType.LIQUID)UtilityTransport.recoverPumpBuffer(core,l);
        l.inputs=endpoints(d.inputs());l.outputs=endpoints(d.outputs());l.to=l.outputs.getFirst();l.from=d.request()?l.to:l.inputs.getFirst();l.isolated=d.isolated();l.waypoints=d.waypoints();l.pairCursor=0;
        l.filter=d.filter();l.batch=d.batch();l.target=d.target();l.reserve=d.reserve();l.tube=d.tube();l.request=d.request();l.speed=d.speed();l.name=d.name();l.folder=d.folder();
        l.stopJourney();l.connection=List.of();l.pendingEdit=null;l.status="Route updated";core.setChanged();
    }
    private boolean findRequestSource(MachineEntity core,Line line){
        if(CourierMaterial.isBulk(line.filter))return findBulkRequestSource(core,line);
        IItemHandler dest=handler(core,line.to);
        if(dest==null){line.status="Request destination unavailable";return false;}
        if(count(dest,line.filter)>=line.target){line.status="Requested quantity satisfied";line.from=line.to;return false;}
        if(!(core.machineLevel() instanceof ServerLevel level))return false;
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        Set<BlockPos> protectedOutputs=new HashSet<>();for(Line l:lines)if(l.request)for(var p:l.outputs)protectedOutputs.add(p.pos);
        List<BlockPos> inventoryPositions=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values()){
                BlockPos pos=be.getBlockPos();
                if(!range(core,pos)||protectedOutputs.contains(pos)||be instanceof TubeSegmentEntity)continue;
                if(be instanceof MachineEntity m&&(m.isCore()||m.kind()==Industry.Kind.RESEARCH||m.kind()==Industry.Kind.RACK))continue;
                // The adjacent half of a large chest is the same inventory.
                var state=level.getBlockState(pos);
                if(state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock&&state.hasProperty(net.minecraft.world.level.block.ChestBlock.TYPE)&&state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE)!=net.minecraft.world.level.block.state.properties.ChestType.SINGLE&&protectedOutputs.contains(pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(state))))continue;
                inventoryPositions.add(pos);
            }
        }
        inventoryPositions.sort(Comparator.comparingDouble(pos->pos.distSqr(line.to.pos)));
        int tries=0;
        for(BlockPos pos:inventoryPositions){
            if(tries++>=512)break;
            for(Direction face:Direction.values()){
                Endpoint source=new Endpoint(pos,face);IItemHandler h=handler(core,source);
                if(h==null||h==dest||count(h,line.filter)<=line.reserve)continue;
                line.from=source;Pick pick=preview(core,line);
                if(pick!=null&&!connection(core,line).isEmpty())return true;
            }
        }
        line.from=line.to;line.status="No matching accessible inventory";return false;
    }
    private boolean findBulkRequestSource(MachineEntity core,Line line){
        var dest=bulkMachine(core,line.to);String key=CourierMaterial.key(line.filter);
        if(dest==null){line.status="Request destination unavailable";return false;}
        if(dest.bulkStored(key)>=line.target){line.status="Requested quantity satisfied";line.from=line.to;return false;}
        if(!(core.machineLevel() instanceof ServerLevel level))return false;
        var protectedStorage=new ArrayList<MachineEntity>();for(Line l:lines)if(l.request)for(var e:l.outputs){var m=bulkMachine(core,e);if(m!=null)protectedStorage.add(m);}
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<MachineEntity> candidates=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&range(core,m.getBlockPos())&&m.bulkSupports(true,line.filter)&&m.bulkAvailable(key,Math.min(Integer.MAX_VALUE,line.reserve+1))>line.reserve)candidates.add(m);
        }
        // Prefer actual ports, then the closest reachable machine/tank. Never steal from another request tank.
        candidates.sort(Comparator.<MachineEntity>comparingInt(m->m.kind()==Industry.Kind.PORT?0:1).thenComparingDouble(m->m.getBlockPos().distSqr(line.to.pos)));
        int tries=0;for(var m:candidates){if(tries++>=512)break;if(m.sharesBulkStorage(dest)||protectedStorage.stream().anyMatch(m::sharesBulkStorage))continue;
            for(Direction face:Direction.values()){
                line.from=new Endpoint(m.getBlockPos(),face);
                if(preview(core,line)!=null&&!connection(core,line).isEmpty())return true;
            }
        }
        line.from=line.to;line.status="No matching accessible material source";return false;
    }
    static MachineEntity bulkMachine(MachineEntity core,Endpoint p){
        var level=core.machineLevel();return level!=null&&range(core,p.pos)&&level.hasChunkAt(p.pos)&&level.getBlockEntity(p.pos) instanceof MachineEntity m&&m.bulkEndpoint()?m:null;
    }
    static boolean bulkEndpoint(MachineEntity core,Endpoint p,String filter,boolean source){
        var m=bulkMachine(core,p);return m!=null&&m.bulkSupports(source,filter);
    }
    private static BlockPos dock(MachineEntity core,Endpoint p){
        var m=bulkMachine(core,p);return m!=null&&m.kind()==Industry.Kind.PORT?p.pos:p.approach();
    }
    private static BlockPos approach(MachineEntity core,Line l,boolean source){
        var p=source?l.from:l.to;return CourierMaterial.isBulk(l.filter)?dock(core,p):p.approach();
    }
    static boolean range(MachineEntity core,BlockPos p){return MachineEntity.inSignalRange(core.getBlockPos(),p);}
    static IItemHandler rawHandler(MachineEntity core,Endpoint p){
        var l=core.machineLevel();if(l==null||!range(core,p.pos)||!l.hasChunkAt(p.pos))return null;
        return l.getCapability(Capabilities.ItemHandler.BLOCK,p.pos,p.face);
    }
    static IItemHandler handler(MachineEntity core,Endpoint p){
        IItemHandler base=rawHandler(core,p);if(base==null||p.slot<0)return base;
        if(p.slot>=base.getSlots()||p.slot>=4096)return null;
        // The rest of the transport algorithm sees exactly one slot, for counting, simulation,
        // extraction, insertion, reserve checks, and returning rejected escrow.
        return new IItemHandler(){
            public int getSlots(){return 1;}
            public ItemStack getStackInSlot(int slot){return slot==0?base.getStackInSlot(p.slot):ItemStack.EMPTY;}
            public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){return slot==0?base.insertItem(p.slot,stack,simulate):stack;}
            public ItemStack extractItem(int slot,int count,boolean simulate){return slot==0?base.extractItem(p.slot,count,simulate):ItemStack.EMPTY;}
            public int getSlotLimit(int slot){return slot==0?base.getSlotLimit(p.slot):0;}
            public boolean isItemValid(int slot,ItemStack stack){return slot==0&&base.isItemValid(p.slot,stack);}
        };
    }
    private static boolean matches(ItemStack s,String filter){return !s.isEmpty()&&(filter.equals("*")||BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(filter));}
    private static int count(IItemHandler h,String filter){
        long n=0;for(int i=0;i<Math.min(h.getSlots(),4096);i++){ItemStack s=h.getStackInSlot(i);if(matches(s,filter))n+=s.getCount();}return (int)Math.min(Integer.MAX_VALUE,n);
    }
    static List<MachineEntity> materialPorts(MachineEntity core){return findPorts(core);}
    private static List<MachineEntity> findPorts(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level))return new ArrayList<>();
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<MachineEntity> ports=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&m.kind()==Industry.Kind.PORT&&range(core,m.getBlockPos()))ports.add(m);
        }
        return ports;
    }
    static List<MachineEntity> ports(MachineEntity core,boolean outgoing){
        if(!(core.machineLevel() instanceof ServerLevel level))return new ArrayList<>();
        int cx=core.getBlockPos().getX()>>4,cz=core.getBlockPos().getZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<MachineEntity> ports=new ArrayList<>();
        for(int x=cx-r;x<=cx+r;x++)for(int z=cz-r;z<=cz+r;z++){
            var chunk=level.getChunkSource().getChunkNow(x,z);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&m.kind()==Industry.Kind.PORT&&range(core,m.getBlockPos())&&(core.creativeCore()||(outgoing?m.simulateNanites(1):m.returnNanites(1,true))>0))ports.add(m);
        }
        return ports;
    }
    static MachineEntity portAt(MachineEntity core,BlockPos p){
        var l=core.machineLevel();return p!=null&&range(core,p)&&l.hasChunkAt(p)&&l.getBlockEntity(p) instanceof MachineEntity m&&m.kind()==Industry.Kind.PORT?m:null;
    }
    private record Pick(int slot,int count,String key){Pick(int slot,int count){this(slot,count,"");}}
    private static Pick previewBulk(MachineEntity core,Line l){
        var from=bulkMachine(core,l.from);var to=bulkMachine(core,l.to);
        if(from==null||to==null||from.sharesBulkStorage(to)||!from.bulkSupports(true,l.filter)||!to.bulkSupports(false,l.filter)){l.status="Incompatible or shared material storage";return null;}
        var keys=CourierMaterial.any(l.filter)?from.bulkKeys().stream().filter(k->!k.startsWith("!")).toList():List.of(CourierMaterial.key(l.filter));
        for(String key:keys){
            int amount=Math.min(l.batch,Math.max(0,from.bulkStored(key)-l.reserve));
            if(l.target>0)amount=Math.min(amount,Math.max(0,l.target-to.bulkStored(key)));
            if(!core.creativeCore())amount=Math.min(amount,core.getEnergyStored()/2*CourierMaterial.UNITS_PER_ITEM);
            if(amount<=0)continue;
            amount=from.bulkAvailable(key,amount);int fit=to.acceptBulk(key,amount,true);
            if(fit>0)return new Pick(-1,fit,key);
        }
        l.status="No matching material / destination full";return null;
    }
    private static boolean safeWildcardSource(MachineEntity core,Line l,int slot){
        if(!l.filter.equals("*")||l.from.slot>=0)return true;
        var level=core.machineLevel();
        if(level.getBlockState(l.from.pos).getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)return l.from.face==Direction.DOWN&&slot==0;
        // Machine inventories contain operating supplies/components rather than transportable output.
        return !(level.getBlockEntity(l.from.pos) instanceof MachineEntity);
    }
    private static Pick preview(MachineEntity core,Line line){
        if(CourierMaterial.isBulk(line.filter))return previewBulk(core,line);
        IItemHandler from=handler(core,line.from),to=handler(core,line.to);
        if(from==null||to==null||from==to){line.status="Endpoint unavailable";return null;}
        int amount=Math.min(line.batch,Math.max(0,count(from,line.filter)-line.reserve));
        if(line.target>0)amount=Math.min(amount,Math.max(0,line.target-count(to,line.filter)));
        if(amount<=0){line.status=line.target>0&&count(to,line.filter)>=line.target?"Target satisfied":"No available items";return null;}
        if(!core.creativeCore())amount=Math.min(amount,core.getEnergyStored()/2);
        if(amount<=0){line.status="No power";return null;}
        for(int i=0;i<Math.min(from.getSlots(),4096);i++){
            if(!safeWildcardSource(core,line,i))continue;ItemStack sample=from.extractItem(i,amount,true);if(!matches(sample,line.filter))continue;
            int fit=sample.getCount()-ItemHandlerHelper.insertItemStacked(to,sample.copy(),true).getCount();if(fit>0)return new Pick(i,fit);
        }
        line.status="Destination blocked";return null;
    }
    private static List<Vec3> connection(MachineEntity core,Line line){
        if(CourierMaterial.isBulk(line.filter)?!bulkEndpoint(core,line.from,line.filter,true)||!bulkEndpoint(core,line.to,line.filter,false):handler(core,line.from)==null||handler(core,line.to)==null)return List.of();
        return line.waypoints.isEmpty()?TransportPath.find(core,approach(core,line,true),approach(core,line,false)):TransportPath.through(core,Vec3.atCenterOf(approach(core,line,true)),line.waypoints,approach(core,line,false));
    }
    // A route may be rebuilt after a chunk unload or obstacle, but always from the swarm's actual position.
    private static List<Vec3> routeFrom(MachineEntity core,Vec3 at,BlockPos dest){
        if(at==null||dest==null)return List.of();
        Vec3 end=Vec3.atCenterOf(dest);
        if(TransportPath.clear(core,at,end))return List.of(at,end);
        BlockPos here=BlockPos.containing(at);Vec3 center=Vec3.atCenterOf(here);
        if(!TransportPath.clear(core,at,center))return List.of();
        var route=TransportPath.find(core,here,dest);if(route.isEmpty())return route;
        if(at.distanceToSqr(center)<.000001)return route;
        List<Vec3> path=new ArrayList<>();path.add(at);path.addAll(route);return path;
    }
    private record Dispatch(BlockPos port,List<Vec3> path,int workers){}
    private static Dispatch dispatch(MachineEntity core,Line line,int wanted,int minimum){
        var ports=ports(core,true);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(line.from.pos)));
        int tries=0;for(var port:ports){
            if(tries++>=6)break;
            if(!core.creativeCore()&&port.simulateNanites(wanted)<minimum)continue;
            var route=TransportPath.find(core,port.getBlockPos(),approach(core,line,true));if(route.isEmpty())continue;
            int n=core.creativeCore()?wanted:port.withdrawNanites(wanted);
            if(n>=minimum)return new Dispatch(port.getBlockPos(),route,n);
            if(n>0)port.returnNanites(n,false);
        }
        if(core.creativeCore())for(Direction dir:Direction.values()){
            BlockPos p=core.getBlockPos().relative(dir);var route=TransportPath.find(core,p,approach(core,line,true));
            if(!route.isEmpty())return new Dispatch(p,route,wanted);
        }
        return null;
    }
    private void start(MachineEntity core,Line line){
        if(!line.working()||ConduitType.of(line.filter)!=ConduitType.ITEMS)return;
        if(line.tube&&!TubeNetwork.ensure(core,line))return;
        Pick pick=null;List<Vec3> route=List.of();
        if(line.hasCargo()){
            route=line.tube?TubeNetwork.route(line):connection(core,line);
            if(!route.isEmpty()){line.journey(route,CARRYING);line.status="Resuming saved cargo";}
            return;
        }
        int pairs=line.pairs();
        for(int i=0;i<Math.min(pairs,128);i++){
            line.choosePair(Math.floorMod(line.pairCursor++,pairs));
            if(line.request&&!findRequestSource(core,line))continue;
            pick=preview(core,line);if(pick==null)continue;
            route=line.tube?TubeNetwork.route(line):connection(core,line);
            if(!route.isEmpty())break;
            pick=null;
        }
        if(pick==null||route.isEmpty()){if(!line.waypoints.isEmpty()&&route.isEmpty())line.status="Manual path waiting for endpoints or clear space";return;}
        if(line.tube){line.connection=route;if(!core.creativeCore()&&wearPort(core,line)==null){line.status="Need 5 nanites per stack";return;}pickup(core,line,pick,pick.count,route);return;}
        Dispatch d=dispatch(core,line,INITIAL_POPULATION,NANITES_PER_ITEM);
        if(d==null){line.status="Need nano port with at least "+NANITES_PER_ITEM+" nanites and clear path";return;}
        line.port=d.port;line.workers=d.workers;line.workerAge=0;line.journey(d.path,OUTBOUND);line.status="Deployed "+line.workers+" nanites";core.setChanged();
    }
    private static void pickup(MachineEntity core,Line line,Pick pick,int max,List<Vec3> route){
        if(CourierMaterial.isBulk(line.filter)){
            var from=bulkMachine(core,line.from);int n=from==null?0:from.extractBulk(pick.key,Math.min(max,pick.count));
            if(n<=0||route.isEmpty()){if(n>0){line.bulkCargoKey=pick.key;line.bulkCargo=n;returnBulk(core,line);}finish(core,line);return;}
            line.bulkCargoKey=pick.key;line.bulkCargo=n;
            if(!core.takeCoreEnergy(CourierMaterial.energy(n))){returnBulk(core,line);line.status="No power";finish(core,line);return;}
            line.waypointCursor=0;line.journey(!line.waypoints.isEmpty()?manualLeg(core,line,route.getFirst(),false):route,CARRYING);line.status="Carrying "+n+" "+(CourierMaterial.nanites(line.filter)?"N":"NM");core.setChanged();return;
        }
        IItemHandler from=handler(core,line.from);
        if(from==null||route.isEmpty()||max<=0){finish(core,line);return;}
        ItemStack stack=from.extractItem(pick.slot,Math.min(max,pick.count),false);
        if(!matches(stack,line.filter)){if(!stack.isEmpty())returnItem(core,line,stack);finish(core,line);return;}
        if(!core.takeCoreEnergy(2*stack.getCount())){returnItem(core,line,stack);line.status="No power";finish(core,line);return;}
        line.cargo=stack;line.waypointCursor=0;line.journey(!line.tube&&!line.waypoints.isEmpty()?manualLeg(core,line,route.getFirst(),false):route,CARRYING);line.status=line.tube?"Transferring "+stack.getCount()+" through tube":"Carrying "+stack.getCount()+" | "+line.workers+" nanites";core.setChanged();
    }
    private static void atSource(MachineEntity core,Line line){atSource(core,line,false);}
    private static void atSource(MachineEntity core,Line line,boolean justReinforced){
        if(!line.cargo.isEmpty()){returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;core.setChanged();}
        if(line.bulkCargo>0)returnBulk(core,line);
        if(!line.working()){finish(core,line);return;}
        Pick pick=preview(core,line);
        if(pick==null){finish(core,line);return;}
        var route=line.waypoints.isEmpty()?routeFrom(core,line.position,approach(core,line,false)):TransportPath.through(core,line.position,line.waypoints,approach(core,line,false));
        if(route.isEmpty()){finish(core,line);return;}
        int available=line.carryingCapacity();
        // The route batch is a ceiling; available workers determine how many items can actually be lifted.
        // Allow one useful trip after a reinforcement arrives even if a very long flight left it under threshold.
        if(line.workers<=REINFORCE_AT&&(!justReinforced||available==0)){
            Dispatch d=dispatch(core,line,REINFORCE_AMOUNT,NANITES_PER_ITEM);
            if(d!=null){
                line.phase=REINFORCING;line.clearPath();line.reinforce(d.path,d.workers);line.status="Awaiting "+d.workers+" reinforcement nanites";core.setChanged();return;
            }
        }
        if(available==0){line.status="Swarm depleted";finish(core,line);return;}
        pickup(core,line,pick,available,route);
    }
    private static MachineEntity wearPort(MachineEntity core,Line line){
        var home=portAt(core,line.tubePort);if(home!=null&&home.simulateNanites(TUBE_STACK_WEAR)>=TUBE_STACK_WEAR)return home;
        for(var p:ports(core,true))if(p.simulateNanites(TUBE_STACK_WEAR)>=TUBE_STACK_WEAR)return p;return null;
    }
    private static void deliver(MachineEntity core,Line line){
        if(CourierMaterial.isBulk(line.filter)){
            var to=bulkMachine(core,line.to);int moved=0;
            if(to!=null&&line.bulkCargo>0){
                int max=line.target==0?line.bulkCargo:Math.min(line.bulkCargo,Math.max(0,line.target-to.bulkStored(line.bulkCargoKey)));
                if(max>0)moved=to.acceptBulk(line.bulkCargoKey,max,false);
            }
            line.bulkCargo-=moved;if(line.bulkCargo==0)line.bulkCargoKey="";core.setChanged();
            if(line.bulkCargo>0||line.working()&&!line.multi()&&preview(core,line)!=null){
                line.waypointCursor=0;line.journey(line.waypoints.isEmpty()?routeFrom(core,line.position,approach(core,line,true)):manualLeg(core,line,line.position,true),SHUTTLE);
                line.status=line.bulkCargo>0?"Returning undelivered material":"Shuttling back | "+line.workers+" nanites";return;
            }
            finish(core,line);return;
        }
        IItemHandler to=handler(core,line.to);
        ItemStack stack=line.cargo;int original=stack.getCount();int moved=0;
        if(to!=null){
            int max=line.target==0?original:Math.min(original,Math.max(0,line.target-count(to,line.filter)));
            MachineEntity wear=null;boolean canMove=true;
            if(line.tube&&!core.creativeCore()&&max>0){
                int fit=max-ItemHandlerHelper.insertItemStacked(to,stack.copyWithCount(max),true).getCount();
                if(fit>0){wear=wearPort(core,line);canMove=wear!=null&&wear.withdrawNanites(TUBE_STACK_WEAR)==TUBE_STACK_WEAR;}
                else canMove=false;
            }
            if(canMove){
                ItemStack rest=max<=0?ItemStack.EMPTY:ItemHandlerHelper.insertItemStacked(to,stack.copyWithCount(max),false);
                moved=max-rest.getCount();
                if(wear!=null&&moved==0)wear.returnNanites(TUBE_STACK_WEAR,false);
            }
        }
        line.cargo=stack.copyWithCount(original-moved);
        // Lifting an item reserves capacity only. Its delivery does not consume the working population.
        core.setChanged();
        if(line.tube||line.workers==0){
            if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;
            line.stopJourney();line.status=moved>0?"Moved "+moved+" item(s)":"Destination blocked";return;
        }
        if(!line.cargo.isEmpty()||line.working()&&!line.multi()&&preview(core,line)!=null){
            line.waypointCursor=0;line.journey(line.waypoints.isEmpty()?routeFrom(core,line.position,approach(core,line,true)):manualLeg(core,line,line.position,true),SHUTTLE);
            line.status=line.cargo.isEmpty()?"Shuttling back | "+line.workers+" nanites":"Returning undelivered cargo";return;
        }
        finish(core,line);
    }
    private static void returnBulk(MachineEntity core,Line line){
        if(line.bulkCargo<=0)return;
        var from=bulkMachine(core,line.from);int left=line.bulkCargo;String key=line.bulkCargoKey;
        if(from!=null)left-=from.refundBulk(key,left);
        if(left>0)for(var port:materialPorts(core)){if(left<=0)break;left-=key.equals(MachineEntity.NANITE_RESOURCE)?port.returnNanites(left,false):port.insertMaterial(key,left,false);}
        if(left>0&&core.machineLevel() instanceof ServerLevel level){
            if(key.equals(MachineEntity.NANITE_RESOURCE)){var stack=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(stack,left);Block.popResource(level,core.getBlockPos(),stack);}
            else while(left>0){int n=Math.min(left,ResourceTankItem.CAPACITY);var stack=new ItemStack(Industry.PORTABLE_MATERIAL.get());ResourceTankItem.set(stack,key,n);Block.popResource(level,core.getBlockPos(),stack);left-=n;}
        }
        line.bulkCargo=0;line.bulkCargoKey="";core.setChanged();
    }
    private static void returnItem(MachineEntity core,Line line,ItemStack stack){
        if(stack.isEmpty())return;IItemHandler from=handler(core,line.from);
        ItemStack rest=from==null?stack:ItemHandlerHelper.insertItemStacked(from,stack,false);
        if(!rest.isEmpty()&&core.machineLevel() instanceof ServerLevel level)Block.popResource(level,core.getBlockPos(),rest);
    }
    private static void finish(MachineEntity core,Line line){
        if(line.tube||line.workers==0){line.stopJourney();core.setChanged();return;}
        line.phase=HOME;line.clearPath();line.status="Returning "+line.workers+" nanites";planHome(core,line);core.setChanged();
    }
    private static boolean planHome(MachineEntity core,Line line){
        var home=portAt(core,line.port);
        if(core.creativeCore()||home!=null&&home.returnNanites(1,true)>0){
            var path=routeFrom(core,line.position,line.port);
            if(!path.isEmpty()){line.journey(path,HOME);return true;}
        }
        var ports=ports(core,false);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(BlockPos.containing(line.position))));
        int tries=0;for(var port:ports){if(tries++>=6)break;var path=routeFrom(core,line.position,port.getBlockPos());if(path.isEmpty())continue;line.port=port.getBlockPos();line.journey(path,HOME);return true;}
        if(core.creativeCore())for(Direction dir:Direction.values()){
            BlockPos p=core.getBlockPos().relative(dir);var path=routeFrom(core,line.position,p);if(path.isEmpty())continue;line.port=p;line.journey(path,HOME);return true;
        }
        line.status="Waiting for accessible return port";return false;
    }
    private static void arriveHome(MachineEntity core,Line line){
        var p=portAt(core,line.port);int deposited=core.creativeCore()?line.workers:p==null?0:p.returnNanites(line.workers,false);
        line.workers-=deposited;core.setChanged();
        if(line.workers>0){line.clearPath();line.status="Waiting for tank space | "+line.workers+" nanites";return;}
        line.stopJourney();line.status="Swarm docked";
    }
    // User cancellation retires an active swarm rather than duplicating or instantly refunding it.
    void remove(MachineEntity core,Line line){
        if(line.tube&&!TubeNetwork.canReclaim(core,line))return;
        line.deleting=true;line.enabled=false;line.pendingEdit=null;UtilityTransport.recoverPumpBuffer(core,line);
        if(line.tube){if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;line.stopJourney();if(line.tubePaid>0||!line.tubeCells.isEmpty())TubeNetwork.beginReclaim(core,line);else lines.remove(line);}
        else if(line.phase==IDLE&&!line.hasCargo())lines.remove(line);
        core.setChanged();
    }
    void switchMode(MachineEntity core,Line line){
        if(line.request||CourierMaterial.isBulk(line.filter)||ConduitType.of(line.filter)!=ConduitType.ITEMS||line.pendingEdit!=null||line.deleting)return;
        if(line.tube&&!TubeNetwork.canReclaim(core,line))return;
        if(line.tube){line.switching=true;if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;line.stopJourney();if(line.tubePaid>0||!line.tubeCells.isEmpty())TubeNetwork.beginReclaim(core,line);}
        else if(line.phase==IDLE&&!line.hasCargo()){line.tube=true;line.connection=List.of();line.status="Waiting";}
        else {line.switching=!line.switching;line.status=line.switching?"Retiring swarm before mode change":"Mode change cancelled";}
        core.setChanged();
    }
    void dropCargo(MachineEntity core){
        // Destruction has no surviving job owner; safely return salvage or drop a filled reservoir.
        for(var line:lines){
            UtilityTransport.recoverPumpBuffer(core,line);
            if(line.bulkCargo>0)returnBulk(core,line);
            if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);
            int remaining=line.workers+line.recruits;
            if(!core.creativeCore()&&remaining>0){
                var port=portAt(core,line.port);if(port!=null)remaining-=port.returnNanites(remaining,false);
                if(remaining>0&&core.machineLevel() instanceof ServerLevel l){var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,remaining);Block.popResource(l,core.getBlockPos(),tank);}
            }
            line.cargo=ItemStack.EMPTY;line.stopJourney();TubeNetwork.dismantle(core,line);
        }
    }
    private static void advanceReinforcements(MachineEntity core,Line line,int clock){
        if(line.recruits<=0||line.recruitPosition==null){line.recruits=0;line.recruitAge=0;line.recruitPosition=null;line.recruitPath=List.of();atSource(core,line,true);return;}
        if(line.recruitPath.isEmpty()&&(clock+line.id)%10==0){
            line.recruitPath=routeFrom(core,line.recruitPosition,approach(core,line,true));line.recruitDistance=0;line.recruitLength=TransportPath.length(line.recruitPath);
        }
        if(line.recruitPath.isEmpty())return;
        double next=Math.min(line.recruitLength,line.recruitDistance+line.step());
        Vec3 p=TransportPath.point(line.recruitPath,next);
        if(!TransportPath.clear(core,line.recruitPosition,p)){line.recruitPath=List.of();line.status="Reinforcements finding a path";return;}
        line.recruitPosition=p;line.recruitDistance=next;
        if(next>=line.recruitLength){
            if(line.workers==0)line.workerAge=line.recruitAge;
            line.workers+=line.recruits;line.recruits=0;line.recruitAge=0;line.recruitPosition=null;line.recruitPath=List.of();core.setChanged();atSource(core,line,true);
        }
    }
    private static List<Vec3> manualLeg(MachineEntity core,Line line,Vec3 at,boolean reverse){
        int i=line.waypointCursor,n=line.waypoints.size();
        BlockPos target=i<n?line.waypoints.get(reverse?n-1-i:i):reverse?approach(core,line,true):approach(core,line,false);
        return TransportPath.leg(core,at,target);
    }
    private static void advance(MachineEntity core,Line line,int clock){
        if(line.tube){advanceTube(core,line);return;}
        if(line.phase==REINFORCING){advanceReinforcements(core,line,clock);return;}
        if(line.path.isEmpty()&&(clock+line.id)%10==0){
            if(line.phase==HOME){if(!planHome(core,line))return;}
            else {
                BlockPos target=line.phase==CARRYING?approach(core,line,false):approach(core,line,true);
                line.journey(!line.waypoints.isEmpty()&&(line.phase==CARRYING||line.phase==SHUTTLE)?manualLeg(core,line,line.position,line.phase==SHUTTLE):routeFrom(core,line.position,target),line.phase);
                if(line.path.isEmpty()){line.status="Waiting for a clear path";return;}
            }
        }
        if(line.path.isEmpty())return;
        double next=Math.min(line.length,line.distance+line.step());
        Vec3 pos=TransportPath.point(line.path,next);
        if(!TransportPath.clear(core,line.position,pos)){line.clearPath();line.connection=List.of();line.status="Re-routing";return;}
        line.distance=next;line.position=pos;
        if(next>=line.length){
            if(!line.waypoints.isEmpty()&&(line.phase==CARRYING||line.phase==SHUTTLE)&&line.waypointCursor<line.waypoints.size()){line.waypointCursor++;line.clearPath();core.setChanged();return;}
            switch(line.phase){
                case OUTBOUND,SHUTTLE->atSource(core,line);
                case CARRYING->deliver(core,line);
                case HOME->arriveHome(core,line);
                default->line.stopJourney();
            }
        }
    }
    private static void advanceTube(MachineEntity core,Line line){
        if(line.connection.isEmpty())return;
        if(line.path.isEmpty())line.journey(line.connection,CARRYING);
        double next=Math.min(line.length,line.distance+line.step());Vec3 pos=TransportPath.point(line.path,next);
        if(!TubeNetwork.canAdvance(core,line,line.position,pos)){
            line.clearPath();line.connection=List.of();line.status="Tube rerouting";return;
        }
        line.distance=next;line.position=pos;
        if(next>=line.length)deliver(core,line);
    }
    // Count deployed time separately for the working swarm and the incoming swarm.
    // Creative cores and infinite tanks still show the same lifecycle with unlimited supply.
    private static boolean degrade(MachineEntity core,Line line){
        if(line.tube)return false;
        boolean hadWorkers=line.workers>0;
        boolean hadRecruits=line.recruits>0;
        boolean changed=false;
        if(hadWorkers&&++line.workerAge>=DECAY_TICKS){
            line.workerAge=0;line.workers=Math.max(0,line.workers-DECAY_AMOUNT);changed=true;
        }
        if(hadRecruits&&++line.recruitAge>=DECAY_TICKS){
            line.recruitAge=0;line.recruits=Math.max(0,line.recruits-DECAY_AMOUNT);changed=true;
        }
        if((hadWorkers||hadRecruits)&&line.workers==0&&line.recruits==0){
            // No remaining courier can carry its escrow. Safely recover cargo instead of losing it.
            if(line.bulkCargo>0)returnBulk(core,line);
            if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);
            line.cargo=ItemStack.EMPTY;line.stopJourney();line.status="Swarm exhausted";changed=true;
        }
        if(changed)core.setChanged();
        return changed;
    }
    void tick(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level))return;
        clock++;
        boolean dirty=false;
        for(var iter=lines.iterator();iter.hasNext();){
            Line line=iter.next();
            if(line.pendingEdit!=null&&line.tube&&line.phase!=IDLE&&line.tubeStage==TubeNetwork.READY&&!TubeNetwork.valid(core,line)){
                if(!line.cargo.isEmpty())returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;line.stopJourney();core.setChanged();
            }
            if(line.phase==IDLE&&reclaimForEdit(line)&&(line.tubePaid>0||!line.tubeCells.isEmpty()))TubeNetwork.beginReclaim(core,line);
            if(line.tube&&TubeNetwork.tick(core,line,clock))continue;
            if(line.tube&&ConduitType.of(line.filter)==ConduitType.ITEMS&&(clock+line.id)%10==0&&(line.working()||line.phase!=IDLE)){
                if(!TubeNetwork.valid(core,line)){if(!line.cargo.isEmpty()){returnItem(core,line,line.cargo);line.cargo=ItemStack.EMPTY;line.stopJourney();core.setChanged();}line.clearPath();line.connection=List.of();TubeNetwork.ensure(core,line);}
                else if(line.connection.isEmpty())line.connection=TubeNetwork.route(line);
            }
            if(line.phase!=IDLE){
                if(degrade(core,line))dirty=true;
                if(!line.working()&&!line.tube&&line.workers>0&&!line.hasCargo()&&line.recruits==0&&(line.phase==OUTBOUND||line.phase==SHUTTLE))finish(core,line);
                if(clock%20==0)dirty=true;
                // Idle tubes still re-route; couriers replan only from the point they have actually reached.
                if(line.phase!=IDLE)advance(core,line,clock);
            }
            if(line.phase==IDLE&&!line.hasCargo()){
                if(line.pendingEdit!=null){if(reclaimForEdit(line)&&(line.tubePaid>0||!line.tubeCells.isEmpty())){TubeNetwork.beginReclaim(core,line);continue;}applyEdit(core,line);dirty=true;continue;}
                if(line.deleting){if(line.tube&&(line.tubePaid>0||!line.tubeCells.isEmpty())){TubeNetwork.beginReclaim(core,line);continue;}iter.remove();dirty=true;continue;}
                if(line.working()&&ConduitType.of(line.filter)!=ConduitType.ITEMS&&(clock+line.id)%UtilityTransport.PERIOD==0)UtilityTransport.transfer(core,line);
                if(line.switching){if(line.tube&&(line.tubePaid>0||!line.tubeCells.isEmpty())){TubeNetwork.beginReclaim(core,line);continue;}line.switching=false;line.tube=!line.tube;line.connection=List.of();line.status="Waiting";dirty=true;}
            }
        }
        if(dirty)core.setChanged();
        if(!lines.isEmpty()&&clock%10==1){
            for(int i=0;i<lines.size();i++){
                Line line=lines.get(Math.floorMod(cursor++,lines.size()));
                if(line.working()&&ConduitType.of(line.filter)==ConduitType.ITEMS&&line.phase==IDLE&&line.tubeStage==TubeNetwork.READY){start(core,line);break;}
            }
        }
        // Immediate start notification also makes a one-cell tube visible during very short trips.
        boolean tubeStarted=lines.stream().anyMatch(l->l.tube&&l.phase==CARRYING&&l.distance==0&&!l.cargo.isEmpty()&&!l.path.isEmpty());
        if(tubeStarted||clock%3==0&&(!lines.isEmpty()||hadVisual)){
            List<TransportVisuals.Entry> visual=visualEntries();if(visual.size()>96)visual=List.copyOf(visual.subList(0,96));
            if(visual.isEmpty()&&!hadVisual)return;
            hadVisual=!visual.isEmpty();
            for(var p:level.players())if(p.distanceToSqr(Vec3.atCenterOf(core.getBlockPos()))<=128*128)PacketDistributor.sendToPlayer(p,new TransportVisuals(core.getBlockPos(),visual));
        }
    }
    /** Tubes send only a short local pulse path, never an item stack or swarm population. */
    List<TransportVisuals.Entry> visualEntries(){
        List<TransportVisuals.Entry> visual=new ArrayList<>();
        for(var l:lines){
            if(l.tube){
                if(l.tubeStage!=TubeNetwork.READY){var effect=TubeNetwork.effect(l);if(effect!=null)visual.add(effect);continue;}
                if(l.phase!=CARRYING||l.cargo.isEmpty()||l.path.isEmpty())continue;
                int at=Math.clamp((int)Math.floor(l.distance),0,l.path.size()-1);
                int first=Math.max(0,at-3),end=Math.min(l.path.size(),at+4);
                List<Vec3> near=new ArrayList<>(9);
                // The padded endpoint centers identify the entering/leaving direction of the end segments.
                if(first==0)near.add(Vec3.atCenterOf(l.from.pos));
                near.addAll(l.path.subList(first,end));
                if(end==l.path.size())near.add(Vec3.atCenterOf(l.to.pos));
                float distance=(float)(l.distance-first+(first==0?1:0));
                visual.add(new TransportVisuals.Entry(l.id,true,List.of(),List.copyOf(near),distance,l.step(),CARRYING,ItemStack.EMPTY,0));
                continue;
            }
            if(l.phase!=IDLE){
                List<Vec3> path=l.path.isEmpty()&&l.position!=null?List.of(l.position):l.path;
                visual.add(new TransportVisuals.Entry(l.id,false,List.of(),path,(float)l.distance,l.step(),l.phase,l.cargo.copy(),l.workers,l.bulkCargo>0&&!l.bulkCargoKey.startsWith("!")?List.of(l.bulkCargoKey):List.of(),l.bulkCargo>0?1f:0f));
            }
            if(l.recruits>0&&l.recruitPosition!=null){
                List<Vec3> path=l.recruitPath.isEmpty()?List.of(l.recruitPosition):l.recruitPath;
                visual.add(new TransportVisuals.Entry(-l.id,false,List.of(),path,(float)l.recruitDistance,l.step(),OUTBOUND,ItemStack.EMPTY,l.recruits));
            }
        }
        return visual;
    }
    private static void savePos(CompoundTag n,String key,Vec3 pos){if(pos!=null){n.putDouble(key+"X",pos.x);n.putDouble(key+"Y",pos.y);n.putDouble(key+"Z",pos.z);}}
    private static Vec3 loadPos(CompoundTag n,String key){if(!n.contains(key+"X"))return null;Vec3 p=new Vec3(n.getDouble(key+"X"),n.getDouble(key+"Y"),n.getDouble(key+"Z"));return Double.isFinite(p.lengthSqr())?p:null;}
    CompoundTag save(HolderLookup.Provider reg){
        CompoundTag tag=new CompoundTag();tag.put("ProgramFolders",folders.save());if(owner!=null)tag.putUUID("Owner",owner);tag.putInt("Next",nextId);ListTag list=new ListTag();
        for(var l:lines){
            CompoundTag n=new CompoundTag();n.putLongArray("Waypoints",l.waypoints.stream().mapToLong(BlockPos::asLong).toArray());n.putInt("WaypointCursor",l.waypointCursor);n.putInt("Id",l.id);n.putString("Name",l.name);n.putInt("Folder",l.folder);if(l.pendingEdit!=null)n.put("PendingEdit",l.pendingEdit.save());n.putLong("From",l.from.pos.asLong());n.putInt("FromFace",l.from.face.get3DDataValue());n.putInt("FromSlot",l.from.slot);n.putBoolean("FromPump",l.from.pump);n.putLong("To",l.to.pos.asLong());n.putInt("ToFace",l.to.face.get3DDataValue());n.putInt("ToSlot",l.to.slot);n.putString("Filter",l.filter);n.putInt("Batch",l.batch);n.putInt("Target",l.target);n.putInt("Reserve",l.reserve);n.putBoolean("Enabled",l.enabled);n.putBoolean("Tube",l.tube);n.putBoolean("Request",l.request);n.putUUID("TubeToken",l.tubeToken);n.putInt("TubePaid",l.tubePaid);n.putBoolean("MaterialUnitsV2",true);n.putInt("MaterialPaid",l.materialPaid);n.putLongArray("MaterialStops",l.materialStops.stream().mapToLong(BlockPos::asLong).toArray());n.putInt("MaterialStopIndex",l.materialStopIndex);if(l.materialReturnPort!=null)n.putLong("MaterialReturnPort",l.materialReturnPort.asLong());n.putInt("LegacyCells",l.legacyCells);n.putInt("TubeStage",l.tubeStage);n.putInt("TubeIndex",l.tubeIndex);n.putInt("TubeStep",l.tubeStep);savePos(n,"TubeEffectPosition",l.tubeEffectPosition);n.putLongArray("TubeCells",l.tubeCells.stream().mapToLong(BlockPos::asLong).toArray());if(l.tubePort!=null)n.putLong("TubePort",l.tubePort.asLong());n.putInt("Speed",l.speed);n.put("Cargo",l.cargo.saveOptional(reg));n.putString("BulkCargoKey",l.bulkCargoKey);n.putInt("BulkCargo",l.bulkCargo);
            n.put("Inputs",RouteDraft.savePorts(portDrafts(l.inputs)));n.put("Outputs",RouteDraft.savePorts(portDrafts(l.outputs)));n.putBoolean("Isolated",l.isolated);n.putBoolean("Bundling",l.bundling);n.putInt("PairCursor",l.pairCursor);n.putInt("PumpOutputCursor",l.pumpOutputCursor);n.put("PumpBuffer",l.pumpBuffer.writeToNBT(reg,new CompoundTag()));
            n.putIntArray("TubeMasks",l.tubeCells.stream().mapToInt(p->l.tubeMasks.getOrDefault(p,0)).toArray());
            n.putInt("Phase",l.phase);n.putInt("Workers",l.workers);n.putInt("Recruits",l.recruits);n.putInt("WorkerAge",l.workerAge);n.putInt("RecruitAge",l.recruitAge);n.putBoolean("Deleting",l.deleting);n.putBoolean("Switching",l.switching);
            if(l.port!=null)n.putLong("HomePort",l.port.asLong());savePos(n,"Position",l.position);savePos(n,"RecruitPosition",l.recruitPosition);list.add(n);
        }
        tag.put("Lines",list);return tag;
    }
    void load(CompoundTag tag,HolderLookup.Provider reg){
        lines.clear();folders.load(tag.getCompound("ProgramFolders"));owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;nextId=Math.max(1,tag.getInt("Next"));ListTag list=tag.getList("Lines",Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(LIMIT,list.size());i++){
            var n=list.getCompound(i);String filter=n.getString("Filter");if(filter.length()>128)continue;
            var l=new Line(n.getInt("Id"),new Endpoint(BlockPos.of(n.getLong("From")),Direction.from3DDataValue(n.getInt("FromFace")),n.contains("FromSlot")?Math.clamp(n.getInt("FromSlot"),-1,4095):-1,n.getBoolean("FromPump")),new Endpoint(BlockPos.of(n.getLong("To")),Direction.from3DDataValue(n.getInt("ToFace")),n.contains("ToSlot")?Math.clamp(n.getInt("ToSlot"),-1,4095):-1),filter,Math.clamp(n.getInt("Batch"),1,CourierMaterial.maxBatch(filter)),Math.clamp(n.getInt("Target"),0,1000000),Math.clamp(n.getInt("Reserve"),0,1000000),n.getBoolean("Tube"),n.contains("Speed")?n.getInt("Speed"):40);
            l.waypoints=RouteDraft.loadWaypoints(n);l.waypointCursor=Math.clamp(n.getInt("WaypointCursor"),0,l.waypoints.size());l.name=Objects.requireNonNullElse(ProgramFolders.clean(n.getString("Name"),40),"");l.folder=folders.exists(n.getInt("Folder"))?n.getInt("Folder"):0;if(n.contains("PendingEdit")){var d=RouteDraft.load(n.getCompound("PendingEdit"));if(d.output()!=null&&(d.request()||d.source()!=null))l.pendingEdit=d.inFolder(folders.exists(d.folder())?d.folder():0);}
            l.request=n.getBoolean("Request");if(l.request)l.tube=false;
            if(n.contains("Inputs"))l.inputs=endpoints(RouteDraft.loadPorts(n,"Inputs"));else if(l.request)l.inputs=List.of();
            if(n.contains("Outputs"))l.outputs=endpoints(RouteDraft.loadPorts(n,"Outputs"));
            if(l.outputs.isEmpty()||!l.request&&l.inputs.isEmpty())continue;
            l.isolated=n.getBoolean("Isolated");l.bundling=!n.contains("Bundling")||n.getBoolean("Bundling");l.pairCursor=n.getInt("PairCursor");l.pumpOutputCursor=n.getInt("PumpOutputCursor");l.pumpBuffer.readFromNBT(reg,n.getCompound("PumpBuffer"));
            if(n.hasUUID("TubeToken"))l.tubeToken=n.getUUID("TubeToken");l.tubePaid=Math.clamp(n.getInt("TubePaid"),0,TubeNetwork.MAX_PAID);l.tubePort=n.contains("TubePort")?BlockPos.of(n.getLong("TubePort")):null;
            l.tubeCells=Arrays.stream(n.getLongArray("TubeCells")).limit(TubeNetwork.MAX_CELLS).mapToObj(BlockPos::of).toList();int[] masks=n.getIntArray("TubeMasks");if(masks.length==l.tubeCells.size()&&Arrays.stream(masks).allMatch(m->m>0&&m<64)){Map<BlockPos,Integer> map=new LinkedHashMap<>();for(int j=0;j<masks.length;j++)map.put(l.tubeCells.get(j),masks[j]);l.tubeMasks=Map.copyOf(map);}else l.tubeMasks=TubeNetwork.legacyMasks(l);
            l.materialPaid=Math.clamp(MaterialRecipes.migrated(n.getInt("MaterialPaid"),n.getBoolean("MaterialUnitsV2"),TubeNetwork.MAX_CELLS),0,TubeNetwork.MAX_MATERIAL_PAID);l.materialStops=java.util.Arrays.stream(n.getLongArray("MaterialStops")).limit(4096).mapToObj(BlockPos::of).toList();l.materialStopIndex=Math.clamp(n.getInt("MaterialStopIndex"),0,l.materialStops.size());l.legacyCells=n.contains("LegacyCells")?Math.clamp(n.getInt("LegacyCells"),0,TubeNetwork.MAX_CELLS):l.tubePaid>0?l.tubeCells.size():0;
            l.materialReturnPort=n.contains("MaterialReturnPort")?BlockPos.of(n.getLong("MaterialReturnPort")):null;l.tubeStage=l.tube?Math.clamp(n.getInt("TubeStage"),0,TubeNetwork.RETURN_MATERIAL):0;l.tubeIndex=Math.clamp(n.getInt("TubeIndex"),0,l.tubeCells.size());l.tubeStep=Math.clamp(n.getInt("TubeStep"),0,TubeNetwork.STEP_TICKS-1);l.tubeEffectPosition=loadPos(n,"TubeEffectPosition");if(l.from.pos.equals(l.to.pos)&&l.from.face==l.to.face&&!l.request)continue;l.enabled=n.getBoolean("Enabled");l.cargo=ItemStack.parseOptional(reg,n.getCompound("Cargo"));l.bulkCargoKey=n.getString("BulkCargoKey");l.bulkCargo=CourierMaterial.valid(CourierMaterial.PREFIX+l.bulkCargoKey)&&!l.bulkCargoKey.equals("*")?Math.clamp(n.getInt("BulkCargo"),0,CourierMaterial.MAX_BATCH):0;
            l.phase=Math.clamp(n.getInt("Phase"),0,REINFORCING);l.workers=Math.clamp(n.getInt("Workers"),0,l.desired());l.recruits=Math.clamp(n.getInt("Recruits"),0,l.desired()-l.workers);
            l.workerAge=Math.clamp(n.getInt("WorkerAge"),0,DECAY_TICKS-1);l.recruitAge=Math.clamp(n.getInt("RecruitAge"),0,DECAY_TICKS-1);
            l.deleting=n.getBoolean("Deleting");l.switching=n.getBoolean("Switching");
            l.port=n.contains("HomePort")?BlockPos.of(n.getLong("HomePort")):null;l.position=loadPos(n,"Position");l.recruitPosition=loadPos(n,"RecruitPosition");
            if(l.phase==IDLE&&(l.hasCargo()||l.workers>0)){l.phase=!l.hasCargo()?HOME:CARRYING;}
            if(l.phase!=IDLE&&l.position==null)l.position=Vec3.atCenterOf(l.from.approach());
            if(l.recruits>0&&l.recruitPosition==null)l.recruitPosition=Vec3.atCenterOf(l.port==null?l.from.approach():l.port);
            lines.add(l);nextId=Math.max(nextId,l.id+1);
        }
    }
}



