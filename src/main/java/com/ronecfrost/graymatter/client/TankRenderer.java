package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.joml.Matrix4f;
import java.util.*;
import javax.imageio.ImageIO;

/** The glass/frame remains a baked block. Only its synchronized fill volume is rendered here. */
@EventBusSubscriber(modid=GrayMatter.ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class TankRenderer implements BlockEntityRenderer<MachineEntity>{
    private static final ResourceLocation GRAINS=ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"block/conduit_items");
    private static final Map<String,Integer> PALETTE=new HashMap<>();
    public TankRenderer(BlockEntityRendererProvider.Context context){}
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event){event.registerBlockEntityRenderer(Industry.ENTITY.get(),TankRenderer::new);}
    @Override public int getViewDistance(){return 256;}
    private static int dominant(String key,MachineEntity tank){
        if(key.equals("!nanites"))return 0xdce8ee;
        if(key.startsWith("!fluid:")){if(key.endsWith(":water")||key.endsWith(":flowing_water"))return 0x488be0;if(key.endsWith(":lava")||key.endsWith(":flowing_lava"))return 0xef6e23;return 0x8da8ba;}
        var id=ResourceLocation.tryParse(key);if(id==null)return 0x9caab4;
        // Read the texture from the active resource pack once per material; ignore transparent pixels and dark outlines.
        for(String directory:List.of("item","block")){
            var location=ResourceLocation.fromNamespaceAndPath(id.getNamespace(),"textures/"+directory+"/"+id.getPath()+".png");
            try{
                var resource=Minecraft.getInstance().getResourceManager().getResource(location);if(resource.isEmpty())continue;
                try(var in=resource.get().open()){
                    var img=ImageIO.read(in);if(img==null)continue;int[] count=new int[512],rs=new int[512],gs=new int[512],bs=new int[512];
                    int stride=Math.max(1,Math.max(img.getWidth(),img.getHeight())/64);
                    for(int y=0;y<img.getHeight();y+=stride)for(int x=0;x<img.getWidth();x+=stride){
                        int p=img.getRGB(x,y);if((p>>>24)<128)continue;
                        int r=p>>16&255,g=p>>8&255,b=p&255;if(Math.max(r,Math.max(g,b))<35)continue;
                        int bucket=(r>>5)*64+(g>>5)*8+(b>>5);count[bucket]++;rs[bucket]+=r;gs[bucket]+=g;bs[bucket]+=b;
                    }
                    int best=0;for(int i=1;i<count.length;i++)if(count[i]>count[best])best=i;
                    if(count[best]>0){int n=count[best];return (Math.max(28,rs[best]/n)<<16)|(Math.max(28,gs[best]/n)<<8)|Math.max(28,bs[best]/n);}
                }
            }catch(Exception ignored){}
        }
        var item=BuiltInRegistries.ITEM.get(id);
        if(item instanceof BlockItem block&&tank!=null&&tank.getLevel()!=null){int color=block.getBlock().defaultBlockState().getMapColor(tank.getLevel(),tank.getBlockPos()).col;if(color!=0)return color;}
        int hash=key.hashCode();return (104+(hash&63))<<16|(104+((hash>>>6)&63))<<8|(104+((hash>>>12)&63));
    }
    static int color(String key){return color(key,null);}
    private static int color(String key,MachineEntity tank){
        if(PALETTE.size()>1024)PALETTE.clear();return PALETTE.computeIfAbsent(key,k->dominant(k,tank));
    }
    private static void vertex(VertexConsumer out,Matrix4f mat,TextureAtlasSprite sprite,Vec3 p,Vec3 normal,float u,float v,int light,int overlay,int rgb){
        out.addVertex(mat,(float)p.x,(float)p.y,(float)p.z).setColor(rgb>>16&255,rgb>>8&255,rgb&255,255).setUv(sprite.getU0()+(sprite.getU1()-sprite.getU0())*u,sprite.getV0()+(sprite.getV1()-sprite.getV0())*v).setOverlay(overlay).setLight(light).setNormal((float)normal.x,(float)normal.y,(float)normal.z);
    }
    private static void quad(VertexConsumer out,Matrix4f mat,TextureAtlasSprite sprite,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 normal,float v,int light,int overlay,int color){
        vertex(out,mat,sprite,a,normal,0,v,light,overlay,color);vertex(out,mat,sprite,b,normal,1,v,light,overlay,color);
        vertex(out,mat,sprite,c,normal,1,0,light,overlay,color);vertex(out,mat,sprite,d,normal,0,0,light,overlay,color);
    }
    @Override public void render(MachineEntity tank,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        if(!tank.displaysTank())return;int fill=tank.tankVisualFill();String key=tank.tankVisualKey();if(fill<=0||key.isEmpty())return;
        var state=tank.getBlockState();double x=MachineBlock.joinedSide(state,Direction.WEST)?.001:.085,X=MachineBlock.joinedSide(state,Direction.EAST)?.999:.915;
        double z=MachineBlock.joinedSide(state,Direction.NORTH)?.001:.085,Z=MachineBlock.joinedSide(state,Direction.SOUTH)?.999:.915;
        double y=MachineBlock.joinedSide(state,Direction.DOWN)?.001:.085,Y=MachineBlock.joinedSide(state,Direction.UP)?.999:.915;
        double height=Math.max(.018,(Y-y)*fill/64.0),top=y+height,cut=.10;
        double[][] shape={{x+cut,z},{X-cut,z},{X,z+cut},{X,Z-cut},{X-cut,Z},{x+cut,Z},{x,Z-cut},{x,z+cut}};
        var sprite=Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(GRAINS);
        var out=buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));var mat=pose.last().pose();int tint=color(key,tank);
        Vec3 center=new Vec3(.5,top,.5);Vec3 bottom=new Vec3(.5,y,.5);
        for(int i=0;i<8;i++){
            int j=(i+1)%8;Vec3 a=new Vec3(shape[i][0],y,shape[i][1]),b=new Vec3(shape[j][0],y,shape[j][1]);
            Vec3 c=new Vec3(b.x,top,b.z),d=new Vec3(a.x,top,a.z);Vec3 normal=d.subtract(a).cross(b.subtract(a)).normalize();
            quad(out,mat,sprite,a,b,c,d,normal,(float)Math.min(1,height),light,overlay,tint);
            quad(out,mat,sprite,center,d,c,center,new Vec3(0,1,0),1,light,overlay,tint);
            quad(out,mat,sprite,bottom,b,a,bottom,new Vec3(0,-1,0),1,light,overlay,tint);
        }
    }
}
