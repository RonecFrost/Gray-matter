package com.ronecfrost.graymatter.client;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import com.google.gson.*;
import com.ronecfrost.graymatter.BuildShape;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Private tablet markers, stored per player/world/dimension. Server operations still validate all positions. */
final class AreaStore {
    record Area(int id,String name,BlockPos a,BlockPos b){
        AABB box(){return new AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);}
        String dimensions(){return AreaStore.dimensions(a,b);}
        int volume(){return (Math.abs(a.getX()-b.getX())+1)*(Math.abs(a.getY()-b.getY())+1)*(Math.abs(a.getZ()-b.getZ())+1);}
    }
    static String dimensions(BlockPos a,BlockPos b){
        return (Math.abs((long)a.getX()-b.getX())+1)+" x "+(Math.abs((long)a.getY()-b.getY())+1)+" x "+(Math.abs((long)a.getZ()-b.getZ())+1);
    }
    static final List<Area> areas=new ArrayList<>();
    static Area selected;
    static final LinkedHashSet<Area> selectedAreas=new LinkedHashSet<>();
    static final LinkedHashSet<BlockPos> selectedBlocks=new LinkedHashSet<>();
    static final int MAX_TARGETS=128;
    private record Snapshot(List<Area> areas,List<Area> selected,List<BlockPos> blocks,int next){}
    private static final ArrayDeque<Snapshot> undo=new ArrayDeque<>();
    static void checkpoint(){undo.addLast(new Snapshot(List.copyOf(areas),List.copyOf(selectedAreas),List.copyOf(selectedBlocks),next));while(undo.size()>32)undo.removeFirst();ControllerClient.noteAreaEdit();}
    static boolean undo(){if(undo.isEmpty())return false;Snapshot s=undo.removeLast();areas.clear();areas.addAll(s.areas);selectedAreas.clear();selectedAreas.addAll(s.selected);selected=selectedAreas.isEmpty()?null:selectedAreas.getLast();selectedBlocks.clear();selectedBlocks.addAll(s.blocks);next=s.next;save();return true;}
    static boolean isSelected(Area a){return selectedAreas.contains(a);}
    static int count(){return selectedAreas.size();}
    static boolean hasSelection(){return !selectedAreas.isEmpty()||!selectedBlocks.isEmpty();}
    static int targetCount(){return selectedAreas.size()+selectedBlocks.size();}
    static List<com.ronecfrost.graymatter.RegionCommand.Region> regions(){
        List<com.ronecfrost.graymatter.RegionCommand.Region> result=new ArrayList<>();
        for(Area a:selectedAreas)result.add(new com.ronecfrost.graymatter.RegionCommand.Region(a.a,a.b));
        for(BlockPos p:selectedBlocks)result.add(new com.ronecfrost.graymatter.RegionCommand.Region(p,p));
        return result;
    }
    static String summary(){
        if(count()==1&&selectedBlocks.isEmpty())return selected.name()+" | "+selected.dimensions();
        if(count()==0&&selectedBlocks.size()==1)return "Block "+selectedBlocks.getFirst().toShortString();
        if(!hasSelection())return "No selection";
        return count()+" area(s) | "+selectedBlocks.size()+" block(s)";
    }
    private static Path path;
    private static String key="";
    private static int next=1;
    private static final Gson GSON=new GsonBuilder().setPrettyPrinting().create();
    static void sync(Minecraft mc){
        String k="";
        if(mc.level!=null&&mc.player!=null){
            String source=mc.getSingleplayerServer()!=null?mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().toString():
                mc.getCurrentServer()!=null?mc.getCurrentServer().ip:"local";
            k=source+"|"+mc.player.getUUID()+"|"+mc.level.dimension().location();
        }
        if(k.equals(key))return;
        key=k;areas.clear();selectedAreas.clear();undo.clear();selected=null;selectedBlocks.clear();path=null;next=1;
        if(k.isEmpty())return;
        try{
            String name=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(k.getBytes(StandardCharsets.UTF_8)));
            path=mc.gameDirectory.toPath().resolve("graymatter").resolve("areas").resolve(name+".json");
            if(!Files.isRegularFile(path))return;
            JsonArray array=JsonParser.parseString(Files.readString(path)).getAsJsonArray();
            for(JsonElement e:array){
                JsonObject o=e.getAsJsonObject();int id=o.get("id").getAsInt();
                BlockPos a=BlockPos.of(o.get("a").getAsLong()),b=BlockPos.of(o.get("b").getAsLong());
                if(id<=0||!BuildShape.validBounds(a,b)||BuildShape.SOLID.blocks(a,b).size()>BuildShape.MAX_BLOCKS)continue;
                areas.add(new Area(id,o.get("name").getAsString(),a,b));next=Math.max(next,id+1);
                if(areas.size()>=128)break;
            }
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Could not load Gray Matter areas",e);}
    }
    static Area add(BlockPos a,BlockPos b){
        if(areas.size()>=128)return null;
        checkpoint();int id=next++;Area area=new Area(id,"Area "+id,a.immutable(),b.immutable());
        areas.add(area);selectRaw(area);save();return area;
    }
    private static void selectRaw(Area a){selectedAreas.clear();selectedAreas.add(a);selected=a;selectedBlocks.clear();}
    static void select(Area a){if(selectedAreas.size()==1&&selectedAreas.contains(a)&&selectedBlocks.isEmpty())return;checkpoint();selectRaw(a);}
    static void toggle(Area a){
        if(!selectedAreas.contains(a)&&targetCount()>=MAX_TARGETS){ControllerClient.notifyPlayer("Selection limit: 128 targets");return;}
        checkpoint();if(!selectedAreas.remove(a))selectedAreas.add(a);selected=selectedAreas.isEmpty()?null:selectedAreas.getLast();
    }
    static void selectBlock(BlockPos p){
        if(selectedBlocks.size()==1&&selectedBlocks.contains(p)&&selectedAreas.isEmpty())return;
        checkpoint();selectedAreas.clear();selected=null;selectedBlocks.clear();selectedBlocks.add(p.immutable());
    }
    static void toggleBlock(BlockPos p){
        if(!selectedBlocks.contains(p)&&targetCount()>=MAX_TARGETS){ControllerClient.notifyPlayer("Selection limit: 128 targets");return;}
        checkpoint();if(!selectedBlocks.remove(p))selectedBlocks.add(p.immutable());
    }
    static void clear(){if(!hasSelection())return;checkpoint();selectedAreas.clear();selected=null;selectedBlocks.clear();}
    static void remove(Area a){if(!areas.contains(a))return;checkpoint();areas.remove(a);selectedAreas.remove(a);selected=selectedAreas.isEmpty()?null:selectedAreas.getLast();save();}
    static void removeSelected(){if(selectedAreas.isEmpty())return;checkpoint();areas.removeAll(selectedAreas);selectedAreas.clear();selected=null;save();}
    static Area pick(Vec3 eye,Vec3 end,double limit){
        Area best=null;double dist=Double.POSITIVE_INFINITY;
        for(Area a:areas){
            AABB box=a.box();var hit=box.clip(eye,end);
            double d=box.contains(eye)?0:hit.map(eye::distanceTo).orElse(Double.POSITIVE_INFINITY);
            if(d>limit+.08)continue;
            if(d<dist-1e-5||(Math.abs(d-dist)<1e-5&&best!=null&&a.volume()<best.volume())){best=a;dist=d;}
        }
        return best;
    }
    private static void save(){
        if(path==null)return;
        try{
            Files.createDirectories(path.getParent());JsonArray array=new JsonArray();
            for(Area a:areas){JsonObject o=new JsonObject();o.addProperty("id",a.id);o.addProperty("name",a.name);o.addProperty("a",a.a.asLong());o.addProperty("b",a.b.asLong());array.add(o);}
            Path tmp=path.resolveSibling(path.getFileName()+".tmp");Files.writeString(tmp,GSON.toJson(array));
            try{Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Could not save Gray Matter areas",e);}
    }
}
