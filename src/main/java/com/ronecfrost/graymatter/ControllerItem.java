package com.ronecfrost.graymatter;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class ControllerItem extends Item {
    private final boolean creative;
    public ControllerItem(){this(false);}
    public ControllerItem(boolean creative){super(new Properties().stacksTo(1));this.creative=creative;}
    /** Research-aware app gates should treat this variant as having all programs. */
    public boolean unlocksAllPrograms(){return creative;}
    @Override public boolean isFoil(ItemStack stack){return creative||super.isFoil(stack);}
    // All construction now goes through the bounded server area-command handler.
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand),level.isClientSide);
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("graymatter.controller.help"));
        if(creative)lines.add(Component.literal("Creative: all programs unlocked; no research required").withStyle(net.minecraft.ChatFormatting.AQUA));
        lines.add(Component.literal("Right-click to use app tool; Areas draws, Select inspects"));
    }
}
