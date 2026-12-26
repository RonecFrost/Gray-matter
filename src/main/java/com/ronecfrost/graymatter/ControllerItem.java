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
        if(c.creative)return ResearchProject.creativeAll();
        long bits=(data(s).getLong("Programs")|data(s).getLong("ExternalPrograms"))&ResearchProject.all()&~ResearchProject.upgradeMask();
        for(var project:ResearchProject.values())if(project.tabletTier()>0&&project.tabletTier()<=tabletTier(s))bits|=project.bit();
        return bits;
    }
    public static boolean allows(ItemStack s,ResearchProject project){return s.getItem() instanceof ControllerItem&&(programs(s)&project.bit())!=0;}
    /** Server checks live core permissions; the client receives only a transient display hint. */
    public static long networkPrograms(Player p,ItemStack s){
        if(p==null||!ready(s))return 0;
        var core=linkedCore(p,s);if(core==null)return 0;
        return p.level().isClientSide?data(s).getLong("NetworkPrograms"):core.networkPrograms();
    }
    public static long accessiblePrograms(Player p,ItemStack s){return programs(s)|networkPrograms(p,s);}
    public static boolean allows(Player p,ItemStack s,ResearchProject project){return (accessiblePrograms(p,s)&project.bit())!=0;}
    static void syncNetwork(Player p,ItemStack s){
        if(!(s.getItem() instanceof ControllerItem)||p.level().isClientSide)return;
        var tag=data(s);long mask=networkPrograms(p,s);if(mask==tag.getLong("NetworkPrograms"))return;
        if(mask==0)tag.remove("NetworkPrograms");else tag.putLong("NetworkPrograms",mask);
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
        p.getInventory().setChanged();
    }
    public static boolean hasProgram(Player p,ResearchProject project){
        if(p==null)return false;
        for(int i=0;i<p.getInventory().getContainerSize();i++){ItemStack s=p.getInventory().getItem(i);if(ready(s)&&allows(p,s,project))return true;}
        return false;
    }
    public static int tabletTier(ItemStack s){return s.getItem() instanceof ControllerItem c?(c.creative?4:Math.clamp(data(s).getInt("TabletTier"),1,4)):0;}
    public static long internalCapacity(ItemStack s){return s.getItem() instanceof ControllerItem c?(c.creative?Long.MAX_VALUE:(long)MemorySize.TIER1<<(tabletTier(s)-1)):0;}
    public static boolean hasExternal(ItemStack s){return s.getItem() instanceof ControllerItem&&data(s).contains("ExternalMemory");}
    public static long externalCapacity(ItemStack s){return data(s).getBoolean("ExternalUnlimited")?Long.MAX_VALUE:data(s).getInt("ExternalCapacity");}
    public static long storageCapacity(ItemStack s){long base=internalCapacity(s),extra=externalCapacity(s);return base==Long.MAX_VALUE||extra==Long.MAX_VALUE?Long.MAX_VALUE:base+extra;}
    public static String externalName(ItemStack s){return data(s).getString("ExternalName");}
    private static long internalPrograms(ItemStack s){return data(s).getLong("Programs")&ResearchProject.all()&~ResearchProject.upgradeMask();}
    private static ItemStack external(ItemStack s,net.minecraft.core.HolderLookup.Provider reg){return ItemStack.parseOptional(reg,data(s).getCompound("ExternalMemory"));}
    private static void setExternal(ItemStack s,ItemStack drive,net.minecraft.core.HolderLookup.Provider reg){
        var tag=data(s);
        if(drive.isEmpty()){for(String k:List.of("ExternalMemory","ExternalPrograms","ExternalCapacity","ExternalUnlimited","ExternalUsed","ExternalName"))tag.remove(k);}
        else{
            tag.put("ExternalMemory",drive.saveOptional(reg));var files=ResearchDriveItem.files(drive);long bits=0;
            for(var p:ResearchProject.values())if(p.available()&&files.getCompound(p.name()).getBoolean("Done"))bits|=p.bit();
            tag.putLong("ExternalPrograms",bits);tag.putInt("ExternalCapacity",ResearchDriveItem.capacity(drive));tag.putBoolean("ExternalUnlimited",ResearchDriveItem.unlimited(drive));tag.putInt("ExternalUsed",ResearchDriveItem.used(files));tag.putString("ExternalName",ResearchDriveItem.name(drive));
        }
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
    }
    static boolean insertExternal(Player p,ItemStack tablet,int slot){
        if(!(tablet.getItem() instanceof ControllerItem c)||c.creative||hasExternal(tablet)||slot<0||slot>=36)return false;
        var item=p.getInventory().getItem(slot);if(!ResearchDriveItem.isDrive(item))return false;
        setExternal(tablet,item.copyWithCount(1),p.registryAccess());item.shrink(1);p.getInventory().setChanged();return true;
    }
    static boolean ejectExternal(Player p,ItemStack tablet){
        if(!hasExternal(tablet))return false;var drive=external(tablet,p.registryAccess());
        int slot=p.getInventory().getFreeSlot();if(!ResearchDriveItem.isDrive(drive)||slot<0)return false;
        p.getInventory().setItem(slot,drive);
        setExternal(tablet,ItemStack.EMPTY,p.registryAccess());p.getInventory().setChanged();return true;
    }
    public static ResearchProject nextUpgrade(ItemStack s){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative)return null;
        int next=tabletTier(s)+1;for(var pr:ResearchProject.values())if(pr.tabletTier()==next)return pr;return null;
    }
    static boolean applyUpgrade(ItemStack s,ResearchProject project){
        if(project==null||nextUpgrade(s)!=project)return false;
        var tag=data(s);tag.putInt("TabletTier",project.tabletTier());
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));return true;
    }
    public static int storageUsed(ItemStack s){return ResearchProject.memory(internalPrograms(s))+data(s).getInt("ExternalUsed");}
    static boolean install(ItemStack s,long programs){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative)return false;
        long requested=programs&ResearchProject.all()&~ResearchProject.upgradeMask();
        if(requested==0)return false;
        long next=internalPrograms(s)|requested;
        if(ResearchProject.memory(next)>internalCapacity(s))return false;
        var tag=data(s);tag.putLong("Programs",next);s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));return true;
    }
    static boolean install(ItemStack s,long requested,net.minecraft.core.HolderLookup.Provider reg){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative)return false;
        requested&=ResearchProject.all()&~ResearchProject.upgradeMask();if(requested==0)return false;
        if((programs(s)&requested)==requested)return true;
        if(install(s,requested))return true;
        var drive=external(s,reg);if(!ResearchDriveItem.isDrive(drive))return false;var files=ResearchDriveItem.files(drive);
        for(var p:ResearchProject.values())if((requested&p.bit())!=0&&!files.getCompound(p.name()).getBoolean("Done")){
            var f=new net.minecraft.nbt.CompoundTag();f.putBoolean("Done",true);f.putInt("Progress",p.cost);files.put(p.name(),f);
        }
        if(!ResearchDriveItem.unlimited(drive)&&ResearchDriveItem.used(files)>ResearchDriveItem.capacity(drive))return false;
        ResearchDriveItem.files(drive,files);setExternal(s,drive,reg);return true;
    }
    static boolean uninstall(ItemStack s,ResearchProject p){
        if(!(s.getItem() instanceof ControllerItem c)||c.creative||p.tabletTier()>0||(internalPrograms(s)&p.bit())==0)return false;
        var tag=data(s);tag.putLong("Programs",internalPrograms(s)&~p.bit());s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));return true;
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
            ItemStack s=p.getItemInHand(hand);if(ready(s)&&allows(p,s,program))return spendAction(p,hand);
        }
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack s=p.getInventory().getItem(i);if(!ready(s)||!allows(p,s,program))continue;
            if(p.isCreative())return true;
            boolean ok=spend(s,1);if(ok)p.getInventory().setChanged();return ok;
        }
        return false;
    }
    // Only occasional automatic network connection checks; no standby consumption.
    @Override public void inventoryTick(ItemStack s,Level level,net.minecraft.world.entity.Entity entity,int slot,boolean selected){
        if(level.isClientSide||!(entity instanceof Player p))return;
        if(level.getGameTime()%10==0){if(ready(s))autoLink(p,s);syncNetwork(p,s);}
    }
    // Charge, stored programs and network changes must not replay the hand equip animation.
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){
        return slotChanged||!ItemStack.isSameItem(oldStack,newStack);
    }
    @Override public boolean isBarVisible(ItemStack s){return !creative;}
    @Override public int getBarWidth(ItemStack s){return (int)Math.round(13.0*energy(s)/CAPACITY);}
    @Override public int getBarColor(ItemStack s){return 0x78c8e0;}
    static void unbind(ItemStack s){var t=data(s);t.remove("CorePosition");t.remove("CoreDimension");t.remove("NetworkPrograms");s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(t));}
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
        tag.putString("CoreDimension",level.dimension().location().toString());tag.putLong("CorePosition",pos.asLong());tag.remove("NetworkPrograms");
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
    }
    @Override public InteractionResult useOn(UseOnContext ctx) {
        if(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof MachineEntity m &&
            (m.kind()==Industry.Kind.CORE||m.kind()==Industry.Kind.CREATIVE_CORE)){
            if(!ctx.getLevel().isClientSide&&ready(ctx.getItemInHand())){bind(ctx.getItemInHand(),ctx.getLevel(),ctx.getClickedPos());if(ctx.getPlayer()!=null)syncNetwork(ctx.getPlayer(),ctx.getItemInHand());if(ctx.getPlayer()!=null)ctx.getPlayer().displayClientMessage(Component.literal("Tablet linked to "+m.status()),true);}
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



