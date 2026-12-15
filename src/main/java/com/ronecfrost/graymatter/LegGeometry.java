package com.ronecfrost.graymatter;

import net.minecraft.world.phys.Vec3;

/** Shared visual geometry and view clearance: server checks the same curved limb the client draws. */
public final class LegGeometry {
    private LegGeometry(){}
    public static Vec3[] points(Vec3 body,double yaw,int i,Vec3 foot){
        boolean reserve=i>=4;
        double side=(reserve?i%2==0:i==0||i==3)?-1:1;
        boolean upper=i<2||i==4||i==5;
        Vec3 front=new Vec3(-Math.sin(yaw),0,Math.cos(yaw)),right=new Vec3(-front.z,0,front.x);
        Vec3 hip=body.add(0,reserve?(upper?1.17:.82):(upper?1.33:.98),0)
            .add(right.scale(side*(reserve?.27:.19))).subtract(front.scale(reserve?.12:.21));
        double span=hip.distanceTo(foot);
        Vec3 outward=new Vec3(foot.x-hip.x,0,foot.z-hip.z);
        if(outward.lengthSqr()<.01)outward=right.scale(side);
        outward=outward.normalize();
        Vec3 shoulder=hip.add(right.scale(side*((reserve?.82:.62)+Math.min(.42,span*.055))))
            .subtract(front.scale(.52)).add(0,upper?.48:-.10,0);
        double bend=foot.y>hip.y+.6?-.38:.64+Math.min(.6,span*.07);
        Vec3 knee=shoulder.lerp(foot,.36).add(outward.scale(.65+Math.min(1.25,span*.13))).add(0,bend,0);
        Vec3[] control={hip,shoulder,knee,foot},points=new Vec3[10];points[0]=hip;
        for(int part=0;part<3;part++){
            Vec3 a=control[Math.max(0,part-1)],b=control[part],c=control[part+1],d=control[Math.min(3,part+2)];
            for(int step=1;step<=3;step++)points[part*3+step]=curve(a,b,c,d,step/3.);
        }
        return points;
    }
    private static Vec3 curve(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double t){
        double t2=t*t,t3=t2*t;
        return b.scale(2).add(c.subtract(a).scale(t))
            .add(a.scale(2).subtract(b.scale(5)).add(c.scale(4)).subtract(d).scale(t2))
            .add(a.scale(-1).add(b.scale(3)).subtract(c.scale(3)).add(d).scale(t3)).scale(.5);
    }
    public static double width(int i){return .33-.18*i/8.;}
    /** A narrow protected viewing cone, plus an exclusion bubble at the camera itself. */
    public static double risk(Vec3 p,Vec3 eye,Vec3 look,double radius,double slope){
        Vec3 rel=p.subtract(eye);double depth=rel.dot(look),dist2=rel.lengthSqr();
        double near=.24+radius;
        double risk=dist2<near*near?1-Math.sqrt(dist2)/near:0;
        if(depth<0||depth>16)return risk;
        double cone=.12+radius+Math.min(1.65,depth*slope);
        double lateral2=Math.max(0,dist2-depth*depth);
        if(lateral2<cone*cone)risk=Math.max(risk,1-Math.sqrt(lateral2)/cone);
        return risk;
    }
    public static double obstruction(Vec3[] points,Vec3 eye,Vec3 look){
        double worst=0,sum=0;
        for(int i=0;i<9;i++){
            Vec3 a=points[i],b=points[i+1];
            int n=Math.clamp((int)Math.ceil(a.distanceTo(b)/.23),1,64);
            for(int k=0;k<=n;k++){
                double v=risk(a.lerp(b,k/(double)n),eye,look,width(i)*.72,.20);
                worst=Math.max(worst,v);sum+=v/n;
            }
        }
        return worst+Math.min(1,sum*.2);
    }
}
