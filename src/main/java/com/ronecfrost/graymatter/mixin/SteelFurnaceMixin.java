package com.ronecfrost.graymatter.mixin;

import com.ronecfrost.graymatter.Industry;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coal in the fuel slot is a stoichiometric ingredient, not a reusable hot furnace. */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class SteelFurnaceMixin {
    @Shadow int litTime;
    @Shadow int litDuration;
    @Shadow int cookingProgress;
    @Shadow int cookingTotalTime;
    @Inject(method="serverTick",at=@At("HEAD"),cancellable=true)
    private static void graymatter$steel(Level level,BlockPos pos,BlockState state,AbstractFurnaceBlockEntity furnace,CallbackInfo ci){
        if(!(furnace instanceof BlastFurnaceBlockEntity))return;
        SteelFurnaceMixin f=(SteelFurnaceMixin)(Object)furnace;
        var data=furnace.getPersistentData();
        boolean running=data.getBoolean("graymatter_steel");
        ItemStack iron=furnace.getItem(0),coal=furnace.getItem(1),out=furnace.getItem(2);
        ItemStack steel=new ItemStack(Industry.steelIngot());
        boolean valid=iron.is(Items.IRON_INGOT)&&coal.is(Items.COAL)&&(out.isEmpty()||(ItemStack.isSameItemSameComponents(out,steel)&&out.getCount()<out.getMaxStackSize()));
        if(!valid){
            if(running){data.remove("graymatter_steel");f.litTime=0;f.litDuration=0;f.cookingProgress=0;f.cookingTotalTime=100;if(state.getValue(AbstractFurnaceBlock.LIT))level.setBlock(pos,state.setValue(AbstractFurnaceBlock.LIT,false),3);furnace.setChanged();}
            return;
        }
        // Let a previously lit vanilla furnace finish its ongoing fuel burn before taking control.
        if(!running&&f.litTime>0)return;
        if(!running){data.putBoolean("graymatter_steel",true);f.cookingProgress=0;}
        f.litTime=2;f.litDuration=2;f.cookingTotalTime=100;
        if(++f.cookingProgress>=100){
            furnace.removeItem(0,1);furnace.removeItem(1,1);
            if(out.isEmpty())furnace.setItem(2,steel);else out.grow(1);
            f.cookingProgress=0;
            if(!furnace.getItem(0).is(Items.IRON_INGOT)||!furnace.getItem(1).is(Items.COAL)){
                data.remove("graymatter_steel");f.litTime=0;f.litDuration=0;
            }
        }
        if(state.getValue(AbstractFurnaceBlock.LIT)!=(f.litTime>0))level.setBlock(pos,state.setValue(AbstractFurnaceBlock.LIT,f.litTime>0),3);
        furnace.setChanged();ci.cancel();
    }
}
