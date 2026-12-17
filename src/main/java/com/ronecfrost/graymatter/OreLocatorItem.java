package com.ronecfrost.graymatter;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;

/** A creative-only, client-side world generation diagnostic; no recipe or server scan. */
public final class OreLocatorItem extends Item {
    public OreLocatorItem(){super(new Properties().stacksTo(1));}
    @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flag){
        lines.add(Component.literal("Creative mode only • no recipe").withStyle(ChatFormatting.AQUA));
        lines.add(Component.literal("Right-click: toggle ore X-ray"));
        lines.add(Component.literal("Sneak + right-click: cycle ore filter"));
        lines.add(Component.literal("Scans loaded blocks within 64 blocks"));
    }
}
