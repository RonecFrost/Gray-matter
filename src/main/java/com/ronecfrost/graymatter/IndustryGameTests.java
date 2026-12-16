package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GrayMatter.ID)
@PrefixGameTestTemplate(false)
public final class IndustryGameTests {
    @GameTest(template="furnace_test", timeoutTicks=180)
    public static void coalMakesSteelButCharcoalDoesNot(GameTestHelper test) {
        BlockPos a=new BlockPos(1,1,1), b=new BlockPos(2,1,1);
        test.setBlock(a,Blocks.BLAST_FURNACE);test.setBlock(b,Blocks.BLAST_FURNACE);
        BlastFurnaceBlockEntity coal=(BlastFurnaceBlockEntity)test.getLevel().getBlockEntity(test.absolutePos(a));
        BlastFurnaceBlockEntity charcoal=(BlastFurnaceBlockEntity)test.getLevel().getBlockEntity(test.absolutePos(b));
        test.assertTrue(coal!=null&&charcoal!=null,"Blast furnaces failed to initialize");
        coal.setItem(0,new ItemStack(Items.IRON_INGOT));coal.setItem(1,new ItemStack(Items.COAL));
        charcoal.setItem(0,new ItemStack(Items.IRON_INGOT));charcoal.setItem(1,new ItemStack(Items.CHARCOAL));
        test.runAfterDelay(135,()->{
            test.assertTrue(coal.getItem(2).is(Industry.steelIngot()),"Coal + iron did not produce steel");
            test.assertTrue(coal.getItem(0).isEmpty()&&coal.getItem(1).isEmpty(),"Steel did not consume iron and coal");
            test.assertTrue(!charcoal.getItem(2).is(Industry.steelIngot()),"Charcoal unexpectedly produced steel");
            test.succeed();
        });
    }
}
