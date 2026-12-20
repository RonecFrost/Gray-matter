package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Permanent material-backed routes. Search uses air/owned cells only and never force-loads chunks. */
final class TubeNetwork {
    static final int COST=100, MAX_CELLS=193;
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
                BlockPos pos=n.pos().relative(d);int g=n.g()+10+(n.dir()!=null&&n.dir()!=d?2:0);
                if(g>MAX_CELLS*12||g>=cost.getOrDefault(pos,Integer.MAX_VALUE)||!open(core,line,pos))continue;
                cost.put(pos,g);previous.put(pos,n.pos());q.add(new Node(pos,g,g+h(pos,goal)*10,d));
            }
        }
        return List.of();
    }
    static boolean valid(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeCells.isEmpty()||CoreLogistics.handler(core,line.from)==null||CoreLogistics.handler(core,line.to)==null)return false;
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
        if(valid(core,line)){line.connection=centers(line.tubeCells);return true;}
        if(CoreLogistics.handler(core,line.from)==null||CoreLogistics.handler(core,line.to)==null){line.status="Tube endpoint unavailable";return false;}
        var cells=find(core,line);if(cells.isEmpty()){line.status="No clear tube path";return false;}
        int cost=Math.max(0,cells.size()*COST-line.tubePaid);if(!fund(core,line,cost))return false;
        var level=core.machineLevel();var old=line.tubeCells;Set<BlockPos> next=new HashSet<>(cells);line.tubeCells=cells;
        for(BlockPos p:old)if(!next.contains(p)&&own(core,line,p))level.removeBlock(p,false);
        for(int i=0;i<cells.size();i++){
            BlockPos pos=cells.get(i);
            Direction a=i==0?line.from.face().getOpposite():direction(pos,cells.get(i-1));
            Direction b=i==cells.size()-1?line.to.face().getOpposite():direction(pos,cells.get(i+1));
            var state=Industry.TUBE.get().connected(a,b);
            if(!level.getBlockState(pos).equals(state))level.setBlock(pos,state,Block.UPDATE_ALL);
            if(level.getBlockEntity(pos) instanceof TubeSegmentEntity segment)segment.assign(core.getBlockPos(),line.tubeToken);
        }
        line.connection=centers(cells);core.setChanged();return valid(core,line);
    }
    static void dismantle(MachineEntity core,CoreLogistics.Line line){
        if(line.tubeCells.isEmpty()&&line.tubePaid==0)return;
        var level=core.machineLevel();
        for(BlockPos p:line.tubeCells)if(own(core,line,p))level.removeBlock(p,false);
        line.tubeCells=List.of();line.connection=List.of();
        int remaining=line.tubePaid;line.tubePaid=0;
        if(!core.creativeCore()&&remaining>0){
            var home=CoreLogistics.portAt(core,line.tubePort);if(home!=null)remaining-=home.returnNanites(remaining,false);
            for(var port:CoreLogistics.ports(core,false)){if(remaining<=0)break;remaining-=port.returnNanites(remaining,false);}
            if(remaining>0&&level instanceof ServerLevel server){var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,remaining);Block.popResource(server,core.getBlockPos(),tank);}
        }
        line.tubePort=null;core.setChanged();
    }
}
