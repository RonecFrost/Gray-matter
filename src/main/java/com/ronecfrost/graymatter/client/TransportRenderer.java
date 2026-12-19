package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.*;

/** Continuous pipe mesh and an emitter with a grain trail; visual stacks never spawn item entities. */
public final class TransportRenderer {
    private static final ResourceLocation MATERIAL=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/nanomaterial");
    private static final ResourceLocation GRAIN=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"textures/particle/nanite.png");
    private record Seen(TransportVisuals packet,int tick){}
    private static final Map<BlockPos,Seen> CORES=new HashMap<>();
    private static Object world;private static int ticks;
    private static void check(){Object w=Minecraft.getInstance().level;if(world!=w){world=w;CORES.clear();ticks=0;}}
    public static void accept(TransportVisuals p){check();if(p.entries().isEmpty())CORES.remove(p.core());else CORES.put(p.core(),new Seen(p,ticks));}
    public static void tick(){check();ticks++;CORES.values().removeIf(s->ticks-s.tick>24);}
    private static double rand(int n){n^=n>>>16;n*=0x7feb352d;n^=n>>>15;n*=0x846ca68b;n^=n>>>16;return (n>>>8)/16777216.0;}
    private static List<Vec3> rounded(List<Vec3> path){
        if(path.size()<3)return path;List<Vec3> out=new ArrayList<>();out.add(path.getFirst());
        for(int i=1;i<path.size()-1;i++){
            Vec3 a=path.get(i-1),b=path.get(i),c=path.get(i+1);double r=Math.min(.12,Math.min(a.distanceTo(b),c.distanceTo(b))*.28);
            Vec3 p=b.add(a.subtract(b).normalize().scale(r)),q=b.add(c.subtract(b).normalize().scale(r));out.add(p);
            for(int k=1;k<=4;k++){double t=k/4.;out.add(p.scale((1-t)*(1-t)).add(b.scale(2*t*(1-t))).add(q.scale(t*t)));}
        }
        out.add(path.getLast());return out;
    }
    private static void vertex(VertexConsumer out,Matrix4f m,Vec3 p,float u,float v,Vec3 n,int shade,int light){
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(shade,shade,shade,255).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal((float)n.x,(float)n.y,(float)n.z);
    }
    private static void tube(VertexConsumer out,Matrix4f m,TextureAtlasSprite sprite,List<Vec3> path,Vec3 cam,int light){
        if(path.size()<2)return;var points=rounded(path);int sides=8;double radius=.135;Vec3 priorU=null;Vec3[] prev=null,prevNormals=null;
        for(int i=0;i<points.size();i++){
            Vec3 p=points.get(i);Vec3 axis=points.get(Math.min(points.size()-1,i+1)).subtract(points.get(Math.max(0,i-1))).normalize();
            if(axis.lengthSqr()<.0001)continue;
            Vec3 u=priorU==null?axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize():priorU.subtract(axis.scale(priorU.dot(axis))).normalize();
            if(u.lengthSqr()<.001)u=axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
            Vec3 v=axis.cross(u).normalize();priorU=u;Vec3[] ring=new Vec3[sides],normals=new Vec3[sides];
            for(int k=0;k<sides;k++){double angle=k*Math.PI*2/sides;normals[k]=u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));ring[k]=p.add(normals[k].scale(radius)).subtract(cam);}
            if(prev!=null)for(int k=0;k<sides;k++){int n=(k+1)%sides;
                float u0=sprite.getU0(),u1=sprite.getU1(),v0=sprite.getV0(),v1=sprite.getV1();
                vertex(out,m,prev[k],u0,v0,prevNormals[k],255,light);vertex(out,m,prev[n],u1,v0,prevNormals[n],255,light);
                vertex(out,m,ring[n],u1,v1,normals[n],255,light);vertex(out,m,ring[k],u0,v1,normals[k],255,light);}
            prev=ring;prevNormals=normals;
        }
    }
    private static void grain(VertexConsumer out,Matrix4f mat,Vec3 p,Vec3 right,Vec3 up,Vec3 normal,double size,int shade){
        Vec3 r=right.scale(size),u=up.scale(size);
        vertex(out,mat,p.subtract(r).subtract(u),0,1,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.add(r).subtract(u),1,1,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.add(r).add(u),1,0,normal,shade,LightTexture.FULL_BRIGHT);
        vertex(out,mat,p.subtract(r).add(u),0,0,normal,shade,LightTexture.FULL_BRIGHT);
    }
    public static void render(RenderLevelStageEvent event){
        var mc=Minecraft.getInstance();if(CORES.isEmpty()||mc.level==null)return;
        Vec3 cam=event.getCamera().getPosition();float dt=event.getPartialTick().getGameTimeDeltaPartialTick(false),now=ticks+dt;
        var buffers=mc.renderBuffers().bufferSource();var pose=event.getPoseStack();Matrix4f mat=pose.last().pose();
        var type=RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);var sprite=mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MATERIAL);
        VertexConsumer tubeOut=buffers.getBuffer(type);
        for(var seen:CORES.values())if(Vec3.atCenterOf(seen.packet.core()).distanceToSqr(cam)<128*128)
            for(var e:seen.packet.entries())if(e.tube()&&!e.connection().isEmpty()){
                int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(e.connection().getFirst()));tube(tubeOut,mat,sprite,e.connection(),cam,light);}
        buffers.endBatch(type);
        Vector3f rx=new Vector3f(1,0,0).rotate(event.getCamera().rotation()),uy=new Vector3f(0,1,0).rotate(event.getCamera().rotation());
        Vec3 right=new Vec3(rx.x,rx.y,rx.z),up=new Vec3(uy.x,uy.y,uy.z),normal=right.cross(up).normalize();
        var grainType=RenderType.entityCutoutNoCull(GRAIN);VertexConsumer out=buffers.getBuffer(grainType);int budget=Math.max(0,SwarmConfig.MAX_GRAINS.get()-SwarmRenderer.count());
        record Cargo(Vec3 pos,net.minecraft.world.item.ItemStack stack,int seed){}
        List<Cargo> cargo=new ArrayList<>();
        for(var seen:CORES.values())for(var e:seen.packet.entries()){
            if(e.phase()==0||e.journey().isEmpty())continue;
            double total=TransportPath.length(e.journey()),distance=Math.min(total,e.distance()+Math.clamp(now-seen.tick,0,3.5f)*e.speed());
            Vec3 center=TransportPath.point(e.journey(),distance);if(center.distanceToSqr(cam)>SwarmConfig.RANGE.get()*SwarmConfig.RANGE.get())continue;
            boolean carrying=!e.cargo().isEmpty();
            if(carrying)cargo.add(new Cargo(center.add(0,e.tube()?.19:.28,0),e.cargo(),e.id()));
            // Population affects cloud fullness, but thousands of grains are still batched in one draw.
            int density=SwarmConfig.DENSITY.get();
            int count=Math.min(budget,e.tube()?18:Math.max(96,density*(26+(int)Math.min(45,Math.sqrt(Math.max(1,e.population()))*4.5))));budget-=count;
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
                double radius=(e.tube()?.11:carrying?.10+r*.24:.065+Math.sqrt(r)*.29)*fullness;
                double x=Math.cos(twist)*radius+Math.sin(now*.45+a*5)*.065+clX;
                double y=carrying?-.105+(z-.5)*.17+Math.sin(twist*1.7)*.035:(z-.5)*.43*fullness+wobble*.09+Math.sin(now*.35+a*4)*.055;
                double zz=Math.sin(twist)*radius+Math.cos(now*.36+a*3)*.065+clZ;
                if(e.tube()){x*=.38;y*=.38;zz*=.38;}
                Vec3 p=head.add(x,y,zz).subtract(cam);
                double flicker=.82+.18*Math.sin(now*.46+a*7);
                grain(out,mat,p,right,up,normal,(.013+rand(seed+5)*.023)*flicker,180+(seed&63));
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
