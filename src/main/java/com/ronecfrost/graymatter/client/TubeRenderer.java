package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import java.util.*;

/** Square extrusion with two mitered 45-degree joints at every orthogonal turn. */
@EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class TubeRenderer implements BlockEntityRenderer<TubeSegmentEntity> {
    private static final ResourceLocation SHARED=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/conduit_shared");
    private static final Vec3 CENTER=new Vec3(.5,.5,.5);
    private static final Map<ConduitType,ResourceLocation> TEXTURES=new EnumMap<>(ConduitType.class);
    static{for(var t:ConduitType.values())TEXTURES.put(t,ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/conduit_"+t.key));}
    public TubeRenderer(BlockEntityRendererProvider.Context context){}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){event.registerBlockEntityRenderer(Industry.TUBE_ENTITY.get(),TubeRenderer::new);}
    @Override public int getViewDistance(){return 256;}
    private static Vec3 vector(Direction d){return Vec3.atLowerCornerOf(d.getNormal());}
    private record Mesh(BlockState state,ConduitType kind,Vec3[][] rings,double[] progression){}
    private static final Map<TubeSegmentEntity,Mesh> MESHES=new WeakHashMap<>();
    private static Mesh build(TubeSegmentEntity segment,List<Direction> dirs){
        var kind=segment.getBlockState().getValue(TubeSegmentBlock.TYPE);
        Vec3 av=vector(dirs.get(0)),dv=vector(dirs.get(1)),a=CENTER.add(av.scale(.5)),d=CENTER.add(dv.scale(.5));
        boolean straight=dirs.get(0).getOpposite()==dirs.get(1);
        // Larger radius gets a slightly shorter chamfer to leave face-aligned straight ends.
        double offset=.34;
        List<Vec3> corners=straight?List.of(a,d):List.of(a,CENTER.add(av.scale(offset)),CENTER.add(dv.scale(offset)),d);
        Vec3 plane=straight?(Math.abs(av.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)):av.cross(dv).normalize();
        Vec3[][] rings;List<Vec3> points=new ArrayList<>();List<Double> distances=new ArrayList<>();
        double total=TransportPath.length(corners),travel=0;points.add(a);distances.add(0.);
        // Integer subdivision preserves the exact chamfer vertices and supplies pulse strips.
        for(int k=1;k<corners.size();k++){
            Vec3 start=corners.get(k-1),end=corners.get(k);double len=start.distanceTo(end);
            int steps=Math.max(1,(int)Math.ceil(len*8));
            for(int j=1;j<=steps;j++){points.add(start.lerp(end,j/(double)steps));distances.add((travel+len*j/steps)/total);}
            travel+=len;
        }
        rings=new Vec3[points.size()][4];
        for(int i=0;i<points.size();i++){
            Vec3 pos=points.get(i),prev=i==0?points.get(1).subtract(pos).normalize():pos.subtract(points.get(i-1)).normalize();
            Vec3 next=i==points.size()-1?prev:points.get(i+1).subtract(pos).normalize();
            Vec3 tangent=prev.add(next).normalize(),u=plane.cross(tangent).normalize();
            double miter=1/Math.max(.75,tangent.dot(prev));Vec3 across=u.scale(kind.radius*miter),vertical=plane.scale(kind.radius);
            rings[i][0]=pos.subtract(across).subtract(vertical);
            rings[i][1]=pos.add(across).subtract(vertical);
            rings[i][2]=pos.add(across).add(vertical);
            rings[i][3]=pos.subtract(across).add(vertical);
        }
        return new Mesh(segment.getBlockState(),kind,rings,distances.stream().mapToDouble(Double::doubleValue).toArray());
    }
    private static void vertex(VertexConsumer out,Matrix4f mat,Vec3 p,Vec3 normal,float u,float v,int light,int overlay,int red,int blue){
        out.addVertex(mat,(float)p.x,(float)p.y,(float)p.z).setColor(red,255,blue,255).setUv(u,v).setOverlay(overlay).setLight(light).setNormal((float)normal.x,(float)normal.y,(float)normal.z);
    }
    private static double band(double lag){if(lag<-.13||lag>.81)return 0;return Math.max(0,1-Math.min(Math.abs(lag),Math.min(Math.abs(lag-.34),Math.abs(lag-.68)))/.13);}
    private static void box(VertexConsumer out,Matrix4f mat,TextureAtlasSprite sprite,double x,double y,double z,double X,double Y,double Z,int omit,int light,int overlay,int red,int blue){
        Vec3[] c={new Vec3(x,y,z),new Vec3(X,y,z),new Vec3(X,Y,z),new Vec3(x,Y,z),new Vec3(x,y,Z),new Vec3(X,y,Z),new Vec3(X,Y,Z),new Vec3(x,Y,Z)};
        for(Direction face:Direction.values()){
            if((omit&(1<<face.get3DDataValue()))!=0)continue;
            int[] corners=switch(face){case DOWN->new int[]{0,4,5,1};case UP->new int[]{3,2,6,7};case NORTH->new int[]{0,1,2,3};case SOUTH->new int[]{4,7,6,5};case WEST->new int[]{0,3,7,4};case EAST->new int[]{1,5,6,2};};
            Vec3 normal=vector(face);
            for(int i=0;i<4;i++)vertex(out,mat,c[corners[i]],normal,i==0||i==3?sprite.getU0():sprite.getU1(),i<2?sprite.getV0():sprite.getV1(),light,overlay,red,blue);
        }
    }
    private static void renderJunction(TubeSegmentEntity segment,List<Direction> dirs,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var state=segment.getBlockState();var kind=state.getValue(TubeSegmentBlock.TYPE);
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(state.getValue(TubeSegmentBlock.BUNDLED)?SHARED:TEXTURES.get(kind));
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();
        var pulse=TransportRenderer.tubePulse(segment.getBlockPos());double strength=pulse==null?0:band(pulse.head(partial));
        int red=(int)(255-160*strength),blue=(int)(255-110*strength),lit=strength>.05?LightTexture.FULL_BRIGHT:light;
        double lo=.5-kind.radius,hi=.5+kind.radius;
        // The central hub omits connected faces. Each square arm meets it flush, with no overlapping side quads.
        box(out,mat,sprite,lo,lo,lo,hi,hi,hi,TubeSegmentBlock.mask(state),lit,overlay,red,blue);
        for(Direction d:dirs){
            int omit=1<<d.getOpposite().get3DDataValue();
            switch(d){
                case WEST->box(out,mat,sprite,0,lo,lo,lo,hi,hi,omit,light,overlay,255,255);
                case EAST->box(out,mat,sprite,hi,lo,lo,1,hi,hi,omit,light,overlay,255,255);
                case DOWN->box(out,mat,sprite,lo,0,lo,hi,lo,hi,omit,light,overlay,255,255);
                case UP->box(out,mat,sprite,lo,hi,lo,hi,1,hi,omit,light,overlay,255,255);
                case NORTH->box(out,mat,sprite,lo,lo,0,hi,hi,lo,omit,light,overlay,255,255);
                case SOUTH->box(out,mat,sprite,lo,lo,hi,hi,hi,1,omit,light,overlay,255,255);
            }
        }
    }
    private static void rootLink(VertexConsumer out,Matrix4f mat,TextureAtlasSprite sprite,Vec3 a,Vec3 b,double radius,int light,int overlay){
        Vec3 normal=b.subtract(a).normalize(),u=normal.cross(Math.abs(normal.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize().scale(radius),v=normal.cross(u).normalize().scale(radius);
        Vec3[] offsets={u.add(v),v.subtract(u),u.add(v).scale(-1),u.subtract(v)};
        for(int i=0;i<4;i++){
            int j=(i+1)%4;Vec3 A=a.add(offsets[i]),B=a.add(offsets[j]),C=b.add(offsets[j]),D=b.add(offsets[i]);
            Vec3 n=B.subtract(A).cross(D.subtract(A)).normalize();
            vertex(out,mat,A,n,sprite.getU0(),sprite.getV0(),light,overlay,255,255);
            vertex(out,mat,B,n,sprite.getU1(),sprite.getV0(),light,overlay,255,255);
            vertex(out,mat,C,n,sprite.getU1(),sprite.getV1(),light,overlay,255,255);
            vertex(out,mat,D,n,sprite.getU0(),sprite.getV1(),light,overlay,255,255);
        }
    }
    private static void renderIntakes(TubeSegmentEntity segment,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(TEXTURES.get(ConduitType.DATA));
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();
        for(Direction d:Direction.values()){
            if((segment.intakeMask()&(1<<d.get3DDataValue()))==0)continue;
            Vec3 axis=vector(d),u=axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize(),v=axis.cross(u);
            for(int n=0;n<6;n++){
                double angle=n*Math.PI/3;Vec3 radial=u.scale(Math.cos(angle)).add(v.scale(Math.sin(angle)));
                Vec3 a=CENTER.add(axis.scale(.15)).add(radial.scale(.09));
                Vec3 b=CENTER.add(axis.scale(.34)).add(radial.scale(.13+(n%2)*.025));
                Vec3 c=CENTER.add(axis.scale(.48)).add(radial.scale(.21));
                Vec3 end=CENTER.add(axis.scale(.59+(n%3)*.055)).add(radial.scale(.24+(n%2)*.045));
                rootLink(out,mat,sprite,a,b,.046,light,overlay);
                rootLink(out,mat,sprite,b,c,.033,light,overlay);
                rootLink(out,mat,sprite,c,end,.022,light,overlay);
            }
        }
    }
    private static void collars(TubeSegmentEntity segment,List<Direction> dirs,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var state=segment.getBlockState();if(state.getValue(TubeSegmentBlock.TYPE)!=ConduitType.LIQUID||segment.getLevel()==null)return;
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(TEXTURES.get(ConduitType.LIQUID));
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();
        for(Direction d:dirs){
            if(!(segment.getLevel().getBlockEntity(segment.getBlockPos().relative(d)) instanceof MachineEntity m)||!m.bulkEndpoint())continue;
            Vec3 axis=vector(d),u=axis.cross(Math.abs(axis.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize(),v=axis.cross(u);
            Vec3[] corners={u.add(v),v.subtract(u),u.add(v).scale(-1),u.subtract(v)};
            Vec3 a=CENTER.add(axis.scale(.30)),b=CENTER.add(axis.scale(.499));
            for(int i=0;i<4;i++){int j=(i+1)%4;Vec3 A=a.add(corners[i].scale(.225)),B=a.add(corners[j].scale(.225)),C=b.add(corners[j].scale(.33)),D=b.add(corners[i].scale(.33));
                Vec3 normal=B.subtract(A).cross(D.subtract(A)).normalize();vertex(out,mat,A,normal,sprite.getU0(),sprite.getV0(),light,overlay,255,255);vertex(out,mat,B,normal,sprite.getU1(),sprite.getV0(),light,overlay,255,255);vertex(out,mat,C,normal,sprite.getU1(),sprite.getV1(),light,overlay,255,255);vertex(out,mat,D,normal,sprite.getU0(),sprite.getV1(),light,overlay,255,255);
            }
        }
    }
    @Override public void render(TubeSegmentEntity segment,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var directions=TubeSegmentBlock.directions(segment.getBlockState());
        collars(segment,directions,pose,buffers,light,overlay);
        if(directions.size()!=2){renderJunction(segment,directions,partial,pose,buffers,light,overlay);return;}
        Mesh mesh=MESHES.get(segment);
        if(mesh==null||mesh.state()!=segment.getBlockState()){
            mesh=build(segment,directions);MESHES.put(segment,mesh);
        }
        var pulse=TransportRenderer.tubePulse(segment.getBlockPos());
        double head=pulse==null?Double.NEGATIVE_INFINITY:pulse.head(partial);
        boolean reverse=pulse!=null&&pulse.reversed(TubeSegmentBlock.directions(segment.getBlockState()));
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(segment.getBlockState().getValue(TubeSegmentBlock.BUNDLED)?SHARED:TEXTURES.get(mesh.kind()));
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();
        float spanV=sprite.getV1()-sprite.getV0();
        for(int i=1;i<mesh.rings().length;i++){
            double f0=mesh.progression()[i-1],f1=mesh.progression()[i],along=(f0+f1)*.5-.5;if(reverse)along=-along;
            double strength=pulse==null?0:band(head-along);
            int red=(int)(255-220*strength),blue=(int)(255-150*strength);
            int illumination=strength>.05?LightTexture.FULL_BRIGHT:light;
            float v0=sprite.getV0()+spanV*(float)f0,v1=sprite.getV0()+spanV*(float)f1;
            for(int k=0;k<4;k++){
                int j=(k+1)%4;Vec3 a=mesh.rings()[i-1][k],b=mesh.rings()[i-1][j],c=mesh.rings()[i][j],d=mesh.rings()[i][k];
                Vec3 normal=b.subtract(a).cross(d.subtract(a)).normalize();
                vertex(out,mat,a,normal,sprite.getU0(),v0,illumination,overlay,red,blue);
                vertex(out,mat,b,normal,sprite.getU1(),v0,illumination,overlay,red,blue);
                vertex(out,mat,c,normal,sprite.getU1(),v1,illumination,overlay,red,blue);
                vertex(out,mat,d,normal,sprite.getU0(),v1,illumination,overlay,red,blue);
            }
        }
    }
}
