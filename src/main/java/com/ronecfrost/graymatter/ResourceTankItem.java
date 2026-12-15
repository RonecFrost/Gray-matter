package com.ronecfrost.graymatter;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
public final class ResourceTankItem extends Item{
    public ResourceTankItem(){super(new Properties().stacksTo(1));}
    public static boolean available(Player p){
        for(int i=0;i<p.getInventory().getContainerSize();i++)if(p.getInventory().getItem(i).getItem() instanceof ResourceTankItem)return true;
        return false;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flag){
        lines.add(Component.literal("Materials: Unlimited"));
        lines.add(Component.literal("Blueprint fabrication | works in Survival | no recipe"));
        lines.add(Component.literal("Separate from nanite storage"));
    }
}
