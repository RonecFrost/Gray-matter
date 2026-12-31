package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Material observations are physical data on tablets/drives, not global player unlocks. */
public final class MaterialScans {
    static final int MAX=512;
    private MaterialScans(){}
    public static List<String> entries(ItemStack stack){
        if(stack.isEmpty())return List.of();
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var list=data.getList("MaterialScans",Tag.TAG_STRING);
        var result=new TreeSet<String>();
        for(int i=0;i<Math.min(MAX,list.size());i++)result.add(list.getString(i));
        return List.copyOf(result);
    }
    static int merge(ItemStack stack,Collection<String> observations){
        var all=new TreeSet<>(entries(stack));int before=all.size();
        for(String id:observations){if(all.size()>=MAX)break;if(!id.isBlank()&&id.length()<=180)all.add(id);}
        if(all.size()==before)return 0;
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();var list=new ListTag();
        for(String entry:all)list.add(StringTag.valueOf(entry));
        data.put("MaterialScans",list);stack.set(DataComponents.CUSTOM_DATA,CustomData.of(data));return all.size()-before;
    }
    static String identify(ItemStack s){
        // Shared conventional tags collapse equivalent items, without conflating distinct forms like raw ore and ingots.
        return s.getTags().map(t->t.location()).filter(id->id.getNamespace().equals("c"))
            .filter(id->id.getPath().matches("(ingots|raw_materials|ores|gems|nuggets|dusts)/[^/]+"))
            .map(id->"#"+id).sorted().findFirst().orElseGet(()->ResourceTankItem.key(s));
    }
}
