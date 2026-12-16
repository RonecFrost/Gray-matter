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
    static void bind(ItemStack stack,Level level,net.minecraft.core.BlockPos pos){
        var tag=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        tag.putString("CoreDimension",level.dimension().location().toString());tag.putLong("CorePosition",pos.asLong());
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        if(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof MachineEntity m &&
            (m.kind()==Industry.Kind.CORE||m.kind()==Industry.Kind.CREATIVE_CORE)){
            if(!ctx.getLevel().isClientSide){bind(ctx.getItemInHand(),ctx.getLevel(),ctx.getClickedPos());if(ctx.getPlayer()!=null)ctx.getPlayer().displayClientMessage(Component.literal("Tablet linked to "+m.status()),true);}
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("graymatter.controller.help"));
        if(creative)lines.add(Component.literal("Creative: all programs unlocked; no research required").withStyle(net.minecraft.ChatFormatting.AQUA));
        var tag=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        lines.add(Component.literal(tag.contains("CorePosition")?"Core: "+tag.getString("CoreDimension")+" "+net.minecraft.core.BlockPos.of(tag.getLong("CorePosition")).toShortString():"Right-click a core to link"));
        lines.add(Component.literal("Right-click to use app tool; Areas draws, Select inspects"));
    }
}
