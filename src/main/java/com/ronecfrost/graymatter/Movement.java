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
        int age,length,retractTicks,growTicks;
        double initialExtension;
        boolean stepping(){return age<length;}
        Anchor support(){return stepping()?null:anchor;}
        double extension(){
            if(!stepping())return anchor==null?0:1;
            if(age<=retractTicks)return retractTicks==0?0:initialExtension*(1-age/(double)retractTicks);
            if(goal==null||growTicks==0)return 0;
            return Math.clamp((age-retractTicks-1)/(double)growTicks,0.,1.);
        }
        void reset(Vec3 p,Anchor a){anchor=goal=a;point=from=to=p;age=length=retractTicks=growTicks=0;initialExtension=a==null?0:1;}
        void begin(Vec3 p,Anchor a,int duration){
            initialExtension=extension();from=point;to=p;goal=a;age=0;
            retractTicks=initialExtension>.001?Math.max(5,duration/2):0;
            growTicks=a==null?0:Math.max(7,retractTicks==0?9:duration-retractTicks);
            length=retractTicks+1+growTicks;anchor=null;
            if(retractTicks==0)point=to;
        }
        void tick(){
            if(!stepping())return;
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
        int scanCursor;
        Vec3 last,lastDirection,velocity=Vec3.ZERO;
        int mask=0,inputTick=-100;
        boolean initialized;
        Session(ServerPlayer p){
            for(int i=0;i<feet.length;i++)feet[i]=new Foot();
            level=p.serverLevel();originalMayfly=p.getAbilities().mayfly;originalFlying=p.getAbilities().flying;last=p.position();lastDirection=forward(p);
        }
    }
    private static final Map<UUID,Session> ACTIVE=new HashMap<>();
    public static void start(ServerPlayer p){
        if(ACTIVE.containsKey(p.getUUID())||!Supplies.hasController(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator())return;
        ACTIVE.put(p.getUUID(),new Session(p));
        if(!p.getAbilities().mayfly)p.getPersistentData().putBoolean(MARKER,true);
        p.displayClientMessage(Component.literal("Nanotube movement enabled: terrain anchors"),true);
    }
    public static void input(ServerPlayer p,int mask){
        Session s=ACTIVE.get(p.getUUID());
        if(s==null||!Supplies.hasController(p)||!p.isAlive()||p.isSpectator())return;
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
    private static Vec3 lateral(Session s,ServerPlayer p,int i){
        Vec3 horizontal=new Vec3(s.lastDirection.x,0,s.lastDirection.z).normalize();
        if(horizontal.lengthSqr()<.01)horizontal=forward(p);
        return right(horizontal).scale(left(i)?-1:1);
    }
    private static Anchor resting(ServerPlayer p,Session s,int i){
        Anchor old=s.feet[i].anchor;
        if(valid(p,old))return old;
        Vec3 center=body(p),d=s.lastDirection;
        Vec3 stance=center.add(lateral(s,p,i).scale(2.0)).add(d.scale(i<2?4.5:-1.6));
        Anchor a=probe(p,stance,null,occupied(s,i),d.y>.5&&i<2);
        return a;
    }
    /**
     * New contacts are sampled around the predicted player, never oldFoot + movement.
     * Reject behind-body hits at the corner-selection stage, so a nearer rear corner
     * cannot win over an otherwise valid forward corner on the same face.
     */
    private static Anchor predictive(ServerPlayer p,Session s,int i,boolean growing){
        Vec3 center=body(p),d=s.lastDirection,side=lateral(s,p,i);
        List<Anchor> used=occupied(s,i);
        // 4–5 blocks in front of the predicted body at contact time.
        // Limit prediction so near terrain remains within the original reach envelope.
        double anticipation=Math.clamp(s.speed*(growing?7:12),0.,4.0);
        double lead=4.5+anticipation;
        double spread=i<2?1.55:i<4?2.65:i<6?3.4:1.0;
        double offset=i<2?.35:i<4?-.45:i<6?-.1:.7;
        Vec3 target=center.add(d.scale(lead+offset)).add(side.scale(spread));
        // Search the projected footprint and progressively shorter forward offsets.
        // The shorter passes are for walls, cliffs, ceilings and cramped spaces.
        for(double distance:new double[]{lead+offset,Math.max(4.0,lead-1.5),3.5,2.0}){
            Vec3 preferred=center.add(d.scale(distance)).add(side.scale(spread));
            double minAhead=Math.max(.8,distance-1.25);
            Anchor best=null;double bestScore=Double.POSITIVE_INFINITY;
            List<BlockHitResult> hits=new ArrayList<>();
            // Probe directly above/below the future foot column, not beneath the player.
            for(double lateralShift:new double[]{0,-.65,.65}){
                Vec3 column=preferred.add(side.scale(lateralShift));
                // Start from a height near the predicted body (not at the player's current height
                // when ascending), then search toward both terrain surfaces.
                Vec3 high=column.add(0,1.0,0),low=column.add(0,-1.0,0);
                hits.add(ray(p,high,high.add(0,-REACH-1,0)));
                hits.add(ray(p,low,low.add(0,REACH+1,0)));
            }
            // Wall and ceiling approaches: trace from the real body into the forward region.
            // Unlike the old probe, there is no three-block cap on the forward coordinate.
            Vec3 outward=new Vec3(d.x,0,d.z).normalize();
            if(outward.lengthSqr()<.01)outward=forward(p);
            Vec3[] probes={preferred,preferred.add(0,1.5,0),preferred.add(0,-1.5,0),
                preferred.add(side.scale(1.2)),preferred.add(outward.scale(3)),
                preferred.add(side.scale(3)),preferred.subtract(side.scale(3))};
            for(Vec3 endpoint:probes){
                Vec3 delta=endpoint.subtract(center);
                if(delta.lengthSqr()<.01)continue;
                Vec3 end=center.add(delta.normalize().scale(Math.min(REACH,delta.length()+2.5)));
                hits.add(ray(p,center,end));
            }
            for(BlockHitResult hit:hits){
                Anchor a=corner(p,hit,preferred,used,d,minAhead);
                if(a==null)continue;
                Vec3 diff=a.vertex.subtract(preferred);
                double tangent=diff.subtract(a.normal().scale(diff.dot(a.normal()))).length();
                if(tangent>2.7)continue;
                // Strongly favor the intended lead distance and distinct lateral stance.
                double cost=diff.lengthSqr()+Math.abs(a.vertex.subtract(center).dot(d)-distance)*1.6;
                if(cost<bestScore){best=a;bestScore=cost;}
            }
            if(best!=null)return best;
        }
        // Never choose a new trailing/below-body contact just to complete a step.
        // Existing real supports may remain planted until a replacement is available.
        return null;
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
            if(!f.stepping()&&f.anchor!=null&&!valid(p,f.anchor))f.begin(tucked(p,i),null,12);
            if(f.stepping()&&f.goal!=null&&!valid(p,f.goal))f.begin(tucked(p,i),null,12);
            // A retracted limb can refresh its target after the body has advanced,
            // without any visible sliding or switching a partly formed limb.
            if(moving&&f.goal!=null&&f.stepping()&&f.age==f.retractTicks+1&&
                f.goal.vertex.subtract(body(p)).dot(s.lastDirection)<4.0){
                Anchor a=predictive(p,s,i,true);if(a!=null)f.retarget(a);
            }
        }
        int baseSupports=supports(p,s,0,4);
        int total=supports(p,s,0,s.feet.length);
        int ahead=0;
        for(Foot f:s.feet)if(f.support()!=null&&f.support().vertex.subtract(body(p)).dot(s.lastDirection)>1.5&&valid(p,f.support()))ahead++;
        int wanted=0;
        if(moving){
            // Deploy reserve limbs before the existing contacts fall behind the body.
            if(s.speed>.28||ahead<=1||baseSupports<=1)wanted=4;
            else if(s.speed>.13||ahead<3||baseSupports<3)wanted=2;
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
            boolean needed=i<4+s.extraWanted;
            if(!needed){
                if(f.anchor!=null&&(baseSupports>0||total>1)){
                    f.begin(tucked(p,i),null,14);s.lastStep=p.tickCount;return;
                }
                continue;
            }
            if(f.anchor==null){candidates.add(i);continue;}
            if(!moving){
                if(i<2&&f.anchor.vertex.subtract(body(p)).dot(s.lastDirection)<.6&&total>1)candidates.add(i);
                continue;
            }
            if(total<=1)continue;
            double projection=f.anchor.vertex.subtract(body(p)).dot(s.lastDirection);
            // Start retracting before a leg actually trails behind.
            double threshold=1.8+Math.clamp(s.speed*8,0.,3.2);
            if(projection<threshold||f.anchor.vertex.distanceToSqr(body(p))>(REACH-2)*(REACH-2))candidates.add(i);
        }
        candidates.sort(Comparator.comparingDouble(i->{
            Foot f=s.feet[i];
            if(f.anchor==null)return -100+(i-s.scanCursor+s.feet.length)%s.feet.length;
            return f.anchor.vertex.subtract(body(p)).dot(s.lastDirection);
        }));
        int attempts=0;
        for(int i:candidates){
            if(attempts++>=3)break; // bounded searches per tick
            Foot f=s.feet[i];boolean has=f.anchor!=null;
            Anchor a=moving||i<2?predictive(p,s,i,false):resting(p,s,i);
            if(a==null&&!moving&&!has)a=resting(p,s,i);
            if(a==null||has&&a.vertex.distanceToSqr(f.anchor.vertex)<.04)continue;
            if(has&&total<=1)continue;
            // Keep the same slow dissolve/grow aesthetic, but overlap different limbs.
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
            if(!Supplies.hasController(p)||Supplies.total(p)<=0||!p.isAlive()||p.isSpectator()||p.serverLevel()!=s.level){stop(p);continue;}
            Vec3 move=intent(p,s);gait(p,s,move);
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
