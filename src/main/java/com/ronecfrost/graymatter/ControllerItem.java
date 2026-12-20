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
    public static long programs(ItemStack s){
        if(!(s.getItem() instanceof ControllerItem c))return 0;
        return c.creative?ResearchProject.creativeAll():data(s).getLong("Programs")&ResearchProject.all();
    }
    public static boolean allows(ItemStack s,ResearchProject project){return s.getItem() instanceof ControllerItem&&(programs(s)&project.bit())!=0;}
    public static boolean hasProgram(Player p,ResearchProject project){
        if(p==null)return false;
        for(int i=0;i<p.getInventory().getContainerSize();i++){ItemStack s=p.getInventory().getItem(i);if(ready(s)&&allows(s,project))return true;}
        return false;
    }
    public static long storageCapacity(ItemStack s){return s.getItem() instanceof ControllerItem c?(c.creative?Long.MAX_VALUE:MemorySize.TIER1):0;}
    public static int storageUsed(ItemStack s){return ResearchProject.memory(programs(s)&ResearchProject.all());}
    static boolean install(ItemStack s,long programs){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative)return false;
        long next=(programs(s)|programs)&ResearchProject.all();
        if(ResearchProject.memory(next)>storageCapacity(s))return false;
        var tag=data(s);tag.putLong("Programs",next);s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));return true;
    }
    static boolean uninstall(ItemStack s,ResearchProject p){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative||!allows(s,p))return false;
        var tag=data(s);tag.putLong("Programs",programs(s)&~p.bit());s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));return true;
    }
    static ItemStack findTablet(Player p){
        if(p.getMainHandItem().getItem() instanceof ControllerItem)return p.getMainHandItem();
        if(p.getOffhandItem().getItem() instanceof ControllerItem)return p.getOffhandItem();
        for(int i=0;i<p.getInventory().getContainerSize();i++){ItemStack stack=p.getInventory().getItem(i);if(stack.getItem() instanceof ControllerItem c&&!c.creative)return stack;}
        return ItemStack.EMPTY;
    }
    public static net.minecraft.core.BlockPos linkedPosition(ItemStack s,Level level){
        var tag=data(s);return tag.contains("CorePosition")&&tag.getString("CoreDimension").equals(level.dimension().location().toString())?net.minecraft.core.BlockPos.of(tag.getLong("CorePosition")):null;
    }
    static MachineEntity linkedCore(Player p,ItemStack s){
        var pos=linkedPosition(s,p.level());
        return pos!=null&&MachineEntity.inSignalRange(p.blockPosition(),pos)&&p.level().hasChunkAt(pos)&&p.level().getBlockEntity(pos) instanceof MachineEntity m&&m.isCore()?m:null;
    }
    public static boolean hasNetwork(Player p,ItemStack s){return p!=null&&ready(s)&&linkedCore(p,s)!=null;}
    private static String draftKey(ItemStack s,Level level){var pos=linkedPosition(s,level);return pos==null?"":level.dimension().location()+":"+pos.asLong();}
    public static RouteDraft draft(ItemStack s,Level level){
        String key=draftKey(s,level);if(key.isEmpty())return RouteDraft.EMPTY;
        return RouteDraft.load(data(s).getCompound("LogisticsDrafts").getCompound(key));
    }
    static void storeDraft(ItemStack s,Level level,RouteDraft draft){
        String key=draftKey(s,level);if(key.isEmpty())return;
        var tag=data(s);var drafts=tag.getCompound("LogisticsDrafts");
        if(draft.equals(RouteDraft.EMPTY))drafts.remove(key);
        else {if(!drafts.contains(key)&&drafts.getAllKeys().size()>=16)drafts.remove(drafts.getAllKeys().iterator().next());drafts.put(key,draft.save());}
        tag.put("LogisticsDrafts",drafts);s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
    }
    public static String home(ItemStack s){var t=data(s);return t.contains("HomePosition")?t.getString("HomeDimension")+" "+net.minecraft.core.BlockPos.of(t.getLong("HomePosition")).toShortString():"No home core";}
    public static boolean autoConnect(ItemStack s){return data(s).getBoolean("AutoConnect");}
    static void setHome(ItemStack s,Level level,net.minecraft.core.BlockPos pos){var t=data(s);t.putString("HomeDimension",level.dimension().location().toString());t.putLong("HomePosition",pos.asLong());t.putBoolean("AutoConnect",true);s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(t));}
    static void toggleAuto(ItemStack s){var t=data(s);t.putBoolean("AutoConnect",!t.getBoolean("AutoConnect"));s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(t));}
    private static void autoLink(Player p,ItemStack s){
        if(!autoConnect(s)||linkedCore(p,s)!=null)return;
        var t=data(s);if(!t.contains("HomePosition")||!t.getString("HomeDimension").equals(p.level().dimension().location().toString()))return;
        var pos=net.minecraft.core.BlockPos.of(t.getLong("HomePosition"));
        if(MachineEntity.inSignalRange(p.blockPosition(),pos)&&p.level().hasChunkAt(pos)&&p.level().getBlockEntity(pos) instanceof MachineEntity m&&m.isCore())bind(s,p.level(),pos);
    }
    private static void setEnergy(ItemStack s,int n){var tag=data(s);tag.putInt("Charge",Math.clamp(n,0,CAPACITY));s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));}
    static int charge(ItemStack s,int n){if(!(s.getItem() instanceof ControllerItem c)||c.creative)return 0;int amount=Math.min(n,CAPACITY-energy(s));if(amount>0)setEnergy(s,energy(s)+amount);return amount;}
    /** Charge is consumed only by successful server-authorized actions. */
    static boolean spend(ItemStack s,int n){
        if(!(s.getItem() instanceof ControllerItem c)||n<=0)return false;
        if(c.creative)return true;
        int available=energy(s);if(available<n)return false;
        setEnergy(s,available-n);return true;
    }
    static boolean canAct(Player p,InteractionHand hand,int cost){
        ItemStack s=p.getItemInHand(hand);
        return ready(s)&&(p.isCreative()||((ControllerItem)s.getItem()).creative||energy(s)>=cost);
    }
    static boolean spendAction(Player p,InteractionHand hand){
        ItemStack s=p.getItemInHand(hand);
        if(!ready(s))return false;
        if(p.isCreative())return true;
        boolean ok=spend(s,1);if(ok)p.getInventory().setChanged();return ok;
    }
    static boolean spendProgramAction(Player p,ResearchProject program){
        // Prefer the held device, otherwise use a carried device with this program.
        for(InteractionHand hand:InteractionHand.values()){
            ItemStack s=p.getItemInHand(hand);if(ready(s)&&allows(s,program))return spendAction(p,hand);
        }
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack s=p.getInventory().getItem(i);if(!ready(s)||!allows(s,program))continue;
            if(p.isCreative())return true;
            boolean ok=spend(s,1);if(ok)p.getInventory().setChanged();return ok;
        }
        return false;
    }
    // Only occasional automatic network connection checks; no standby consumption.
    @Override public void inventoryTick(ItemStack s,Level level,net.minecraft.world.entity.Entity entity,int slot,boolean selected){
        if(level.isClientSide||!(entity instanceof Player p)||energy(s)==0)return;
        if(level.getGameTime()%20==0)autoLink(p,s);
    }
    // Charge, stored programs and network changes must not replay the hand equip animation.
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){
        return slotChanged||!ItemStack.isSameItem(oldStack,newStack);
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
        if(!creative){lines.add(Component.literal(energy(stack)+" / "+CAPACITY+" FE"));lines.add(Component.literal("Power used only during active operations"));}
        if(creative)lines.add(Component.literal("Creative: all programs unlocked; no research required").withStyle(net.minecraft.ChatFormatting.AQUA));
        var tag=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        lines.add(Component.literal(tag.contains("CorePosition")?"Core: "+tag.getString("CoreDimension")+" "+net.minecraft.core.BlockPos.of(tag.getLong("CorePosition")).toShortString():"Right-click a core to link"));
        lines.add(Component.literal("Storage: "+MemorySize.format(storageUsed(stack))+" / "+MemorySize.format(storageCapacity(stack))));
        lines.add(Component.literal("R: tablet | "+Long.bitCount(programs(stack))+" researched programs"));
    }
}


