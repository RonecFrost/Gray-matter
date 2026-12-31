package com.ronecfrost.graymatter;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;

public final class ResourceTankItem extends Item{
    public static final int CAPACITY=102400;
    public final boolean unlimited;
    public ResourceTankItem(){this(true);}
    public ResourceTankItem(boolean unlimited){super(new Properties().stacksTo(1));this.unlimited=unlimited;}
    private static CompoundTag data(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();}
    public static String material(ItemStack s){return data(s).getString("Material");}
    public static int amount(ItemStack s){CompoundTag t=data(s);return Math.clamp(MaterialRecipes.migrated(t.getInt("Amount"),t.getBoolean("MaterialUnitsV2"),1024),0,CAPACITY);}
    public static void set(ItemStack s,String id,int n){CompoundTag t=data(s);n=Math.clamp(n,0,CAPACITY);t.putBoolean("MaterialUnitsV2",true);t.putInt("Amount",n);t.putString("Material",n==0?"":id);s.set(DataComponents.CUSTOM_DATA,CustomData.of(t));}
    public static String key(ItemStack s){return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();}
    public static boolean validMaterial(ItemStack s){return !s.isEmpty()&&s.getMaxStackSize()>1&&!(s.getItem() instanceof ReservoirItem)&&!(s.getItem() instanceof ResourceTankItem)&&ItemStack.isSameItemSameComponents(s,new ItemStack(s.getItem()));}
    public static boolean available(Player p){
        for(int i=0;i<p.getInventory().getContainerSize();i++){ItemStack s=p.getInventory().getItem(i);if(s.getItem() instanceof ResourceTankItem r&&(r.unlimited||amount(s)>0))return true;}return false;
    }
    private static ItemStack find(Player p,BlockState state){
        String id=BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString();
        ItemStack finite=ItemStack.EMPTY;
        for(int i=0;i<p.getInventory().getContainerSize();i++){
            ItemStack s=p.getInventory().getItem(i);
            if(s.getItem() instanceof ResourceTankItem r){
                if(r.unlimited)return s;if(finite.isEmpty()&&MaterialRecipes.reconstruction(new ItemStack(state.getBlock().asItem()),material(s))>0&&amount(s)>=MaterialRecipes.reconstruction(new ItemStack(state.getBlock().asItem()),material(s))&&!id.equals("minecraft:air"))finite=s;
            }
        }
        return finite;
    }
    public static boolean has(Player p,BlockState state){return !find(p,state).isEmpty();}
    public static void consume(Player p,BlockState state){
        ItemStack s=find(p,state);if(s.getItem() instanceof ResourceTankItem r&&!r.unlimited){set(s,material(s),amount(s)-MaterialRecipes.reconstruction(new ItemStack(state.getBlock().asItem()),material(s)));p.getInventory().setChanged();}
    }
    @Override public boolean shouldCauseReequipAnimation(ItemStack oldStack,ItemStack newStack,boolean slotChanged){
        return slotChanged||!ItemStack.isSameItem(oldStack,newStack);
    }
    @Override public boolean isBarVisible(ItemStack s){return !unlimited;}
    @Override public int getBarWidth(ItemStack s){return (int)Math.round(13.0*amount(s)/CAPACITY);}
    @Override public int getBarColor(ItemStack s){return 0x89aeff;}
    @Override public void appendHoverText(ItemStack stack,TooltipContext ctx,List<Component> lines,TooltipFlag flag){
        if(unlimited){lines.add(Component.literal("Materials: Unlimited"));lines.add(Component.literal("Blueprint fabrication | works in Survival | no recipe"));}
        else {
            ResourceLocation id=ResourceLocation.tryParse(material(stack));
            lines.add(Component.literal("Material: "+(amount(stack)==0||id==null?"Empty":BuiltInRegistries.ITEM.get(id).getDescription().getString())));
            lines.add(Component.literal(String.format(java.util.Locale.ROOT,"%,d / %,d NM",amount(stack),CAPACITY)));
            lines.add(Component.literal("Refill at nano port; sneak-use to deposit"));
        }
    }
}

