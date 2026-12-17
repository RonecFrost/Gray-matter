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
    public static final int CAPACITY=32000;
    private static net.minecraft.nbt.CompoundTag data(ItemStack s){return s.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();}
    public static int energy(ItemStack s){return s.getItem() instanceof ControllerItem c&&c.creative?CAPACITY:Math.clamp(data(s).getInt("Charge"),0,CAPACITY);}
    public static boolean ready(ItemStack s){return s.getItem() instanceof ControllerItem&&energy(s)>0;}
    private static void setEnergy(ItemStack s,int n){var tag=data(s);tag.putInt("Charge",Math.clamp(n,0,CAPACITY));s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));}
    static int charge(ItemStack s,int n){if(!(s.getItem() instanceof ControllerItem c)||c.creative)return 0;int amount=Math.min(n,CAPACITY-energy(s));if(amount>0)setEnergy(s,energy(s)+amount);return amount;}
    // A carried tablet uses one FE per second, or 20 FE/sec while held.
    @Override public void inventoryTick(ItemStack s,Level level,net.minecraft.world.entity.Entity entity,int slot,boolean selected){
        if(creative||level.isClientSide||!(entity instanceof Player p)||p.isCreative()||energy(s)==0)return;
        if(selected||p.getOffhandItem()==s||level.getGameTime()%20==0)setEnergy(s,energy(s)-1);
    }
    @Override public boolean isBarVisible(ItemStack s){return !creative;}
    @Override public int getBarWidth(ItemStack s){return (int)Math.round(13.0*energy(s)/CAPACITY);}
    @Override public int getBarColor(ItemStack s){return 0x78c8e0;}
    static void unbind(ItemStack s){var t=data(s);t.remove("CorePosition");t.remove("CoreDimension");s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(t));}
    public static String linked(ItemStack s){var t=data(s);return t.contains("CorePosition")?t.getString("CoreDimension")+" "+net.minecraft.core.BlockPos.of(t.getLong("CorePosition")).toShortString():"Not connected";}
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
            if(!ctx.getLevel().isClientSide&&ready(ctx.getItemInHand())){bind(ctx.getItemInHand(),ctx.getLevel(),ctx.getClickedPos());if(ctx.getPlayer()!=null)ctx.getPlayer().displayClientMessage(Component.literal("Tablet linked to "+m.status()),true);}
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("graymatter.controller.help"));
        if(!creative)lines.add(Component.literal(energy(stack)+" / "+CAPACITY+" FE"));
        if(creative)lines.add(Component.literal("Creative: all programs unlocked; no research required").withStyle(net.minecraft.ChatFormatting.AQUA));
        var tag=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        lines.add(Component.literal(tag.contains("CorePosition")?"Core: "+tag.getString("CoreDimension")+" "+net.minecraft.core.BlockPos.of(tag.getLong("CorePosition")).toShortString():"Right-click a core to link"));
        lines.add(Component.literal("Right-click to use app tool; Areas draws, Select inspects"));
    }
}

