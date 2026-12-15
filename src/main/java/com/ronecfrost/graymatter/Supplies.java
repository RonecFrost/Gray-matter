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
            if (r.unlimited && player.isCreative()) {
                if (!refund) return stack;
                if (first.isEmpty()) first = stack;
                continue;
            }
            if (r.unlimited) continue;
            long count = ReservoirItem.amount(stack);
            if (refund && count < ReservoirItem.CAPACITY) return stack;
            if (!refund && count > 0 && first.isEmpty()) first = stack;
        }
        return first;
    }
    public static long total(Player player) {
        long total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!(stack.getItem() instanceof ReservoirItem r)) continue;
            if (r.unlimited) { if (player.isCreative()) return Long.MAX_VALUE; }
            else total += ReservoirItem.amount(stack);
        }
        return total;
    }
    public static String display(Player player) {
        long n = total(player);
        return n == Long.MAX_VALUE ? "Unlimited" : String.format(java.util.Locale.ROOT, "%,d", n);
    }
}
