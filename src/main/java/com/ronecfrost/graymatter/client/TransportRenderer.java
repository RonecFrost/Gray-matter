package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** Couriers render grain clouds and cargo. Tube packets only illuminate the existing segment mesh. */
public final class TransportRenderer {
    private static final ResourceLocation GRAIN=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"textures/particle/nanite.png");
    private record Seen(TransportVisuals packet,int tick){}
    private static final Map<BlockPos,Seen> CORES=new HashMap<>();
    record TubePulse(float offset,float speed,int tick,Direction incoming,Direction outgoing){
        double head(float partial){return offset+Math.clamp(ticks+partial-tick,0,3.5f)*speed;}
        boolean reversed(List<Direction> dirs){
            return outgoing!=null?dirs.getFirst()==outgoing:incoming!=null&&dirs.getFirst()!=incoming;
        }
    }
    private static final Map<BlockPos,TubePulse> PULSES=new HashMap<>();
    private static Object world;private static int ticks;
    private static void check(){Object w=Minecraft.getInstance().level;if(world!=w){world=w;CORES.clear();PULSES.clear();ticks=0;}}
    private static Direction direction(BlockPos from,BlockPos to){return Direction.fromDelta(to.getX()-from.getX(),to.getY()-from.getY(),to.getZ()-from.getZ());}
    private static void clearPulses(Seen seen){
        if(seen==null)return;
        for(var e:seen.packet.entries())if(e.tube())for(var point:e.journey()){
            BlockPos pos=BlockPos.containing(point);var pulse=PULSES.get(pos);if(pulse!=null&&pulse.tick()==seen.tick)PULSES.remove(pos);
        }
    }
    public static void accept(TransportVisuals p){
        check();clearPulses(CORES.remove(p.core()));
        if(p.entries().isEmpty())return;
        for(var e:p.entries())if(e.tube()&&e.phase()!=0){
            var path=e.journey();
            // Only actual tube blocks will read these samples; padded endpoint samples supply orientation.
            for(int i=0;i<path.size();i++){
                BlockPos pos=BlockPos.containing(path.get(i));
                var incoming=i==0?null:direction(pos,BlockPos.containing(path.get(i-1)));
                var outgoing=i+1>=path.size()?null:direction(pos,BlockPos.containing(path.get(i+1)));
                PULSES.put(pos,new TubePulse(e.distance()-i,e.speed(),ticks,incoming,outgoing));
            }
        }
        CORES.put(p.core(),new Seen(p,ticks));
    }
    public static void tick(){
        check();ticks++;
        CORES.values().removeIf(s->{if(ticks-s.tick<=24)return false;clearPulses(s);return true;});
        PULSES.values().removeIf(p->ticks-p.tick()>7);
    }
    static TubePulse tubePulse(BlockPos pos){return PULSES.get(pos);}
    private static double rand(int n){n^=n>>>16;n*=0x7feb352d;n^=n>>>15;n*=0x846ca68b;n^=n>>>16;return (n>>>8)/16777216.0;}
    private static void vertex(VertexConsumer out,Matrix4f m,Vec3 p,float u,float v,Vec3 n,int shade,int light){
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(shade>>16&255,shade>>8&255,shade&255,255).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal((float)n.x,(float)n.y,(float)n.z);
    }
    private static void grain(VertexConsumer out,Matrix4f mat,Vec3 p,Vec3 right,Vec3 up,Vec3 normal,double size,int shade){
        Vec3 r=right.scale(size),u=up.scale(size);
        vertex(out,mat,p.subtract(r).subtract(u),0,1,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.add(r).subtract(u),1,1,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.add(r).add(u),1,0,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.subtract(r).add(u),0,0,normal,shade,LightTexture.FULL_BRIGHT);
    }
    public static void render(RenderLevelStageEvent event){
        var mc=Minecraft.getInstance();if(mc.level==null||CORES.values().stream().noneMatch(s->s.packet.entries().stream().anyMatch(e->!e.tube())))return;
        Vec3 cam=event.getCamera().getPosition();float dt=event.getPartialTick().getGameTimeDeltaPartialTick(false),now=ticks+dt;
        var buffers=mc.renderBuffers().bufferSource();var pose=event.getPoseStack();Matrix4f mat=pose.last().pose();
        Vector3f rx=new Vector3f(1,0,0).rotate(event.getCamera().rotation()),uy=new Vector3f(0,1,0).rotate(event.getCamera().rotation());
        Vec3 right=new Vec3(rx.x,rx.y,rx.z),up=new Vec3(uy.x,uy.y,uy.z),normal=right.cross(up).normalize();
        var grainType=RenderType.entityCutoutNoCull(GRAIN);VertexConsumer out=buffers.getBuffer(grainType);int budget=Math.max(0,SwarmConfig.MAX_GRAINS.get()-SwarmRenderer.count());
        record Cargo(Vec3 pos,net.minecraft.world.item.ItemStack stack,int seed){}
        List<Cargo> cargo=new ArrayList<>();
        for(var seen:CORES.values())for(var e:seen.packet.entries()){
            if(e.tube()||e.phase()==0||e.journey().isEmpty())continue;
            double total=TransportPath.length(e.journey()),distance=Math.min(total,e.distance()+Math.clamp(now-seen.tick,0,3.5f)*e.speed());
            Vec3 center=TransportPath.point(e.journey(),distance);if(center.distanceToSqr(cam)>SwarmConfig.RANGE.get()*SwarmConfig.RANGE.get())continue;
            boolean carrying=!e.cargo().isEmpty();
            if(carrying)cargo.add(new Cargo(center.add(0,.28,0),e.cargo(),e.id()));
            // Population affects cloud fullness, but thousands of grains are still batched in one draw.
            int density=SwarmConfig.DENSITY.get();
            int count=Math.min(budget,Math.max(96,density*(26+(int)Math.min(45,Math.sqrt(Math.max(1,e.population()))*4.5))));budget-=count;
            double fullness=Math.clamp(.65+Math.sqrt(Math.max(1,e.population()))*.045,.7,1.25);
            for(int i=0;i<count;i++){
                int seed=seen.packet.core().hashCode()*31+e.id()*97+i*0x9e3779b9;
                // Six independent, drifting clusters plus freely weaving grains, like a flock of insects.
                int cluster=(i%7)*16381+e.id()*97;
                double a=rand(seed)*Math.PI*2,r=rand(seed+1),z=rand(seed+2);
                double rate=.10+rand(seed+3)*.28,twist=now*rate+a;
                double wobble=Math.sin(now*(.14+rand(seed+4)*.26)+a*2);
                double lag=carrying?r*.23:r*r*.95+Math.sin(now*.12+a)*.12;
                Vec3 head=TransportPath.point(e.journey(),Math.clamp(distance-lag,0,total));
                double clX=Math.sin(now*.13+rand(cluster)*6.283)*.095,clZ=Math.cos(now*.19+rand(cluster+1)*6.283)*.095;
                double radius=(carrying?.10+r*.24:.065+Math.sqrt(r)*.29)*fullness;
                double x=Math.cos(twist)*radius+Math.sin(now*.45+a*5)*.065+clX;
                double y=carrying?-.105+(z-.5)*.17+Math.sin(twist*1.7)*.035:(z-.5)*.43*fullness+wobble*.09+Math.sin(now*.35+a*4)*.055;
                double zz=Math.sin(twist)*radius+Math.cos(now*.36+a*3)*.065+clZ;
                Vec3 p=head.add(x,y,zz).subtract(cam);
                double flicker=.82+.18*Math.sin(now*.46+a*7);
                int shade=180+(seed&63),rgb=shade*0x010101;
                if(!e.materials().isEmpty()&&rand(seed+77)<.4*e.tint()){
                    int tint=TankRenderer.color(e.materials().get(Math.floorMod(seed,e.materials().size())));
                    rgb=((tint>>16&255)*shade/255)<<16|((tint>>8&255)*shade/255)<<8|(tint&255)*shade/255;
                }
                grain(out,mat,p,right,up,normal,(.013+rand(seed+5)*.023)*flicker,rgb);
            }
        }
        buffers.endBatch(grainType);
        for(var c:cargo){
            Vec3 p=c.pos.subtract(cam);pose.pushPose();pose.translate(p.x,p.y,p.z);pose.mulPose(Axis.YP.rotationDegrees((now*3+c.seed*31)%360));pose.scale(.67f,.67f,.67f);
            mc.getItemRenderer().renderStatic(c.stack,ItemDisplayContext.GROUND,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,c.seed);
            pose.popPose();
        }
        if(!cargo.isEmpty())buffers.endBatch();
    }
}

