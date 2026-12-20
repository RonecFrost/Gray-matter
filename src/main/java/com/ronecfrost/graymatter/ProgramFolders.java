package com.ronecfrost.graymatter;
import net.minecraft.nbt.*;
import java.util.*;

/** Reusable per-program directory metadata. Folder 0 is the unfiled root. */
public final class ProgramFolders {
    public static final int LIMIT=64,NAME_LIMIT=32;
    public record Folder(int id,String name){}
    private final Map<Integer,Folder> folders=new LinkedHashMap<>();
    private int next=1;
    public List<Folder> list(){return List.copyOf(folders.values());}
    public boolean exists(int id){return id==0||folders.containsKey(id);}
    public static String clean(String name,int max){
        if(name==null)return null;String value=name.strip();
        if(value.length()>max||value.chars().anyMatch(Character::isISOControl))return null;
        return value;
    }
    private boolean unique(String name,int except){return !name.isBlank()&&!name.equalsIgnoreCase("Unfiled")&&!name.equalsIgnoreCase("All routes")&&folders.values().stream().noneMatch(f->f.id()!=except&&f.name().equalsIgnoreCase(name));}
    public int create(String name){String n=clean(name,NAME_LIMIT);if(n==null||folders.size()>=LIMIT||!unique(n,0)||next==Integer.MAX_VALUE)return -1;int id=next++;folders.put(id,new Folder(id,n));return id;}
    public boolean rename(int id,String name){String n=clean(name,NAME_LIMIT);if(id<=0||!folders.containsKey(id)||n==null||!unique(n,id))return false;folders.put(id,new Folder(id,n));return true;}
    public boolean remove(int id){return id>0&&folders.remove(id)!=null;}
    CompoundTag save(){var tag=new CompoundTag();tag.putInt("Next",next);ListTag list=new ListTag();for(var f:folders.values()){var t=new CompoundTag();t.putInt("Id",f.id());t.putString("Name",f.name());list.add(t);}tag.put("Entries",list);return tag;}
    void load(CompoundTag tag){folders.clear();next=Math.max(1,tag.getInt("Next"));var list=tag.getList("Entries",Tag.TAG_COMPOUND);for(int i=0;i<Math.min(LIMIT,list.size());i++){var t=list.getCompound(i);int id=t.getInt("Id");String name=clean(t.getString("Name"),NAME_LIMIT);if(id<=0||id==Integer.MAX_VALUE||name==null||!unique(name,id)||folders.containsKey(id))continue;folders.put(id,new Folder(id,name));next=Math.max(next,id+1);}}
}
