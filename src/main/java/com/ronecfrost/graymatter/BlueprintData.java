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
    public static final int MAX_AXIS=48,MAX_BLOCKS=4096,MAX_VOLUME=48*48*48;
    public record Plan(BlockPos size,Map<BlockPos,BlockState> blocks,int skipped){}
    /** Rotate around the minimum corner and normalize the new footprint. */
    public static Plan rotate(Plan plan,int turns){
        int n=Math.floorMod(turns,4);if(n==0)return plan;
        var rotation=switch(n){case 1->net.minecraft.world.level.block.Rotation.CLOCKWISE_90;case 2->net.minecraft.world.level.block.Rotation.CLOCKWISE_180;default->net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;};
        BlockPos size=plan.size();Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
        for(var entry:plan.blocks().entrySet()){
            BlockPos p=entry.getKey();
            BlockPos dest=switch(n){
                case 1->new BlockPos(size.getZ()-1-p.getZ(),p.getY(),p.getX());
                case 2->new BlockPos(size.getX()-1-p.getX(),p.getY(),size.getZ()-1-p.getZ());
                default->new BlockPos(p.getZ(),p.getY(),size.getX()-1-p.getX());
            };
            blocks.put(dest,entry.getValue().rotate(rotation));
        }
        return new Plan(n%2==0?size:new BlockPos(size.getZ(),size.getY(),size.getX()),Collections.unmodifiableMap(blocks),plan.skipped());
    }
    public static ListTag coords(BlockPos p){
        ListTag l=new ListTag();l.add(IntTag.valueOf(p.getX()));l.add(IntTag.valueOf(p.getY()));l.add(IntTag.valueOf(p.getZ()));return l;
    }
    public static BlockPos position(ListTag l){
        if(l.size()!=3)throw new IllegalArgumentException("Invalid coordinates");
        return new BlockPos(l.getInt(0),l.getInt(1),l.getInt(2));
    }
    public static boolean validSize(BlockPos size){
        return size.getX()>0&&size.getY()>0&&size.getZ()>0&&size.getX()<=MAX_AXIS&&size.getY()<=MAX_AXIS&&size.getZ()<=MAX_AXIS;
    }
    public static Plan parse(CompoundTag tag,HolderGetter<Block> registry){
        BlockPos size=position(tag.getList("size",Tag.TAG_INT));
        if(!validSize(size))throw new IllegalArgumentException("Maximum dimensions: 48 x 48 x 48");
        ListTag palette=tag.getList("palette",Tag.TAG_COMPOUND);
        if(palette.isEmpty()&&tag.contains("palettes",Tag.TAG_LIST)){
            ListTag palettes=tag.getList("palettes",Tag.TAG_LIST);
            if(!palettes.isEmpty())palette=palettes.getList(0);
        }
        ListTag blocks=tag.getList("blocks",Tag.TAG_COMPOUND);
        if(palette.isEmpty()||palette.size()>8192||blocks.size()>MAX_VOLUME)throw new IllegalArgumentException("Invalid or oversized schematic");
        List<BlockState> states=new ArrayList<>();int skipped=0;
        for(int i=0;i<palette.size();i++){
            CompoundTag p=palette.getCompound(i);ResourceLocation id=ResourceLocation.tryParse(p.getString("Name"));
            if(id==null||!BuiltInRegistries.BLOCK.containsKey(id))states.add(null);
            else states.add(NbtUtils.readBlockState(registry,p));
        }
        Map<BlockPos,BlockState> output=new LinkedHashMap<>();
        for(int i=0;i<blocks.size();i++){
            CompoundTag entry=blocks.getCompound(i);BlockPos pos=position(entry.getList("pos",Tag.TAG_INT));
            if(pos.getX()<0||pos.getY()<0||pos.getZ()<0||pos.getX()>=size.getX()||pos.getY()>=size.getY()||pos.getZ()>=size.getZ())throw new IllegalArgumentException("Block outside schematic");
            int index=entry.getInt("state");
            if(index<0||index>=states.size())throw new IllegalArgumentException("Invalid palette index");
            BlockState state=states.get(index);
            if(state==null){skipped++;continue;}
            if(state.isAir()||state.is(Blocks.STRUCTURE_VOID))continue;
            if(!printable(state)){skipped++;continue;}
            output.put(pos,state);
            if(output.size()>MAX_BLOCKS)throw new IllegalArgumentException("Maximum 4,096 printable blocks");
        }
        return new Plan(size,Collections.unmodifiableMap(output),skipped);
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
