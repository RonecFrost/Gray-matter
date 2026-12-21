package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Bounded, loaded-chunk-only route search. Direct flight first, then A* around obstacles. */
public final class TransportPath {
    public static final int MAX_POINTS=200,MAX_SEARCH=7000;
    private record Node(BlockPos pos,int g,int f){}
    static boolean open(MachineEntity core,BlockPos p){
        var l=core.machineLevel();if(l==null||!CoreLogistics.range(core,p)||!l.hasChunkAt(p)||l.isOutsideBuildHeight(p))return false;
        var s=l.getBlockState(p);
        if(s.getBlock() instanceof NanoPortBlock)return true; // thin pad leaves its central cell open
        return ConstructionSpace.open(s)||s.getFluidState().isEmpty()&&s.getCollisionShape(l,p).isEmpty();
    }
    static boolean clear(MachineEntity core,Vec3 a,Vec3 b){
        int steps=Math.max(1,(int)Math.ceil(a.distanceTo(b)*4));
        for(int i=0;i<=steps;i++){Vec3 p=a.lerp(b,i/(double)steps);
            // Reserve enough space for the cloud/tube, including diagonal corners.
            BlockPos min=BlockPos.containing(p.add(-.20,-.20,-.20)),max=BlockPos.containing(p.add(.20,.20,.20));
            for(int x=min.getX();x<=max.getX();x++)for(int y=min.getY();y<=max.getY();y++)for(int z=min.getZ();z<=max.getZ();z++)
                if(!open(core,new BlockPos(x,y,z)))return false;
        }
        return true;
    }
    static boolean valid(MachineEntity core,List<Vec3> path){
        if(path.isEmpty())return false;
        for(int i=1;i<path.size();i++)if(!clear(core,path.get(i-1),path.get(i)))return false;
        return open(core,BlockPos.containing(path.getFirst()));
    }
    private static int h(BlockPos p,BlockPos goal){return Math.abs(p.getX()-goal.getX())+Math.abs(p.getY()-goal.getY())+Math.abs(p.getZ()-goal.getZ());}
    static List<Vec3> find(MachineEntity core,BlockPos start,BlockPos goal){
        if(!open(core,start)||!open(core,goal))return List.of();
        Vec3 a=Vec3.atCenterOf(start),b=Vec3.atCenterOf(goal);
        if(clear(core,a,b))return List.of(a,b);
        var q=new PriorityQueue<Node>(Comparator.comparingInt(Node::f).thenComparingInt(n->-n.g));
        Map<BlockPos,Integer> cost=new HashMap<>();Map<BlockPos,BlockPos> prev=new HashMap<>();
        q.add(new Node(start,0,h(start,goal)));cost.put(start,0);int searched=0;
        while(!q.isEmpty()&&searched++<MAX_SEARCH){
            Node n=q.poll();if(n.g!=cost.getOrDefault(n.pos,Integer.MAX_VALUE))continue;
            if(n.pos.equals(goal)){
                List<Vec3> raw=new ArrayList<>();BlockPos p=goal;
                while(p!=null&&raw.size()<256){raw.add(Vec3.atCenterOf(p));if(p.equals(start))break;p=prev.get(p);}
                if(raw.size()==256)return List.of();Collections.reverse(raw);
                List<Vec3> result=new ArrayList<>();result.add(raw.getFirst());int i=0;
                // Simplify clear runs; couriers beeline through empty space rather than zigzag.
                while(i<raw.size()-1&&result.size()<MAX_POINTS){
                    int j=Math.min(raw.size()-1,i+32);while(j>i+1&&!clear(core,raw.get(i),raw.get(j)))j--;
                    if(!clear(core,raw.get(i),raw.get(j)))return List.of();result.add(raw.get(j));i=j;
                }
                return i==raw.size()-1?List.copyOf(result):List.of();
            }
            for(Direction dir:Direction.values()){
                BlockPos p=n.pos.relative(dir);int g=n.g+1;
                if(g>192||g>=cost.getOrDefault(p,Integer.MAX_VALUE)||!open(core,p))continue;
                cost.put(p,g);prev.put(p,n.pos);q.add(new Node(p,g,g+h(p,goal)));
            }
        }
        return List.of();
    }
    static List<Vec3> leg(MachineEntity core,Vec3 start,BlockPos goal){
        if(start==null)return List.of();Vec3 end=Vec3.atCenterOf(goal);
        return clear(core,start,end)?List.of(start,end):List.of();
    }
    static List<Vec3> through(MachineEntity core,Vec3 start,List<BlockPos> waypoints,BlockPos goal){
        if(start==null)return List.of();var result=new ArrayList<Vec3>();result.add(start);
        var stops=new ArrayList<>(waypoints);stops.add(goal);
        for(var stop:stops){var leg=leg(core,result.getLast(),stop);if(leg.isEmpty())return List.of();result.add(leg.getLast());}
        return List.copyOf(result);
    }
    public static double length(List<Vec3> path){double d=0;for(int i=1;i<path.size();i++)d+=path.get(i-1).distanceTo(path.get(i));return d;}
    public static Vec3 point(List<Vec3> path,double distance){
        if(path.isEmpty())return Vec3.ZERO;if(distance<=0)return path.getFirst();
        for(int i=1;i<path.size();i++){Vec3 a=path.get(i-1),b=path.get(i);double d=a.distanceTo(b);if(d>0&&distance<=d)return a.lerp(b,distance/d);distance-=d;}
        return path.getLast();
    }
}

