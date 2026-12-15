package com.ronecfrost.graymatter;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

/** Pure shared geometry: the client preview and server use exactly the same voxel set. */
public enum BuildShape {
    SINGLE("Single"), LINE("Line"), PLANE("Plane"), SOLID("Cuboid"), HOLLOW("Hollow"),
    SPHERE("Sphere"), CYLINDER("Cylinder"), SELECT("Select"), RECLAIM("Reclaim"), DELETE("Delete area"), MOVEMENT("Movement"), AREA("Areas"), MINE("Mine"), MIMIC("Mimic"), ROTATE("State brush"), UNMIMIC("Unmimic");
    public final String label;
    BuildShape(String label) { this.label = label; }
    public boolean removing() { return this == RECLAIM || this == DELETE || this == MINE; }
    public boolean drag() { return this != SINGLE && this != RECLAIM && this != DELETE && this != MOVEMENT && this != SELECT && this != MINE && !appearanceTool(); }
    public boolean appearanceTool(){return this==MIMIC||this==ROTATE||this==UNMIMIC;}
    public static final int MAX_AXIS = 24, MAX_BLOCKS = 4096;
    public static boolean validBounds(BlockPos a, BlockPos b) {
        return Math.abs((long)a.getX()-b.getX()) < MAX_AXIS &&
            Math.abs((long)a.getY()-b.getY()) < MAX_AXIS &&
            Math.abs((long)a.getZ()-b.getZ()) < MAX_AXIS;
    }
    public List<BlockPos> blocks(BlockPos a, BlockPos b) {
        if (!validBounds(a,b)) return List.of();
        if (this == SINGLE || this == RECLAIM || appearanceTool()) return List.of(a);
        List<BlockPos> out = new ArrayList<>();
        int dx = b.getX()-a.getX(), dy=b.getY()-a.getY(), dz=b.getZ()-a.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        if (this == LINE) {
            for(int n=0;n<=steps;n++) {
                double t=steps==0?0:(double)n/steps;
                out.add(a.offset((int)Math.round(dx*t),(int)Math.round(dy*t),(int)Math.round(dz*t)));
            }
            return out;
        }
        int x0=Math.min(a.getX(),b.getX()), x1=Math.max(a.getX(),b.getX());
        int y0=Math.min(a.getY(),b.getY()), y1=Math.max(a.getY(),b.getY());
        int z0=Math.min(a.getZ(),b.getZ()), z1=Math.max(a.getZ(),b.getZ());
        if (this == PLANE) {
            if (Math.abs(dx)<=Math.abs(dy)&&Math.abs(dx)<=Math.abs(dz)) x0=x1=a.getX();
            else if (Math.abs(dy)<=Math.abs(dz)) y0=y1=a.getY();
            else z0=z1=a.getZ();
        }
        double cx=(x0+x1)*.5,cy=(y0+y1)*.5,cz=(z0+z1)*.5;
        double rx=(x1-x0+1)*.5,ry=(y1-y0+1)*.5,rz=(z1-z0+1)*.5;
        for(int y=y0;y<=y1;y++) for(int x=x0;x<=x1;x++) for(int z=z0;z<=z1;z++) {
            if(this==HOLLOW && x!=x0&&x!=x1&&y!=y0&&y!=y1&&z!=z0&&z!=z1) continue;
            if(this==SPHERE||this==CYLINDER) {
                double nx=(x-cx)/rx,ny=(y-cy)/ry,nz=(z-cz)/rz;
                if(nx*nx+nz*nz+(this==SPHERE?ny*ny:0)>1) continue;
            }
            out.add(new BlockPos(x,y,z));
        }
        return out;
    }
}
