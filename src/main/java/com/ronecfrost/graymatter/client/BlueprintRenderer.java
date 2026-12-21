package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.BlueprintData;
import com.ronecfrost.graymatter.ConstructionSpace;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Client-only translucent baked-model geometry; no world mutation or block entities. */
final class BlueprintRenderer{
    private record Quad(float[] vertices,Direction normal,Direction culledSide,int tint){}
    private static final Map<BlockState,List<Quad>> CACHE=new HashMap<>();
    private static Object level,models;
    private static final int MAX_CELLS=8192,MAX_QUADS=50000,MAX_MARKERS=512;
    private record Section(int x,int y,int z,List<Map.Entry<BlockPos,BlockState>> cells){}
    private record Near(Section section,double distance){}
    private static BlueprintData.Plan indexed;
    private static List<Section> sections=List.of();
    private static List<Map.Entry<BlockPos,BlockState>> visible=List.of();
    private static BlockPos visibleOrigin;
    private static Vec3 visibleCamera;
    static void reset(){indexed=null;sections=List.of();visible=List.of();visibleOrigin=null;visibleCamera=null;CACHE.clear();}
    private static double distanceToBox(Vec3 p,double x,double y,double z,double maxX,double maxY,double maxZ){
        double dx=Math.max(0,Math.max(x-p.x,p.x-maxX)),dy=Math.max(0,Math.max(y-p.y,p.y-maxY)),dz=Math.max(0,Math.max(z-p.z,p.z-maxZ));
        return dx*dx+dy*dy+dz*dz;
    }
    private static double cellDistance(BlockPos rel,BlockPos origin,Vec3 cam){
        double dx=origin.getX()+rel.getX()+.5-cam.x,dy=origin.getY()+rel.getY()+.5-cam.y,dz=origin.getZ()+rel.getZ()+.5-cam.z;
        return dx*dx+dy*dy+dz*dz;
    }
    /** Index once per orientation; only nearby, bounded sections are sorted/rendered per view. */
    private static List<Map.Entry<BlockPos,BlockState>> visibleCells(BlueprintData.Plan plan,BlockPos origin,Vec3 cam){
        if(indexed!=plan){
            Map<Integer,List<Map.Entry<BlockPos,BlockState>>> groups=new HashMap<>();
            for(var e:plan.blocks().entrySet()){
                BlockPos p=e.getKey();int key=(p.getX()>>4)|((p.getY()>>4)<<5)|((p.getZ()>>4)<<10);
                groups.computeIfAbsent(key,ignored->new ArrayList<>()).add(e);
            }
            List<Section> next=new ArrayList<>();
            for(var e:groups.entrySet()){int key=e.getKey();next.add(new Section((key&31)*16,((key>>>5)&31)*16,((key>>>10)&31)*16,e.getValue()));}
            indexed=plan;sections=next;visibleOrigin=null;visible=List.of();
        }
        if(origin.equals(visibleOrigin)&&visibleCamera!=null&&visibleCamera.distanceToSqr(cam)<16)return visible;
        List<Near> nearby=new ArrayList<>();
        for(Section section:sections){
            double x=origin.getX()+section.x,y=origin.getY()+section.y,z=origin.getZ()+section.z;
            double distance=distanceToBox(cam,x,y,z,x+16,y+16,z+16);
            if(distance<=128*128)nearby.add(new Near(section,distance));
        }
        nearby.sort(Comparator.comparingDouble(Near::distance));
        List<Map.Entry<BlockPos,BlockState>> cells=new ArrayList<>(Math.min(MAX_CELLS,plan.blocks().size()));
        for(Near near:nearby){
            for(var e:near.section.cells){
                if(cellDistance(e.getKey(),origin,cam)<=128*128)cells.add(e);
                if(cells.size()>=MAX_CELLS)break;
            }
            if(cells.size()>=MAX_CELLS)break;
        }
        cells.sort(Comparator.comparingDouble((Map.Entry<BlockPos,BlockState> e)->cellDistance(e.getKey(),origin,cam)).reversed());
        visible=List.copyOf(cells);visibleOrigin=origin.immutable();visibleCamera=cam;return visible;
    }
    private static List<Quad> quads(Minecraft mc,BlockState state){
        return CACHE.computeIfAbsent(state,s->{
            List<Quad> result=new ArrayList<>();
            if(s.getRenderShape()!=RenderShape.MODEL)return result;
            try{
                var model=mc.getBlockRenderer().getBlockModel(s);
                for(int i=0;i<=6;i++){
                    Direction side=i==6?null:Direction.values()[i];
                    for(BakedQuad q:model.getQuads(s,side,RandomSource.create(42))){
                        int[] data=q.getVertices();int stride=data.length/4;if(stride<6)continue;
                        float[] vertices=new float[20];
                        for(int n=0;n<4;n++){
                            int a=n*stride,b=n*5;
                            vertices[b]=Float.intBitsToFloat(data[a]);vertices[b+1]=Float.intBitsToFloat(data[a+1]);vertices[b+2]=Float.intBitsToFloat(data[a+2]);
                            vertices[b+3]=Float.intBitsToFloat(data[a+4]);vertices[b+4]=Float.intBitsToFloat(data[a+5]);
                        }
                        result.add(new Quad(vertices,q.getDirection(),side,q.isTinted()?q.getTintIndex():-1));
                    }
                }
            }catch(RuntimeException ignored){result.clear();}
            return List.copyOf(result);
        });
    }
    static void render(RenderLevelStageEvent event,BlockPos origin,BlueprintData.Plan plan,boolean positioned){
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||plan==null||origin==null)return;
        if(level!=mc.level||models!=mc.getModelManager()){reset();level=mc.level;models=mc.getModelManager();}
        if(CACHE.size()>8192)CACHE.clear();
        Vec3 cam=event.getCamera().getPosition();
        BlockPos size=plan.size();
        AABB bounds=new AABB(origin.getX(),origin.getY(),origin.getZ(),origin.getX()+size.getX(),origin.getY()+size.getY(),origin.getZ()+size.getZ());
        if(distanceToBox(cam,bounds.minX,bounds.minY,bounds.minZ,bounds.maxX,bounds.maxY,bounds.maxZ)>160*160)return;
        var buffer=mc.renderBuffers().bufferSource();var pose=event.getPoseStack();Matrix4f matrix=pose.last().pose();
        RenderType type=RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS);
        VertexConsumer out=buffer.getBuffer(type);
        var cells=visibleCells(plan,origin,cam);
        List<BlockPos> fallback=new ArrayList<>(),blocked=new ArrayList<>();int emitted=0;
        for(var cell:cells){
            BlockPos rel=cell.getKey(),pos=origin.offset(rel);BlockState state=cell.getValue();
            if(Vec3.atCenterOf(pos).distanceToSqr(cam)>128*128)continue;
            boolean loaded=mc.level.hasChunkAt(pos),conflict=!loaded||!ConstructionSpace.open(mc.level.getBlockState(pos));
            if(conflict&&blocked.size()<MAX_MARKERS)blocked.add(pos);
            List<Quad> faces=quads(mc,state);
            if(faces.isEmpty()){if(fallback.size()<MAX_MARKERS)fallback.add(pos);continue;}
            float bx=(float)(pos.getX()-cam.x),by=(float)(pos.getY()-cam.y),bz=(float)(pos.getZ()-cam.z);
            for(Quad q:faces){
                if(emitted>=MAX_QUADS)break;
                if(q.culledSide!=null){
                    BlockState other=plan.blocks().get(rel.relative(q.culledSide));
                    // Suppress internal faces of occluding blocks; retain stairs, fences, glass, etc.
                    if(other!=null&&other.canOcclude()&&other.isCollisionShapeFullBlock(mc.level,pos.relative(q.culledSide)))continue;
                }
                int tint=q.tint<0||!loaded?0xffffff:mc.getBlockColors().getColor(state,mc.level,pos,q.tint);
                emitted++;
                if(tint<0)tint=0xffffff;
                int red=(tint>>16)&255,green=(tint>>8)&255,blue=tint&255;
                if(conflict){red=Math.max(190,red);green=BlueprintLibrary.constructionMode>0?Math.max(120,green/2):green/2;blue=blue/2;}
                else{red=(int)(red*.84);green=(int)(green*.98);blue=Math.min(255,(int)(blue*.95+12));}
                Direction d=q.normal;float[] v=q.vertices;
                for(int i=0;i<20;i+=5){
                    out.addVertex(matrix,bx+v[i],by+v[i+1],bz+v[i+2]).setColor(red,green,blue,positioned?115:95)
                        .setUv(v[i+3],v[i+4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(d.getStepX(),d.getStepY(),d.getStepZ());
                }
            }
            if(emitted>=MAX_QUADS)break;
        }
        buffer.endBatch(type);
        VertexConsumer lines=buffer.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose,lines,bounds.inflate(.008).move(-cam.x,-cam.y,-cam.z),positioned?.95f:.35f,positioned?.78f:.9f,positioned?.3f:1f,.8f);
        for(BlockPos p:fallback)LevelRenderer.renderLineBox(pose,lines,new AABB(p).inflate(.003).move(-cam.x,-cam.y,-cam.z),.4f,.85f,1f,.65f);
        for(BlockPos p:blocked)LevelRenderer.renderLineBox(pose,lines,new AABB(p).inflate(.004).move(-cam.x,-cam.y,-cam.z),1f,BlueprintLibrary.constructionMode>0?.65f:.3f,.2f,.8f);
        buffer.endBatch(RenderType.lines());
    }
}

