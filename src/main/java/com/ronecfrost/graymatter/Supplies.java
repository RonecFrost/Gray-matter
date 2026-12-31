package com.ronecfrost.graymatter;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class Supplies {
    private Supplies() {}
    public static ItemStack find(Player player, boolean refund) {
        ItemStack first = ItemStack.EMPTY;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!(stack.getItem() instanceof ReservoirItem r)) continue;
            if (r.unlimited) {
                if (!refund) return stack;
                if (first.isEmpty()) first = stack;
                continue;
            }
            long count = ReservoirItem.amount(stack);
            if (refund && count < ReservoirItem.CAPACITY) return stack;
            if (!refund && count > 0 && first.isEmpty()) first = stack;
        }
        return first;
    }
    public static boolean hasController(Player player) {
        if (player == null) return false;
        for (int i=0;i<player.getInventory().getContainerSize();i++)
            if (ControllerItem.ready(player.getInventory().getItem(i))) return true;
        return false;
    }
    public static long total(Player player) {
        long total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!(stack.getItem() instanceof ReservoirItem r)) continue;
            if (r.unlimited) return Long.MAX_VALUE;
            else total += ReservoirItem.amount(stack);
        }
        return total;
    }
    public static long refundRoom(Player player){
        long room=0;for(int i=0;i<player.getInventory().getContainerSize();i++){
            ItemStack stack=player.getInventory().getItem(i);if(!(stack.getItem() instanceof ReservoirItem r))continue;
            if(r.unlimited)return Long.MAX_VALUE;room+=ReservoirItem.CAPACITY-ReservoirItem.amount(stack);
        }return room;
    }
    public static boolean consume(Player player,int amount){
        if(amount<=0)return true;if(total(player)<amount)return false;
        ItemStack s=find(player,false);if(ReservoirItem.amount(s)==Long.MAX_VALUE)return true;
        int left=amount;
        for(int i=0;i<player.getInventory().getContainerSize()&&left>0;i++){ItemStack item=player.getInventory().getItem(i);if(!(item.getItem() instanceof ReservoirItem))continue;
            long stock=ReservoirItem.amount(item);int n=(int)Math.min(stock,left);if(n>0){ReservoirItem.set(item,stock-n);left-=n;}
        }player.getInventory().setChanged();return left==0;
    }
    public static String display(Player player) {
        long n = total(player);
        return n == Long.MAX_VALUE ? "Unlimited" : String.format(java.util.Locale.ROOT, "%,d", n);
    }
}


