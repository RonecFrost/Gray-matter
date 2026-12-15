package com.ronecfrost.graymatter;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Ordinary physical block items; custom components are preserved on the actual stack. */
public final class InventoryPlacement {
    private InventoryPlacement(){}
    public static boolean supported(Item item){
        return item instanceof BlockItem block&&BlueprintData.printable(block.getBlock().defaultBlockState());
    }
    public static Item item(ResourceLocation id){
        return id!=null&&BuiltInRegistries.ITEM.containsKey(id)?BuiltInRegistries.ITEM.get(id):null;
    }
    public static int count(Player p,ResourceLocation id){
        Item item=item(id);if(p==null||!supported(item))return 0;
        int total=0;
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack stack=p.getInventory().getItem(i);
            if(!stack.isEmpty()&&stack.is(item))total+=stack.getCount();
        }
        return total;
    }
    public static ItemStack find(Player p,ResourceLocation id){
        Item item=item(id);if(!supported(item))return ItemStack.EMPTY;
        // Prefer ordinary stacks, so renamed/filled blocks are only used if necessary.
        ItemStack fallback=ItemStack.EMPTY,plain=new ItemStack(item);
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack stack=p.getInventory().getItem(i);
            if(stack.isEmpty()||!stack.is(item))continue;
            if(ItemStack.isSameItemSameComponents(stack,plain))return stack;
            if(fallback.isEmpty())fallback=stack;
        }
        return fallback;
    }
}
