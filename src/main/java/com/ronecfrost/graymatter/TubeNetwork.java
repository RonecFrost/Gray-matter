package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Permanent material-backed routes. Search uses air/owned cells only and never force-loads chunks. */
final class TubeNetwork {
    static final int BASE_COST=200,COST=40,MAX_CELLS=193,MAX_PAID=19300;
    static final int READY=0,OUTBOUND=1,FORMING=2,RECLAIMING=3,RETURNING=4,STEP_TICKS=4;
    static int cost(int cells){return BASE_COST+COST*cells;}
    private record Node(BlockPos pos,int g,int f,Direction dir){}
    private static boolean own(MachineEntity core,CoreLogistics.Line line,BlockPos pos){
        var l=core.machineLevel();return l.hasChunkAt(pos)&&l.getBlockEntity(pos) instanceof TubeSegmentEntity segment&&segment.owns(core.getBlockPos(),line.tubeToken);
    }
    private static boolean open(MachineEntity core,CoreLogistics.Line line,BlockPos pos){
        var l=core.machineLevel();return CoreLogistics.range(core,pos)&&l.hasChunkAt(pos)&&!l.isOutsideBuildHeight(pos)&&(l.getBlockState(pos).isAir()||own(core,line,pos));
    }
    private static int h(BlockPos a,BlockPos b){return Math.abs(a.getX()-b.getX())+Math.abs(a.getY()-b.getY())+Math.abs(a.getZ()-b.getZ());}
    static List<BlockPos> find(MachineEntity core,CoreLogistics.Line line){
        BlockPos start=line.from.approach(),goal=line.to.approach();
        if(!open(core,line,start)||!open(core,line,goal))return List.of();
        var q=new PriorityQueue<Node>(Comparator.comparingInt(Node::f).thenComparingInt(n->-n.g()));
        Map<BlockPos,Integer> cost=new HashMap<>();Map<BlockPos,BlockPos> previous=new HashMap<>();
        q.add(new Node(start,0,h(start,goal)*10,null));cost.put(start,0);int searched=0;
        while(!q.isEmpty()&&searched++<10000){
            Node n=q.poll();if(n.g()!=cost.getOrDefault(n.pos(),Integer.MAX_VALUE))continue;
            if(n.pos().equals(goal)){
                List<BlockPos> cells=new ArrayList<>();BlockPos pos=goal;
                while(pos!=null&&cells.size()<=MAX_CELLS){cells.add(pos);if(pos.equals(start))break;pos=previous.get(pos);}
                if(cells.size()>MAX_CELLS||!cells.getLast().equals(start))return List.of();Collections.reverse(cells);return List.copyOf(cells);
            }
            for(Direction d:Direction.values()){
                BlockPos pos=n.pos().relative(d);int g=n.g()+10+(n.dir()!=null&&n.dir()!=d?8:0);
                if(g>MAX_CELLS*18||g>=cost.getOrDefault(pos,Integer.MAX_VALUE)||!open(core,line,pos))continue;
                cost.put(pos,g);previous.put(pos,n.pos());q.add(new Node(pos,g,g+h(pos,goal)*10,d));
            }
        }
        return List.of();
    }
    static boolean valid(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeStage!=READY||line.tubeCells.isEmpty()||CoreLogistics.handler(core,line.from)==null||CoreLogistics.handler(core,line.to)==null)return false;
        for(BlockPos p:line.tubeCells)if(!own(core,line,p))return false;
        return true;
    }
    static boolean canAdvance(MachineEntity core,CoreLogistics.Line line,Vec3 a,Vec3 b){return own(core,line,BlockPos.containing(a))&&own(core,line,BlockPos.containing(b));}
    static List<Vec3> centers(List<BlockPos> cells){return cells.stream().map(Vec3::atCenterOf).toList();}
    private static Direction direction(BlockPos a,BlockPos b){return Direction.fromDelta(b.getX()-a.getX(),b.getY()-a.getY(),b.getZ()-a.getZ());}
    private static boolean fund(MachineEntity core,CoreLogistics.Line line,int cost){
        if(cost<=0)return true;
        if(core.creativeCore()){line.tubePaid+=cost;return true;}
        var ports=CoreLogistics.ports(core,true);ports.sort(Comparator.comparingDouble(p->p.getBlockPos().distSqr(line.from.pos())));
        for(var port:ports)if(port.simulateNanites(cost)>=cost){
            int n=port.withdrawNanites(cost);
            if(n!=cost){if(n>0)port.returnNanites(n,false);continue;}
            line.tubePaid+=n;line.tubePort=port.getBlockPos();core.setChanged();return true;
        }
        line.status="Tube needs "+cost+" nanites at a connected port";return false;
    }
    static boolean ensure(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeStage!=READY)return false;
        if(valid(core,line)){line.connection=centers(line.tubeCells);return true;}
        if(CoreLogistics.handler(core,line.from)==null||CoreLogistics.handler(core,line.to)==null){line.status="Tube endpoint unavailable";return false;}
        var cells=find(core,line);if(cells.isEmpty()){line.status="No clear tube path";return false;}
        int additional=Math.max(0,cost(cells.size())-line.tubePaid);if(!fund(core,line,additional))return false;
        var level=core.machineLevel();var old=line.tubeCells;Set<BlockPos> next=new HashSet<>(cells);line.tubeCells=cells;
        for(BlockPos p:old)if(!next.contains(p)&&own(core,line,p))level.removeBlock(p,false);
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
            BlockPos candidate=core.getBlockPos().relative(d);if(core.machineLevel().hasChunkAt(candidate)&&core.machineLevel().getBlockState(candidate).isAir())return candidate;
        }
        return null;
    }
    private static List<Vec3> flight(MachineEntity core,CoreLogistics.Line l,boolean outbound){
        BlockPos home=home(core,l,outbound);if(home==null||l.tubeCells.isEmpty())return List.of();
        BlockPos output=l.tubeCells.getLast();
        BlockPos start=l.tubeEffectPosition==null?(outbound?home:output):BlockPos.containing(l.tubeEffectPosition);
        BlockPos goal=outbound?output:home;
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
    private static boolean place(MachineEntity core,CoreLogistics.Line l,int index){
        var cells=l.tubeCells;BlockPos pos=cells.get(index);if(!open(core,l,pos))return false;
        Direction a=index==0?l.from.face().getOpposite():direction(pos,cells.get(index-1));
        Direction b=index==cells.size()-1?l.to.face().getOpposite():direction(pos,cells.get(index+1));
        var level=core.machineLevel();var state=Industry.TUBE.get().connected(a,b);
        if(!level.getBlockState(pos).equals(state))level.setBlock(pos,state,Block.UPDATE_ALL);
        if(level.getBlockEntity(pos) instanceof TubeSegmentEntity segment){segment.assign(core.getBlockPos(),l.tubeToken);return true;}
        return false;
    }
    static void beginReclaim(MachineEntity core,CoreLogistics.Line l){
        if(l.tubeStage==RECLAIMING||l.tubeStage==RETURNING)return;
        l.tubeStage=RECLAIMING;l.tubeIndex=0;l.tubeStep=0;l.connection=List.of();clearFlight(l);
        l.status="Reclaiming tube";core.setChanged();
    }
    /** Every paid cell is placed/reclaimed over time. The investment remains escrowed until the swarm returns. */
    static boolean tick(MachineEntity core,CoreLogistics.Line l,int clock){
        if(l.tubeStage==READY)return false;
        if(l.tubeStage==OUTBOUND){
            if(fly(core,l,clock,true)){clearFlight(l);l.tubeStage=FORMING;l.tubeIndex=l.tubeStep=0;l.status="Forming tube from output";core.setChanged();}
            return true;
        }
        if(l.tubeStage==FORMING){
            if(++l.tubeStep<STEP_TICKS)return true;l.tubeStep=0;
            int index=l.tubeCells.size()-1-l.tubeIndex;
            if(index<0||!place(core,l,index)){
                l.tubeStage=READY;l.connection=List.of();l.status="Tube construction obstructed; replanning";core.setChanged();return true;
            }
            l.tubeIndex++;l.status="Forming tube "+l.tubeIndex+"/"+l.tubeCells.size();core.setChanged();
            if(l.tubeIndex>=l.tubeCells.size()){l.tubeStage=READY;l.connection=centers(l.tubeCells);l.tubeEffectPosition=null;l.status="Tube ready";core.setChanged();return false;}
            return true;
        }
        if(l.tubeStage==RECLAIMING){
            // On a partially completed pipe, skip cells that were never placed.
            while(l.tubeIndex<l.tubeCells.size()&&!own(core,l,l.tubeCells.get(l.tubeIndex))){
                if(!core.machineLevel().hasChunkAt(l.tubeCells.get(l.tubeIndex))){l.status="Waiting for tube chunk";return true;}
                l.tubeIndex++;
            }
            if(l.tubeIndex>=l.tubeCells.size()){
                l.tubeStage=RETURNING;l.tubeStep=0;clearFlight(l);l.tubeEffectPosition=l.tubeCells.isEmpty()?null:Vec3.atCenterOf(l.tubeCells.getLast());l.status="Returning reclaimed nanites";core.setChanged();return true;
            }
            if(++l.tubeStep<STEP_TICKS)return true;l.tubeStep=0;
            BlockPos p=l.tubeCells.get(l.tubeIndex++);if(own(core,l,p))core.machineLevel().removeBlock(p,false);
            l.status="Reclaiming tube "+l.tubeIndex+"/"+l.tubeCells.size();core.setChanged();return true;
        }
        if(l.tubeStage==RETURNING){
            if(l.tubeCells.isEmpty()||fly(core,l,clock,false)){dismantle(core,l);l.status="Nanites recovered";return false;}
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
            path=List.of(Vec3.atCenterOf(l.tubeCells.get(index)),Vec3.atCenterOf(l.tubeCells.get(next)));progress=l.tubeStep/(double)STEP_TICKS;speed=1f/STEP_TICKS;
        }else if(path.isEmpty()&&l.tubeEffectPosition!=null){path=List.of(l.tubeEffectPosition);progress=0;}
        if(path.isEmpty())return null;
        return new TransportVisuals.Entry(-100000-l.id,false,List.of(),path,(float)progress,speed,CoreLogistics.OUTBOUND,ItemStack.EMPTY,Math.min(200,l.tubePaid));
    }
    static void dismantle(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeCells.isEmpty()&&line.tubePaid==0){line.tubeStage=READY;return;}
        var level=core.machineLevel();
        for(BlockPos p:line.tubeCells)if(own(core,line,p))level.removeBlock(p,false);
        line.tubeCells=List.of();line.connection=List.of();
        int remaining=line.tubePaid;line.tubePaid=0;
        if(!core.creativeCore()&&remaining>0){
            var home=CoreLogistics.portAt(core,line.tubePort);if(home!=null)remaining-=home.returnNanites(remaining,false);
            for(var port:CoreLogistics.ports(core,false)){if(remaining<=0)break;remaining-=port.returnNanites(remaining,false);}
            if(remaining>0&&level instanceof ServerLevel server){var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,remaining);Block.popResource(server,core.getBlockPos(),tank);}
        }
        line.tubePort=null;line.tubeStage=READY;line.tubeIndex=line.tubeStep=0;line.tubeEffectPosition=null;clearFlight(line);core.setChanged();
    }
}

