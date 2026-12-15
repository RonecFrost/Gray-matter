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
        if(active==null)return;
        try{PacketDistributor.sendToServer(new BlueprintCommand(pos,BlueprintCommand.pack(active.data),ControllerClient.speed));}
        catch(Exception e){ControllerClient.notifyPlayer(e.getMessage());}
    }
}
