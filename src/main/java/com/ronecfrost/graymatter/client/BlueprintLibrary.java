package com.ronecfrost.graymatter.client;

import java.nio.file.*;
import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

/** Create and vanilla structure blocks share this compressed NBT format. */
final class BlueprintLibrary {
    record Loaded(String name,CompoundTag data,BlueprintData.Plan plan){}
    static Loaded active;
    record Staged(Loaded source,BlockPos origin,int turns,BlueprintData.Plan plan){
        net.minecraft.world.phys.AABB bounds(){
            BlockPos size=plan.size();return new net.minecraft.world.phys.AABB(origin.getX(),origin.getY(),origin.getZ(),origin.getX()+size.getX(),origin.getY()+size.getY(),origin.getZ()+size.getZ());
        }
    }
    static Staged staged;
    static int turns;
    static boolean repositioning;
    static BlueprintData.Plan aimingPlan;
    private static Loaded cachedSource;
    private static int cachedTurns=-1;
    private static int nextRequest=0,awaiting=0;
    private static Staged submitted;
    static void reset(){active=null;staged=null;turns=0;repositioning=false;aimingPlan=null;cachedSource=null;cachedTurns=-1;awaiting=0;submitted=null;}
    static boolean busy(){return awaiting!=0;}
    static boolean equip(Loaded loaded){
        if(staged!=null){ControllerClient.notifyPlayer("Adjust or cancel the positioned blueprint first");return false;}
        active=loaded;turns=0;repositioning=false;return true;
    }
    static BlueprintData.Plan aimed(){
        if(active==null)return null;
        if(cachedSource!=active||cachedTurns!=turns){aimingPlan=BlueprintData.rotate(active.plan(),turns);cachedSource=active;cachedTurns=turns;}
        return aimingPlan;
    }
    static void rotateAim(int delta){if(active!=null){turns=Math.floorMod(turns+delta,4);ControllerClient.notifyPlayer("Blueprint rotation: "+turns*90+"°");}}
    static void rotateStaged(int delta){
        if(staged==null||busy())return;
        int n=Math.floorMod(staged.turns+delta,4);
        staged=new Staged(staged.source,staged.origin,n,BlueprintData.rotate(staged.source.plan(),n));
    }
    static void nudge(int dx,int dy,int dz){
        if(staged!=null&&!busy())staged=new Staged(staged.source,staged.origin.offset(dx,dy,dz),staged.turns,staged.plan);
    }
    static void startReposition(){
        if(staged==null||busy())return;active=staged.source;turns=staged.turns;repositioning=true;
        ControllerClient.selectTool(BuildShape.BLUEPRINT_PLACE);
    }
    static void cancelAim(){
        repositioning=false;if(staged!=null){active=staged.source;turns=staged.turns;}
        ControllerClient.selectTool(BuildShape.SELECT);ControllerClient.notifyPlayer(staged==null?"Blueprint placement cancelled":"Kept original blueprint position");
    }
    static void cancel(){
        if(busy())return;staged=null;repositioning=false;ControllerClient.selectTool(BuildShape.SELECT);
        ControllerClient.notifyPlayer("Blueprint hologram removed; no blocks changed");
    }
    static boolean hit(net.minecraft.world.phys.Vec3 eye,net.minecraft.world.phys.Vec3 end,double limit){
        if(staged==null||repositioning)return false;
        var box=staged.bounds();return box.contains(eye)||box.clip(eye,end).map(p->eye.distanceTo(p)<=limit+.08).orElse(false);
    }
    static int obstructed(){
        Minecraft mc=Minecraft.getInstance();if(staged==null||mc.level==null)return 0;int n=0;
        for(BlockPos p:staged.plan.blocks().keySet()){BlockPos at=staged.origin.offset(p);if(!mc.level.hasChunkAt(at)||!mc.level.getBlockState(at).isAir())n++;}
        return n;
    }
    static void result(int request,boolean accepted){
        if(request!=awaiting||awaiting==0)return;
        if(accepted&&staged==submitted){staged=null;repositioning=false;}
        awaiting=0;submitted=null;
    }
    static Path folder() throws java.io.IOException{
        return Files.createDirectories(Minecraft.getInstance().gameDirectory.toPath().resolve("schematics"));
    }
    static List<Path> list() throws java.io.IOException{
        try(var stream=Files.list(folder())){return stream.filter(p->Files.isRegularFile(p)&&p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".nbt")).sorted(Comparator.comparing(p->p.getFileName().toString(),String.CASE_INSENSITIVE_ORDER)).toList();}
    }
    static Loaded load(Path p) throws java.io.IOException{
        if(Files.size(p)>2*1024*1024)throw new IllegalArgumentException("File exceeds 2 MiB");
        CompoundTag tag=NbtIo.readCompressed(p,NbtAccounter.create(16L*1024*1024));
        var registry=Minecraft.getInstance().level.registryAccess().lookupOrThrow(Registries.BLOCK);
        BlueprintData.Plan plan=BlueprintData.parse(tag,registry);
        // Only send validated state/coordinate data, never arbitrary imported block entity or entity NBT.
        CompoundTag clean=encode(plan.size(),plan.blocks());
        return new Loaded(p.getFileName().toString(),clean,plan);
    }
    static CompoundTag encode(BlockPos size,Map<BlockPos,BlockState> entries){
        CompoundTag data=new CompoundTag();data.putInt("DataVersion",SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        data.put("size",BlueprintData.coords(size));ListTag palette=new ListTag(),blocks=new ListTag();Map<BlockState,Integer> ids=new HashMap<>();
        for(var entry:entries.entrySet()){
            BlockState state=entry.getValue();
            int index=ids.computeIfAbsent(state,s->{int id=palette.size();palette.add(NbtUtils.writeBlockState(s));return id;});
            CompoundTag b=new CompoundTag();b.put("pos",BlueprintData.coords(entry.getKey()));b.putInt("state",index);blocks.add(b);
        }
        data.put("palette",palette);data.put("blocks",blocks);data.put("entities",new ListTag());return data;
    }
    static CompoundTag capture(BlockPos a,BlockPos b){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||!BuildShape.validBounds(a,b))throw new IllegalArgumentException("Invalid capture area");
        BlockPos min=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        BlockPos size=new BlockPos(Math.abs(a.getX()-b.getX())+1,Math.abs(a.getY()-b.getY())+1,Math.abs(a.getZ()-b.getZ())+1);
        List<BlockPos> positions=BuildShape.SOLID.blocks(a,b);if(positions.size()>BuildShape.MAX_BLOCKS)throw new IllegalArgumentException("Capture exceeds 4,096 blocks");
        Map<BlockPos,BlockState> entries=new LinkedHashMap<>();
        for(BlockPos pos:positions){
            if(!mc.level.hasChunkAt(pos))throw new IllegalArgumentException("Area contains unloaded chunks");
            BlockState state=mc.level.getBlockState(pos);
            if(mc.level.getBlockEntity(pos) instanceof MimicEntity e)state=e.appearance();
            if(!state.isAir())entries.put(pos.subtract(min),state);
        }
        if(entries.isEmpty())throw new IllegalArgumentException("No blocks to save");
        return encode(size,entries);
    }
    static String save(String name,CompoundTag data) throws java.io.IOException{
        String safe=name.strip().replaceAll("[^a-zA-Z0-9 _.-]","_");
        if(safe.toLowerCase(Locale.ROOT).endsWith(".nbt"))safe=safe.substring(0,safe.length()-4);
        if(safe.isBlank()||safe.equals(".")||safe.equals(".."))throw new IllegalArgumentException("Enter a valid blueprint name");
        Path dest=folder().resolve(safe+".nbt");
        if(Files.exists(dest))throw new IllegalArgumentException("A blueprint with this name already exists");
        NbtIo.writeCompressed(data,dest);return dest.getFileName().toString();
    }
    static void place(BlockPos pos){
        if(active==null||busy())return;
        if(staged!=null&&!repositioning){ControllerClient.notifyPlayer("Select the existing hologram first");return;}
        staged=new Staged(active,pos.immutable(),turns,aimed());repositioning=false;
        ControllerClient.selectTool(BuildShape.SELECT);
        ControllerClient.notifyPlayer("Blueprint positioned. Right-click hologram with Select to edit or build.");
    }
    static boolean fabricate(){
        Minecraft mc=Minecraft.getInstance();
        if(staged==null||busy()||ControllerClient.held(mc).isEmpty())return false;
        if(!ResourceTankItem.available(mc.player)||Supplies.total(mc.player)<=0){ControllerClient.notifyPlayer("Need a resource tank and available nanites");return false;}
        try{
            byte[] payload=BlueprintCommand.pack(encode(staged.plan.size(),staged.plan.blocks()));
            int request=++nextRequest;if(request==0)request=++nextRequest;
            awaiting=request;submitted=staged;
            PacketDistributor.sendToServer(new BlueprintCommand(staged.origin,payload,ControllerClient.speed,request));
            return true;
        }catch(Exception e){awaiting=0;submitted=null;ControllerClient.notifyPlayer(e.getMessage());return false;}
    }
}
