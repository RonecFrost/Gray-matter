package com.ronecfrost.graymatter;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public final class ReservoirItem extends Item {
    public static final long CAPACITY = 100_000L;
    public final boolean unlimited;
    public ReservoirItem(boolean unlimited) {
        super(new Properties().stacksTo(1));
        this.unlimited = unlimited;
    }
    public static long amount(ItemStack stack) {
        if (!(stack.getItem() instanceof ReservoirItem r)) return 0;
        if (r.unlimited) return Long.MAX_VALUE;
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        return tag.contains("nanites") ? Math.clamp(tag.getLong("nanites"), 0L, CAPACITY) : 0L;
    }
    public static void set(ItemStack stack, long value) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putLong("nanites", Math.clamp(value, 0L, CAPACITY));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
    public static String describe(ItemStack stack) {
        return amount(stack) == Long.MAX_VALUE ? "Unlimited" : String.format(java.util.Locale.ROOT, "%,d / %,d", amount(stack), CAPACITY);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) player.displayClientMessage(Component.literal("Nanites: " + describe(stack)), true);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){
        return slotChanged||!ItemStack.isSameItem(oldStack,newStack);
    }
    @Override public boolean isBarVisible(ItemStack s){return !unlimited;}
    @Override public int getBarWidth(ItemStack s){return (int)Math.round(13.0*amount(s)/CAPACITY);}
    @Override public int getBarColor(ItemStack s){return 0x64d7de;}
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Nanites: " + describe(stack)));
        lines.add(Component.literal(unlimited ? "Unlimited supply • works in Survival • no recipe" : "Tier 1 reservoir • refill at a fabricator or nano port"));
    }
}
