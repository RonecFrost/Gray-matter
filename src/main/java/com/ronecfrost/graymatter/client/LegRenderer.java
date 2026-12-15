package com.ronecfrost.graymatter.client;

import java.util.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.ronecfrost.graymatter.GrayMatter;
import com.ronecfrost.graymatter.LegPose;
import com.ronecfrost.graymatter.LegGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Four to eight articulated, nine-segment retracting legs, textured with the animated block atlas sprite. */
public final class LegRenderer {
    private static final Map<Integer,State> STATES=new HashMap<>();
    private static final ResourceLocation MATERIAL=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/nanomaterial");
    private static Object world;
    private static int ticks;
    private static final class State {
        Vec3[] feet,priorFeet;float[] from,to;int updated;
        State(Vec3[] feet,float[] extension){this.feet=feet;priorFeet=feet;from=new float[LegPose.LIMBS];to=extension;updated=ticks;}
        float size(int i,double now){return (float)(from[i]+(to[i]-from[i])*Math.clamp(now-updated,0.,1.));}
        Vec3 point(int i,double now){return priorFeet[i].lerp(feet[i],Math.clamp(now-updated,0.,1.));}
    }
    private static void checkWorld(){
        Object level=Minecraft.getInstance().level;
        if(world!=level){world=level;STATES.clear();ticks=0;}
    }
    public static void accept(LegPose p){
        checkWorld();
        if(!p.active()){STATES.remove(p.entityId());return;}
        if(p.feet().length!=LegPose.LIMBS||p.extension().length!=LegPose.LIMBS)return;
        State s=STATES.get(p.entityId());
        if(s==null){STATES.put(p.entityId(),new State(p.feet(),p.extension()));return;}
        float[] previous=new float[LegPose.LIMBS];Vec3[] prior=new Vec3[LegPose.LIMBS];
        for(int i=0;i<LegPose.LIMBS;i++){
            float size=s.size(i,ticks);
            double distance=s.feet[i].distanceToSqr(p.feet()[i]);
            // Footholds never slide. Change coordinates only at zero extension.
            prior[i]=p.feet()[i];
            previous[i]=distance>.0001?0:size;
        }
        s.feet=p.feet();s.priorFeet=prior;s.from=previous;s.to=p.extension();s.updated=ticks;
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
        // The block atlas itself animates the sprite, so legs and solid blocks shimmer in sync.
        RenderType type=RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite sprite=mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MATERIAL);
        VertexConsumer out=buffers.getBuffer(type);
        PoseStack pose=event.getPoseStack();Matrix4f matrix=pose.last().pose();
        org.joml.Vector3f rx=new org.joml.Vector3f(1,0,0).rotate(event.getCamera().rotation());
        org.joml.Vector3f uy=new org.joml.Vector3f(0,1,0).rotate(event.getCamera().rotation());
        Vec3 viewRight=new Vec3(rx.x,rx.y,rx.z),viewUp=new Vec3(uy.x,uy.y,uy.z);
        // The actual rendered camera, including pitch. Local first-person only.
        org.joml.Vector3f lookVector=new org.joml.Vector3f(0,0,-1).rotate(event.getCamera().rotation());
        Vec3 cameraLook=new Vec3(lookVector.x,lookVector.y,lookVector.z).normalize();
        for(var entry:STATES.entrySet()){
            if(!(mc.level.getEntity(entry.getKey()) instanceof Player p)||p.distanceToSqr(cam)>96*96)continue;
            State state=entry.getValue();
            Vec3 body=p.getPosition(partial);
            // Follow the torso rather than the head, so looking sideways does not move the attachment.
            double yaw=Math.toRadians(Mth.rotLerp(partial,p.yBodyRotO,p.yBodyRot));
            boolean protect=p==mc.player&&mc.options.getCameraType().isFirstPerson();
            Vec3 look=protect?p.getViewVector(partial):cameraLook;
            for(int i=0;i<LegPose.LIMBS;i++){
                float extension=state.size(i,ticks+partial);if(extension<.002f)continue;
                Vec3 foot=state.point(i,ticks+partial);
                if(body.distanceTo(foot)>20)continue;
                Vec3[] points=LegGeometry.points(body,yaw,i,foot);
                int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(points[0]));
                leg(out,matrix,sprite,points,extension,cam,light,viewRight,viewUp,ticks+partial,entry.getKey()*LegPose.LIMBS+i,protect,look);
            }
        }
        buffers.endBatch(type);
    }
    private static void leg(VertexConsumer out,Matrix4f m,TextureAtlasSprite sprite,Vec3[] points,float extension,Vec3 cam,int light,Vec3 viewRight,Vec3 viewUp,float time,int seed,boolean protect,Vec3 look){
        double progress=Math.clamp(extension,0f,1f)*9;
        int whole=Math.min(9,(int)progress);Vec3 tip=points[0];
        for(int i=0;i<9;i++){
            double portion=Math.clamp(progress-i,0.,1.);if(portion<=0)break;
            Vec3 start=points[i],end=start.lerp(points[i+1],portion);
            double width=LegGeometry.width(i);
            if(protect)protectedSegment(out,m,sprite,start,end,width,cam,light,look);
            else segment(out,m,sprite,start,end,width,cam,light);
            tip=end;
        }
        if(extension>.005&&extension<.995){
            Vec3 tangent=points[Math.min(9,whole+1)].subtract(points[Math.min(8,whole)]).normalize();
            Vec3 side=tangent.cross(new Vec3(0,1,0)).normalize();if(side.lengthSqr()<.01)side=new Vec3(1,0,0);
            Vec3 cross=tangent.cross(side).normalize(),n=viewRight.cross(viewUp).normalize();
            for(int i=0;i<28;i++){
                double angle=i*2.399963+time*.31+seed,radial=.07+(i%7)*.024,along=(i%9/8.-.5)*.46;
                Vec3 center=tip.add(tangent.scale(along)).add(side.scale(Math.cos(angle)*radial)).add(cross.scale(Math.sin(angle)*radial)).subtract(cam);
                double size=.012+(i%4)*.006;
                if(protect&&LegGeometry.risk(center.add(cam),cam,look,size,.115)>0)continue;
                Vec3 u=viewRight.scale(size),v=viewUp.scale(size);
                quad(out,m,sprite,center.subtract(u).subtract(v),center.add(u).subtract(v),center.add(u).add(v),center.subtract(u).add(v),n,light);
            }
        }
    }
    /** Do not draw portions intersecting the near-eye/central aiming corridor.
     * This is visual only; other players and third-person retain the entire limb. */
    private static void protectedSegment(VertexConsumer out,Matrix4f m,TextureAtlasSprite sprite,Vec3 start,Vec3 end,double width,Vec3 cam,int light,Vec3 look){
        int n=Math.clamp((int)Math.ceil(start.distanceTo(end)/.14),1,96);
        int run=-1;
        for(int i=0;i<n;i++){
            Vec3 mid=start.lerp(end,(i+.5)/n);
            boolean clear=LegGeometry.risk(mid,cam,look,width*.72+.08,.115)<=0;
            if(clear&&run<0)run=i;
            if(!clear&&run>=0){segment(out,m,sprite,start.lerp(end,run/(double)n),start.lerp(end,i/(double)n),width,cam,light);run=-1;}
        }
        if(run>=0)segment(out,m,sprite,start.lerp(end,run/(double)n),end,width,cam,light);
    }
    private static void segment(VertexConsumer out,Matrix4f m,TextureAtlasSprite s,Vec3 start,Vec3 end,double width,Vec3 cam,int light){
        Vec3 delta=end.subtract(start);
        double len=delta.length();if(len<.015)return;
        Vec3 axis=delta.scale(1/len);
        Vec3 ref=Math.abs(axis.y)>.92?new Vec3(1,0,0):new Vec3(0,1,0);
        Vec3 u=axis.cross(ref).normalize(),v=axis.cross(u).normalize();
        double half=width*.5;
        Vec3 a=start.subtract(cam),b=end.subtract(cam);
        Vec3[] offsets={u.add(v).scale(half),u.scale(-1).add(v).scale(half),
            u.add(v).scale(-half),u.subtract(v).scale(half)};
        // Tile the silver grain along the length, but keep each leg a single rectangular solid segment.
        int count=Math.clamp((int)Math.ceil(len/.45),1,32);
        for(int i=0;i<count;i++){
            Vec3 p=a.lerp(b,(double)i/count),q=a.lerp(b,(double)(i+1)/count);
            for(int k=0;k<4;k++){
                int n=(k+1)%4;
                Vec3 normal=offsets[k].add(offsets[n]).normalize();
                quad(out,m,s,p.add(offsets[k]),p.add(offsets[n]),q.add(offsets[n]),q.add(offsets[k]),normal,light);
            }
        }
        quad(out,m,s,a.add(offsets[3]),a.add(offsets[2]),a.add(offsets[1]),a.add(offsets[0]),axis.scale(-1),light);
        quad(out,m,s,b.add(offsets[0]),b.add(offsets[1]),b.add(offsets[2]),b.add(offsets[3]),axis,light);
    }
    private static void quad(VertexConsumer out,Matrix4f m,TextureAtlasSprite s,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal,int light){
        float u0=s.getU0(),u1=s.getU1(),v0=s.getV0(),v1=s.getV1();
        vertex(out,m,a,u0,v0,normal,light);vertex(out,m,b,u1,v0,normal,light);
        vertex(out,m,c,u1,v1,normal,light);vertex(out,m,d,u0,v1,normal,light);
    }
    private static void vertex(VertexConsumer out,Matrix4f m,Vec3 p,float u,float v,Vec3 n,int light){
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(255,255,255,255)
            .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal((float)n.x,(float)n.y,(float)n.z);
    }
}
