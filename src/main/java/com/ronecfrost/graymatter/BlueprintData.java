package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public final class BlueprintData{
    public static final int MAX_AXIS=512,MAX_BLOCKS=1_000_000,MAX_VOLUME=16_777_216,MAX_PALETTE=32768;
    public static final long MAX_FILE_BYTES=32L*1024*1024,MAX_FILE_NBT=512L*1024*1024;
    /** Preserve skipped/structure-void cells during full-footprint excavation. */
    public record Plan(BlockPos size,Map<BlockPos,BlockState> blocks,int skipped,BitSet preserved){
        public Plan(BlockPos size,Map<BlockPos,BlockState> blocks,int skipped){this(size,blocks,skipped,new BitSet());}
        public boolean preserve(BlockPos relative){return preserved.get(linear(relative,size));}
    }
    private static int linear(BlockPos p,BlockPos size){return p.getX()+size.getX()*(p.getZ()+size.getZ()*p.getY());}
    private static BlockPos fromLinear(int i,BlockPos size){int x=i%size.getX();i/=size.getX();return new BlockPos(x,i/size.getZ(),i%size.getZ());}
    private static BlockPos rotated(BlockPos p,BlockPos size,int n){return switch(n){
        case 1->new BlockPos(size.getZ()-1-p.getZ(),p.getY(),p.getX());
        case 2->new BlockPos(size.getX()-1-p.getX(),p.getY(),size.getZ()-1-p.getZ());
        default->new BlockPos(p.getZ(),p.getY(),size.getX()-1-p.getX());
    };}
    /** Rotate around the minimum corner and normalize the new footprint. */
    public static Plan rotate(Plan plan,int turns){
        int n=Math.floorMod(turns,4);if(n==0)return plan;
        var rotation=switch(n){case 1->net.minecraft.world.level.block.Rotation.CLOCKWISE_90;case 2->net.minecraft.world.level.block.Rotation.CLOCKWISE_180;default->net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;};
        BlockPos size=plan.size();Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
        for(var entry:plan.blocks().entrySet()){
            BlockPos p=entry.getKey();
            BlockPos dest=rotated(p,size,n);
            blocks.put(dest,entry.getValue().rotate(rotation));
        }
        BlockPos rotatedSize=n%2==0?size:new BlockPos(size.getZ(),size.getY(),size.getX());
        BitSet preserved=new BitSet();
        for(int i=plan.preserved.nextSetBit(0);i>=0;i=plan.preserved.nextSetBit(i+1))
            preserved.set(linear(rotated(fromLinear(i,size),size,n),rotatedSize));
        return new Plan(rotatedSize,Collections.unmodifiableMap(blocks),plan.skipped(),preserved);
    }
    public static ListTag coords(BlockPos p){
        ListTag l=new ListTag();l.add(IntTag.valueOf(p.getX()));l.add(IntTag.valueOf(p.getY()));l.add(IntTag.valueOf(p.getZ()));return l;
    }
    public static BlockPos position(ListTag l){
        if(l.size()!=3)throw new IllegalArgumentException("Invalid coordinates");
        return new BlockPos(l.getInt(0),l.getInt(1),l.getInt(2));
    }
    public static boolean validSize(BlockPos size){
        return size.getX()>0&&size.getY()>0&&size.getZ()>0&&size.getX()<=MAX_AXIS&&size.getY()<=MAX_AXIS&&size.getZ()<=MAX_AXIS&&volume(size)<=MAX_VOLUME;
    }
    private static long volume(BlockPos size){return (long)size.getX()*size.getY()*size.getZ();}
    private static void checkSize(BlockPos size){
        if(!validSize(size))throw new IllegalArgumentException("Maximum 512 blocks per axis and 16,777,216 cubic volume");
    }
    private static List<BlockState> readPalette(ListTag palette,HolderGetter<Block> registry){
        if(palette.isEmpty()||palette.size()>MAX_PALETTE)throw new IllegalArgumentException("Invalid or oversized palette");
        List<BlockState> states=new ArrayList<>(palette.size());
        for(int i=0;i<palette.size();i++){
            CompoundTag p=palette.getCompound(i);ResourceLocation id=ResourceLocation.tryParse(p.getString("Name"));
            if(id==null||!BuiltInRegistries.BLOCK.containsKey(id))states.add(null);
            else states.add(NbtUtils.readBlockState(registry,p));
        }
        return states;
    }
    private static boolean inside(BlockPos p,BlockPos size){return p.getX()>=0&&p.getY()>=0&&p.getZ()>=0&&p.getX()<size.getX()&&p.getY()<size.getY()&&p.getZ()<size.getZ();}
    public static Plan parse(CompoundTag tag,HolderGetter<Block> registry){
        BlockPos size=position(tag.getList("size",Tag.TAG_INT));
        checkSize(size);
        ListTag palette=tag.getList("palette",Tag.TAG_COMPOUND);
        if(palette.isEmpty()&&tag.contains("palettes",Tag.TAG_LIST)){
            ListTag palettes=tag.getList("palettes",Tag.TAG_LIST);
            if(!palettes.isEmpty())palette=palettes.getList(0);
        }
        ListTag blocks=tag.getList("blocks",Tag.TAG_COMPOUND);
        if(blocks.size()>volume(size))throw new IllegalArgumentException("Too many entries for schematic volume");
        List<BlockState> states=readPalette(palette,registry);int skipped=0;BitSet preserved=new BitSet();
        Map<BlockPos,BlockState> output=new LinkedHashMap<>();
        for(int i=0;i<blocks.size();i++){
            CompoundTag entry=blocks.getCompound(i);BlockPos pos=position(entry.getList("pos",Tag.TAG_INT));
            if(pos.getX()<0||pos.getY()<0||pos.getZ()<0||pos.getX()>=size.getX()||pos.getY()>=size.getY()||pos.getZ()>=size.getZ())throw new IllegalArgumentException("Block outside schematic");
            int index=entry.getInt("state");
            if(index<0||index>=states.size())throw new IllegalArgumentException("Invalid palette index");
            BlockState state=states.get(index);
            if(state==null){skipped++;preserved.set(linear(pos,size));continue;}
            if(state.isAir())continue;
            if(state.is(Blocks.STRUCTURE_VOID)){preserved.set(linear(pos,size));continue;}
            if(!printable(state)){skipped++;preserved.set(linear(pos,size));continue;}
            output.put(pos,state);
            if(output.size()>MAX_BLOCKS)throw new IllegalArgumentException("Maximum 1,000,000 printable blocks");
        }
        return new Plan(size,Collections.unmodifiableMap(output),skipped,preserved);
    }
    /** Compact private wire format: a palette plus two primitive arrays, never imported entity or block-entity NBT. */
    public static CompoundTag compact(Plan plan){
        checkSize(plan.size());
        if(plan.blocks().size()>MAX_BLOCKS)throw new IllegalArgumentException("Too many printable blocks");
        CompoundTag data=new CompoundTag();data.put("size",coords(plan.size()));
        ListTag palette=new ListTag();Map<BlockState,Integer> ids=new HashMap<>();
        int[] positions=new int[plan.blocks().size()],indices=new int[positions.length];int i=0;
        for(var e:plan.blocks().entrySet()){
            BlockPos p=e.getKey();
            positions[i]=p.getX()|(p.getY()<<9)|(p.getZ()<<18);
            indices[i]=ids.computeIfAbsent(e.getValue(),state->{int n=palette.size();palette.add(NbtUtils.writeBlockState(state));return n;});i++;
        }
        if(palette.size()>MAX_PALETTE)throw new IllegalArgumentException("Schematic has too many distinct block states");
        data.put("palette",palette);data.putIntArray("positions",positions);data.putIntArray("indices",indices);
        data.putLongArray("preserved",plan.preserved.toLongArray());
        return data;
    }
    public static Plan parseCompact(CompoundTag tag,HolderGetter<Block> registry){
        BlockPos size=position(tag.getList("size",Tag.TAG_INT));checkSize(size);
        List<BlockState> states=readPalette(tag.getList("palette",Tag.TAG_COMPOUND),registry);
        int[] positions=tag.getIntArray("positions"),indices=tag.getIntArray("indices");
        if(positions.length==0||positions.length!=indices.length||positions.length>MAX_BLOCKS||positions.length>volume(size))
            throw new IllegalArgumentException("Invalid block count");
        Map<BlockPos,BlockState> output=new LinkedHashMap<>();int skipped=0;
        BitSet preserved=BitSet.valueOf(tag.getLongArray("preserved"));
        if(preserved.length()>volume(size))throw new IllegalArgumentException("Invalid preserved cells");
        for(int i=0;i<positions.length;i++){
            int packed=positions[i],index=indices[i];
            BlockPos pos=new BlockPos(packed&511,(packed>>>9)&511,(packed>>>18)&511);
            if((packed>>>27)!=0||!inside(pos,size)||index<0||index>=states.size())throw new IllegalArgumentException("Invalid schematic entry");
            BlockState state=states.get(index);
            if(state==null||!printable(state)){skipped++;preserved.set(linear(pos,size));continue;}
            if(output.putIfAbsent(pos,state)!=null)throw new IllegalArgumentException("Duplicate schematic position");
        }
        return new Plan(size,Collections.unmodifiableMap(output),skipped,preserved);
    }
    public static boolean printable(BlockState s){
        return !s.isAir()&&!NaniteBlock.isMaterial(s)&&s.getFluidState().isEmpty()
            &&s.getBlock().asItem() instanceof net.minecraft.world.item.BlockItem
            &&!s.is(Blocks.BEDROCK)&&!s.is(Blocks.BARRIER)&&!s.is(Blocks.END_PORTAL_FRAME)
            &&!s.is(Blocks.STRUCTURE_VOID)&&!s.is(Blocks.LIGHT)
            &&!s.is(Blocks.COMMAND_BLOCK)&&!s.is(Blocks.CHAIN_COMMAND_BLOCK)&&!s.is(Blocks.REPEATING_COMMAND_BLOCK)
            &&!s.is(Blocks.STRUCTURE_BLOCK)&&!s.is(Blocks.JIGSAW)&&!s.is(Blocks.SPAWNER)&&!s.is(Blocks.TRIAL_SPAWNER)&&!s.is(Blocks.VAULT);
    }
}
