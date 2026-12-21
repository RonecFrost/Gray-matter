package com.ronecfrost.graymatter.client;

import java.util.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Draw only selection lines without depth testing. Never clear or modify the world's depth buffer. */
final class SelectionXray {
    record Outline(AABB box,float r,float g,float b,float alpha,boolean grid){}
    static void render(Matrix4f matrix,Vec3 camera,List<Outline> outlines){
        if(outlines.isEmpty())return;
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        try{
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf=Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
            for(Outline o:outlines)box(buf,matrix,o.box.move(-camera.x,-camera.y,-camera.z),o);
            BufferUploader.drawWithShader(buf.buildOrThrow());
        }finally{
            RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.disableBlend();
        }
    }
    static void path(Matrix4f matrix,Vec3 camera,List<Vec3> points){
        if(points.size()<2)return;
        RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();RenderSystem.depthMask(false);
        try{
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buf=Tesselator.getInstance().begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
            var color=new Outline(new AABB(0,0,0,0,0,0),1f,.8f,.25f,.9f,false);
            for(int i=1;i<points.size();i++){var a=points.get(i-1).subtract(camera);var b=points.get(i).subtract(camera);line(buf,matrix,a.x,a.y,a.z,b.x,b.y,b.z,color,.9f);}
            BufferUploader.drawWithShader(buf.buildOrThrow());
        }finally{RenderSystem.depthMask(true);RenderSystem.enableDepthTest();RenderSystem.disableBlend();}
    }
    private static void line(BufferBuilder b,Matrix4f m,double x,double y,double z,double xx,double yy,double zz,Outline o,float alpha){
        b.addVertex(m,(float)x,(float)y,(float)z).setColor(o.r,o.g,o.b,alpha);
        b.addVertex(m,(float)xx,(float)yy,(float)zz).setColor(o.r,o.g,o.b,alpha);
    }
    private static void box(BufferBuilder b,Matrix4f m,AABB a,Outline o){
        double x=a.minX,y=a.minY,z=a.minZ,X=a.maxX,Y=a.maxY,Z=a.maxZ;
        for(double yy:new double[]{y,Y})for(double zz:new double[]{z,Z})line(b,m,x,yy,zz,X,yy,zz,o,o.alpha);
        for(double xx:new double[]{x,X})for(double zz:new double[]{z,Z})line(b,m,xx,y,zz,xx,Y,zz,o,o.alpha);
        for(double xx:new double[]{x,X})for(double yy:new double[]{y,Y})line(b,m,xx,yy,z,xx,yy,Z,o,o.alpha);
        if(!o.grid)return;
        // Draw one-block ticks across all six boundary faces, not thousands of internal voxel edges.
        float alpha=o.alpha*.43f;
        for(double xx=x+1;xx<X-.01;xx++){
            for(double yy:new double[]{y,Y})line(b,m,xx,yy,z,xx,yy,Z,o,alpha);
            for(double zz:new double[]{z,Z})line(b,m,xx,y,zz,xx,Y,zz,o,alpha);
        }
        for(double yy=y+1;yy<Y-.01;yy++){
            for(double xx:new double[]{x,X})line(b,m,xx,yy,z,xx,yy,Z,o,alpha);
            for(double zz:new double[]{z,Z})line(b,m,x,yy,zz,X,yy,zz,o,alpha);
        }
        for(double zz=z+1;zz<Z-.01;zz++){
            for(double xx:new double[]{x,X})line(b,m,xx,y,zz,xx,Y,zz,o,alpha);
            for(double yy:new double[]{y,Y})line(b,m,x,yy,zz,X,yy,zz,o,alpha);
        }
    }
}

