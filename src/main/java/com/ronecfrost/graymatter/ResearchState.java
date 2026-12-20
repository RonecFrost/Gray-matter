package com.ronecfrost.graymatter;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** One physically backed library; active projects share computation, never bank idle RU. */
final class ResearchState {
    long completed,active;
    final int[] progress=new int[ResearchProject.values().length];
    int cpu,capacity,racks;
    boolean instant,unlimited;
    long reserved(){long bits=completed|active;for(var p:ResearchProject.values())if(progress[p.ordinal()]>0)bits|=p.bit();return bits;}
    int used(){return ResearchProject.memory(reserved());}
    boolean start(ResearchProject p){
        if(!p.available()||(completed&p.bit())!=0||!p.prerequisites(completed))return false;
        if((active&p.bit())!=0)return true;
        if(Long.bitCount(active)>=8||!unlimited&&ResearchProject.memory(reserved()|p.bit())>capacity)return false;
        active|=p.bit();
        if(instant){complete(p);}
        return true;
    }
    void pause(ResearchProject p){active&=~p.bit();}
    void complete(ResearchProject p){completed|=p.bit();active&=~p.bit();progress[p.ordinal()]=p.cost;}
    boolean advance(){
        if(active==0||!unlimited&&used()>capacity||cpu<=0&&!instant)return false;
        int count=Long.bitCount(active),share=Math.max(1,cpu/count);
        long running=active;
        for(var p:ResearchProject.values())if((running&p.bit())!=0){
            if(instant){complete(p);continue;}
            int i=p.ordinal();progress[i]=Math.min(p.cost,progress[i]+share);
            if(progress[i]>=p.cost)complete(p);
        }
        return true;
    }
    boolean importPrograms(long mask){
        mask&=ResearchProject.all();
        long next=completed|mask;
        if(!unlimited&&ResearchProject.memory(next|reserved())>capacity)return false;
        completed=next;active&=~completed;
        for(var p:ResearchProject.values())if((completed&p.bit())!=0)progress[p.ordinal()]=p.cost;
        return true;
    }
    CompoundTag save(){
        CompoundTag tag=new CompoundTag();
        for(var p:ResearchProject.values()){
            if(!p.available())continue;
            CompoundTag n=new CompoundTag();n.putBoolean("Done",(completed&p.bit())!=0);n.putBoolean("Running",(active&p.bit())!=0);n.putInt("Progress",progress[p.ordinal()]);tag.put(p.name(),n);
        }
        return tag;
    }
    void load(CompoundTag tag){
        completed=0;active=0;Arrays.fill(progress,0);
        for(var p:ResearchProject.values()){
            if(!p.available())continue;
            var n=tag.getCompound(p.name());progress[p.ordinal()]=Math.clamp(n.getInt("Progress"),0,p.cost);
            if(n.getBoolean("Done")){completed|=p.bit();progress[p.ordinal()]=p.cost;}
            else if(n.getBoolean("Running")&&Long.bitCount(active)<8)active|=p.bit();
        }
        for(var p:ResearchProject.values())if(!p.prerequisites(completed))active&=~p.bit();
    }
}
