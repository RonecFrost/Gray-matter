package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import java.util.*;

/** Local mesh geometry lives with the physical segment, even when the core is unloaded. */
@EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class TubeRenderer implements BlockEntityRenderer<TubeSegmentEntity> {
    private static final ResourceLocation MAT=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/nanomaterial");
    private static final Vec3 CENTER=new Vec3(.5,.5,.5);
    private static final int SIDES=12;
    public TubeRenderer(BlockEntityRendererProvider.Context context){}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){event.registerBlockEntityRenderer(Industry.TUBE_ENTITY.get(),TubeRenderer::new);}
    @Override public int getViewDistance(){return 256;}
    private static Vec3 vector(Direction d){return Vec3.atLowerCornerOf(d.getNormal());}
    private static Vec3 curve(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double t,double seed){
        double u=1-t;
        Vec3 p=a.scale(u*u*u).add(b.scale(3*u*u*t)).add(c.scale(3*u*t*t)).add(d.scale(t*t*t));
        // Organic undulation: zero displacement and tangent at cell boundaries.
        double envelope=Math.sin(Math.PI*t);envelope*=envelope;
        return p.add(Math.sin(seed+t*3.8)*.052*envelope,Math.sin(seed*1.6+t*4.8)*.040*envelope,Math.cos(seed*.83+t*3.4)*.052*envelope);
    }
    private static void vertex(VertexConsumer out,Matrix4f mat,Vec3 p,Vec3 n,float u,float v,int light,int overlay){
        out.addVertex(mat,(float)p.x,(float)p.y,(float)p.z).setColor(255,255,255,255).setUv(u,v).setOverlay(overlay).setLight(light).setNormal((float)n.x,(float)n.y,(float)n.z);
    }
    @Override public void render(TubeSegmentEntity segment,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var dirs=TubeSegmentBlock.directions(segment.getBlockState());if(dirs.size()!=2)return;
        Vec3 av=vector(dirs.get(0)),dv=vector(dirs.get(1));Vec3 a=CENTER.add(av.scale(.5)),d=CENTER.add(dv.scale(.5));
        Vec3 b=a.subtract(av.scale(.32)),c=d.subtract(dv.scale(.32));
        double seed=(segment.getBlockPos().asLong()^segment.getBlockPos().hashCode())%751*.17;
        List<Vec3> raw=new ArrayList<>();for(int i=0;i<=20;i++)raw.add(curve(a,b,c,d,i/20.,seed));
        double length=TransportPath.length(raw);
        // Equal-length texture tiling with continuous U around the circumference, not one full texture per face.
        int tiles=Math.max(1,(int)Math.round(length/.42)),steps=tiles*4;
        List<Vec3> points=new ArrayList<>();for(int i=0;i<=steps;i++)points.add(TransportPath.point(raw,length*i/steps));
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(MAT);
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();
        Vec3 prior=null;Vec3[] prev=null,prevN=null;
        for(int i=0;i<points.size();i++){
            Vec3 origin=points.get(i),axis=points.get(Math.min(steps,i+1)).subtract(points.get(Math.max(0,i-1))).normalize();
            Vec3 u=prior==null?axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize():prior.subtract(axis.scale(prior.dot(axis))).normalize();
            if(u.lengthSqr()<.001)u=axis.cross(new Vec3(1,0,0)).normalize();prior=u;Vec3 v=axis.cross(u).normalize();
            Vec3[] ring=new Vec3[SIDES],normals=new Vec3[SIDES];
            for(int k=0;k<SIDES;k++){double angle=k*Math.PI*2/SIDES;normals[k]=u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));ring[k]=origin.add(normals[k].scale(.135));}
            if(prev!=null){
                float v0=sprite.getV0()+(sprite.getV1()-sprite.getV0())*((i-1)%4)/4f;
                float v1=sprite.getV0()+(sprite.getV1()-sprite.getV0())*(((i-1)%4)+1)/4f;
                for(int k=0;k<SIDES;k++){int j=(k+1)%SIDES;float u0=sprite.getU0()+(sprite.getU1()-sprite.getU0())*k/SIDES,u1=sprite.getU0()+(sprite.getU1()-sprite.getU0())*(k+1)/SIDES;
                    vertex(out,mat,prev[k],prevN[k],u0,v0,light,overlay);vertex(out,mat,prev[j],prevN[j],u1,v0,light,overlay);
                    vertex(out,mat,ring[j],normals[j],u1,v1,light,overlay);vertex(out,mat,ring[k],normals[k],u0,v1,light,overlay);
                }
            }
            prev=ring;prevN=normals;
        }
    }
}
