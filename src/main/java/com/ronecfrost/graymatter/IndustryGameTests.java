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
    @GameTest(template="furnace_test")
    public static void locatorRecognizesOres(GameTestHelper test){
        String[] types={"tin","molybdenum"};
        for(int i=0;i<types.length;i++)for(String prefix:new String[]{"","deepslate_"}){
            var ore=Industry.ORES.get(prefix+types[i]+"_ore").get();
            test.assertTrue(Industry.locatorOreType(ore.defaultBlockState())==i+1,"Wrong locator type for "+prefix+types[i]);
        }
        test.assertTrue(Industry.locatorOreType(Blocks.IRON_ORE.defaultBlockState())==0,"Locator should ignore vanilla iron");
        test.assertTrue(Industry.locatorOreType(Blocks.STONE.defaultBlockState())==0,"Locator should ignore stone");
        test.assertTrue(!Industry.ORES.containsKey("silver_ore")&&!Industry.PARTS.containsKey("silver_ingot"),"Silver must not be registered");
        test.assertTrue(Industry.inTag(new ItemStack(Items.COPPER_INGOT),"ingots/copper"),"Copper tag must accept vanilla copper");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void storageBlocksAndFrameRegistered(GameTestHelper test){
        for(String material:new String[]{"raw_tin","tin"}){
            var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,material+"_block");
            var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(id);
            test.assertTrue(block!=Blocks.AIR,"Missing storage block "+id);
            test.assertTrue(Industry.inTag(new ItemStack(block.asItem()),"storage_blocks/"+material),"Missing common storage item tag "+id);
            test.assertTrue(Industry.locatorOreType(block.defaultBlockState())==0,"Storage block must not be highlighted as ore");
        }
        test.assertTrue(Industry.STEEL_FRAME.get().asItem() instanceof net.minecraft.world.item.BlockItem,"Steel frame must be placeable");
        test.assertTrue(Industry.locatorOreType(Industry.STEEL_FRAME.get().defaultBlockState())==0,"Frame is not ore");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void steelFrameOpenings(GameTestHelper test){
        var horizontal=net.minecraft.world.phys.shapes.Shapes.create(new net.minecraft.world.phys.AABB(0,0.126,0.20,1,1,0.80));
        var longitudinal=net.minecraft.world.phys.shapes.Shapes.create(new net.minecraft.world.phys.AABB(0.20,0.126,0,0.80,1,1));
        var center=net.minecraft.world.phys.shapes.Shapes.create(new net.minecraft.world.phys.AABB(0.20,0,0.20,0.80,1,0.80));
        var corner=net.minecraft.world.phys.shapes.Shapes.create(new net.minecraft.world.phys.AABB(0,0,0,0.12,1,0.12));
        var and=net.minecraft.world.phys.shapes.BooleanOp.AND;
        test.assertTrue(net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(SteelFrameBlock.WALLS,horizontal,and),"Frame must block east-west passage");
        test.assertTrue(net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(SteelFrameBlock.WALLS,longitudinal,and),"Frame must block north-south passage");
        test.assertTrue(!net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(SteelFrameBlock.WALLS,center,and),"Frame center must be vertically open");
        test.assertTrue(net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(SteelFrameBlock.WALLS,corner,and),"Frame corner post must collide");
        test.succeed();
    }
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
