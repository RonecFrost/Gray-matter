package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Separate material filters from physical inventory filters, without changing saved conduit kinds. */
public final class CourierMaterial {
    public static final String PREFIX="!nm:",ANY=PREFIX+"*",NANITES=PREFIX+"!nanites";
    public static final int UNITS_PER_ITEM=100,MAX_BATCH=6400;
    private CourierMaterial(){}
    public static boolean isBulk(String filter){return filter.startsWith(PREFIX);}
    public static boolean any(String filter){return filter.equals(ANY);}
    public static boolean nanites(String filter){return filter.equals(NANITES);}
    public static String key(String filter){return isBulk(filter)?filter.substring(PREFIX.length()):"";}
    public static int maxBatch(String filter){return isBulk(filter)?MAX_BATCH:64;}
    public static boolean specific(String filter){return !filter.equals("*")&&!any(filter);}
    public static boolean valid(String filter){
        if(filter.equals("*")||filter.equals(ANY)||filter.equals(NANITES))return true;
        var id=ResourceLocation.tryParse(isBulk(filter)?key(filter):filter);
        return id!=null&&BuiltInRegistries.ITEM.get(id)!=Items.AIR;
    }
    public static String sample(ItemStack stack){
        if(stack.getItem() instanceof ResourceTankItem&&ResourceTankItem.amount(stack)>0)return PREFIX+MaterialRecipes.normalize(ResourceTankItem.material(stack));
        var outputs=MaterialRecipes.outputs(stack);
        return outputs.isEmpty()?"":PREFIX+outputs.getFirst().key();
    }
    static int energy(int amount){return 2*((amount+UNITS_PER_ITEM-1)/UNITS_PER_ITEM);}
}
