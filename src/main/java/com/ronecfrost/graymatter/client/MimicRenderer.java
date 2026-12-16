package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class MimicRenderer implements BlockEntityRenderer<MimicEntity>{
    private static final ResourceLocation SILVER=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/nanomaterial");
    private final BlockEntityRendererProvider.Context ctx;
    public MimicRenderer(BlockEntityRendererProvider.Context ctx){this.ctx=ctx;}
    private record Vertex(Vec3 p,float u,float v){
        Vertex lerp(Vertex b,double t){return new Vertex(p.lerp(b.p,t),(float)(u+(b.u-u)*t),(float)(v+(b.v-v)*t));}
    }
    private record Face(List<Vertex> verts,Direction direction,int tint){}
    private int lighting(MimicEntity e,int packed){
        if(e.getLevel()==null)return packed;
        int block=LightTexture.block(packed),sky=LightTexture.sky(packed);
        for(Direction d:Direction.values()){
            BlockPos neighbor=e.getBlockPos().relative(d);
            int light=LevelRenderer.getLightColor(e.getLevel(),neighbor);
            block=Math.max(block,LightTexture.block(light));sky=Math.max(sky,LightTexture.sky(light));
        }
        return LightTexture.pack(block,sky);
    }
    private List<Face> faces(BlockState state){
        BakedModel model=ctx.getBlockRenderDispatcher().getBlockModel(state);
        List<Face> result=new ArrayList<>();
        for(int side=0;side<=6;side++){
            Direction dir=side==6?null:Direction.values()[side];
            for(BakedQuad q:model.getQuads(state,dir,RandomSource.create(42))){
                int[] data=q.getVertices();int stride=data.length/4;if(stride<6)continue;
                List<Vertex> v=new ArrayList<>(4);
                for(int n=0;n<4;n++){int i=n*stride;
                    v.add(new Vertex(new Vec3(Float.intBitsToFloat(data[i]),Float.intBitsToFloat(data[i+1]),Float.intBitsToFloat(data[i+2])),
                        Float.intBitsToFloat(data[i+4]),Float.intBitsToFloat(data[i+5])));
                }
                result.add(new Face(v,q.getDirection(),q.isTinted()?q.getTintIndex():-1));
            }
        }
        return result;
    }
    @Override public boolean shouldRender(MimicEntity e,Vec3 camera){return e.visualAnimating()&&BlockEntityRenderer.super.shouldRender(e,camera);}
    @Override public void render(MimicEntity e,float tick,PoseStack pose,MultiBufferSource buffers,int packed,int overlay){
        if(e.getLevel()==null||!e.visualAnimating())return;
        BlockState state=e.appearance();int light=lighting(e,packed);
        double age=e.transitionStart()<0?100:e.getLevel().getGameTime()+tick-e.transitionStart();
        int shaping=e.reshape()?14:0;
        // The normal chunk mesh takes over after the temporary transition.
        if(age>=shaping+24)return;
        age=Math.max(0,age);
        List<Face> faces=faces(state);
        if(faces.isEmpty()){ctx.getBlockRenderDispatcher().renderSingleBlock(state,pose,buffers,light,OverlayTexture.NO_OVERLAY);return;}
        Matrix4f matrix=pose.last().pose();
        TextureAtlasSprite silver=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(SILVER);
        RenderType silverType=RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS);
        if(age<shaping){
            // Disassemble into a deterministic cloud, then converge on points on the chosen model.
            cloud(e,faces,Math.clamp(age/14.,0.,1.),buffers.getBuffer(silverType),matrix,silver,light);
            return;
        }
        double progress=Math.clamp((age-shaping)/24.,0.,1.);
        double threshold=-.07+progress*1.14;
        // Texture transition is clipped in face-local diagonal space. A thin white frontier separates surfaces.
        for(Face face:faces){
            List<Vertex> base=face.verts;
            List<Vertex> original=clip(base,face.direction,threshold+.035,false);
            List<Vertex> done=clip(base,face.direction,threshold-.035,true);
            List<Vertex> white=clip(clip(base,face.direction,threshold-.035,false),face.direction,threshold+.035,true);
            if(original.size()>=3)polygon(buffers.getBuffer(silverType),matrix,original,face.direction,silver,0xffffff,light,false);
            if(done.size()>=3){
                int tint=face.tint<0?0xffffff:Minecraft.getInstance().getBlockColors().getColor(state,e.getLevel(),e.getBlockPos(),face.tint);
                if(tint<0)tint=0xffffff;
                polygon(buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state,false)),matrix,done,face.direction,null,tint,light,false);
            }
            if(white.size()>=3)polygon(buffers.getBuffer(RenderType.debugQuads()),matrix,white,face.direction,null,0xffffff,light,true);
        }
    }
    private static double sweep(Vec3 p,Direction d){
        return switch(d.getAxis()){
            case X->(p.y+p.z)*.5;case Y->(p.x+p.z)*.5;case Z->(p.x+p.y)*.5;
        };
    }
    private static List<Vertex> clip(List<Vertex> input,Direction dir,double edge,boolean lower){
        List<Vertex> result=new ArrayList<>();if(input.isEmpty())return result;
        Vertex a=input.getLast();double da=sweep(a.p,dir)-edge;boolean insideA=lower?da<=0:da>=0;
        for(Vertex b:input){
            double db=sweep(b.p,dir)-edge;boolean insideB=lower?db<=0:db>=0;
            if(insideA!=insideB)result.add(a.lerp(b,da/(da-db)));
            if(insideB)result.add(b);
            a=b;da=db;insideA=insideB;
        }return result;
    }
    private static void polygon(VertexConsumer out,Matrix4f m,List<Vertex> vertices,Direction d,TextureAtlasSprite silver,int color,int light,boolean white){
        // A triangle fan encoded as quads (duplicated final vertex); handles arbitrary clipped polygons.
        for(int i=1;i<vertices.size()-1;i++){
            vertex(out,m,vertices.getFirst(),d,silver,color,light,white);
            vertex(out,m,vertices.get(i),d,silver,color,light,white);
            vertex(out,m,vertices.get(i+1),d,silver,color,light,white);
            vertex(out,m,vertices.get(i+1),d,silver,color,light,white);
        }
    }
    private static void vertex(VertexConsumer out,Matrix4f m,Vertex v,Direction d,TextureAtlasSprite silver,int color,int light,boolean white){
        Vec3 p=v.p;
        if(white){
            p=p.add(d.getStepX()*.001,d.getStepY()*.001,d.getStepZ()*.001);
            out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(255,255,255,255);return;
        }
        float u=v.u,w=v.v;
        if(silver!=null){
            double a=d.getAxis()==Direction.Axis.X?p.z:p.x,b=d.getAxis()==Direction.Axis.Y?p.z:1-p.y;
            u=silver.getU0()+(silver.getU1()-silver.getU0())*(float)Math.clamp(a,0,1);
            w=silver.getV0()+(silver.getV1()-silver.getV0())*(float)Math.clamp(b,0,1);
        }
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor((color>>16)&255,(color>>8)&255,color&255,255)
            .setUv(u,w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(d.getStepX(),d.getStepY(),d.getStepZ());
    }
    private static void cloud(MimicEntity e,List<Face> faces,double t,VertexConsumer out,Matrix4f m,TextureAtlasSprite silver,int light){
        Random random=new Random(e.getBlockPos().asLong());
        for(int i=0;i<42;i++){
            Face f=faces.get(random.nextInt(faces.size()));
            Vec3 target=f.verts.get(0).p.lerp(f.verts.get(1).p,random.nextDouble())
                .lerp(f.verts.get(3).p.lerp(f.verts.get(2).p,random.nextDouble()),random.nextDouble());
            double x=random.nextDouble(),y=random.nextDouble(),z=random.nextDouble();
            switch(i%6){case 0->x=0;case 1->x=1;case 2->y=0;case 3->y=1;case 4->z=0;case 5->z=1;}
            Vec3 from=new Vec3(x,y,z);
            Vec3 scatter=new Vec3(.5+(random.nextDouble()-.5)*1.4,.5+(random.nextDouble()-.5)*1.4,.5+(random.nextDouble()-.5)*1.4);
            Vec3 pos=t<.48?from.lerp(scatter,t/.48):scatter.lerp(target,(t-.48)/.52);
            double radius=.024+.015*Math.sin(Math.PI*t);cube(out,m,silver,pos,radius,light);
        }
    }
    private static void cube(VertexConsumer out,Matrix4f m,TextureAtlasSprite s,Vec3 p,double r,int light){
        for(Direction d:Direction.values()){
            Vec3 n=Vec3.atLowerCornerOf(d.getNormal()),axis=Math.abs(n.y)>.5?new Vec3(1,0,0):new Vec3(0,1,0);
            Vec3 a=axis.cross(n).scale(r),b=n.cross(a),center=p.add(n.scale(r));
            List<Vertex> verts=List.of(new Vertex(center.subtract(a).subtract(b),s.getU0(),s.getV0()),
                new Vertex(center.add(a).subtract(b),s.getU1(),s.getV0()),new Vertex(center.add(a).add(b),s.getU1(),s.getV1()),
                new Vertex(center.subtract(a).add(b),s.getU0(),s.getV1()));
            polygon(out,m,verts,d,null,0xbac0c4,light,false);
        }
    }
}
