package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Nanomaterial is measured in hundredths of the ordinary refined ingot/item. */
public final class MaterialRecipes {
    public static final int ITEM=100;
    public record Output(String key,int units){}
    private static final Map<String,String> METALS=Map.of("iron","minecraft:iron_ingot","gold","minecraft:gold_ingot","copper","minecraft:copper_ingot","tin",GrayMatter.ID+":tin_ingot","molybdenum",GrayMatter.ID+":molybdenum_ingot","steel",GrayMatter.ID+":steel_ingot","netherite","minecraft:netherite_ingot");
    public static String normalize(String id){return id.equals("minecraft:charcoal")?"minecraft:coal":id;}
    private static List<Output> one(String id,int n){return List.of(new Output(normalize(id),n));}
    private static String host(String path){return path.startsWith("deepslate_")?"minecraft:deepslate":path.startsWith("nether_")||path.equals("ancient_debris")?"minecraft:netherrack":"minecraft:stone";}
    private static List<Output> ore(String id,int n,String path){return List.of(new Output(id,n),new Output(host(path),100));}
    public static List<Output> outputs(ItemStack s){
        if(!ResourceTankItem.validMaterial(s))return List.of();
        String key=ResourceTankItem.key(s),path=BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        if(s.is(Items.COAL)||s.is(Items.CHARCOAL))return one("minecraft:coal",100);
        for(var entry:METALS.entrySet()){
            String m=entry.getKey(),id=entry.getValue();
            if(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))==Items.AIR)continue;
            if(key.equals(id)||Industry.inTag(s,"ingots/"+m))return one(id,100);
            if(path.equals("raw_"+m)||Industry.inTag(s,"raw_materials/"+m))return one(id,125);
            if(path.equals("raw_"+m+"_block")||Industry.inTag(s,"storage_blocks/raw_"+m))return one(id,1125);
            if(path.equals(m+"_block")||Industry.inTag(s,"storage_blocks/"+m))return one(id,900);
            if(path.equals(m+"_nugget")||Industry.inTag(s,"nuggets/"+m))return one(id,11);
            if(path.equals(m+"_ore")||path.equals("deepslate_"+m+"_ore")||path.equals("nether_"+m+"_ore")||Industry.inTag(s,"ores/"+m))return ore(id,m.equals("copper")?700:175,path);
        }
        for(String m:List.of("coal","diamond","emerald","redstone","lapis","quartz")){
            String id="minecraft:"+(m.equals("lapis")?"lapis_lazuli":m);
            if(key.equals(id)||Industry.inTag(s,"gems/"+m)||Industry.inTag(s,"dusts/"+m))return one(id,100);
            if(path.equals(m+"_block")||Industry.inTag(s,"storage_blocks/"+m))return one(id,m.equals("quartz")?400:900);
            if(path.equals(m+"_ore")||path.equals("deepslate_"+m+"_ore")||path.equals("nether_"+m+"_ore")||Industry.inTag(s,"ores/"+m))return ore(id,m.equals("lapis")?1050:m.equals("redstone")?700:175,path);
        }
        if(path.equals("ancient_debris")&&key.startsWith("minecraft:"))return ore("minecraft:netherite_scrap",175,path);
        // Other mods using common metal tags share one deterministic, registered ingot identity.
        for(var tag:s.getTags().map(t->t.location()).filter(t->t.getNamespace().equals("c")).sorted().toList()){
            String p=tag.getPath();int slash=p.indexOf('/');if(slash<0)continue;
            String group=p.substring(0,slash),metal=p.substring(slash+1);
            if(!Set.of("ingots","ores","raw_materials","storage_blocks","nuggets").contains(group))continue;
            boolean rawBlock=group.equals("storage_blocks")&&metal.startsWith("raw_");if(rawBlock)metal=metal.substring(4);
            final String name=metal;var id=BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,ResourceLocation.fromNamespaceAndPath("c","ingots/"+name))).stream().flatMap(tags->tags.stream()).map(holder->BuiltInRegistries.ITEM.getKey(holder.value()).toString()).sorted().findFirst().orElse("");
            if(id.isEmpty())continue;
            if(group.equals("ores"))return ore(id,175,path);
            return one(id,rawBlock?1125:group.equals("storage_blocks")?900:group.equals("raw_materials")?125:group.equals("nuggets")?11:100);
        }
        return one(key,100);
    }
    /** No reconstructing ore or raw materials from refined ore yield. */
    public static int reconstruction(ItemStack stack,String stored){
        if(ResourceTankItem.key(stack).equals(stored))return ITEM;
        var out=outputs(stack);return out.size()==1&&(out.getFirst().units()==900||out.getFirst().units()==400&&stack.is(Items.QUARTZ_BLOCK))&&out.getFirst().key().equals(stored)?out.getFirst().units():0;
    }
    static int migrated(int amount,boolean current,int oldCap){return current?Math.max(0,amount):Math.clamp(amount,0,oldCap)*ITEM;}
}
