package com.ronecfrost.graymatter;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

public final class ControllerItem extends Item {
    public ControllerItem() { super(new Properties().stacksTo(1)); }
    public static boolean reclaim(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean("reclaim");
    }
    public static BlockPos target(BlockHitResult hit, boolean reclaim) {
        return reclaim ? hit.getBlockPos() : hit.getBlockPos().relative(hit.getDirection());
    }
    private static void toggle(Player player, ItemStack stack) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        boolean next = !reclaim(stack);
        tag.putBoolean("reclaim", next);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        player.displayClientMessage(Component.literal(next ? "Controller: Reclaim" : "Controller: Build"), true);
    }
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) toggle(player, stack);
            else player.displayClientMessage(Component.literal("Right-click a surface to " + (reclaim(stack) ? "reclaim" : "build") + " • Sneak + right-click to switch"), true);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer() == null) return InteractionResult.PASS;
        if (ctx.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(ctx.getPlayer() instanceof ServerPlayer player)) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) toggle(player, ctx.getItemInHand());
        else {
            boolean removing = reclaim(ctx.getItemInHand());
            BlockPos pos = removing ? ctx.getClickedPos() : ctx.getClickedPos().relative(ctx.getClickedFace());
            if (removing) AssemblyJobs.reclaim(player, pos, ctx.getHand());
            else AssemblyJobs.queue(player, pos, ctx.getClickedFace(), ctx.getHand());
        }
        return InteractionResult.CONSUME;
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("Mode: " + (reclaim(stack) ? "Reclaim" : "Build")));
        lines.add(Component.literal("Right-click a block • Sneak + right-click to switch"));
    }
}
