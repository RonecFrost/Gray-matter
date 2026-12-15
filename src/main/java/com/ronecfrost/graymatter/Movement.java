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
        Anchor anchor,goal,departing;
        Vec3 from,to,point,scrape;
        int age,length,scratchTicks,retractTicks,growTicks;
        double initialExtension;
        boolean stepping(){return age<length;}
        Anchor support(){return !stepping()?anchor:age<scratchTicks?departing:null;}
        double extension(){
            if(!stepping())return anchor==null?0:1;
            if(age<=scratchTicks)return initialExtension;
            int t=age-scratchTicks;
            if(t<=retractTicks)return retractTicks==0?0:initialExtension*(1-t/(double)retractTicks);
            if(goal==null||growTicks==0)return 0;
            return Math.clamp((t-retractTicks-1)/(double)growTicks,0.,1.);
        }
        void reset(Vec3 p,Anchor a){anchor=goal=a;departing=null;point=from=to=scrape=p;age=length=0;scratchTicks=retractTicks=growTicks=0;initialExtension=a==null?0:1;}
        void begin(Vec3 p,Anchor a,int duration){begin(p,a,duration,null);}
        void begin(Vec3 p,Anchor a,int duration,Vec3 scratch){
            initialExtension=extension();departing=anchor;from=point;to=p;goal=a;age=0;
            scrape=scratch==null?from:scratch;
            scratchTicks=scratch!=null&&initialExtension>.95&&departing!=null?4:0;
            retractTicks=initialExtension>.001?Math.max(6,duration/2):0;
            growTicks=a==null?0:Math.max(7,retractTicks==0?9:duration-retractTicks);
            length=scratchTicks+retractTicks+1+growTicks;anchor=null;
            if(retractTicks==0&&scratchTicks==0)point=to;
        }
        void tick(){
            if(!stepping())return;
            age++;
            if(scratchTicks>0&&age<=scratchTicks)point=from.lerp(scrape,age/(double)scratchTicks);
            else if(age<=scratchTicks+retractTicks)point=scrape;
            else point=to;
            if(age==length){point=to;anchor=goal;departing=null;}
        }
    }
    private static final class Session {
        final ServerLevel level;
        final boolean originalMayfly,originalFlying;
        final Foot[] feet=new Foot[LegPose.LIMBS];
        double speed;
        int extraWanted,quietTicks,lastExtraStep=-100;
        Vec3 last,lastDirection;
        int nextPair=0,mask=0,inputTick=-100;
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
    private static Anchor corner(ServerPlayer p,BlockHitResult h,Vec3 preferred,List<Anchor> occupied){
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
                double score=v.distanceToSqr(preferred);
                for(Anchor used:occupied)if(used!=null&&used.vertex.distanceToSqr(v)<.0025)score+=9;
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
    private static Anchor leading(ServerPlayer p,Session s,int i,List<Anchor> occupied){
        Anchor old=s.feet[i].anchor;Vec3 center=body(p),direction=s.lastDirection;
        Vec3 horizontal=new Vec3(direction.x,0,direction.z).normalize();
        if(horizontal.lengthSqr()<.01)horizontal=forward(p);
        Vec3 lateral=right(horizontal).scale(i==0?-1:1);
        Vec3[] targets={center.add(direction.scale(3.6)).add(lateral.scale(1.6)),
            center.add(direction.scale(2.2)).add(lateral.scale(2.4)),
            center.add(direction.scale(4.6)).add(lateral.scale(.8))};
        Anchor best=null;double score=Double.POSITIVE_INFINITY;
        for(Vec3 target:targets){
            Anchor candidate=probe(p,target,old,occupied,direction.y>.35);
            if(candidate==null||candidate.vertex.subtract(center).dot(direction)<.6)continue;
            Vec3 miss=candidate.vertex.subtract(target);
            if(miss.subtract(candidate.normal().scale(miss.dot(candidate.normal()))).length()>2.6)continue;
            boolean taken=false;for(Anchor other:occupied)if(other!=null&&other.vertex.distanceToSqr(candidate.vertex)<.01){taken=true;break;}
            if(taken)continue;
            double cost=miss.lengthSqr();
            if(old!=null&&old.vertex.distanceToSqr(candidate.vertex)<.04)cost+=2;
            if(cost<score){best=candidate;score=cost;}
            if(score<1)break;
        }
        return best!=null?best:valid(p,old)?old:null;
    }
    private static Anchor desired(ServerPlayer p,Session s,int i,Vec3 move,List<Anchor> occupied){
        if(i<2)return leading(p,s,i,occupied);
        Foot foot=s.feet[i];Anchor old=foot.anchor;
        Vec3 f=forward(p),r=right(f),center=body(p);
        double side=i==0||i==3?-1:1,fore=i<2?1:-1;
        double spread=2.0;
        Vec3 stance=center.add(r.scale(side*spread)).add(f.scale(fore*1.65));
        if(old!=null&&old.face==Direction.UP)stance=new Vec3(stance.x,old.vertex.y,stance.z);
        else if(old!=null&&old.face==Direction.DOWN)stance=new Vec3(stance.x,old.vertex.y,stance.z);
        else if(old!=null)stance=stance.add(0,i<2?1:-1,0);
        else stance=stance.add(0,-1,0);
        if(move.lengthSqr()<.01){
            if(valid(p,old))return old;
            return probe(p,stance,old,occupied,false);
        }
        // Each step attempts a new corner two blocks in the requested movement direction.
        // Limit the target relative to the body to avoid gradually running away from the player.
        Vec3 ahead=(old==null?stance:old.vertex).add(move.scale(2));
        if(new Vec3(ahead.x-center.x,0,ahead.z-center.z).length()>5.0||
            Math.abs(ahead.y-center.y)>REACH)ahead=stance.add(move.scale(2));
        Vec3 horizontal=new Vec3(move.x,0,move.z).normalize();
        if(horizontal.lengthSqr()<.01)horizontal=f;
        Vec3 left=right(horizontal).scale(-1);
        Vec3[] targets={ahead,stance.subtract(move.scale(1.25)),
            stance.add(left.scale(1.5)),stance.subtract(left.scale(1.5)),stance.add(0,2,0)};
        for(int n=0;n<targets.length;n++){
            Anchor a=probe(p,targets[n],old,occupied,n==4||move.y>.5);
            if(a==null)continue;
            if(old!=null&&a.vertex.distanceToSqr(old.vertex)<.01&&a.face==old.face)continue;
            // Do not accept a corner far from the requested search column as a forward result.
            Vec3 delta=a.vertex.subtract(targets[n]);
            double tangentDistance=delta.subtract(a.normal().scale(delta.dot(a.normal()))).length();
            if(tangentDistance>2.25)continue;
            if(n==0&&old!=null&&a.vertex.subtract(old.vertex).dot(move)<.35)continue;
            return a;
        }
        return valid(p,old)?old:null;
    }
    private static List<Anchor> occupied(Session s,int exclude){
        List<Anchor> result=new ArrayList<>();
        for(int i=0;i<s.feet.length;i++)if(i!=exclude){Foot f=s.feet[i];Anchor a=f.stepping()?f.goal:f.anchor;if(a!=null)result.add(a);}
        return result;
    }
    /** Test a short surface scrape, never a long sweep between unrelated footholds. */
    private static Vec3 scrapePoint(ServerPlayer p,Foot foot,Vec3 movement){
        Anchor old=foot.anchor;
        if(old==null||!valid(p,old)||movement.lengthSqr()<.01)return null;
        Vec3 n=old.normal(),tangent=movement.subtract(n.scale(movement.dot(n))).normalize();
        if(tangent.lengthSqr()<.01)return null;
        for(double distance:new double[]{.7,.45,.22}){
            Vec3 end=old.sample.add(tangent.scale(distance));
            boolean good=true;Vec3 contact=null;
            for(int k=1;k<=3;k++){
                Vec3 at=old.sample.lerp(end,k/3.);
                BlockHitResult hit=ray(p,at.add(n.scale(.12)),at.subtract(n.scale(.09)));
                if(!hit(hit)||hit.getDirection()!=old.face){good=false;break;}
                contact=hit.getLocation().add(n.scale(.018));
            }
            if(good&&contact!=null&&within(p,contact)&&contact.distanceToSqr(foot.point)<1.0){
                BlockHitResult sight=ray(p,body(p),contact.add(n.scale(.045)));
                if(sight!=null&&(sight.getType()==HitResult.Type.MISS||sight.getLocation().distanceToSqr(contact)<.02))return contact;
            }
        }
        return null;
    }
    private static int supports(ServerPlayer p,Session s,int first,int end){
        int n=0;for(int i=first;i<end;i++)if(valid(p,s.feet[i].support()))n++;return n;
    }
    private static Anchor extraAnchor(ServerPlayer p,Session s,int i){
        Foot foot=s.feet[i];Vec3 d=s.lastDirection,center=body(p);
        Vec3 horizontal=new Vec3(d.x,0,d.z).normalize();if(horizontal.lengthSqr()<.01)horizontal=forward(p);
        double side=i%2==0?-1:1;Vec3 lateral=right(horizontal).scale(side);
        double ahead=i<6?4.4:1.3;
        List<Anchor> used=occupied(s,i);
        Vec3[] targets={center.add(d.scale(ahead)).add(lateral.scale(2.8)),
            center.add(d.scale(ahead+.8)).add(lateral.scale(1.8)),
            center.add(lateral.scale(3.8)).add(d.scale(i<6?2.0:-.7))};
        for(Vec3 target:targets){
            Anchor a=probe(p,target,foot.anchor,used,d.y>.4);
            if(a==null)continue;
            boolean duplicate=false;for(Anchor b:used)if(b.vertex.distanceToSqr(a.vertex)<.01){duplicate=true;break;}
            if(duplicate||a.vertex.distanceToSqr(center)>REACH*REACH)continue;
            return a;
        }
        return valid(p,foot.anchor)?foot.anchor:null;
    }
    private static void extras(ServerPlayer p,Session s,Vec3 move,int baseSupports){
        boolean moving=move.lengthSqr()>.01||s.speed>.12;
        int wanted=0;
        if(moving){
            if(s.speed>.38||baseSupports<=1)wanted=4;
            else if(s.speed>.20||baseSupports<3)wanted=2;
        }
        if(wanted>s.extraWanted){s.extraWanted=wanted;s.quietTicks=0;}
        else if(wanted<s.extraWanted){
            if(++s.quietTicks>=12){
                s.extraWanted=Math.max(wanted,s.extraWanted-2);s.quietTicks=0;
            }
        }else s.quietTicks=0;
        // A reserve foothold is retained until the primary legs can support the player.
        if(baseSupports==0&&supports(p,s,4,s.feet.length)>0)s.extraWanted=Math.max(2,s.extraWanted);
        if(p.tickCount-s.lastExtraStep<3)return;
        for(int i=4;i<s.feet.length;i++){
            Foot f=s.feet[i];if(f.stepping())continue;
            boolean has=valid(p,f.anchor),needed=i<4+s.extraWanted;
            if(!needed){
                if(f.extension()>.001&&(baseSupports>0||supports(p,s,0,s.feet.length)>1)){
                    f.begin(tucked(p,i),null,14);s.lastExtraStep=p.tickCount;return;
                }
                continue;
            }
            if(has){
                Vec3 rel=f.anchor.vertex.subtract(body(p));
                if(!moving||rel.dot(s.lastDirection)>1.1&&rel.length()<REACH-2)continue;
                if(supports(p,s,0,s.feet.length)<=1)continue;
            }
            // Stagger searches for unplanted reserve limbs; only one new transition per interval.
            if(!has&&p.tickCount%4!=i%4)continue;
            Anchor a=extraAnchor(p,s,i);
            if(a!=null&&(!has||a.vertex.distanceToSqr(f.anchor.vertex)>.04||a.face!=f.anchor.face)){
                f.begin(a.point(),a,14,scrapePoint(p,f,s.lastDirection));s.lastExtraStep=p.tickCount;return;
            }
        }
    }
    private static void gait(ServerPlayer p,Session s,Vec3 move){
        Vec3 delta=p.position().subtract(s.last);s.last=p.position();
        if(move.lengthSqr()>.01){
            if(delta.lengthSqr()>.0009&&delta.length()<5&&delta.normalize().dot(move)>.35)s.lastDirection=delta.normalize();
            else s.lastDirection=move.normalize();
        }else if(delta.lengthSqr()>.0036&&delta.length()<5&&Math.abs(delta.y)<.12)s.lastDirection=delta.normalize();
        if(!s.initialized||delta.length()>5){
            s.speed=0;s.extraWanted=s.quietTicks=0;s.lastExtraStep=-100;
            for(int i=0;i<s.feet.length;i++)s.feet[i].reset(tucked(p,i),null);
            for(int i=0;i<4;i++){Anchor a=desired(p,s,i,move,occupied(s,i));s.feet[i].reset(a==null?tucked(p,i):a.point(),a);}
            s.initialized=true;return;
        }
        s.speed=s.speed*.72+delta.length()*.28;
        boolean stepping=false;
        for(int i=0;i<s.feet.length;i++){
            Foot f=s.feet[i];f.tick();
            if(!f.stepping()&&f.anchor!=null&&!valid(p,f.anchor))f.begin(tucked(p,i),null,12);
            if(f.stepping()&&f.goal!=null&&!valid(p,f.goal))f.begin(tucked(p,i),null,12);
            if(i<4)stepping|=f.stepping();
        }
        int baseSupports=supports(p,s,0,4);
        extras(p,s,move,baseSupports);
        if(stepping)return;
        for(int attempt=0;attempt<2;attempt++){
            int pair=(s.nextPair+attempt)%2;
            int[] ids=pair==0?new int[]{0,2}:new int[]{1,3};
            boolean moved=false;
            int remaining=supports(p,s,0,s.feet.length);
            for(int i:ids){
                Foot f=s.feet[i];boolean has=valid(p,f.anchor);
                if(move.lengthSqr()<.01&&has&&(i>=2||f.anchor.vertex.subtract(body(p)).dot(s.lastDirection)>.6))continue;
                if(i<2&&move.lengthSqr()<.01&&p.tickCount%5!=0)continue;
                if(has){
                    // Do not deliberately remove the last planted anchor while a new one is growing.
                    if(remaining<=1)continue;
                    if(move.lengthSqr()>.01){
                        Vec3 rel=f.anchor.vertex.subtract(body(p)),normal=f.anchor.normal();
                        Vec3 direction=i<2?s.lastDirection:move;
                        Vec3 along=direction.subtract(normal.scale(direction.dot(normal)));
                        if(along.lengthSqr()>.01&&rel.dot(along.normalize())>1.9&&rel.length()<REACH-1.5&&(i>=2||rel.dot(s.lastDirection)>.6))continue;
                    }
                }
                Anchor a=desired(p,s,i,move,occupied(s,i));
                if(a==null){
                    if(!has&&f.extension()>.001){f.begin(tucked(p,i),null,12);moved=true;}
                }else if(!has||a.vertex.distanceToSqr(f.anchor.vertex)>.04||a.face!=f.anchor.face){
                    f.begin(a.point(),a,Math.clamp((int)Math.round(17-s.speed*3),14,17),scrapePoint(p,f,s.lastDirection));
                    if(has)remaining--;moved=true;
                }
            }
            if(moved){s.nextPair=1-pair;break;}
        }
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
