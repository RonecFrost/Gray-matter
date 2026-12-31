package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Permanent material-backed routes. Search uses air/owned cells only and never force-loads chunks. */
final class TubeNetwork {
    static final int BASE_COST=200,COST=40,PUMP_COST=160,MAX_CELLS=4096,MAX_PAID=250000,MAX_MATERIAL_PAID=409600;
    static final int READY=0,OUTBOUND=1,FORMING=2,RECLAIMING=3,RETURNING=4,RETURN_MATERIAL=5,STEP_TICKS=4;
    static int cost(int cells){return BASE_COST+COST*cells;}
    static String material(ConduitType type){return type==ConduitType.POWER||type==ConduitType.DATA?"minecraft:copper_ingot":GrayMatter.ID+":steel_ingot";}
    static int materialCost(ConduitType type,int cells){int per=type==ConduitType.DATA?2:type==ConduitType.POWER?5:20;return Math.max(0,cells)*per;}
    private static void refundMaterial(MachineEntity core,String id,int amount){
        if(core.creativeCore()||amount<=0)return;
        for(var port:CoreLogistics.materialPorts(core)){if(amount<=0)break;amount-=port.insertMaterial(id,amount,false);}
        if(core.machineLevel() instanceof ServerLevel level)while(amount>0){
            int n=Math.min(amount,ResourceTankItem.CAPACITY);var stack=new ItemStack(Industry.PORTABLE_MATERIAL.get());ResourceTankItem.set(stack,id,n);Block.popResource(level,core.getBlockPos(),stack);amount-=n;
        }
    }
    private static net.minecraft.world.entity.player.Player nearbyOwner(MachineEntity core){
        if(!(core.machineLevel() instanceof ServerLevel level)||core.logistics.owner==null)return null;
        var owner=level.getPlayerByUUID(core.logistics.owner);
        return owner!=null&&owner.distanceToSqr(Vec3.atCenterOf(core.getBlockPos()))<=8*8?owner:null;
    }
    private static int portableRoom(MachineEntity core,String key,int amount){
        var owner=nearbyOwner(core);if(owner==null)return 0;
        long room=0;
        for(int i=0;i<owner.getInventory().getContainerSize();i++){
            var stack=owner.getInventory().getItem(i);
            if(key.equals(MachineEntity.NANITE_RESOURCE)&&stack.getItem() instanceof ReservoirItem r){
                if(r.unlimited)return amount;
                room+=ReservoirItem.CAPACITY-ReservoirItem.amount(stack);
            }else if(!key.equals(MachineEntity.NANITE_RESOURCE)&&stack.getItem() instanceof ResourceTankItem r&&!r.unlimited){
                int old=ResourceTankItem.amount(stack);
                if(old==0||ResourceTankItem.material(stack).equals(key))room+=ResourceTankItem.CAPACITY-old;
            }
            if(room>=amount)return amount;
        }
        return (int)Math.min(room,amount);
    }
    private static int recoverToPortable(MachineEntity core,String id,int amount){
        var owner=nearbyOwner(core);if(owner==null||amount<=0)return 0;
        int left=amount;
        for(int i=0;i<owner.getInventory().getContainerSize()&&left>0;i++){
            var stack=owner.getInventory().getItem(i);
            if(id.equals(MachineEntity.NANITE_RESOURCE)&&stack.getItem() instanceof ReservoirItem r){
                if(r.unlimited){left=0;break;}
                long old=ReservoirItem.amount(stack);int n=(int)Math.min(left,ReservoirItem.CAPACITY-old);ReservoirItem.set(stack,old+n);left-=n;
            }else if(!id.equals(MachineEntity.NANITE_RESOURCE)&&stack.getItem() instanceof ResourceTankItem r&&!r.unlimited){
                int old=ResourceTankItem.amount(stack);
                if(old>0&&!ResourceTankItem.material(stack).equals(id))continue;
                int n=Math.min(left,ResourceTankItem.CAPACITY-old);ResourceTankItem.set(stack,id,old+n);left-=n;
            }
        }
        if(left!=amount)owner.getInventory().setChanged();return amount-left;
    }
    static boolean canReclaim(MachineEntity core,CoreLogistics.Line line){
        if(core.creativeCore())return true;
        String id=material(ConduitType.of(line.filter));
        int n=line.tubePaid-portableRoom(core,MachineEntity.NANITE_RESOURCE,line.tubePaid);
        int m=line.materialPaid-portableRoom(core,id,line.materialPaid);
        boolean[] room=MachineEntity.recoveryRoom(CoreLogistics.materialPorts(core),id,n,m);
        if(!room[2]){
            String missing=!room[0]&&!room[1]?"nanites and nanomaterial":!room[0]?"nanites":!room[1]?"nanomaterial":"both resources (separate tanks needed)";
            CoreLogistics.error(core,line,"No recovery space for "+missing);return false;
        }
        return true;
    }
    private static boolean completeReclaim(MachineEntity core,CoreLogistics.Line line){
        if(!core.creativeCore()){
            if(!canReclaim(core,line))return false;
            String id=material(ConduitType.of(line.filter));
            // Material is normally delivered by the returning swarm. A nearby owner's
            // portable tank can receive it instead; never create overflow items here.
            if(line.materialPaid>0){
                line.materialPaid-=recoverToPortable(core,id,line.materialPaid);
                if(line.materialPaid>0){if(!planMaterialReturn(core,line))CoreLogistics.error(core,line,"No accessible nanomaterial recovery port");core.setChanged();return false;}
            }
            line.tubePaid-=recoverToPortable(core,MachineEntity.NANITE_RESOURCE,line.tubePaid);
            var home=CoreLogistics.portAt(core,line.tubePort);
            if(home!=null)line.tubePaid-=home.returnNanites(line.tubePaid,false);
            for(var port:CoreLogistics.materialPorts(core))while(line.tubePaid>0){
                int n=port.returnNanites(line.tubePaid,false);if(n==0)break;line.tubePaid-=n;
            }
            core.setChanged();
            if(line.tubePaid>0){CoreLogistics.error(core,line,"No nanite recovery space");return false;}
        }
        line.tubePaid=0;line.materialPaid=0;dismantle(core,line);line.status="Salvage and nanites recovered";return true;
    }
    // Withdraw from matching local tanks only. Multiple ports can touch one tank, so count real withdrawals, not simulated sums.
    private static boolean fundMaterial(MachineEntity core,CoreLogistics.Line line,int n){
        if(n<=0)return true;if(core.creativeCore()){line.materialPaid+=n;return true;}
        String id=material(ConduitType.of(line.filter));int left=n;var pickups=new ArrayList<BlockPos>();
        for(var port:CoreLogistics.materialPorts(core)){if(left<=0)break;boolean visited=false;while(left>0){int taken=port.withdrawMaterial(id,left,false);if(taken==0)break;if(!visited){pickups.add(port.getBlockPos());visited=true;}left-=taken;}}
        if(left>0){refundMaterial(core,id,n-left);CoreLogistics.error(core,line,"Missing "+left+" "+(id.endsWith("steel_ingot")?"steel":"copper")+" nanomaterial (need "+n+")");return false;}
        line.materialPaid+=n;line.materialStops=List.copyOf(pickups);line.materialStopIndex=0;core.setChanged();return true;
    }
    private record Node(BlockPos pos,int g,int f,Direction dir){}
    private static boolean own(MachineEntity core,CoreLogistics.Line line,BlockPos pos){
        var l=core.machineLevel();return l.hasChunkAt(pos)&&l.getBlockEntity(pos) instanceof TubeSegmentEntity segment&&segment.owns(core.getBlockPos(),line.tubeToken);
    }
    private static TubeSegmentEntity segment(MachineEntity core,BlockPos pos){
        var l=core.machineLevel();return l.hasChunkAt(pos)&&l.getBlockEntity(pos) instanceof TubeSegmentEntity t?t:null;
    }
    private static boolean open(MachineEntity core,CoreLogistics.Line line,BlockPos pos){
        var l=core.machineLevel();if(!CoreLogistics.range(core,pos)||!l.hasChunkAt(pos)||l.isOutsideBuildHeight(pos))return false;
        var t=segment(core,pos);return ConstructionSpace.open(l.getBlockState(pos))||t!=null&&t.compatible(core.getBlockPos(),line.tubeToken,line.isolated,ConduitType.of(line.filter),core.creativeCore()||line.bundling);
    }
    private static boolean reused(MachineEntity core,CoreLogistics.Line line,BlockPos pos){var t=segment(core,pos);return t!=null&&t.compatible(core.getBlockPos(),line.tubeToken,line.isolated,ConduitType.of(line.filter),core.creativeCore()||line.bundling);}
    private static int h(BlockPos a,BlockPos b){return Math.abs(a.getX()-b.getX())+Math.abs(a.getY()-b.getY())+Math.abs(a.getZ()-b.getZ());}
    private static List<BlockPos> find(MachineEntity core,CoreLogistics.Line line,BlockPos start,BlockPos goal,Set<BlockPos> planned){
        if(!open(core,line,start)||!open(core,line,goal))return List.of();
        var q=new PriorityQueue<Node>(Comparator.comparingInt(Node::f).thenComparingInt(n->-n.g()));
        Map<BlockPos,Integer> cost=new HashMap<>();Map<BlockPos,BlockPos> previous=new HashMap<>();
        q.add(new Node(start,0,h(start,goal)*4,null));cost.put(start,0);int searched=0;
        while(!q.isEmpty()&&searched++<16000){
            Node n=q.poll();if(n.g()!=cost.getOrDefault(n.pos(),Integer.MAX_VALUE))continue;
            if(n.pos().equals(goal)){
                List<BlockPos> cells=new ArrayList<>();BlockPos pos=goal;
                while(pos!=null&&cells.size()<=MAX_CELLS){cells.add(pos);if(pos.equals(start))break;pos=previous.get(pos);}
                if(cells.size()>MAX_CELLS||!cells.getLast().equals(start))return List.of();Collections.reverse(cells);return List.copyOf(cells);
            }
            for(Direction d:Direction.values()){
                BlockPos pos=n.pos().relative(d);if(!open(core,line,pos))continue;
                if(!line.waypoints.isEmpty()&&(!inside(pos,start,goal)||!pos.equals(goal)&&segment(core,pos)!=null&&!own(core,line,pos)))continue;
                int g=n.g()+((line.waypoints.isEmpty()&&(planned.contains(pos)||reused(core,line,pos)))?4:10)+(n.dir()!=null&&n.dir()!=d?5:0);
                if(g>MAX_CELLS*15||g>=cost.getOrDefault(pos,Integer.MAX_VALUE))continue;
                cost.put(pos,g);previous.put(pos,n.pos());q.add(new Node(pos,g,g+h(pos,goal)*4,d));
            }
        }
        return List.of();
    }
    private static boolean inside(BlockPos p,BlockPos a,BlockPos b){
        return p.getX()>=Math.min(a.getX(),b.getX())&&p.getX()<=Math.max(a.getX(),b.getX())&&p.getY()>=Math.min(a.getY(),b.getY())&&p.getY()<=Math.max(a.getY(),b.getY())&&p.getZ()>=Math.min(a.getZ(),b.getZ())&&p.getZ()<=Math.max(a.getZ(),b.getZ());
    }
    private static List<BlockPos> through(MachineEntity core,CoreLogistics.Line line,BlockPos start,BlockPos goal,Set<BlockPos> planned){
        if(line.waypoints.isEmpty())return find(core,line,start,goal,planned);
        var stops=new ArrayList<>(line.waypoints);stops.add(goal);var result=new ArrayList<BlockPos>();result.add(start);
        for(var stop:stops){var leg=find(core,line,result.getLast(),stop,planned);if(leg.isEmpty()||result.size()+leg.size()-1>MAX_CELLS)return List.of();result.addAll(leg.subList(1,leg.size()));}
        return List.copyOf(result);
    }
    static List<BlockPos> find(MachineEntity core,CoreLogistics.Line line){return through(core,line,line.from.approach(),line.to.approach(),Set.of());}
    private static Direction direction(BlockPos a,BlockPos b){return Direction.fromDelta(b.getX()-a.getX(),b.getY()-a.getY(),b.getZ()-a.getZ());}
    private static void arm(Map<BlockPos,Integer> masks,BlockPos p,Direction d){if(d!=null)masks.merge(p,1<<d.get3DDataValue(),(a,b)->a|b);}
    private static void addPath(Map<BlockPos,Integer> masks,List<BlockPos> cells,CoreLogistics.Endpoint a,CoreLogistics.Endpoint b){
        if(cells.isEmpty())return;
        for(int i=0;i<cells.size();i++){
            BlockPos p=cells.get(i);
            arm(masks,p,i==0?a.face().getOpposite():direction(p,cells.get(i-1)));
            arm(masks,p,i==cells.size()-1?b.face().getOpposite():direction(p,cells.get(i+1)));
        }
    }
    static Map<BlockPos,Integer> legacyMasks(CoreLogistics.Line line){
        Map<BlockPos,Integer> masks=new LinkedHashMap<>();addPath(masks,line.tubeCells,line.from,line.to);return masks;
    }
    private static Map<BlockPos,Integer> plan(MachineEntity core,CoreLogistics.Line line){
        if(line.inputs.isEmpty()||line.outputs.isEmpty())return Map.of();
        // A connected backbone: first input -> each output, then every additional input -> first output.
        // Existing same-core channels are inexpensive path candidates; a program owns its own paths.
        var masks=new LinkedHashMap<BlockPos,Integer>();
        var root=line.inputs.getFirst();var first=line.outputs.getFirst();
        for(var out:line.outputs){var path=through(core,line,root.approach(),out.approach(),masks.keySet());if(path.isEmpty())return Map.of();addPath(masks,path,root,out);if(masks.size()>MAX_CELLS)return Map.of();}
        for(int i=1;i<line.inputs.size();i++){var in=line.inputs.get(i);var path=through(core,line,in.approach(),first.approach(),masks.keySet());if(path.isEmpty())return Map.of();addPath(masks,path,in,first);if(masks.size()>MAX_CELLS)return Map.of();}
        return masks;
    }
    static boolean valid(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeStage!=READY||line.tubeCells.isEmpty()||!UtilityTransport.endpoints(core,line))return false;
        for(BlockPos p:line.tubeCells)if(!own(core,line,p))return false;
        return true;
    }
    static boolean canAdvance(MachineEntity core,CoreLogistics.Line line,Vec3 a,Vec3 b){return own(core,line,BlockPos.containing(a))&&own(core,line,BlockPos.containing(b));}
    static List<Vec3> centers(List<BlockPos> cells){return cells.stream().map(Vec3::atCenterOf).toList();}
    /** Server path within this program's own channel masks. Never traverse unrelated shared arms. */
    static List<Vec3> route(CoreLogistics.Line line){
        var result=new ArrayList<Vec3>();var stops=new ArrayList<>(line.waypoints);stops.add(line.to.approach());BlockPos start=line.from.approach();
        result.add(Vec3.atCenterOf(start));
        for(var stop:stops){var leg=routeBetween(line,start,stop);if(leg.isEmpty())return List.of();result.addAll(leg.subList(1,leg.size()));start=stop;}
        return List.copyOf(result);
    }
    private static List<Vec3> routeBetween(CoreLogistics.Line line,BlockPos start,BlockPos goal){var masks=line.tubeMasks;
        if(!masks.containsKey(start)||!masks.containsKey(goal))return List.of();
        var q=new ArrayDeque<BlockPos>();var prev=new HashMap<BlockPos,BlockPos>();q.add(start);prev.put(start,start);
        while(!q.isEmpty()){
            BlockPos p=q.removeFirst();if(p.equals(goal)){
                var result=new ArrayList<BlockPos>();for(BlockPos at=goal;;at=prev.get(at)){result.add(at);if(at.equals(start))break;}Collections.reverse(result);return centers(result);
            }
            int mask=masks.getOrDefault(p,0);
            for(Direction d:Direction.values())if((mask&(1<<d.get3DDataValue()))!=0){
                BlockPos next=p.relative(d);if(!prev.containsKey(next)&&(masks.getOrDefault(next,0)&(1<<d.getOpposite().get3DDataValue()))!=0){prev.put(next,p);q.add(next);}
            }
        }
        return List.of();
    }
    private static void release(MachineEntity core,CoreLogistics.Line line,BlockPos pos){var t=segment(core,pos);if(t!=null)t.release(core.getBlockPos(),line.tubeToken);}
    private static boolean fund(MachineEntity core,CoreLogistics.Line line,int cost){
        if(cost<=0)return true;
        if(core.creativeCore()){line.tubePaid+=cost;return true;}
        var ports=CoreLogistics.ports(core,true);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(line.from.pos())));
        for(var port:ports)if(port.simulateNanites(cost)>=cost){
            int n=port.withdrawNanites(cost);
            if(n!=cost){if(n>0)port.returnNanites(n,false);continue;}
            line.tubePaid+=n;line.tubePort=port.getBlockPos();core.setChanged();return true;
        }
        CoreLogistics.error(core,line,"Need "+cost+" nanites at a connected port");return false;
    }
    static boolean ensure(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeStage!=READY)return false;
        if(valid(core,line)){line.connection=route(line);return true;}
        if(!UtilityTransport.endpoints(core,line)){line.status="Tube endpoint unavailable";return false;}
        var masks=plan(core,line);if(masks.isEmpty()){line.status=line.waypoints.isEmpty()?"No clear conduit path (or network too large)":"Manual path blocked; edit waypoints";return false;}
        var cells=List.copyOf(masks.keySet());
        int additional=Math.max(0,cost(cells.size())+PUMP_COST*(int)line.inputs.stream().filter(CoreLogistics.Endpoint::pump).count()-line.tubePaid);
        line.materialStops=List.of();line.materialStopIndex=0;
        int materialAdditional=Math.max(0,materialCost(ConduitType.of(line.filter),Math.max(0,cells.size()-line.legacyCells))-line.materialPaid);
        if(!core.creativeCore()){
            String id=material(ConduitType.of(line.filter));
            int available=MachineEntity.availableMaterial(CoreLogistics.materialPorts(core),id,materialAdditional);
            if(available<materialAdditional){CoreLogistics.error(core,line,"Missing "+(materialAdditional-available)+" "+(id.endsWith("steel_ingot")?"steel":"copper")+" nanomaterial (need "+materialAdditional+")");return false;}
            if(additional>0&&CoreLogistics.ports(core,true).stream().noneMatch(port->port.simulateNanites(additional)>=additional)){CoreLogistics.error(core,line,"Need "+additional+" nanites at a connected port");return false;}
        }
        if(!fundMaterial(core,line,materialAdditional))return false;
        if(!fund(core,line,additional)){line.materialPaid-=materialAdditional;line.materialStops=List.of();line.materialStopIndex=0;refundMaterial(core,material(ConduitType.of(line.filter)),materialAdditional);core.setChanged();return false;}
        var level=core.machineLevel();var old=line.tubeCells;Set<BlockPos> next=new HashSet<>(cells);line.tubeCells=cells;line.tubeMasks=Map.copyOf(masks);
        for(BlockPos p:old)if(!next.contains(p))release(core,line,p);
        line.connection=List.of();line.tubeStage=OUTBOUND;line.tubeIndex=0;line.tubeStep=0;
        clearFlight(line);line.tubeEffectPosition=null;line.status="Dispatching tube construction swarm";
        core.setChanged();return false;
    }
    private static void clearFlight(CoreLogistics.Line l){l.tubeFlight=List.of();l.tubeFlightDistance=l.tubeFlightLength=0;}
    private static BlockPos home(MachineEntity core,CoreLogistics.Line l,boolean outbound){
        if(l.tubePort!=null&&(CoreLogistics.portAt(core,l.tubePort)!=null||core.creativeCore()))return l.tubePort;
        var ports=CoreLogistics.ports(core,outbound);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(l.to.pos())));
        if(!ports.isEmpty()){l.tubePort=ports.getFirst().getBlockPos();return l.tubePort;}
        if(core.creativeCore()||!outbound)for(Direction d:Direction.values()){
            BlockPos candidate=core.getBlockPos().relative(d);if(core.machineLevel().hasChunkAt(candidate)&&ConstructionSpace.open(core.machineLevel().getBlockState(candidate)))return candidate;
        }
        return null;
    }
    private static List<Vec3> flight(MachineEntity core,CoreLogistics.Line l,boolean outbound){
        BlockPos home=l.tubeStage==RETURN_MATERIAL?l.materialReturnPort:home(core,l,outbound);if(home==null||l.tubeCells.isEmpty())return List.of();
        BlockPos output=l.tubeCells.getLast();
        BlockPos start=l.tubeEffectPosition==null?(outbound?home:output):BlockPos.containing(l.tubeEffectPosition);
        BlockPos goal=outbound?(l.materialStopIndex<l.materialStops.size()?l.materialStops.get(l.materialStopIndex):output):home;
        var path=TransportPath.find(core,start,goal);if(!path.isEmpty())return path;
        // Existing tube cells, including a retained output segment during rerouting, may block a
        // courier-sized cloud. Try an adjacent air cell rather than teleporting through a wall.
        for(Direction d:Direction.values()){
            BlockPos alt=outbound?goal.relative(d):start.relative(d);
            path=outbound?TransportPath.find(core,start,alt):TransportPath.find(core,alt,goal);
            if(!path.isEmpty())return path;
        }
        return List.of();
    }
    private static boolean fly(MachineEntity core,CoreLogistics.Line l,int clock,boolean outbound){
        if(l.tubeFlight.isEmpty()){
            if(clock%10!=0&&l.tubeStep!=0)return false;
            l.tubeStep=1;
            l.tubeFlight=flight(core,l,outbound);l.tubeFlightDistance=0;l.tubeFlightLength=TransportPath.length(l.tubeFlight);
            if(l.tubeFlight.isEmpty()){l.status=outbound?"Waiting for tube construction path":"Waiting for return path";return false;}
            l.tubeEffectPosition=l.tubeFlight.getFirst();
        }
        double next=Math.min(l.tubeFlightLength,l.tubeFlightDistance+l.step());Vec3 pos=TransportPath.point(l.tubeFlight,next);
        if(!TransportPath.clear(core,l.tubeEffectPosition,pos)){clearFlight(l);return false;}
        l.tubeEffectPosition=pos;l.tubeFlightDistance=next;
        if(clock%10==0)core.setChanged();
        return next>=l.tubeFlightLength;
    }
    private static boolean planMaterialReturn(MachineEntity core,CoreLogistics.Line l){
        if(core.creativeCore()||l.materialPaid<=0||portableRoom(core,material(ConduitType.of(l.filter)),l.materialPaid)>=l.materialPaid)return false;
        String id=material(ConduitType.of(l.filter));var ports=CoreLogistics.materialPorts(core);
        Vec3 at=l.tubeEffectPosition!=null?l.tubeEffectPosition:l.tubeCells.isEmpty()?Vec3.atCenterOf(core.getBlockPos()):Vec3.atCenterOf(l.tubeCells.getLast());
        ports.sort(Comparator.<MachineEntity>comparingInt(p->p.hasTypedRecoveryRoom(id)?0:1).thenComparingInt(p->l.materialStops.contains(p.getBlockPos())?0:1).thenComparingDouble(p->p.getBlockPos().distSqr(BlockPos.containing(at))));
        int tested=0;for(var port:ports){
            if(tested++>=64)break;
            if(port.insertMaterial(id,l.materialPaid,true)<=0)continue;
            l.materialReturnPort=port.getBlockPos();l.tubeStage=RETURN_MATERIAL;clearFlight(l);
            var path=flight(core,l,false);if(path.isEmpty())continue;
            l.tubeFlight=path;l.tubeFlightLength=TransportPath.length(path);l.tubeFlightDistance=0;l.tubeEffectPosition=path.getFirst();
            l.tubeStep=1;l.status="Returning reclaimed material";core.setChanged();return true;
        }
        l.materialReturnPort=null;return false;
    }
    private static void returnHome(MachineEntity core,CoreLogistics.Line l){
        l.tubeStage=RETURNING;l.tubeStep=0;l.materialReturnPort=null;clearFlight(l);
        l.status=l.materialPaid>0?"Returning salvage to core":"Returning reclaimed nanites";core.setChanged();
    }
    private static boolean place(MachineEntity core,CoreLogistics.Line l,int index){
        BlockPos pos=l.tubeCells.get(index);if(!open(core,l,pos))return false;
        int mask=l.tubeMasks.getOrDefault(pos,0);if(mask==0)return false;
        var level=core.machineLevel();
        if(!(level.getBlockEntity(pos) instanceof TubeSegmentEntity)){
            var water=level.getFluidState(pos);
            level.setBlock(pos,Industry.TUBE.get().connectedMask(mask,ConduitType.of(l.filter),false).setValue(TubeSegmentBlock.WATERLOGGED,water.isSource()&&water.getType()==net.minecraft.world.level.material.Fluids.WATER),Block.UPDATE_ALL);
        }
        int intake=0;for(var p:l.inputs)if(p.pump()&&p.approach().equals(pos))intake|=1<<p.face().getOpposite().get3DDataValue();
        if(level.getBlockEntity(pos) instanceof TubeSegmentEntity segment)return segment.assign(core.getBlockPos(),l.tubeToken,mask,ConduitType.of(l.filter),l.isolated,intake,core.creativeCore()||l.bundling);
        return false;
    }
    static void beginReclaim(MachineEntity core,CoreLogistics.Line l){
        if(l.tubeStage==RECLAIMING||l.tubeStage==RETURNING||l.tubeStage==RETURN_MATERIAL)return;
        if(!canReclaim(core,l))return;
        l.tubeStage=RECLAIMING;l.tubeIndex=0;l.tubeStep=0;l.connection=List.of();clearFlight(l);
        l.status="Reclaiming tube";core.setChanged();
    }
    /** Every paid cell is placed/reclaimed over time. The investment remains escrowed until the swarm returns. */
    static boolean tick(MachineEntity core,CoreLogistics.Line l,int clock){
        if(l.tubeStage==READY)return false;
        if(l.tubeStage==OUTBOUND){
            if(fly(core,l,clock,true)){
                clearFlight(l);l.tubeStep=0;
                if(l.materialStopIndex<l.materialStops.size()){
                    l.materialStopIndex++;l.status=l.materialStopIndex<l.materialStops.size()?"Collecting construction material":"Delivering construction material";
                }else{l.tubeStage=FORMING;l.tubeIndex=0;l.status="Forming tube from output";}
                core.setChanged();
            }
            return true;
        }
        if(l.tubeStage==FORMING){
            if(++l.tubeStep<STEP_TICKS)return true;l.tubeStep=0;
            int index=l.tubeCells.size()-1-l.tubeIndex;
            if(index<0||!place(core,l,index)){
                l.tubeStage=READY;l.connection=List.of();l.status="Tube construction obstructed; replanning";core.setChanged();return true;
            }
            l.tubeIndex++;l.status="Forming tube "+l.tubeIndex+"/"+l.tubeCells.size();core.setChanged();
            if(l.tubeIndex>=l.tubeCells.size()){l.tubeStage=READY;l.connection=route(l);l.tubeEffectPosition=null;l.status="Tube ready";core.setChanged();return false;}
            return true;
        }
        if(l.tubeStage==RECLAIMING){
            if(!canReclaim(core,l))return true;
            // On a partially completed pipe, skip cells that were never placed.
            while(l.tubeIndex<l.tubeCells.size()&&!own(core,l,l.tubeCells.get(l.tubeIndex))){
                if(!core.machineLevel().hasChunkAt(l.tubeCells.get(l.tubeIndex))){l.status="Waiting for tube chunk";return true;}
                l.tubeIndex++;
            }
            if(l.tubeIndex>=l.tubeCells.size()){
                if(l.tubeEffectPosition==null&&!l.tubeCells.isEmpty())l.tubeEffectPosition=Vec3.atCenterOf(l.tubeCells.getLast());
                if(!planMaterialReturn(core,l))returnHome(core,l);return true;
            }
            if(++l.tubeStep<STEP_TICKS)return true;l.tubeStep=0;
            BlockPos p=l.tubeCells.get(l.tubeIndex++);release(core,l,p);l.tubeEffectPosition=Vec3.atCenterOf(p);
            l.status="Reclaiming tube "+l.tubeIndex+"/"+l.tubeCells.size();core.setChanged();return true;
        }
        if(l.tubeStage==RETURN_MATERIAL){
            var port=CoreLogistics.portAt(core,l.materialReturnPort);String id=material(ConduitType.of(l.filter));
            if(port==null||port.insertMaterial(id,l.materialPaid,true)<=0){
                if(!planMaterialReturn(core,l))returnHome(core,l);return true;
            }
            if(l.tubeFlight.isEmpty()&&!planMaterialReturn(core,l)){returnHome(core,l);return true;}
            if(fly(core,l,clock,false)){
                var dock=CoreLogistics.portAt(core,l.materialReturnPort);int restored=dock==null?0:dock.insertMaterial(id,l.materialPaid,false);l.materialPaid-=restored;core.setChanged();
                if(!planMaterialReturn(core,l))returnHome(core,l);
            }
            return true;
        }
        if(l.tubeStage==RETURNING){
            if((l.tubeCells.isEmpty()||fly(core,l,clock,false))&&completeReclaim(core,l))return false;
            return true;
        }
        return false;
    }
    static TransportVisuals.Entry effect(CoreLogistics.Line l){
        if(l.tubeStage==READY)return null;
        List<Vec3> path=l.tubeFlight;double progress=l.tubeFlightDistance;float speed=l.step();
        if(l.tubeStage==FORMING||l.tubeStage==RECLAIMING){
            if(l.tubeCells.isEmpty())return null;
            int index=l.tubeStage==FORMING?l.tubeCells.size()-1-l.tubeIndex:l.tubeIndex;
            index=Math.clamp(index,0,l.tubeCells.size()-1);
            int next=Math.clamp(index+(l.tubeStage==FORMING?-1:1),0,l.tubeCells.size()-1);
            BlockPos a=l.tubeCells.get(index),b=l.tubeCells.get(next);path=h(a,b)<=1?List.of(Vec3.atCenterOf(a),Vec3.atCenterOf(b)):List.of(Vec3.atCenterOf(a));progress=l.tubeStep/(double)STEP_TICKS;speed=1f/STEP_TICKS;
        }else if(path.isEmpty()&&l.tubeEffectPosition!=null){path=List.of(l.tubeEffectPosition);progress=0;}
        if(path.isEmpty())return null;
        float tint=l.materialPaid<=0?0:switch(l.tubeStage){
            case OUTBOUND->l.materialStops.isEmpty()?1:(float)l.materialStopIndex/l.materialStops.size();
            case FORMING->1-(float)l.tubeIndex/Math.max(1,l.tubeCells.size());
            case RECLAIMING->(float)l.tubeIndex/Math.max(1,l.tubeCells.size());
            case RETURNING,RETURN_MATERIAL->1;default->0;
        };
        return new TransportVisuals.Entry(-100000-l.id,false,List.of(),path,(float)progress,speed,CoreLogistics.OUTBOUND,ItemStack.EMPTY,Math.min(200,l.tubePaid),List.of(material(ConduitType.of(l.filter))),Math.clamp(tint,0,1));
    }
    static void dismantle(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeCells.isEmpty()&&line.tubePaid==0&&line.materialPaid==0){line.tubeStage=READY;return;}
        var level=core.machineLevel();
        for(BlockPos p:line.tubeCells)release(core,line,p);
        line.tubeCells=List.of();line.tubeMasks=Map.of();line.connection=List.of();
        int remaining=line.tubePaid;line.tubePaid=0;int material=line.materialPaid;line.materialPaid=0;line.legacyCells=0;refundMaterial(core,material(ConduitType.of(line.filter)),material);
        if(!core.creativeCore()&&remaining>0){
            var home=CoreLogistics.portAt(core,line.tubePort);if(home!=null)remaining-=home.returnNanites(remaining,false);
            for(var port:CoreLogistics.ports(core,false)){if(remaining<=0)break;remaining-=port.returnNanites(remaining,false);}
            if(remaining>0&&level instanceof ServerLevel server){var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,remaining);Block.popResource(server,core.getBlockPos(),tank);}
        }
        line.materialStops=List.of();line.materialStopIndex=0;line.materialReturnPort=null;line.tubePort=null;line.tubeStage=READY;line.tubeIndex=line.tubeStep=0;line.tubeEffectPosition=null;clearFlight(line);core.setChanged();
    }
}


