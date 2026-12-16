package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.MimicEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** Only recently changed mimics need client ticks. Finished blocks use the chunk model exclusively. */
public final class MimicVisuals{
    private static final Set<MimicEntity> ANIMATING=Collections.newSetFromMap(new IdentityHashMap<>());
    private MimicVisuals(){}
    public static void changed(MimicEntity e){
        Minecraft mc=Minecraft.getInstance();
        if(e.getLevel()==null||!e.getLevel().isClientSide)return;
        long age=e.getLevel().getGameTime()-e.transitionStart();
        boolean animate=e.transitionStart()>=0&&age>=-5&&age<(e.reshape()?38:24)&&mc.player!=null&&
            mc.player.distanceToSqr(Vec3.atCenterOf(e.getBlockPos()))<48*48;
        if(animate)ANIMATING.add(e);else ANIMATING.remove(e);
        e.refreshClientModel(animate);
    }
    static void tick(){
        Minecraft mc=Minecraft.getInstance();
        var iter=ANIMATING.iterator();
        while(iter.hasNext()){
            MimicEntity e=iter.next();
            if(e.isRemoved()||e.getLevel()!=mc.level||mc.level==null){iter.remove();continue;}
            long age=mc.level.getGameTime()-e.transitionStart();
            if(e.transitionStart()<0||age>=(e.reshape()?38:24)||mc.player==null||
                mc.player.distanceToSqr(Vec3.atCenterOf(e.getBlockPos()))>=48*48){
                iter.remove();e.refreshClientModel(false);
            }
        }
    }
}
