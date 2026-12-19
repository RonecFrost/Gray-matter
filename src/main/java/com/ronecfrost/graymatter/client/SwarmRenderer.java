package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Procedural clouds, rendered as one batched cutout mesh independent of ParticleEngine.
 * A route is one object regardless of visual density; no per-grain entities, tick objects or packets.
 */
public final class SwarmRenderer {
    private static final ResourceLocation SPRITE=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"textures/particle/nanite.png");
    private record Cloud(double x,double y,double z,double dx,double dy,double dz,int birth,int travel,int life,int seed,int count){}
    private static final ArrayDeque<Cloud> CLOUDS=new ArrayDeque<>();
    private record Cargo(int phase,int updated){}
    private static final Map<Integer,Cargo> CARGO=new HashMap<>();
    private static Object world;
    private static int ticks,serial,grains;
    private static void checkWorld(){
        Object level=Minecraft.getInstance().level;
        if(world!=level){world=level;CLOUDS.clear();CARGO.clear();ticks=serial=grains=0;}
    }
    private static int hash(int x){x^=x>>>16;x*=0x7feb352d;x^=x>>>15;x*=0x846ca68b;x^=x>>>16;return x;}
    private static float unit(int x){return (x>>>8)*(1f/16777216f);}
    private static void trim(int max){
        while(grains>max&&!CLOUDS.isEmpty())grains-=CLOUDS.removeFirst().count;
    }
    public static int count(){return Math.min(SwarmConfig.MAX_GRAINS.get(),grains+CARGO.size()*cargoDensity());}
    private static int cargoDensity(){return SwarmConfig.DENSITY.get()*30;}
    public static void acceptCargo(CargoPose p){checkWorld();for(var e:p.items())CARGO.put(e.entityId(),new Cargo(e.phase(),ticks));}
    public static void accept(SwarmRoutes packet){
        checkWorld();Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        int density=SwarmConfig.DENSITY.get()*3,cap=SwarmConfig.MAX_GRAINS.get();
        double range=SwarmConfig.RANGE.get()+36,range2=range*range;
        Vec3 observer=mc.player.position();
        for(SwarmRoutes.Route path:packet.routes()){
            Vec3 from=path.from(),to=path.to(),delta=to.subtract(from);
            if(!Double.isFinite(delta.lengthSqr())||delta.lengthSqr()>80*80)continue;
            if(observer.distanceToSqr(from)>range2&&observer.distanceToSqr(to)>range2)continue;
            int travel=Math.clamp((int)Math.ceil(path.travel()*1.35+delta.length()*1.8),8,75);
            // Slightly extended flight trails; fast construction still condenses at its target.
            CLOUDS.addLast(new Cloud(from.x,from.y,from.z,delta.x,delta.y,delta.z,ticks,travel,travel+9,hash(++serial),density));
            grains+=density;
        }
        trim(cap);
    }
    public static void tick(){
        checkWorld();ticks++;
        for(Iterator<Cloud> it=CLOUDS.iterator();it.hasNext();){
            Cloud c=it.next();if(ticks-c.birth>=c.life){grains-=c.count;it.remove();}
        }
        CARGO.values().removeIf(c->ticks-c.updated>10);
        if(!CLOUDS.isEmpty())trim(Math.max(0,SwarmConfig.MAX_GRAINS.get()-CARGO.size()*cargoDensity()));
    }
    public static void render(RenderLevelStageEvent event){
        if(CLOUDS.isEmpty()&&CARGO.isEmpty())return;
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||world!=mc.level)return;
        Vec3 camera=event.getCamera().getPosition();
        double range=SwarmConfig.RANGE.get(),range2=range*range;
        float now=ticks+event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Camera-facing shaded nanite cube sprites. Cutout avoids expensive transparency sorting.
        Vector3f right=new Vector3f(1,0,0).rotate(event.getCamera().rotation());
        Vector3f up=new Vector3f(0,1,0).rotate(event.getCamera().rotation());
        Vector3f normal=new Vector3f(0,0,1).rotate(event.getCamera().rotation());
        var buffer=mc.renderBuffers().bufferSource();
        RenderType type=RenderType.entityCutoutNoCull(SPRITE);
        VertexConsumer out=buffer.getBuffer(type);
        Matrix4f matrix=event.getPoseStack().last().pose();
        for(Cloud c:CLOUDS){
            float age=now-c.birth;
            if(age<0||age>=c.life)continue;
            double bx=c.x-camera.x,by=c.y-camera.y,bz=c.z-camera.z;
            double ex=bx+c.dx,ey=by+c.dy,ez=bz+c.dz;
            if(bx*bx+by*by+bz*bz>range2&&ex*ex+ey*ey+ez*ez>range2)continue;
            for(int i=0;i<c.count;i++){
                int h=hash(c.seed+i*0x9e3779b9),h2=hash(h),h3=hash(h2);
                float delay=unit(h)*7.0f;
                // Every seed spreads into distinct grains, with coherent curved motion and tight condensation.
                float t=Math.clamp((age-delay)/c.travel,0f,1f);
                if(age<delay)continue;
                double phase=unit(h2)*Math.PI*2;
                double swirl=Math.sin(t*Math.PI)*(.14+unit(h3)*.32);
                double startSpread=(1-t)*.13,endSpread=t*.085;
                double spread=startSpread+endSpread;
                float px=(float)(bx+c.dx*t+Math.cos(phase+t*8+now*(.09+unit(h3)*.15))*swirl+Math.sin(now*.36+phase*3)*swirl*.21+(unit(hash(h3))-.5)*spread);
                float py=(float)(by+c.dy*t+Math.sin(t*Math.PI)*.17+Math.sin(now*.31+phase*4)*swirl*.32+(unit(hash(h3+1))-.5)*(spread+swirl*.55));
                float pz=(float)(bz+c.dz*t+Math.sin(phase+t*8+now*(.07+unit(h2)*.17))*swirl+Math.cos(now*.41+phase*2)*swirl*.21+(unit(hash(h3+2))-.5)*spread);
                float size=.021f+unit(hash(h3+3))*.025f;
                size*=Math.clamp((c.life-age)/3f,0f,1f);
                if(size<.003f)continue;
                float rx=right.x*size,ry=right.y*size,rz=right.z*size;
                float ux=up.x*size,uy=up.y*size,uz=up.z*size;
                int shade=210+(h&31);
                vertex(out,matrix,px-rx-ux,py-ry-uy,pz-rz-uz,0,1,shade,normal);
                vertex(out,matrix,px+rx-ux,py+ry-uy,pz+rz-uz,1,1,shade,normal);
                vertex(out,matrix,px+rx+ux,py+ry+uy,pz+rz+uz,1,0,shade,normal);
                vertex(out,matrix,px-rx+ux,py-ry+uy,pz-rz+uz,0,0,shade,normal);
            }
        }
        renderCargo(mc,out,matrix,right,up,normal,camera,now,range2);
        buffer.endBatch(type);
    }
    private static void renderCargo(Minecraft mc,VertexConsumer out,Matrix4f matrix,Vector3f right,Vector3f up,Vector3f normal,Vec3 camera,float now,double range2){
        int remaining=Math.max(0,SwarmConfig.MAX_GRAINS.get()-grains);
        float partial=now-ticks;
        for(var entry:CARGO.entrySet()){
            if(remaining<=0)break;
            if(!(mc.level.getEntity(entry.getKey()) instanceof net.minecraft.world.entity.item.ItemEntity item)||item.isRemoved())continue;
            Vec3 center=item.getPosition(partial).add(0,-.04,0).subtract(camera);
            if(center.lengthSqr()>range2)continue;
            Cargo cargo=entry.getValue();float forming=Math.clamp((cargo.phase+ticks-cargo.updated+partial)/12f,.1f,1f);
            int count=Math.min(remaining,cargoDensity());remaining-=count;
            double time=now*.12;
            for(int i=0;i<count;i++){
                int h=hash(entry.getKey()*31+i*0x9e3779b9),h2=hash(h),h3=hash(h2);
                double az=unit(h)*Math.PI*2+time*(.9+unit(h3)*1.7);
                double vertical=unit(h2)*2-1;
                double radius=(.27+unit(h3)*.22)*(.4+.6*forming);
                double horizontal=Math.sqrt(Math.max(0,1-vertical*vertical))*radius;
                float x=(float)(center.x+Math.cos(az)*horizontal+Math.sin(now*.4+az*3)*.055),y=(float)(center.y+vertical*radius*.22+Math.sin(time*2+az)*.025),z=(float)(center.z+Math.sin(az)*horizontal+Math.cos(now*.36+az*4)*.055);
                float size=.018f+unit(hash(h3+1))*.018f;
                float rx=right.x*size,ry=right.y*size,rz=right.z*size,ux=up.x*size,uy=up.y*size,uz=up.z*size;
                int shade=210+(h&31);
                vertex(out,matrix,x-rx-ux,y-ry-uy,z-rz-uz,0,1,shade,normal);
                vertex(out,matrix,x+rx-ux,y+ry-uy,z+rz-uz,1,1,shade,normal);
                vertex(out,matrix,x+rx+ux,y+ry+uy,z+rz+uz,1,0,shade,normal);
                vertex(out,matrix,x-rx+ux,y-ry+uy,z-rz+uz,0,0,shade,normal);
            }
        }
    }
    private static void vertex(VertexConsumer out,Matrix4f m,float x,float y,float z,float u,float v,int shade,Vector3f normal){
        out.addVertex(m,x,y,z).setColor(shade,shade,shade,255).setUv(u,v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(normal.x,normal.y,normal.z);
    }
}
