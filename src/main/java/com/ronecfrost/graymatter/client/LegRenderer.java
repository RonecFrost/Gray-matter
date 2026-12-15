package com.ronecfrost.graymatter.client;

import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ronecfrost.graymatter.LegPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Tapered, shaded, round procedural nanotubes. No particle/entity/block per segment. */
public final class LegRenderer {
    private static final Map<Integer,State> STATES=new HashMap<>();
    private static Object world;
    private static int ticks;
    private static final class State {
        Vec3[] from,to;int updated;
        State(Vec3[] feet){from=to=feet;updated=ticks;}
        Vec3 point(int i,double now){return from[i].lerp(to[i],Math.clamp((now-updated)/2.,0.,1.));}
    }
    private static void checkWorld(){
        Object level=Minecraft.getInstance().level;
        if(world!=level){world=level;STATES.clear();ticks=0;}
    }
    public static void accept(LegPose p){
        checkWorld();
        if(!p.active()){STATES.remove(p.entityId());return;}
        if(p.feet().length!=4)return;
        State s=STATES.get(p.entityId());
        if(s==null){STATES.put(p.entityId(),new State(p.feet()));return;}
        Vec3[] prev=new Vec3[4];for(int i=0;i<4;i++)prev[i]=s.point(i,ticks);
        s.from=prev;s.to=p.feet();s.updated=ticks;
    }
    public static void tick(){
        checkWorld();ticks++;
        STATES.values().removeIf(s->ticks-s.updated>14);
    }
    public static void render(RenderLevelStageEvent event){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||STATES.isEmpty())return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam=event.getCamera().getPosition();
        var buffers=mc.renderBuffers().bufferSource();
        RenderType type=RenderType.debugQuads();
        VertexConsumer out=buffers.getBuffer(type);
        PoseStack pose=event.getPoseStack();Matrix4f matrix=pose.last().pose();
        for(var entry:STATES.entrySet()){
            if(!(mc.level.getEntity(entry.getKey()) instanceof Player p)||p.distanceToSqr(cam)>96*96)continue;
            State state=entry.getValue();
            Vec3 body=p.getPosition(partial);
            double yaw=Math.toRadians(p.getViewYRot(partial));
            Vec3 front=new Vec3(-Math.sin(yaw),0,Math.cos(yaw)),right=new Vec3(-front.z,0,front.x);
            for(int i=0;i<4;i++){
                double side=(i==0||i==3)?-1:1,fore=i<2?1:-1;
                Vec3 hip=body.add(0,.84,0).add(right.scale(side*.28)).add(front.scale(fore*.16));
                Vec3 foot=state.point(i,ticks+partial);
                if(hip.distanceTo(foot)>20)continue;
                Vec3 outward=new Vec3(foot.x-hip.x,0,foot.z-hip.z);
                if(outward.lengthSqr()<.01)outward=right.scale(side);
                outward=outward.normalize();
                double span=hip.distanceTo(foot);
                // Raise and flare the knee, then form a curved shin that narrows into the foot.
                Vec3 knee=hip.lerp(foot,.39).add(outward.scale(.9+Math.min(1.4,span*.13))).add(0,.65,0);
                Vec3 c1=hip.add(outward.scale(Math.min(2.0,.75+span*.13))).add(0,.5,0);
                Vec3 c2=knee.add(outward.scale(.32)).add(0,.15,0);
                Vec3 c3=knee.add(outward.scale(-.12)).add(0,-Math.min(2,span*.15),0);
                Vec3 c4=foot.add(0,Math.min(2,.6+span*.23),0).add(outward.scale(.18));
                List<Vec3> path=new ArrayList<>();
                int n=Math.clamp((int)Math.ceil(span*3),12,38);
                for(int k=0;k<=n;k++){double t=(double)k/n;path.add(t<=.5?bezier(hip,c1,c2,knee,t*2):bezier(knee,c3,c4,foot,(t-.5)*2));}
                tube(out,matrix,path,cam);
            }
        }
        buffers.endBatch(type);
    }
    private static Vec3 bezier(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double t){
        double u=1-t;
        return a.scale(u*u*u).add(b.scale(3*u*u*t)).add(c.scale(3*u*t*t)).add(d.scale(t*t*t));
    }
    private static void tube(VertexConsumer out,Matrix4f m,List<Vec3> path,Vec3 cam){
        final int sides=10, rings=path.size();
        Vec3[][] vertices=new Vec3[rings][sides];
        Vec3[][] normals=new Vec3[rings][sides];
        Vec3 axis=null;
        for(int i=0;i<rings;i++){
            double t=(double)i/(rings-1);
            Vec3 center=path.get(i).subtract(cam);
            Vec3 tangent=path.get(Math.min(rings-1,i+1)).subtract(path.get(Math.max(0,i-1))).normalize();
            if(tangent.lengthSqr()<.01)tangent=new Vec3(0,-1,0);
            if(axis==null){Vec3 ref=Math.abs(tangent.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0);axis=tangent.cross(ref).normalize();}
            else{axis=axis.subtract(tangent.scale(axis.dot(tangent))).normalize();if(axis.lengthSqr()<.01)axis=tangent.cross(Math.abs(tangent.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();}
            Vec3 binormal=tangent.cross(axis).normalize();
            double radius=(.135*(1-t)+.055*t)*(1+.075*Math.sin(t*Math.PI*18));
            if(t>.90)radius*=1-(t-.90)*4;
            for(int k=0;k<sides;k++){
                double a=2*Math.PI*k/sides;
                Vec3 normal=axis.scale(Math.cos(a)).add(binormal.scale(Math.sin(a)));
                normals[i][k]=normal;vertices[i][k]=center.add(normal.scale(radius));
            }
        }
        Vec3 light=new Vec3(-.4,.8,-.5).normalize();
        for(int i=0;i<rings-1;i++)for(int k=0;k<sides;k++){
            int next=(k+1)%sides;
            // Counterclockwise exterior winding; per-vertex fake metallic shading.
            vertex(out,m,vertices[i][k],normals[i][k],light,i);
            vertex(out,m,vertices[i][next],normals[i][next],light,i);
            vertex(out,m,vertices[i+1][next],normals[i+1][next],light,i+1);
            vertex(out,m,vertices[i+1][k],normals[i+1][k],light,i+1);
        }
    }
    private static void vertex(VertexConsumer out,Matrix4f m,Vec3 p,Vec3 n,Vec3 light,int ring){
        double shade=.48+.44*Math.max(0,n.dot(light))+.09*Math.pow(Math.max(0,n.dot(light)),8);
        double band=ring%4==0?.84:1;
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor((int)(177*shade*band),(int)(195*shade*band),(int)(207*shade*band),255);
    }
}
