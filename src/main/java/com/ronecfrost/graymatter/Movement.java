package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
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
    private static final double REACH=12.5, EPS=.002;
    private static final String MARKER="graymatter_temporary_flight";
    private static final Vec3 UP=new Vec3(0,1,0),DOWN=new Vec3(0,-1,0);

    /** A real corner of an exposed collision-shape face, not a floating target. */
    private record Anchor(BlockPos block,Direction face,Vec3 vertex,Vec3 sample) {
        Vec3 normal(){return Vec3.atLowerCornerOf(face.getNormal());}
        Vec3 point(){return vertex.add(normal().scale(.018));}
    }
    private static final class Foot {
        Anchor anchor,goal;
        Vec3 from,to,point;
        int age,length,retractTicks,growTicks,plantedTicks,renewals,blockedTicks,viewRetry;
        double initialExtension;
        boolean stepping(){return age<length;}
        Anchor support(){return stepping()?null:anchor;}
        double extension(){
            if(!stepping())return anchor==null?0:1;
            if(age<=retractTicks)return retractTicks==0?0:initialExtension*(1-age/(double)retractTicks);
            if(goal==null||growTicks==0)return 0;
            return Math.clamp((age-retractTicks-1)/(double)growTicks,0.,1.);
        }
        void reset(Vec3 p,Anchor a){anchor=goal=a;point=from=to=p;age=length=retractTicks=growTicks=0;initialExtension=a==null?0:1;plantedTicks=renewals=blockedTicks=viewRetry=0;}
        void begin(Vec3 p,Anchor a,int duration){
            initialExtension=extension();from=point;to=p;goal=a;age=0;plantedTicks=blockedTicks=0;renewals++;
            retractTicks=initialExtension>.001?Math.max(5,duration/2):0;
            growTicks=a==null?0:Math.max(7,retractTicks==0?9:duration-retractTicks);
            length=retractTicks+1+growTicks;anchor=null;
            if(retractTicks==0)point=to;
        }
        void tick(){
            if(!stepping()){if(anchor!=null)plantedTicks=Math.min(10000,plantedTicks+1);return;}
            age++;point=age<=retractTicks?from:to;
            if(age==length){point=to;anchor=goal;}
        }
        void retarget(Anchor a){
            // Switch only when fully dissolved, before the new limb becomes visible.
            if(a!=null&&stepping()&&age==retractTicks+1){goal=a;to=point=a.point();}
        }
    }
    private static final class Session {
        final ServerLevel level;
        final boolean originalMayfly,originalFlying;
        final Foot[] feet=new Foot[LegPose.LIMBS];
        double speed;
        int extraWanted,quietTicks,lastStep=-100;
        int scanCursor,movingTicks;
        Vec3 last,lastDirection,lastPlanarDirection,velocity=Vec3.ZERO;
        int mask=0,inputTick=-100;
        boolean initialized;
        Session(ServerPlayer p){
            for(int i=0;i<feet.length;i++)feet[i]=new Foot();
            level=p.serverLevel();originalMayfly=p.getAbilities().mayfly;originalFlying=p.getAbilities().flying;last=p.position();lastDirection=lastPlanarDirection=forward(p);
        }
    }
    private static final Map<UUID,Session> ACTIVE=new HashMap<>();
    public static void start(ServerPlayer p){
        if(ACTIVE.containsKey(p.getUUID())||!ControllerItem.hasProgram(p,ResearchProject.MOVEMENT)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator())return;
        ACTIVE.put(p.getUUID(),new Session(p));
        if(!p.getAbilities().mayfly)p.getPersistentData().putBoolean(MARKER,true);
        p.displayClientMessage(Component.literal("Nanotube movement enabled: terrain anchors"),true);
    }
    public static void input(ServerPlayer p,int mask){
        Session s=ACTIVE.get(p.getUUID());
        if(s==null||!ControllerItem.hasProgram(p,ResearchProject.MOVEMENT)||!p.isAlive()||p.isSpectator())return;
        s.mask=mask&63;s.inputTick=p.tickCount;
    }
    public static void stop(ServerPlayer p){
        Session s=ACTIVE.remove(p.getUUID());if(s==null)return;
        var a=p.getAbilities();
        if(!p.isCreative()&&!p.isSpectator()&&!s.originalMayfly){a.mayfly=false;a.flying=false;}
        else if(!p.isSpectator()){a.mayfly=s.originalMayfly||p.isCreative();a.flying=s.originalFlying&&a.mayfly;}
        p.getPersistentData().remove(MARKER);p.onUpdateAbilities();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new LegPose(p.getId(),false,new Vec3[0],new float[0]));
    }
    private static Vec3 body(ServerPlayer p){return p.position().add(0,1.05,0);}
    private static Vec3 forward(ServerPlayer p){
        double yaw=Math.toRadians(p.getYRot());return new Vec3(-Math.sin(yaw),0,Math.cos(yaw));
    }
    private static Vec3 right(Vec3 f){return new Vec3(-f.z,0,f.x);}
    private static Vec3 intent(ServerPlayer p,Session s){
        if(p.tickCount-s.inputTick>25)return Vec3.ZERO;
        int m=s.mask;
        int f=((m&1)!=0?1:0)-((m&2)!=0?1:0),r=((m&8)!=0?1:0)-((m&4)!=0?1:0);
        int y=((m&16)!=0?1:0)-((m&32)!=0?1:0);
        return forward(p).scale(f).add(right(forward(p)).scale(-r)).add(0,y,0).normalize();
    }
    // Do not force-load terrain to hunt for anchors.
    private static BlockHitResult ray(ServerPlayer p,Vec3 a,Vec3 b){
        ServerLevel l=p.serverLevel();int steps=Math.max(1,(int)Math.ceil(a.distanceTo(b)/2));
        for(int i=0;i<=steps;i++){
            BlockPos pos=BlockPos.containing(a.lerp(b,(double)i/steps));
            if(!l.hasChunkAt(pos))return null;
        }
        return l.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
    }
    private static boolean hit(BlockHitResult h){return h!=null&&h.getType()==HitResult.Type.BLOCK&&!h.isInside();}
    private static boolean within(ServerPlayer p,Vec3 v){return p.position().distanceToSqr(v)<=REACH*REACH;}
    private static boolean visible(ServerPlayer p,Anchor a){
        if(!within(p,a.vertex)||!p.serverLevel().hasChunkAt(a.block))return false;
        Vec3 n=a.normal(),outside=a.sample.add(n.scale(.075));
        BlockHitResult face=ray(p,outside,a.sample.subtract(n.scale(.055)));
        if(!hit(face)||!face.getBlockPos().equals(a.block)||face.getDirection()!=a.face)return false;
        // A corner behind another block or inside a neighboring solid is not a foothold.
        BlockHitResult path=ray(p,body(p),outside);
        return path!=null&&(path.getType()==HitResult.Type.MISS||path.getLocation().distanceToSqr(outside)<.015);
    }
    private static double coordinate(Vec3 v,Direction.Axis axis){
        return axis==Direction.Axis.X?v.x:axis==Direction.Axis.Y?v.y:v.z;
    }
    private static boolean sameCorner(AABB b,Vec3 v,Direction face){
        double x=v.x,y=v.y,z=v.z;
        if(!(Math.abs(x-b.minX)<EPS||Math.abs(x-b.maxX)<EPS)
          ||!(Math.abs(y-b.minY)<EPS||Math.abs(y-b.maxY)<EPS)
          ||!(Math.abs(z-b.minZ)<EPS||Math.abs(z-b.maxZ)<EPS))return false;
        return Math.abs(coordinate(v,face.getAxis())-(switch(face){
            case WEST->b.minX;case EAST->b.maxX;case DOWN->b.minY;case UP->b.maxY;
            case NORTH->b.minZ;case SOUTH->b.maxZ;
        }))<EPS;
    }
    private static boolean valid(ServerPlayer p,Anchor a){
        if(a==null||!within(p,a.vertex)||!p.serverLevel().hasChunkAt(a.block))return false;
        for(AABB box:p.serverLevel().getBlockState(a.block).getCollisionShape(p.serverLevel(),a.block).toAabbs())
            if(sameCorner(box.move(a.block.getX(),a.block.getY(),a.block.getZ()),a.vertex,a.face))return visible(p,a);
        return false;
    }
    /** Find the nearest exposed corner on the actual face hit (including slabs and stairs). */
    private static Anchor corner(ServerPlayer p,BlockHitResult h,Vec3 preferred,List<Anchor> occupied){return corner(p,h,preferred,occupied,null,0);}
    private static Anchor corner(ServerPlayer p,BlockHitResult h,Vec3 preferred,List<Anchor> occupied,Vec3 direction,double minAhead){
        if(!hit(h))return null;
        BlockPos pos=h.getBlockPos().immutable();Direction face=h.getDirection();Vec3 impact=h.getLocation();
        Anchor best=null;double bestScore=Double.POSITIVE_INFINITY;
        for(AABB local:p.serverLevel().getBlockState(pos).getCollisionShape(p.serverLevel(),pos).toAabbs()){
            AABB b=local.move(pos.getX(),pos.getY(),pos.getZ());
            if(!b.inflate(.003).contains(impact))continue;
            for(int ix=0;ix<2;ix++)for(int iy=0;iy<2;iy++)for(int iz=0;iz<2;iz++){
                Vec3 v=new Vec3(ix==0?b.minX:b.maxX,iy==0?b.minY:b.maxY,iz==0?b.minZ:b.maxZ);
                if(!sameCorner(b,v,face)||Math.abs(coordinate(v,face.getAxis())-coordinate(impact,face.getAxis()))>.004)continue;
                Vec3 center=b.getCenter(),normal=Vec3.atLowerCornerOf(face.getNormal());
                Vec3 inward=center.subtract(v);inward=inward.subtract(normal.scale(inward.dot(normal)));
                Vec3 sample=v.add(inward.scale(.12));Anchor a=new Anchor(pos,face,v,sample);
                if(direction!=null&&v.subtract(body(p)).dot(direction)<minAhead)continue;
                double score=v.distanceToSqr(preferred);
                boolean duplicate=false;for(Anchor used:occupied)if(used!=null&&used.vertex.distanceToSqr(v)<.01){duplicate=true;break;}
                if(duplicate)continue;
                if(score<bestScore&&visible(p,a)){best=a;bestScore=score;}
            }
        }
        return best;
    }
    // Search one region at a time; keep the user's priority ahead, behind, sides, overhead.
    private static Anchor probe(ServerPlayer p,Vec3 target,Anchor old,List<Anchor> occupied,boolean overhead){
        Vec3 origin=body(p),f=forward(p),r=right(f);
        Vec3 planar=new Vec3(target.x,origin.y,target.z);
        // First attempt to preserve the old surface orientation, especially when climbing vertically.
        List<Vec3> directions=new ArrayList<>();
        if(old!=null)directions.add(old.normal().scale(-1));
        if(overhead)directions.add(UP);
        else directions.add(DOWN);
        Vec3 outward=new Vec3(target.x-origin.x,0,target.z-origin.z).normalize();
        if(outward.lengthSqr()>.01)directions.add(outward);
        directions.add(f);directions.add(f.scale(-1));directions.add(r.scale(-1));directions.add(r);
        if(!overhead)directions.add(UP);else directions.add(DOWN);
        Anchor best=null;double bestScore=Double.POSITIVE_INFINITY;
        for(Vec3 d:directions){
            Vec3 a,b;
            if(Math.abs(d.y)>.9){
                // Vertical probes keep the preferred horizontal coordinate at any hover height.
                a=planar.add(0,d.y<0?.4:-.4,0);b=a.add(d.scale(REACH+1));
            }else{
                // Start on the player's side of the wall, at the desired climbing height.
                double y=Math.clamp(target.y,origin.y-3,origin.y+3);
                a=new Vec3(origin.x,y,origin.z);
                Vec3 lateral=new Vec3(target.x-origin.x,0,target.z-origin.z);
                lateral=lateral.subtract(d.scale(lateral.dot(d)));
                if(lateral.length()>3)lateral=lateral.normalize().scale(3);
                a=a.add(lateral);b=a.add(d.scale(REACH));
            }
            Anchor candidate=corner(p,ray(p,a,b),target,occupied);
            if(candidate==null)continue;
            // Prefer nearby real corners, but allow the full extension on ground or ceiling.
            double score=candidate.vertex.distanceToSqr(target);
            if(old!=null&&candidate.face==old.face)score-=1.5;
            for(Anchor used:occupied)if(used!=null&&used.vertex.distanceToSqr(candidate.vertex)<.0025)score+=9;
            if(score<bestScore){best=candidate;bestScore=score;}
        }
        return best;
    }
    private static Vec3 tucked(ServerPlayer p,int i){
        Vec3 f=forward(p),r=right(f);
        boolean left=i<4?i==0||i==3:(i%2==0);
        return body(p).add(r.scale(left?-.8:.8)).subtract(f.scale(.7)).add(0,i<2||i==4||i==5?.4:-.5,0);
    }
    private static List<Anchor> occupied(Session s,int exclude){
        List<Anchor> result=new ArrayList<>();
        for(int i=0;i<s.feet.length;i++)if(i!=exclude){Foot f=s.feet[i];Anchor a=f.stepping()?f.goal:f.anchor;if(a!=null)result.add(a);}
        return result;
    }
    private static int supports(ServerPlayer p,Session s,int first,int end){
        int n=0;for(int i=first;i<end;i++)if(valid(p,s.feet[i].support()))n++;return n;
    }
    private static boolean left(int i){return i<4?i==0||i==3:i%2==0;}
    // Same grouping as the renderer: upper primary/reserve limbs in front,
    // lower primary/reserve limbs behind. Six-limb mode adds one of each.
    private static boolean front(int i){return i<2||i==4||i==5;}
    private static boolean needed(Session s,int i){return i<4||s.extraWanted==4||s.extraWanted==2&&(i==4||i==7);}
    private static Vec3 stanceAxis(Session s,boolean moving){
        return moving?s.lastDirection:s.lastPlanarDirection;
    }
    private static Vec3 lateral(Session s,int i){
        return right(s.lastPlanarDirection).scale(left(i)?-1:1);
    }
    private static double projection(ServerPlayer p,Session s,int i,Anchor a,boolean moving){
        return a.vertex.subtract(body(p)).dot(stanceAxis(s,moving))*(front(i)?1:-1);
    }
    private static int lifetime(Foot f,int i,boolean moving){
        // Deterministic stagger. Timers start only after the contact is fully planted.
        return moving?24+Math.floorMod(i*7+f.renewals*11,20):80+Math.floorMod(i*17+f.renewals*23,61);
    }
    private static boolean expired(Foot f,int i,boolean moving){return f.plantedTicks>=lifetime(f,i,moving);}
    private static double viewRisk(ServerPlayer p,int i,Vec3 foot){
        return LegGeometry.obstruction(LegGeometry.points(p.position(),Math.toRadians(p.yBodyRot),i,foot),p.getEyePosition(),p.getLookAngle());
    }
    private static boolean inZone(ServerPlayer p,Session s,int i,Anchor a,boolean moving){
        if(a==null)return false;
        double along=projection(p,s,i,a,moving);
        Vec3 rel=a.vertex.subtract(body(p));
        double lateralDistance=rel.dot(lateral(s,i));
        if(!moving)return along>=1.15&&along<=5.2&&lateralDistance>=.65&&lateralDistance<=5.0;
        if(front(i)){
            double threshold=1.8+Math.clamp(s.speed*8,0.,3.2);
            return along>=threshold&&rel.length()<REACH-2;
        }
        // Rear anchors should trail modestly, not drag farther and farther away.
        return along>=.65&&along<=5.0&&rel.length()<REACH-2;
    }
    private static Anchor resting(ServerPlayer p,Session s,int i){
        Anchor a=targetAnchor(p,s,i,false,false);
        if(a!=null)return a;
        // Only a missing limb may use a general nearby support in cramped terrain.
        // Do not move an existing valid limb into the opposite half.
        Anchor old=s.feet[i].anchor;
        if(valid(p,old))return old;
        Vec3 d=stanceAxis(s,false).scale(front(i)?1:-1);
        return probe(p,body(p).add(d.scale(2.7)).add(lateral(s,i).scale(2.5)),null,occupied(s,i),false);
    }
    private static Anchor predictive(ServerPlayer p,Session s,int i,boolean growing){
        return targetAnchor(p,s,i,true,growing);
    }
    /**
     * Select corners around separate front/rear body-relative zones.
     * Forward legs anticipate travel. Rear legs remain behind the current body,
     * allowing for growth time without shifting the whole stance forward.
     */
    private static Anchor targetAnchor(ServerPlayer p,Session s,int i,boolean moving,boolean growing){
        Vec3 center=body(p),axis=stanceAxis(s,moving),side=lateral(s,i);
        boolean upper=front(i);Vec3 d=axis.scale(upper?1:-1);
        Foot f=s.feet[i];List<Anchor> used=occupied(s,i);
        double anticipation=moving?Math.clamp(s.speed*(growing?7:12),0.,4.0):0;
        double distance,spread;
        if(!moving){
            distance=upper?3.0:2.8;spread=i<4?2.45:3.5;
        }else if(upper){
            distance=4.5+anticipation+(i<2?.35:.15);spread=i<2?1.55:3.4;
        }else{
            distance=Math.max(1.35,2.8-Math.min(1.45,anticipation*.5));
            spread=i<4?2.5:3.5;
        }
        // A small, staggered variation gives timed renewals a neighboring corner
        // to consider without moving the preferred zone or sacrificing stability.
        double variation=((i+f.renewals)%3-1)*.32;
        if(!moving)spread+=variation;
        double[] passes=moving&&upper?new double[]{distance,Math.max(4.0,distance-1.5),3.5,2.0}
            :new double[]{distance,Math.max(1.4,distance-.8),1.0};
        Anchor bestFallback=null;double fallbackScore=Double.POSITIVE_INFINITY;
        for(int pass=0;pass<passes.length+2;pass++){
            double reach=pass<passes.length?passes[pass]:passes[Math.min(pass-passes.length,passes.length-1)];
            double wider=pass<passes.length?0:1.8;
            Vec3 preferred=center.add(d.scale(reach)).add(side.scale(spread+wider));
            double minAhead=Math.max(.65,reach-1.25);
            Anchor best=null;double bestScore=Double.POSITIVE_INFINITY;
            List<BlockHitResult> hits=new ArrayList<>();
            for(double lateralShift:new double[]{0,-.65,.65}){
                Vec3 column=preferred.add(side.scale(lateralShift));
                Vec3 high=column.add(0,1.0,0),low=column.add(0,-1.0,0);
                hits.add(ray(p,high,high.add(0,-REACH-1,0)));
                hits.add(ray(p,low,low.add(0,REACH+1,0)));
            }
            Vec3 outward=new Vec3(d.x,0,d.z).normalize();
            if(outward.lengthSqr()<.01)outward=d;
            Vec3[] probes={preferred,preferred.add(0,1.5,0),preferred.add(0,-1.5,0),
                preferred.add(side.scale(1.2)),preferred.add(outward.scale(3)),
                preferred.add(side.scale(3)),preferred.subtract(side.scale(3))};
            for(Vec3 endpoint:probes){
                Vec3 delta=endpoint.subtract(center);
                if(delta.lengthSqr()<.01)continue;
                hits.add(ray(p,center,center.add(delta.normalize().scale(Math.min(REACH,delta.length()+2.5)))));
            }
            for(BlockHitResult h:hits){
                Anchor a=corner(p,h,preferred,used,d,minAhead);if(a==null)continue;
                Vec3 diff=a.vertex.subtract(preferred),rel=a.vertex.subtract(center);
                double tangent=diff.subtract(a.normal().scale(diff.dot(a.normal()))).length();
                if(tangent>2.7)continue;
                if(rel.dot(side)<-.25)continue;
                double along=rel.dot(d);
                if(!upper&&along>5.2)continue;
                double risk=viewRisk(p,i,a.point());
                double cost=diff.lengthSqr()+Math.abs(along-reach)*1.6+risk*32;
                if(risk<=.045){
                    if(cost<bestScore){best=a;bestScore=cost;}
                    continue;
                }
                double fallback=cost+pass*2;
                if(fallback<fallbackScore){bestFallback=a;fallbackScore=fallback;}
                continue;
            }
            if(best!=null)return best;
        }
        return bestFallback;
    }
    private static void updateDirection(ServerPlayer p,Session s,Vec3 delta,Vec3 input){
        // Server-observed displacement is authoritative. View yaw is used only for
        // initial direction or a first movement input before displacement begins.
        if(delta.length()>5){s.velocity=Vec3.ZERO;s.speed=0;return;}
        s.velocity=s.velocity.scale(.45).add(delta.scale(.55));
        s.speed=s.speed*.65+delta.length()*.35;
        if(delta.lengthSqr()>.0009){
            Vec3 actual=delta.normalize();
            if(input.lengthSqr()>.01||Math.abs(delta.y)<.12||delta.horizontalDistanceSqr()>.0025)
                s.lastDirection=actual;
        }else if(input.lengthSqr()>.01&&s.speed<.04){
            s.lastDirection=input.normalize();
        }
        Vec3 horizontal=new Vec3(s.lastDirection.x,0,s.lastDirection.z);
        if(horizontal.lengthSqr()>.04)s.lastPlanarDirection=horizontal.normalize();
    }
    private static void gait(ServerPlayer p,Session s,Vec3 move){
        Vec3 delta=p.position().subtract(s.last);s.last=p.position();
        updateDirection(p,s,delta,move);
        if(!s.initialized||delta.length()>5){
            s.extraWanted=s.quietTicks=s.scanCursor=0;s.lastStep=-100;
            for(int i=0;i<s.feet.length;i++)s.feet[i].reset(tucked(p,i),null);
            for(int i=0;i<4;i++){
                Anchor a=move.lengthSqr()>.01?predictive(p,s,i,false):resting(p,s,i);
                if(a==null)a=resting(p,s,i);
                s.feet[i].reset(a==null?tucked(p,i):a.point(),a);
            }
            s.initialized=true;return;
        }
        boolean moving=s.speed>.075||move.lengthSqr()>.01;
        for(int i=0;i<s.feet.length;i++){
            Foot f=s.feet[i];f.tick();
            if(f.viewRetry>0)f.viewRetry--;
            if(!f.stepping()&&f.anchor!=null){
                if(viewRisk(p,i,f.anchor.point())>.22)f.blockedTicks=Math.min(100,f.blockedTicks+1);
                else f.blockedTicks=Math.max(0,f.blockedTicks-2);
            }else f.blockedTicks=0;
            if(!f.stepping()&&f.anchor!=null&&!valid(p,f.anchor))f.begin(tucked(p,i),null,12);
            if(f.stepping()&&f.goal!=null&&!valid(p,f.goal))f.begin(tucked(p,i),null,12);
            // A retracted limb can refresh its target after the body has advanced,
            // without any visible sliding or switching a partly formed limb.
            if(f.goal!=null&&f.stepping()&&f.age==f.retractTicks+1&&(!inZone(p,s,i,f.goal,moving)||viewRisk(p,i,f.goal.point())>.22)){
                Anchor a=moving?predictive(p,s,i,true):targetAnchor(p,s,i,false,true);if(a!=null)f.retarget(a);
            }
        }
        int baseSupports=supports(p,s,0,4);
        int total=supports(p,s,0,s.feet.length);
        int forwardSupports=0,rearSupports=0;
        for(int i=0;i<s.feet.length;i++){
            Anchor a=s.feet[i].support();
            if(a!=null&&valid(p,a)&&projection(p,s,i,a,moving)>.65){
                if(front(i))forwardSupports++;else rearSupports++;
            }
        }
        int wanted=0;
        if(moving){
            if(s.speed>.28||total<=1)wanted=4;
            else if(s.speed>.13||forwardSupports<1||rearSupports<1||baseSupports<3)wanted=2;
        }
        if(wanted>s.extraWanted){s.extraWanted=wanted;s.quietTicks=0;}
        else if(wanted<s.extraWanted){if(++s.quietTicks>=12){s.extraWanted=Math.max(wanted,s.extraWanted-2);s.quietTicks=0;}}
        else s.quietTicks=0;
        if(baseSupports==0&&total>0)s.extraWanted=Math.max(2,s.extraWanted);
        if(p.tickCount-s.lastStep<2)return;

        // Independent staggered transitions: prioritize unformed reserve limbs and
        // contacts that will be behind the body soon, instead of waiting for a pair.
        List<Integer> candidates=new ArrayList<>();
        for(int i=0;i<s.feet.length;i++){
            Foot f=s.feet[i];if(f.stepping())continue;
            boolean needed=needed(s,i);
            if(!needed){
                if(f.anchor!=null&&(baseSupports>0||total>1)){
                    f.begin(tucked(p,i),null,14);s.lastStep=p.tickCount;return;
                }
                continue;
            }
            if(f.anchor==null){candidates.add(i);continue;}
            if(total<=1)continue;
            if(!inZone(p,s,i,f.anchor,moving)||expired(f,i,moving)||(f.blockedTicks>=4&&f.viewRetry==0))candidates.add(i);
        }
        candidates.sort(Comparator.comparingDouble(i->{
            Foot f=s.feet[i];
            if(f.anchor==null)return -100+(i-s.scanCursor+s.feet.length)%s.feet.length;
            double projection=projection(p,s,i,f.anchor,moving);
            double urgency=(inZone(p,s,i,f.anchor,moving)?0:30+Math.max(0,-projection)*3)+(f.blockedTicks>=4&&f.viewRetry==0?60:0);
            return -urgency-f.plantedTicks/(double)lifetime(f,i,moving)+(i-s.scanCursor+s.feet.length)%s.feet.length*.001;
        }));
        int attempts=0;
        for(int i:candidates){
            if(attempts++>=3)break;
            Foot f=s.feet[i];boolean has=f.anchor!=null;
            Anchor a=moving?predictive(p,s,i,false):targetAnchor(p,s,i,false,false);
            if(a==null&&!moving&&!has)a=resting(p,s,i);
            if(has&&f.blockedTicks>=4){
                f.viewRetry=12;
                // A camera-only relocation must actually improve clearance. Keep the
                // old support when the terrain offers no better option.
                if(inZone(p,s,i,f.anchor,moving)&&a!=null&&viewRisk(p,i,a.point())+.12>=viewRisk(p,i,f.anchor.point()))a=null;
            }
            if(a==null||has&&a.vertex.distanceToSqr(f.anchor.vertex)<.04){
                // A timer is a reassessment, not a forced loss of a safe foothold.
                if(has&&expired(f,i,moving)){f.plantedTicks=0;f.renewals++;}
                continue;
            }
            if(has&&total<=1)continue;
            f.begin(a.point(),a,Math.clamp((int)Math.round(17-s.speed*3),14,17));
            s.lastStep=p.tickCount;s.scanCursor=(i+1)%s.feet.length;return;
        }
        if(!candidates.isEmpty())s.scanCursor=(s.scanCursor+1)%s.feet.length;
    }
    public static void tick(ServerTickEvent.Post e){
        for(UUID id:new ArrayList<>(ACTIVE.keySet())){
            ServerPlayer p=e.getServer().getPlayerList().getPlayer(id);
            if(p==null){ACTIVE.remove(id);continue;}
            Session s=ACTIVE.get(id);
            if(!ControllerItem.hasProgram(p,ResearchProject.MOVEMENT)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator()||p.serverLevel()!=s.level){stop(p);continue;}
            Vec3 move=intent(p,s);
            // Paid in active movement intervals; standing still with support costs nothing.
            if(move.lengthSqr()>.0001&&s.movingTicks++%20==0){
                if(!ControllerItem.spendProgramAction(p,ResearchProject.MOVEMENT)){stop(p);continue;}
                Supplies.consume(p,1);
            }
            gait(p,s,move);
            boolean supported=false;
            // Any real planted floor, wall, or ceiling corner can sustain the existing flight controls.
            for(Foot f:s.feet)if(valid(p,f.support())){supported=true;break;}
            var a=p.getAbilities();
            if(supported){
                if(!a.mayfly||!a.flying){a.mayfly=true;a.flying=true;p.onUpdateAbilities();}
                if(!s.originalMayfly&&!p.isCreative())p.getPersistentData().putBoolean(MARKER,true);
                p.fallDistance=0;
            }else{
                boolean mayfly=s.originalMayfly||p.isCreative();
                if(a.flying||a.mayfly!=mayfly){a.flying=false;a.mayfly=mayfly;p.onUpdateAbilities();}
            }
            boolean changing=false;for(Foot f:s.feet)changing|=f.stepping();
            if(changing||p.tickCount%2==0){
                Vec3[] feet=new Vec3[LegPose.LIMBS];float[] extension=new float[LegPose.LIMBS];
                for(int i=0;i<feet.length;i++){feet[i]=s.feet[i].point;extension[i]=(float)s.feet[i].extension();}
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new LegPose(p.getId(),true,feet,extension));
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

