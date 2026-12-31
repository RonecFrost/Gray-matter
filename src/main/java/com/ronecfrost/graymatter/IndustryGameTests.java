package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;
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
    @GameTest(template="furnace_test")
    public static void universalTanksSwitchResources(GameTestHelper test){
        BlockPos p=new BlockPos(1,1,1),a=new BlockPos(2,1,1),b=new BlockPos(2,1,2);
        test.setBlock(p,Industry.MACHINES.get(Industry.Kind.PORT).get());
        test.setBlock(a,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        test.setBlock(b,Industry.MACHINES.get(Industry.Kind.MATERIAL_TANK).get());
        var level=test.getLevel();
        MachineEntity port=(MachineEntity)level.getBlockEntity(test.absolutePos(p));
        MachineEntity tank=(MachineEntity)level.getBlockEntity(test.absolutePos(a));
        MachineEntity legacy=(MachineEntity)level.getBlockEntity(test.absolutePos(b));
        test.assertTrue(port!=null&&tank!=null&&legacy!=null,"Tank network failed to initialize");
        int amount=MachineEntity.NANITE_CAP+128;
        test.assertTrue(port.insertNanites(amount)==amount,"Universal and legacy cells must share capacity");
        var items=port.itemCapability();var stone=new ItemStack(Items.STONE,64);
        test.assertTrue(items.insertItem(0,stone,false).getCount()==64,"Nanite-filled tank must reject materials");
        test.assertTrue(port.withdrawNanites(amount)==amount,"Nanite withdrawal must conserve stock");
        test.assertTrue(port.insertMaterial("minecraft:stone",6400,true)==6400,"Simulated material insertion should succeed");
        test.assertTrue(port.withdrawMaterial("minecraft:stone",6400,true)==0,"Simulation must not mutate contents");
        test.assertTrue(items.insertItem(0,stone,false).getCount()==64,"Solid items cannot skip disassembly");
        test.assertTrue(port.insertMaterial("minecraft:stone",6400,false)==6400,"Empty network must accept material");
        test.assertTrue(port.insertNanites(1)==0,"Material-filled tank must reject nanites");
        test.assertTrue(port.insertMaterial("minecraft:dirt",100,false)==0,"Tank must reject a different material");
        test.assertTrue(port.withdrawMaterial("minecraft:stone",3200,true)==3200&&port.withdrawMaterial("minecraft:stone",6400,true)==6400,"Simulation must not extract contents");
        test.assertTrue(port.withdrawMaterial("minecraft:stone",6400,false)==6400,"Material withdrawal conserves units");
        test.assertTrue(port.insertNanites(128)==128&&port.withdrawNanites(128)==128,"Empty tank must switch back to nanites");
        var oldNanites=new net.minecraft.nbt.CompoundTag();oldNanites.putInt("Stock",243);
        tank.loadAdditional(oldNanites,level.registryAccess());
        var oldMaterial=new net.minecraft.nbt.CompoundTag();oldMaterial.putInt("Stock",17);oldMaterial.putString("Material","minecraft:stone");
        legacy.loadAdditional(oldMaterial,level.registryAccess());
        test.assertTrue(port.insertNanites(1)==0,"Mixed legacy networks must reject insertion");
        test.assertTrue(port.withdrawNanites(243)==243,"Legacy nanites must survive migration");
        test.assertTrue(port.withdrawMaterial("minecraft:stone",1700,false)==1700,"Legacy materials must survive migration");
        test.assertTrue(port.insertNanites(1)==1,"Drained legacy cells must be reusable");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void survivalTankBootstrap(GameTestHelper test){
        var level=test.getLevel();BlockPos fp=new BlockPos(1,1,1),tp=new BlockPos(2,1,1),pp=tp.above();
        test.setBlock(fp,Industry.MACHINES.get(Industry.Kind.FABRICATOR).get());
        test.setBlock(tp,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        var fab=(MachineEntity)level.getBlockEntity(test.absolutePos(fp));var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(tp));
        fab.inventory.setItem(0,new ItemStack(Items.COAL,1));fab.inventory.setItem(1,new ItemStack(Industry.PARTS.get("tin_ingot").get()));fab.receiveEnergy(10000,false);
        for(int i=0;i<200;i++)fab.tick();
        test.assertTrue(fab.menuValue(MachineMenu.NANITES)==0&&tank.localNanites(1000,true)==256,"Survival fabricator deposits two batches without any port");
        test.assertTrue(tank.tankVisualFill()>0&&tank.tankVisualKey().equals(MachineEntity.NANITE_RESOURCE)&&tank.getUpdateTag(level.registryAccess()).getBoolean("TankVisual"),"Filled tank has synchronized visual");
        test.setBlock(pp,Industry.MACHINES.get(Industry.Kind.PORT).get());var port=(MachineEntity)level.getBlockEntity(test.absolutePos(pp));
        var portable=new ItemStack(GrayMatter.STORAGE.get());
        port.inventory.setItem(1,portable);port.tick();
        test.assertTrue(ReservoirItem.amount(portable)==256&&tank.localNanites(1000,true)==0&&tank.tankVisualFill()==0,"Withdraw slot fills handheld reservoir and empties visual");
        port.inventory.setItem(1,ItemStack.EMPTY);port.inventory.setItem(0,portable);port.tick();
        test.assertTrue(ReservoirItem.amount(portable)==0&&tank.localNanites(1000,true)==256,"Deposit slot restores exact population");
        test.assertTrue(port.menuValue(MachineMenu.CONNECTED)==1&&port.menuValue(MachineMenu.PORT_N)==256,"Port displays detected cell and population");
        var water=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000);
        var execute=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        test.assertTrue(tank.fluidCapability().fill(water,execute)==0,"Direct fluid input refuses nanite-filled tank");
        port.withdrawNanites(256);var mt=new ItemStack(Industry.PORTABLE_MATERIAL.get());ResourceTankItem.set(mt,"minecraft:coal",32);
        port.inventory.setItem(0,mt);port.tick();
        test.assertTrue(ResourceTankItem.amount(mt)==0&&tank.tankVisualKey().equals("minecraft:coal"),"Material portable tank deposits and changes visual");
        port.inventory.setItem(0,ItemStack.EMPTY);port.inventory.setItem(1,mt);port.tick();
        test.assertTrue(ResourceTankItem.amount(mt)==32&&tank.tankVisualFill()==0,"Material withdraw preserves contents");
        test.assertTrue(tank.fluidCapability().fill(water,execute)==1000&&tank.tankVisualKey().equals("!fluid:minecraft:water"),"Real liquids can enter tank directly and render");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void directNanitePipe(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),fp=new BlockPos(2,1,1),tp=new BlockPos(1,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        test.setBlock(fp,Industry.MACHINES.get(Industry.Kind.FABRICATOR).get());
        test.setBlock(tp,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var fab=(MachineEntity)level.getBlockEntity(test.absolutePos(fp));var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(tp));
        fab.inventory.setItem(0,new ItemStack(Items.COAL,1));fab.inventory.setItem(1,new ItemStack(Industry.PARTS.get("tin_ingot").get()));fab.receiveEnergy(10000,false);
        for(int i=0;i<200;i++)fab.tick();
        test.assertTrue(fab.menuValue(MachineMenu.NANITES)==256&&tank.localNanites(1000,true)==0,"Isolated fabrication buffers two batches");
        var a=new CoreLogistics.Endpoint(test.absolutePos(fp),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(tp),Direction.UP);
        test.assertTrue(UtilityTransport.endpoint(core,a,ConduitType.LIQUID,true)&&UtilityTransport.endpoint(core,b,ConduitType.LIQUID,false),"Fluid route accepts direct faces without a port");
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,ConduitType.LIQUID.token,16,0,0,true,80),"Build direct bulk pipe");
        for(int i=0;i<140;i++)core.logistics.tick(core);
        var route=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,route)&&fab.menuValue(MachineMenu.NANITES)==0&&tank.localNanites(1000,true)==256,"Completed physical pipe delivers exact nanite units");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void logisticsResearchAndRackOrientation(GameTestHelper test){
        var root=ResearchProject.LOGISTICS;var item=ResearchProject.NANOTUBES;var bundle=ResearchProject.BUNDLED_CONDUITS;
        long all=item.bit()|ResearchProject.DATA_CABLES.bit()|ResearchProject.POWER_CABLES.bit()|ResearchProject.LIQUID_PIPES.bit();
        test.assertTrue(root.canResearch(0)&&!item.canResearch(0)&&item.canResearch(root.bit()),"Basic research grants couriers before item tubes");
        for(var required:bundle.dependencies())test.assertTrue(!bundle.prerequisites(all&~required.bit()),"Bundling requires "+required.label);
        test.assertTrue(bundle.prerequisites(all)&&!bundle.canResearch(all)&&bundle.canResearch(all|root.bit()|ResearchProject.BUILD.bit()|ResearchProject.FLUID_PUMP.bit()),"All four transport types and ancestry required for bundling");
        var rack=Industry.MACHINES.get(Industry.Kind.RACK).get();var state=rack.defaultBlockState().setValue(MachineBlock.SIDES.get(Direction.NORTH),true);
        for(var rotation:net.minecraft.world.level.block.Rotation.values()){
            var rotated=state.rotate(rotation);
            test.assertTrue(rotated.getValue(ServerRackBlock.FACING)==rotation.rotate(Direction.NORTH)&&rotated.getValue(MachineBlock.SIDES.get(Direction.NORTH)),"Rack front rotates without changing module bay");
        }
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void burnerChargesTablet(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.BURNER).get());
        MachineEntity machine=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        var handler=machine.itemCapability();
        test.assertTrue(handler.getSlots()==2,"Burner needs only fuel and charge slots");
        test.assertTrue(!handler.isItemValid(0,new ItemStack(Items.STONE)),"Burner must reject unrelated fuel");
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        test.assertTrue(!ControllerItem.ready(tablet),"New survival controller must start uncharged");
        handler.insertItem(0,new ItemStack(Items.COAL),false);handler.insertItem(1,tablet,false);
        test.runAfterDelay(8,()->{
            test.assertTrue(ControllerItem.energy(machine.inventory.getItem(1))>0,"Burner must charge tablet");
            test.assertTrue(machine.getBlockState().getValue(MachineBlock.SIDES.get(net.minecraft.core.Direction.UP)),"Burner must visibly run");
            test.succeed();
        });
    }
    @GameTest(template="furnace_test")
    public static void rackMountsFourModules(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        MachineEntity r=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        var slots=r.itemCapability();
        test.assertTrue(slots.getSlots()==6,"Rack must have four compute and two fan bays");
        var cpu=new ItemStack(Industry.PARTS.get("tier1_processor").get(),4);
        test.assertTrue(slots.insertItem(0,cpu,false).getCount()==3,"A rack bay accepts only one module");
        slots.insertItem(2,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        r.receiveEnergy(1000,false);
        test.runAfterDelay(4,()->{
            test.assertTrue(r.menuValue(MachineMenu.CPU)==1&&r.menuValue(MachineMenu.MEMORY)==1,"Rack counts must reflect modules");
            test.assertTrue(r.menuValue(MachineMenu.ACTIVE)==1,"Rack must be powered");
            test.assertTrue(r.getBlockState().getValue(MachineBlock.SIDES.get(net.minecraft.core.Direction.NORTH))&&r.getBlockState().getValue(MachineBlock.SIDES.get(net.minecraft.core.Direction.SOUTH)),"Rack must render matching bays");
            test.assertTrue(!r.getBlockState().getValue(MachineBlock.SIDES.get(net.minecraft.core.Direction.EAST)),"Empty bay must stay empty");
            test.succeed();
        });
    }
    @GameTest(template="furnace_test",timeoutTicks=1000)
    public static void removingAndReplacingActiveRackResumesResearch(GameTestHelper test){
        var level=test.getLevel();
        BlockPos pcPos=new BlockPos(1,1,1),cpuPos=new BlockPos(2,1,1),memPos=new BlockPos(2,1,2),supplyPos=new BlockPos(1,1,2);
        var rackBlock=Industry.MACHINES.get(Industry.Kind.RACK).get();
        test.setBlock(pcPos,Industry.researchBlock());test.setBlock(cpuPos,rackBlock);test.setBlock(memPos,rackBlock);
        test.setBlock(supplyPos,Industry.MACHINES.get(Industry.Kind.CREATIVE_BURNER).get());
        var pc=(MachineEntity)level.getBlockEntity(test.absolutePos(pcPos));
        var mem=(MachineEntity)level.getBlockEntity(test.absolutePos(memPos));
        var cpu=(MachineEntity)level.getBlockEntity(test.absolutePos(cpuPos));
        mem.inventory.setItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()));
        for(int i=0;i<4;i++)cpu.inventory.setItem(i,new ItemStack(Industry.PARTS.get("tier1_processor").get()));
        for(int i=4;i<6;i++){cpu.inventory.setItem(i,new ItemStack(Industry.PARTS.get("tier1_cooling_fan").get()));mem.inventory.setItem(i,new ItemStack(Industry.PARTS.get("tier1_cooling_fan").get()));}
        pc.refreshResearch();
        test.assertTrue(pc.research.start(ResearchProject.LOGISTICS),"Schedule research before powering the rack");
        test.runAfterDelay(365,()->{
            pc.refreshResearch();
            int before=pc.research.progress[ResearchProject.LOGISTICS.ordinal()];
            test.assertTrue(before>=1&&cpu.getEnergyStored()>0,"Actual powered CPU ticks are credited via the adjacent storage rack backplane");
            test.setBlock(cpuPos,Blocks.AIR);pc.refreshResearch();
            test.assertTrue(pc.research.racks==0&&pc.research.cpu==0,"Disconnected rack is not counted");
            test.runAfterDelay(30,()->{
                test.setBlock(cpuPos,rackBlock);
                var replacement=(MachineEntity)level.getBlockEntity(test.absolutePos(cpuPos));
                for(int i=0;i<4;i++)replacement.inventory.setItem(i,new ItemStack(Industry.PARTS.get("tier1_processor").get()));
                for(int i=4;i<6;i++)replacement.inventory.setItem(i,new ItemStack(Industry.PARTS.get("tier1_cooling_fan").get()));
                pc.refreshResearch();
                test.assertTrue(pc.research.progress[ResearchProject.LOGISTICS.ordinal()]==before&&(pc.research.active&ResearchProject.LOGISTICS.bit())!=0,"Reattached memory restores the running project without restarting");
                test.runAfterDelay(365,()->{
                    pc.refreshResearch();test.assertTrue(pc.research.progress[ResearchProject.LOGISTICS.ordinal()]>before&&replacement.getEnergyStored()>0,"Replacement rack automatically resumes research and receives backplane power");test.succeed();
                });
            });
        });
    }
    @GameTest(template="furnace_test")
    public static void rackBackplaneConservesEnergy(GameTestHelper test){
        var rackBlock=Industry.MACHINES.get(Industry.Kind.RACK).get();
        BlockPos a=new BlockPos(1,1,1),b=new BlockPos(2,1,1);
        test.setBlock(a,rackBlock);test.setBlock(b,rackBlock);
        var donor=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(a));
        var receiver=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(b));
        donor.receiveEnergy(1000,false);receiver.shareRackEnergy();
        test.assertTrue(receiver.getEnergyStored()==500&&donor.getEnergyStored()==500,"Backplane has no hidden 80 FE/t bottleneck and conserves FE");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void failedComponentsAndCorruptedDependencies(GameTestHelper test){
        BlockPos p=new BlockPos(1,1,1),r=new BlockPos(2,1,1);
        test.setBlock(p,Industry.researchBlock());test.setBlock(r,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var pc=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(p));
        var rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(r));
        rack.inventory.setItem(0,new ItemStack(Industry.PARTS.get("tier1_processor").get()));
        rack.inventory.setItem(1,new ItemStack(Industry.PARTS.get("tier1_memory").get()));
        rack.inventory.setItem(2,new ItemStack(Industry.PARTS.get("tier1_memory").get()));
        pc.refreshResearch();var state=pc.research;
        var source=state.drives.get(0).id();var target=state.drives.get(1).id();
        test.assertTrue(state.importProgram(ResearchProject.LOGISTICS,source)&&state.start(ResearchProject.NANOTUBES,target),"Start research dependent on stored prerequisites");
        state.cpu=1;for(int i=0;i<60;i++)state.advance();
        rack.damageModule(0);rack.damageModule(1);pc.refreshResearch();
        test.assertTrue(rack.inventory.getItem(0).is(Industry.PARTS.get("broken_tier1_processor").get())&&state.brokenCpu==1&&state.installedCpu==0,"Failed CPU remains an identifiable physical item");
        var drive=rack.inventory.getItem(1);
        test.assertTrue((ResearchDriveItem.corruptMask(ResearchDriveItem.files(drive.copy()))&ResearchProject.LOGISTICS.bit())!=0,"Corrupt file marker persists in copied physical drive");
        test.assertTrue((state.completed&ResearchProject.LOGISTICS.bit())==0&&(state.blocked&ResearchProject.NANOTUBES.bit())!=0&&state.progress[ResearchProject.NANOTUBES.ordinal()]==1,"Corrupted prerequisite suspends descendants without losing their progress");
        test.assertTrue(state.used()==1500,"Unreadable files still occupy memory");
        test.assertTrue(state.start(ResearchProject.LOGISTICS,source)&&state.progress[ResearchProject.LOGISTICS.ordinal()]==0,"Corrupt file can be re-researched from scratch");
        test.assertTrue(state.importProgram(ResearchProject.LOGISTICS,source)&&(state.active&ResearchProject.NANOTUBES.bit())!=0,"Restoring a prerequisite resumes queued research");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void fractionalWorkSurvivesIntermittentPower(GameTestHelper test){
        BlockPos p=new BlockPos(1,1,1),r=new BlockPos(2,1,1);
        test.setBlock(p,Industry.researchBlock());test.setBlock(r,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var pc=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(p));
        var rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(r));
        rack.inventory.setItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()));pc.refreshResearch();
        var state=pc.research;test.assertTrue(state.start(ResearchProject.LOGISTICS),"Schedule work");
        for(int i=0;i<119;i++)state.advanceWork(10);
        test.assertTrue(state.progress[ResearchProject.LOGISTICS.ordinal()]==0&&state.computeRemainder==119000,"Half-powered CPU ticks accumulate precisely");
        state.advanceWork(0);test.assertTrue(state.computeRemainder==119000,"Unpowered interval retains already earned fraction");
        state.advanceWork(10);test.assertTrue(state.progress[ResearchProject.LOGISTICS.ordinal()]==1&&state.computeRemainder==0,"Exactly 1200 powered processor ticks earn one RU");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void thermalBalance(GameTestHelper test){
        test.assertTrue(ThermalModel.airflow(true,true,false,false,false)==90,"2x2 lower rack has 90% airflow");
        test.assertTrue(ThermalModel.cooling(2,90)==45,"Two fans cool 45 HU/s in lower rack");
        double two=40+40*ThermalModel.RISING[0];
        test.assertTrue(two<ThermalModel.cooling(2,95),"2x2 upper rack runs sustainably");
        test.assertTrue(two+40*ThermalModel.RISING[1]>50,"Third level overheats even with full airflow");
        test.assertTrue(two>ThermalModel.cooling(2,85),"Three-wide stacked wall overheats at its center");
        test.assertTrue(ThermalModel.step(20,40,6.4,47.5)<20,"Cooling removes accumulated heat");
        test.assertTrue(ThermalModel.step(20,40,6.4,42.5)>20,"Obstructed rack accumulates heat");
        test.assertTrue(ThermalModel.state(30)==1&&ThermalModel.state(90)==4,"Status thresholds");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void rackFanSlots(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        var h=rack.itemCapability();
        var fan=new ItemStack(Industry.PARTS.get("tier1_cooling_fan").get(),2);
        test.assertTrue(!h.isItemValid(0,fan)&&h.isItemValid(4,fan)&&h.isItemValid(5,fan),"Fans have dedicated slots");
        test.assertTrue(h.insertItem(4,fan,false).getCount()==1,"One fan per slot");
        test.assertTrue(!h.isItemValid(5,new ItemStack(Industry.PARTS.get("tier1_processor").get())),"Fans cannot be replaced with processors");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void materialYieldScale(GameTestHelper test){
        var copper=MaterialRecipes.outputs(new ItemStack(Items.DEEPSLATE_COPPER_ORE));
        test.assertTrue(copper.contains(new MaterialRecipes.Output("minecraft:copper_ingot",700))&&copper.contains(new MaterialRecipes.Output("minecraft:deepslate",100)),"Ore provides metal and host rock");
        test.assertTrue(MaterialRecipes.outputs(new ItemStack(Items.IRON_INGOT)).getFirst().units()==100&&MaterialRecipes.outputs(new ItemStack(Items.RAW_IRON)).getFirst().units()==125&&MaterialRecipes.outputs(new ItemStack(Items.IRON_BLOCK)).getFirst().units()==900&&MaterialRecipes.outputs(new ItemStack(Items.RAW_IRON_BLOCK)).getFirst().units()==1125,"Refined and raw forms have distinct material yields");
        test.assertTrue(MaterialRecipes.outputs(new ItemStack(Items.QUARTZ_BLOCK)).getFirst().units()==400&&MaterialRecipes.reconstruction(new ItemStack(Items.QUARTZ_BLOCK),"minecraft:quartz")==400,"Quartz blocks contain four gems rather than nine");
        test.assertTrue(MaterialRecipes.outputs(new ItemStack(Items.CHARCOAL)).equals(MaterialRecipes.outputs(new ItemStack(Items.COAL))),"Carbon sources share nanomaterial identity");
        var t=new ItemStack(Industry.PORTABLE_MATERIAL.get());var old=new net.minecraft.nbt.CompoundTag();old.putString("Material","minecraft:iron_ingot");old.putInt("Amount",4);t.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(old));
        test.assertTrue(ResourceTankItem.amount(t)==400,"Legacy portable contents migrate 100:1");
        ResourceTankItem.set(t,"minecraft:iron_ingot",395);test.assertTrue(ResourceTankItem.amount(t)==395,"Updated portable tank does not migrate twice");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void oreProcessingAtomicByproduct(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.DISASSEMBLER).get());
        var machine=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        var tag=new net.minecraft.nbt.CompoundTag();var feed=new net.minecraft.nbt.CompoundTag();feed.putInt("minecraft:dirt",3400);tag.put("Feedstock",feed);tag.putBoolean("MaterialUnitsV2",true);tag.putBoolean("MachineSlotsV2",true);tag.putInt("Energy",1000);tag.putInt("DisassemblyNanites",100);
        machine.loadAdditional(tag,test.getLevel().registryAccess());
        machine.inventory.setItem(0,new ItemStack(Items.COPPER_ORE));
        for(int i=0;i<25;i++)machine.tick();
        test.assertTrue(machine.inventory.getItem(0).getCount()==1&&machine.menuValue(MachineMenu.MATERIAL)==3400,"Ore cannot be consumed if its byproduct will overflow");
        machine.inventory.setItem(2,new ItemStack(Industry.PORTABLE_MATERIAL.get()));
        for(int i=0;i<25;i++)machine.tick();
        test.assertTrue(machine.inventory.getItem(0).isEmpty()&&machine.menuValue(MachineMenu.MATERIAL)+ResourceTankItem.amount(machine.inventory.getItem(2))==4200,"Ore atomically produces 700 copper and 100 host rock");
        test.succeed();
    }
    @GameTest(template="furnace_test",timeoutTicks=100)
    public static void disassemblerSeparatesOreOutputs(GameTestHelper test){
        var level=test.getLevel();BlockPos pos=new BlockPos(2,1,1),left=pos.west(),right=pos.east();
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.DISASSEMBLER).get());
        test.setBlock(left,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        test.setBlock(right,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        var machine=(MachineEntity)level.getBlockEntity(test.absolutePos(pos));
        var copper=(MachineEntity)level.getBlockEntity(test.absolutePos(left));
        var stone=(MachineEntity)level.getBlockEntity(test.absolutePos(right));
        copper.insertMaterial("minecraft:copper_ingot",100,false);
        stone.insertMaterial("minecraft:stone",100,false);
        var supply=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(supply,100);
        machine.inventory.setItem(0,new ItemStack(Items.COPPER_ORE));
        machine.inventory.setItem(1,supply);machine.receiveEnergy(1000,false);
        test.runAfterDelay(65,()->{
            test.assertTrue(copper.withdrawMaterial("minecraft:copper_ingot",1000,true)==800&&stone.withdrawMaterial("minecraft:stone",1000,true)==200,"Ore outputs route to separately typed tanks");
            test.assertTrue(machine.menuValue(MachineMenu.MATERIAL)==0,"Both outputs leave the internal buffer");
            test.succeed();
        });
    }
    @GameTest(template="furnace_test")
    public static void disassemblerConservesMaterials(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.DISASSEMBLER).get());
        var machine=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,100);
        machine.itemCapability().insertItem(0,new ItemStack(Items.IRON_INGOT,2),false);
        machine.itemCapability().insertItem(1,tank,false);
        machine.itemCapability().insertItem(2,new ItemStack(Industry.PORTABLE_MATERIAL.get()),false);
        machine.receiveEnergy(1000,false);
        test.runAfterDelay(45,()->{
            var out=machine.inventory.getItem(2);
            test.assertTrue(ResourceTankItem.amount(out)==200&&ResourceTankItem.material(out).equals("minecraft:iron_ingot"),"Disassemble two items into exactly 200 material units");
            test.assertTrue(machine.inventory.getItem(0).isEmpty()&&machine.menuValue(MachineMenu.NANITES)==98,"Consumes one nanite per processed item without duplication");
            test.succeed();
        });
    }
    @GameTest(template="furnace_test")
    public static void materialDiscoveryStoredOnDrive(GameTestHelper test){
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        var scan=MaterialScans.identify(new ItemStack(Items.IRON_INGOT));
        test.assertTrue(MaterialScans.merge(tablet,java.util.List.of(scan,scan))==1,"Repeated scan is deduplicated");
        var drive=new ItemStack(Industry.PARTS.get("tier1_memory").get());
        test.assertTrue(MaterialScans.merge(drive,MaterialScans.entries(tablet))==1,"Material data copies onto physical drive");
        test.assertTrue(MaterialScans.entries(drive.copy()).equals(MaterialScans.entries(tablet)),"Copied drive stack preserves observations");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void fabricatorPreservesMaterialTypes(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1);
        test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.FABRICATOR).get());
        MachineEntity f=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        f.inventory.setItem(0,new ItemStack(Industry.PARTS.get("silicon").get(),5));
        var tank=new ItemStack(Industry.PORTABLE_MATERIAL.get());ResourceTankItem.set(tank,"minecraft:charcoal",7);
        f.inventory.setItem(2,tank);
        test.runAfterDelay(4,()->{
            test.assertTrue(f.menuValue(MachineMenu.MATERIAL)==507,"Mixed material vat must conserve units");
            f.inventory.setItem(3,new ItemStack(Industry.PORTABLE_MATERIAL.get()));
            test.runAfterDelay(4,()->{
                test.assertTrue(f.menuValue(MachineMenu.MATERIAL)+ResourceTankItem.amount(f.inventory.getItem(3))==507,"Withdrawal must conserve material");
                test.succeed();
            });
        });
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

    @GameTest(template="furnace_test")
    public static void researchCapacityAndProgress(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1),rackPos=new BlockPos(2,1,1);
        test.setBlock(pos,Industry.researchBlock());test.setBlock(rackPos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        MachineEntity table=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        MachineEntity rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(rackPos));
        ResearchState r=table.research;table.refreshResearch();
        test.assertTrue(!r.start(ResearchProject.NANOTUBES),"Research needs memory");
        rack.itemCapability().insertItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        rack.itemCapability().insertItem(1,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        rack.itemCapability().insertItem(2,new ItemStack(Industry.PARTS.get("tier1_processor").get()),false);
        table.refreshResearch();
        test.assertTrue(r.capacity==16000&&r.drives.size()==2,"Two 8 GB drives");
        test.assertTrue(r.drives.get(0).name().equals("C:")&&r.drives.get(1).name().equals("D:"),"Default drive letters");
        String c=r.drives.get(0).id(),d=r.drives.get(1).id();
        test.assertTrue(r.rename(c,"A: Archive"),"Name drive");
        r.cpu=1;
        test.assertTrue(ResearchProject.NANOTUBES.cost==600&&ResearchProject.REQUESTS.cost==1800,"Research balance");
        test.assertTrue(!r.start(ResearchProject.MAPPING),"Retired placeholder projects cannot start");
        test.assertTrue(!r.start(ResearchProject.NANOTUBES,c)&&r.importProgram(ResearchProject.LOGISTICS,d),"Couriers must be researched before item transport");
        test.assertTrue(r.start(ResearchProject.NANOTUBES,c)&&r.start(ResearchProject.REQUESTS,d),"Parallel projects on separate drives");
        for(int i=0;i<120;i++)r.advance();
        test.assertTrue(r.progress[ResearchProject.NANOTUBES.ordinal()]==1&&r.progress[ResearchProject.REQUESTS.ordinal()]==1,"One RU/min shared without duplication");
        r.pause(ResearchProject.NANOTUBES);
        test.assertTrue(r.used()==5500,"Paused progress retains 1 GB; requests reserve 4 GB; Logistics uses 500 MB");
        r.advance();
        test.assertTrue(r.progress[ResearchProject.NANOTUBES.ordinal()]==1,"Paused project must not advance");
        r.instant=true;
        test.assertTrue(r.start(ResearchProject.NANOTUBES,c)&&r.completedOn(ResearchProject.NANOTUBES,c),"Creative research completes selected file");
        var saved=rack.itemCapability().extractItem(0,1,false);
        table.refreshResearch();test.assertTrue(!r.completedOn(ResearchProject.NANOTUBES,c)&&r.capacity==8000,"Ejected drive removes its files");
        rack.itemCapability().insertItem(0,saved,false);
        table.refreshResearch();test.assertTrue(r.completedOn(ResearchProject.NANOTUBES,c)&&r.drives.get(0).name().equals("A: Archive"),"Reinserted drive keeps name and program");
        test.assertTrue(r.copyFile(ResearchProject.NANOTUBES,c,d,false)&&r.completedOn(ResearchProject.NANOTUBES,d),"Copy program onto backup drive");
        test.assertTrue(r.delete(ResearchProject.NANOTUBES,d)&&r.completedOn(ResearchProject.NANOTUBES,c),"Delete only selected file");
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        test.assertTrue(ControllerItem.storageCapacity(tablet)==8000&&!ControllerItem.allows(tablet,ResearchProject.NANOTUBES),"Fresh tablet has 8 GB and no upgrades");
        test.assertTrue(ControllerItem.install(tablet,ResearchProject.NANOTUBES.bit())&&ControllerItem.storageUsed(tablet)==1000,"Tablet stores single program with size");
        test.assertTrue(ControllerItem.allows(tablet,ResearchProject.NANOTUBES)&&!ControllerItem.allows(tablet,ResearchProject.REQUESTS),"Only researched projects install");
        test.assertTrue(ControllerItem.uninstall(tablet,ResearchProject.NANOTUBES)&&ControllerItem.storageUsed(tablet)==0,"Remove tablet file");
        var creative=new ItemStack(GrayMatter.CREATIVE_CONTROLLER.get());
        test.assertTrue(ControllerItem.allows(creative,ResearchProject.BUILD)&&ControllerItem.allows(creative,ResearchProject.REQUESTS),"Creative tablet retains all test apps");
        test.assertTrue(Long.bitCount(ResearchProject.all())==24&&ResearchProject.FILE_MANAGEMENT.cost==200&&ResearchProject.FILE_MANAGEMENT.memory==700,"Universal file management costs 200 RU and 700 MB");
        r.instant=true;
        test.assertTrue(r.start(ResearchProject.FILE_MANAGEMENT,d)&&r.completedOn(ResearchProject.FILE_MANAGEMENT,d),"File management research is a normal stored program");
        test.assertTrue(ControllerItem.install(tablet,ResearchProject.FILE_MANAGEMENT.bit())&&ControllerItem.storageUsed(tablet)==700,"File management installed on tablet requires 700 MB");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void researchAtlasContinuity(GameTestHelper test){
        var build=ResearchProject.BUILD;var line=ResearchProject.BUILD_LINE;var plane=ResearchProject.BUILD_PLANE;
        test.assertTrue(plane.prerequisites(line.bit())&&!plane.canResearch(line.bit()),"An imported line file does not unlock plane without Build");
        test.assertTrue(plane.canResearch(line.bit()|build.bit()),"Repairing the gap restores discovery");
        test.assertTrue(ResearchProject.efficiency(ResearchProject.OPTIMIZATION_3.bit())==200,"Imported optimization works independently");
        BlockPos pos=new BlockPos(1,1,1),rackPos=new BlockPos(2,1,1);
        test.setBlock(pos,Industry.researchBlock());test.setBlock(rackPos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var pc=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));var rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(rackPos));
        rack.itemCapability().insertItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        rack.itemCapability().insertItem(1,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        pc.refreshResearch();var r=pc.research;String a=r.drives.get(0).id(),b=r.drives.get(1).id();
        test.assertTrue(r.importProgram(line,a)&&!r.start(plane,b),"Server denies forward discovery from disconnected file");
        test.assertTrue(r.copyFile(line,a,b,true)&&!r.completedOn(line,a)&&r.completedOn(line,b),"Move preserves exactly one stored copy");
        test.assertTrue(r.importProgram(build,a)&&r.start(plane,b),"Restored foundation allows scheduling");
        test.assertTrue(r.importProgram(ResearchProject.OPTIMIZATION_1,a),"Optimization file stored");
        r.cpu=1;for(int i=0;i<240;i++)r.advance();
        test.assertTrue(r.progress[plane.ordinal()]==5,"25% improvement grants five RU over four minutes");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void removableTabletDrive(GameTestHelper test){
        var player=new net.minecraft.server.level.ServerPlayer(test.getLevel().getServer(),test.getLevel(),new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"MemoryTest"),net.minecraft.server.level.ClientInformation.createDefault());
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,tablet);
        var drive=new ItemStack(Industry.PARTS.get("tier1_memory").get());
        var files=new net.minecraft.nbt.CompoundTag();var file=new net.minecraft.nbt.CompoundTag();file.putBoolean("Done",true);files.put(ResearchProject.REQUESTS.name(),file);ResearchDriveItem.files(drive,files);
        player.getInventory().setItem(1,drive);
        test.assertTrue(ControllerItem.insertExternal(player,tablet,1)&&player.getInventory().getItem(1).isEmpty(),"Physical memory removed from inventory when inserted");
        test.assertTrue(ControllerItem.storageCapacity(tablet)==16000&&ControllerItem.allows(tablet,ResearchProject.REQUESTS),"Drive adds memory and access to stored programs");
        test.assertTrue(ControllerItem.storageUsed(tablet)==4000,"Drive memory consumption remains exact");
        test.assertTrue(ControllerItem.ejectExternal(player,tablet)&&!ControllerItem.allows(tablet,ResearchProject.REQUESTS)&&ControllerItem.storageCapacity(tablet)==8000,"Eject removes access and restores base capacity");
        boolean found=false;for(int i=0;i<36;i++){var item=player.getInventory().getItem(i);if(ResearchDriveItem.isDrive(item)&&ResearchDriveItem.files(item).getCompound(ResearchProject.REQUESTS.name()).getBoolean("Done"))found=true;}
        test.assertTrue(found,"Ejection returns original drive with file");test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void tabletMemoryUpgrades(GameTestHelper test){
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        test.assertTrue(ControllerItem.storageCapacity(tablet)==8000&&ControllerItem.nextUpgrade(tablet)==ResearchProject.TABLET_MEMORY_2,"Tablet begins at 8 GB");
        test.assertTrue(!ControllerItem.install(tablet,ResearchProject.TABLET_MEMORY_2.bit())&&!ControllerItem.applyUpgrade(tablet,ResearchProject.TABLET_MEMORY_3),"Normal file install and skipped tiers cannot upgrade hardware");
        test.assertTrue(ControllerItem.install(tablet,ResearchProject.REQUESTS.bit()),"Install 4 GB program");
        test.assertTrue(ControllerItem.applyUpgrade(tablet,ResearchProject.TABLET_MEMORY_2)&&ControllerItem.storageCapacity(tablet)==16000&&ControllerItem.storageUsed(tablet)==4000,"Permanent 16 GB with no file footprint");
        test.assertTrue(!ControllerItem.uninstall(tablet,ResearchProject.TABLET_MEMORY_2)&&!ControllerItem.applyUpgrade(tablet,ResearchProject.TABLET_MEMORY_2),"Cannot remove or repeat installed tier");
        var loaded=ItemStack.parseOptional(test.getLevel().registryAccess(),(net.minecraft.nbt.CompoundTag)tablet.saveOptional(test.getLevel().registryAccess()));
        test.assertTrue(ControllerItem.storageCapacity(loaded)==16000&&ControllerItem.allows(loaded,ResearchProject.REQUESTS),"Upgrade and local files persist");
        test.assertTrue(ControllerItem.applyUpgrade(loaded,ResearchProject.TABLET_MEMORY_3)&&ControllerItem.applyUpgrade(loaded,ResearchProject.TABLET_MEMORY_4)&&ControllerItem.storageCapacity(loaded)==64000&&ControllerItem.nextUpgrade(loaded)==null,"32 GB and 64 GB tiers are sequential");
        test.assertTrue(ResearchProject.TABLET_MEMORY_3.memory==0&&!ResearchProject.TABLET_MEMORY_3.prerequisites(0),"Research has zero storage and prerequisite");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void localResearchCatalog(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),tp=new BlockPos(3,1,1),rp=new BlockPos(3,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());test.setBlock(tp,Industry.researchBlock());test.setBlock(rp,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var table=(MachineEntity)level.getBlockEntity(test.absolutePos(tp));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(rp));
        rack.itemCapability().insertItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);table.refreshResearch();
        test.assertTrue(table.research.importProgram(ResearchProject.TABLET_MEMORY_3,""),"Store plan on disconnected research table");
        test.assertTrue((core.storagePrograms()&ResearchProject.TABLET_MEMORY_3.bit())==0&&(core.scanNetworkPrograms()&ResearchProject.TABLET_MEMORY_3.bit())!=0,"Core sees table files by signal range, without a data cable");
        var stack=rack.itemCapability().extractItem(0,1,false);
        test.assertTrue(!stack.isEmpty()&&(core.scanNetworkPrograms()&ResearchProject.TABLET_MEMORY_3.bit())==0,"Ejecting memory revokes shared file");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void tabletUpgradeNaniteEscrow(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),pp=new BlockPos(2,1,1),tp=pp.below();
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());test.setBlock(tp,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(pp,Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var port=(MachineEntity)level.getBlockEntity(test.absolutePos(pp));
        test.assertTrue(port.insertNanites(10)==10,"Supply initial deployment");
        var supply=TabletUpgrade.reserve(core,test.absolutePos(pp.above()));
        test.assertTrue(supply!=null&&supply.port().equals(test.absolutePos(pp))&&port.simulateNanites(10)==0,"Reserve ten from local port");
        test.assertTrue(TabletUpgrade.restore(core,supply,false)==0&&port.simulateNanites(10)==10,"Cancellation returns all ten");
        supply=TabletUpgrade.reserve(core,test.absolutePos(pp.above()));
        test.assertTrue(supply!=null&&TabletUpgrade.restore(core,supply,true)==0&&port.simulateNanites(10)==9,"Successful upgrade consumes exactly one");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void creativeResearchRack(GameTestHelper test){
        BlockPos pos=new BlockPos(1,1,1),rackPos=new BlockPos(2,1,1);
        test.setBlock(pos,Industry.researchBlock());test.setBlock(rackPos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        MachineEntity table=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(pos));
        MachineEntity rack=(MachineEntity)test.getLevel().getBlockEntity(test.absolutePos(rackPos));
        test.assertTrue(rack.itemCapability().insertItem(0,new ItemStack(Industry.PARTS.get("creative_processor").get()),false).isEmpty(),"Rack accepts creative CPU");
        test.assertTrue(rack.itemCapability().insertItem(1,new ItemStack(Industry.PARTS.get("creative_memory").get()),false).isEmpty(),"Rack accepts creative memory");
        table.refreshResearch();
        test.assertTrue(table.research.instant&&table.research.unlimited,"Adjacent rack provides creative modules");
        test.assertTrue(table.research.start(ResearchProject.LOGISTICS)&&table.research.start(ResearchProject.NANOTUBES),"Creative project researches instantly");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void tabletOnlySpendsDuringActions(GameTestHelper test){
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        var item=(ControllerItem)tablet.getItem();
        ControllerItem.charge(tablet,12);
        var player=new net.minecraft.server.level.ServerPlayer(test.getLevel().getServer(),test.getLevel(),
            new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"TabletTest"),net.minecraft.server.level.ClientInformation.createDefault());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,tablet);
        for(int i=0;i<100;i++)item.inventoryTick(tablet,test.getLevel(),player,0,true);
        test.assertTrue(ControllerItem.energy(tablet)==12,"Holding a tablet must not drain its battery");
        for(int i=0;i<100;i++)item.inventoryTick(tablet,test.getLevel(),player,1,false);
        test.assertTrue(ControllerItem.energy(tablet)==12,"Carrying an idle tablet must not drain its battery");
        ItemStack before=tablet.copy();
        test.assertTrue(ControllerItem.spend(tablet,1)&&ControllerItem.energy(tablet)==11,"A successful action uses exactly one FE");
        test.assertTrue(!item.shouldCauseReequipAnimation(before,tablet,false),"Charge changes must not re-equip a held tablet");
        test.assertTrue(item.shouldCauseReequipAnimation(before,tablet,true),"Changing slots should retain the equip animation");
        test.assertTrue(item.shouldCauseReequipAnimation(tablet,new ItemStack(Items.STONE),false),"Changing item types should retain the equip animation");
        test.assertTrue(!ControllerItem.spend(tablet,12)&&ControllerItem.energy(tablet)==11,"Insufficient charge must not be consumed");
        test.assertTrue(ControllerItem.spend(tablet,11)&&!ControllerItem.ready(tablet),"Tablet becomes unavailable when charge reaches zero");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void materialCourierEscrowAndFilters(GameTestHelper test){
        var level=test.getLevel();String copper="minecraft:copper_ingot";
        BlockPos cp=new BlockPos(1,1,1),sp=new BlockPos(2,1,1),nt=new BlockPos(1,1,3),mt=new BlockPos(3,1,3);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());
        test.setBlock(sp,Industry.MACHINES.get(Industry.Kind.DISASSEMBLER).get());
        test.setBlock(nt,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(nt.above(),Industry.MACHINES.get(Industry.Kind.PORT).get());
        test.setBlock(mt,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(mt.above(),Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var source=(MachineEntity)level.getBlockEntity(test.absolutePos(sp));
        var home=(MachineEntity)level.getBlockEntity(test.absolutePos(nt));var destination=(MachineEntity)level.getBlockEntity(test.absolutePos(mt.above()));
        home.refundLocalNanites(1500);core.receiveEnergy(1000,false);
        var tag=new CompoundTag();tag.putBoolean("MaterialUnitsV2",true);tag.putBoolean("MachineSlotsV2",true);var feed=new CompoundTag();feed.putInt(copper,750);feed.putInt("minecraft:stone",100);tag.put("Feedstock",feed);source.loadAdditional(tag,level.registryAccess());
        var portable=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(portable,123);source.inventory.setItem(1,portable);
        var a=new CoreLogistics.Endpoint(test.absolutePos(sp),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(mt.above()),Direction.UP);
        String filter=CourierMaterial.PREFIX+copper;
        test.assertTrue(CourierMaterial.sample(new ItemStack(Items.COPPER_ORE)).equals(filter)&&CourierMaterial.sample(new ItemStack(Items.RAW_COPPER)).equals(filter)&&CourierMaterial.sample(new ItemStack(Items.COPPER_BLOCK)).equals(filter),"Ore, raw and refined samples resolve to one material");
        test.assertTrue(core.logistics.add(UUID.randomUUID(),a,b,filter,400,550,100,false,80),"Create material courier");
        var line=core.logistics.lines.getFirst();
        boolean reloaded=false,visual=false;
        for(int i=0;i<350;i++){
            core.logistics.tick(core);
            if(line.bulkCargo>0&&!reloaded){
                test.assertTrue(line.cargo.isEmpty()&&source.bulkStored(copper)+line.bulkCargo+destination.bulkStored(copper)==750,"Bulk cargo is exact server escrow, not a tank item");
                visual=core.logistics.visualEntries().stream().anyMatch(v->v.materials().contains(copper)&&v.tint()>0&&v.cargo().isEmpty());
                var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();reloaded=true;
            }
            if(destination.bulkStored(copper)==550&&line.phase==CoreLogistics.IDLE)break;
        }
        test.assertTrue(reloaded&&visual,"Carrying material has tinted particles and survives reload");
        test.assertTrue(destination.bulkStored(copper)==550&&source.bulkStored(copper)==200&&source.bulkStored("minecraft:stone")==100&&line.bulkCargo==0,"Filtered transfer respects exact target and preserves other materials");
        test.assertTrue(source.inventory.getItem(1).is(GrayMatter.STORAGE.get())&&ReservoirItem.amount(source.inventory.getItem(1))==123,"Material carrier never extracts operating reservoir");
        // A now-incompatible destination must return its undelivered cargo rather than losing it.
        destination.withdrawMaterial(copper,550,false);line.target=300;line.reserve=0;
        for(int i=0;i<220&&line.bulkCargo==0;i++)core.logistics.tick(core);
        int total=source.bulkStored(copper)+line.bulkCargo;
        test.assertTrue(line.bulkCargo>0,"Second cargo dispatched");
        destination.insertMaterial("minecraft:dirt",100,false);core.logistics.remove(core,line);
        for(int i=0;i<300&&!core.logistics.lines.isEmpty();i++)core.logistics.tick(core);
        test.assertTrue(core.logistics.lines.isEmpty()&&source.bulkStored(copper)==total&&destination.bulkStored("minecraft:dirt")==100,"Deleted blocked route returns its exact cargo");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void requestingMaterialPort(GameTestHelper test){
        var level=test.getLevel();String material=GrayMatter.ID+":molybdenum_ingot";
        BlockPos cp=new BlockPos(1,1,1),sp=new BlockPos(2,1,1),tp=new BlockPos(2,1,3);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(sp,Industry.MACHINES.get(Industry.Kind.DISASSEMBLER).get());
        test.setBlock(tp,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(tp.above(),Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var source=(MachineEntity)level.getBlockEntity(test.absolutePos(sp));var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(tp));
        var tag=new CompoundTag();tag.putBoolean("MaterialUnitsV2",true);tag.putBoolean("MachineSlotsV2",true);var feed=new CompoundTag();feed.putInt(material,990);tag.put("Feedstock",feed);source.loadAdditional(tag,level.registryAccess());
        var dest=new CoreLogistics.Endpoint(test.absolutePos(tp.above()),Direction.UP);
        test.assertTrue(core.logistics.addRequest(UUID.randomUUID(),dest,CourierMaterial.PREFIX+material,400,330,250,80),"Create specific NM request");
        for(int i=0;i<300;i++)core.logistics.tick(core);
        test.assertTrue(tank.bulkStored(material)==330&&source.bulkStored(material)==660,"Request searches matching bulk sources and obeys exact target");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void wirelessLogisticsAndCreativeStorage(GameTestHelper test){
        // Keep the 65-block signal cube above unrelated neighboring GameTest fixtures.
        var level=test.getLevel();BlockPos cp=new BlockPos(1,41,1),src=new BlockPos(2,41,1),dst=new BlockPos(2,41,2),np=new BlockPos(1,41,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        test.setBlock(np,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(np.above(),Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(np));
        var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        tank.refundLocalNanites(1000);source.setItem(0,new ItemStack(Items.STONE,12));core.receiveEnergy(100,false);
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),net.minecraft.core.Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),net.minecraft.core.Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,"minecraft:stone",8,0,2,true,40),"Route setup failed");
        var line=core.logistics.lines.getFirst();core.logistics.tick(core);
        test.assertTrue(line.tubeStage==TubeNetwork.READY&&line.tubePaid==0&&line.materialPaid==0&&tank.localNanites(2000,true)==1000&&line.status.startsWith("Error: Missing"),"Missing steel prevents construction without consuming nanites and reports error");
        var materialPos=np.above().relative(Direction.NORTH);
        test.setBlock(materialPos,Industry.MACHINES.get(Industry.Kind.MATERIAL_TANK).get());
        var port=(MachineEntity)level.getBlockEntity(test.absolutePos(np.above()));
        test.assertTrue(port.insertMaterial(GrayMatter.ID+":steel_ingot",100,false)==100,"Fund steel nanomaterial through adjacent tank");
        for(int i=0;i<15&&line.tubeStage==TubeNetwork.READY;i++)core.logistics.tick(core);
        test.assertTrue(line.materialPaid==40&&port.withdrawMaterial(GrayMatter.ID+":steel_ingot",100,true)==60,"Exactly 40 steel NM reserved for two cells");
        test.assertTrue(line.materialStops.contains(port.getBlockPos()),"Construction records the supplying material port");
        test.assertTrue(line.tubeStage==TubeNetwork.OUTBOUND&&source.getItem(0).getCount()==12&&level.getBlockState(a.approach()).isAir(),"Tube starts construction before moving items");
        test.assertTrue(tank.localNanites(2000,true)==720&&line.tubePaid==280,"Tube reserves 200 plus 40 nanites per cell");
        boolean formedOutputFirst=false;
        for(int i=0;i<100&&line.phase!=CoreLogistics.CARRYING;i++){
            core.logistics.tick(core);
            if(level.getBlockState(b.approach()).is(Industry.TUBE.get())&&level.getBlockState(a.approach()).isAir()){
                if(!formedOutputFirst){
                    var savedDuringBuild=core.logistics.save(level.registryAccess());core.logistics.load(savedDuringBuild,level.registryAccess());line=core.logistics.lines.getFirst();
                    test.assertTrue(line.tubeStage==TubeNetwork.FORMING&&line.tubeIndex==1,"Construction resumes from its persisted cell");
                }
                formedOutputFirst=true;
            }
        }
        test.assertTrue(formedOutputFirst,"Tube forms from destination toward source");
        test.assertTrue(source.getItem(0).getCount()==4&&output.getItem(0).isEmpty(),"Tube escrows cargo only when fully constructed");
        var tubeVisual=core.logistics.visualEntries().getFirst();
        test.assertTrue(tubeVisual.tube()&&tubeVisual.cargo().isEmpty()&&tubeVisual.population()==0&&tubeVisual.journey().size()<=9,"Tube emits only a bounded activity pulse, not visible items or nanites");
        test.assertTrue(line.cargo.getCount()==8&&line.workers==0,"Tube payload exists only in its server-owned transit record");
        for(int i=0;i<4;i++)core.logistics.tick(core);
        test.assertTrue(source.getItem(0).getCount()==4&&output.getItem(0).getCount()==8,"Tube logistics should deliver eight items after travel");
        test.assertTrue(core.logistics.visualEntries().isEmpty(),"Idle tube has no activity animation");
        test.assertTrue(core.getEnergyStored()==84,"Only successful transfers consume power");
        for(int i=0;i<50;i++)core.logistics.tick(core);test.assertTrue(source.getItem(0).getCount()==2&&output.getItem(0).getCount()==10,"Reserve must be respected");
        test.assertTrue(line.tubeCells.size()==2&&tank.localNanites(2000,true)==710,"Two successful stacks cost five nanites each; construction charged once");
        var state=level.getBlockState(a.approach());test.assertTrue(state.is(Industry.TUBE.get())&&!state.getCollisionShape(level,a.approach()).isEmpty(),"Tube occupies a real collidable block");
        line.enabled=false;for(int i=0;i<120;i++)core.logistics.tick(core);
        test.assertTrue(tank.localNanites(2000,true)==710&&TubeNetwork.valid(core,line),"Paused tube remains physically built with no upkeep");
        int routeId=line.id;var edit=core.logistics.editDraft(line).settings(line.filter,4,line.target,line.reserve,true,60,false).named("Steel supply");
        test.assertTrue(core.logistics.queueEdit(core,core.logistics.owner,edit),"Queue a settings-only tube edit");
        core.logistics.tick(core);
        test.assertTrue(line.id==routeId&&line.batch==4&&line.speed==60&&line.displayName().equals("Steel supply")&&line.pendingEdit==null&&TubeNetwork.valid(core,line)&&tank.localNanites(2000,true)==710,"Editing tube settings preserves built tube and investment");
        line.enabled=true;test.setBlock(dst.above(),Blocks.STONE);for(int i=0;i<20;i++)core.logistics.tick(core);
        test.assertTrue(level.getBlockState(b.approach()).is(Blocks.STONE),"Rerouting must never overwrite an obstruction");
        test.setBlock(dst.above(),Blocks.AIR);for(int i=0;i<120;i++)core.logistics.tick(core);
        test.assertTrue(TubeNetwork.valid(core,line)&&tank.localNanites(2000,true)==710,"Reforms using its invested material");
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,line)&&line.tubePaid==280&&line.materialPaid==40,"Tube ownership and both paid materials persist");
        var legacy=saved.copy();var legacyLine=legacy.getList("Lines",net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        legacyLine.remove("MaterialPaid");legacyLine.remove("LegacyCells");core.logistics.load(legacy,level.registryAccess());
        var oldLine=core.logistics.lines.getFirst();test.assertTrue(oldLine.legacyCells==2&&oldLine.materialPaid==0&&TubeNetwork.valid(core,oldLine),"Pre-update completed pipe remains valid and does not gain refundable material");
        core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();

        int extra=MachineEntity.MAT_CAP-60;
        test.assertTrue(port.insertMaterial(GrayMatter.ID+":steel_ingot",extra,false)==extra,"Fill material tank before reclaim");
        core.logistics.remove(core,line);
        test.assertTrue(!line.deleting&&TubeNetwork.valid(core,line)&&line.status.contains("nanomaterial"),"Full material tank rejects reclaim without removing the tube");
        test.assertTrue(port.withdrawMaterial(GrayMatter.ID+":steel_ingot",extra,false)==extra,"Restore material room");
        int extraNanites=MachineEntity.NANITE_CAP-710;
        tank.refundLocalNanites(extraNanites);
        core.logistics.remove(core,line);
        test.assertTrue(!line.deleting&&TubeNetwork.valid(core,line)&&line.status.contains("nanites"),"Full nanite tank rejects reclaim without removing the tube");
        test.assertTrue(port.withdrawNanites(extraNanites)==extraNanites,"Restore nanite room");
        core.logistics.remove(core,line);
        test.assertTrue(tank.localNanites(2000,true)==710&&level.getBlockState(a.approach()).is(Industry.TUBE.get()),"Dismantling does not instantly remove or refund tube");
        boolean reclaimedFirst=false,materialReturnSeen=false;
        for(int i=0;i<160&&!core.logistics.lines.isEmpty();i++){
            core.logistics.tick(core);
            if(level.getBlockState(a.approach()).isAir()&&level.getBlockState(b.approach()).is(Industry.TUBE.get()))reclaimedFirst=true;
            if(line.tubeStage==TubeNetwork.RETURN_MATERIAL){materialReturnSeen=true;test.assertTrue(line.materialPaid>0&&port.withdrawMaterial(GrayMatter.ID+":steel_ingot",100,true)==60,"Recovered material stays in escrow until the physical swarm docks");}
        }
        test.assertTrue(reclaimedFirst&&materialReturnSeen&&core.logistics.lines.isEmpty()&&level.getBlockState(a.approach()).isAir()&&level.getBlockState(b.approach()).isAir()&&tank.localNanites(2000,true)==990,"Dismantle retracts tube and returns paid nanites only after the swarm docks");
        test.assertTrue(port.withdrawMaterial(GrayMatter.ID+":steel_ingot",100,true)==100,"Reclamation returns exactly the originally funded steel");
        test.assertTrue(MachineEntity.inSignalRange(core.getBlockPos(),core.getBlockPos().offset(32,32,32))&&!MachineEntity.inSignalRange(core.getBlockPos(),core.getBlockPos().offset(33,0,0)),"Core covers an exact 65-cube");
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());ControllerItem.bind(tablet,level,core.getBlockPos());
        var draft=RouteDraft.EMPTY.toggle(true,a.pos(),a.face()).toggle(false,b.pos(),b.face()).slot(true,a.face(),4).slot(false,b.face(),6).filter("minecraft:stone");ControllerItem.storeDraft(tablet,level,draft);
        ControllerItem.bind(tablet,level,core.getBlockPos().offset(1,0,0));test.assertTrue(ControllerItem.draft(tablet,level).source()==null,"Other networks have independent drafts");
        ControllerItem.bind(tablet,level,core.getBlockPos());test.assertTrue(ControllerItem.draft(tablet,level).equals(draft),"Draft persists after network switching");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void infrastructureEndpointRules(GameTestHelper test){
        var owner=java.util.UUID.randomUUID();var l=new CoreLogistics();
        var courier=RouteDraft.EMPTY;
        for(int i=0;i<12;i++)courier=courier.toggle(true,new BlockPos(i,0,0),Direction.UP);
        courier=courier.toggle(false,new BlockPos(0,0,1),Direction.UP);
        test.assertTrue(courier.validEndpointCounts()&&l.addDraft(owner,courier),"More than eight courier sources allowed");
        test.assertTrue(!courier.toggle(false,new BlockPos(1,0,1),Direction.UP).validEndpointCounts(),"New couriers have only one destination");
        var item=courier.settings("*",16,0,0,true,40,false);
        test.assertTrue(!item.validEndpointCounts(),"Item tube input limit remains eight");
        var liquid=item.settings(ConduitType.LIQUID.token,16,0,0,true,40,false);
        for(int i=1;i<12;i++)liquid=liquid.toggle(false,new BlockPos(i,0,1),Direction.UP);
        test.assertTrue(liquid.validEndpointCounts()&&l.addDraft(owner,liquid),"Liquid accepts 12 inputs and 12 outputs");
        var data=RouteDraft.EMPTY.settings(ConduitType.DATA.token,16,0,0,true,40,false);
        for(int i=0;i<24;i++)data=data.toggleConnection(new BlockPos(i,0,2),Direction.UP);
        test.assertTrue(data.connectionPoints().size()==24&&l.addDraft(owner,data)&&RouteDraft.load(data.save()).equals(data),"Neutral data points persist beyond previous eight-point cap");
        data=data.removeConnection(data.source(),Direction.UP);
        test.assertTrue(data.source()!=null&&data.connectionPoints().size()==23,"Deleting root connection point promotes another");
        test.assertTrue(TubeNetwork.materialCost(ConduitType.POWER,5)==25&&TubeNetwork.materialCost(ConduitType.DATA,9)==18&&TubeNetwork.materialCost(ConduitType.ITEMS,3)==60&&TubeNetwork.materialCost(ConduitType.LIQUID,4)==80,"Exact per-cell material costs");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void largePowerGridFairDistribution(GameTestHelper test){
        // 38 coal burners at 20 FE/t, each supplying five ticks of energy;
        // 24 four-processor racks: exactly the reported survival factory.
        class Buffer implements net.neoforged.neoforge.energy.IEnergyStorage{
            int energy;final int cap;final boolean source,sink;
            Buffer(int stock,int cap,boolean source,boolean sink){energy=stock;this.cap=cap;this.source=source;this.sink=sink;}
            public int getEnergyStored(){return energy;}
            public int getMaxEnergyStored(){return cap;}
            public boolean canReceive(){return sink;}
            public boolean canExtract(){return source;}
            public int receiveEnergy(int max,boolean simulate){int n=sink?Math.min(max,cap-energy):0;if(!simulate)energy+=n;return n;}
            public int extractEnergy(int max,boolean simulate){int n=source?Math.min(max,energy):0;if(!simulate)energy-=n;return n;}
        }
        var ports=new java.util.ArrayList<net.neoforged.neoforge.energy.IEnergyStorage>();
        var burners=new java.util.ArrayList<Buffer>();var racks=new java.util.ArrayList<Buffer>();
        for(int i=0;i<38;i++){var h=new Buffer(100,64000,true,false);burners.add(h);ports.add(h);}
        for(int i=0;i<24;i++){var h=new Buffer(0,64000,false,true);racks.add(h);ports.add(h);}
        // Connecting a second face of the same capability must not double its supply.
        ports.add(burners.getFirst());ports.add(racks.getFirst());
        long sent=UtilityTransport.distributePower(ports,0);
        test.assertTrue(sent==3800&&burners.stream().allMatch(h->h.energy==0)
            &&racks.stream().mapToInt(h->h.energy).sum()==3800,"All 38 burners contribute without an 80 FE/t cable cap or energy duplication");
        test.assertTrue(racks.stream().allMatch(h->h.energy>=158&&h.energy<=159),"Every one of the 24 racks receives a fair share in the same cycle");
        // Low demand: every burner supplies its share, even when consumers are almost full.
        for(var h:burners)h.energy=100;
        for(var h:racks)h.energy=h.cap-40;
        sent=UtilityTransport.distributePower(ports,1);
        test.assertTrue(sent==960&&racks.stream().allMatch(h->h.energy==h.cap),"Supply all 96 CPUs' five-tick power demand");
        test.assertTrue(burners.stream().allMatch(h->h.energy==74||h.energy==75),"Balanced generation rather than draining one burner at a time");
        test.assertTrue(burners.stream().mapToInt(h->h.energy).sum()==2840,"Unused generation stays in the burners");
        // A large battery on a fully powered grid must not drain into another battery.
        var batteryA=new Buffer(500,1000,true,true);var batteryB=new Buffer(0,1000,true,true);
        test.assertTrue(UtilityTransport.distributePower(java.util.List.of(batteryA,batteryB),0)==0&&batteryA.energy==500&&batteryB.energy==0,"No idle battery-to-battery shuffling");
        // Aggregate energy overflows a signed integer at very large scales; accounting remains long-valued.
        var bigA=new Buffer(Integer.MAX_VALUE,Integer.MAX_VALUE,true,false);var bigB=new Buffer(Integer.MAX_VALUE,Integer.MAX_VALUE,true,false);
        var bigC=new Buffer(0,Integer.MAX_VALUE,false,true);var bigD=new Buffer(0,Integer.MAX_VALUE,false,true);
        test.assertTrue(UtilityTransport.distributePower(java.util.List.of(bigA,bigB,bigC,bigD),0)==2L*Integer.MAX_VALUE&&bigC.energy==Integer.MAX_VALUE&&bigD.energy==Integer.MAX_VALUE,"No integer overflow in aggregate cable flow");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void reversedPowerConnection(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),dst=new BlockPos(2,1,1),src=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());test.setBlock(src,Industry.MACHINES.get(Industry.Kind.CREATIVE_BURNER).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dst));
        var d=RouteDraft.EMPTY.settings(ConduitType.POWER.token,16,0,0,true,80,false).toggleConnection(test.absolutePos(dst),Direction.UP).toggleConnection(test.absolutePos(src),Direction.UP);
        test.assertTrue(core.logistics.addDraft(java.util.UUID.randomUUID(),d),"Select consumer before generator");
        for(int i=0;i<120;i++)core.logistics.tick(core);
        test.assertTrue(TubeNetwork.valid(core,core.logistics.lines.getFirst())&&rack.getEnergyStored()>0,"Power network detects direction itself");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void powerCableTransport(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        test.setBlock(src,Industry.MACHINES.get(Industry.Kind.CREATIVE_BURNER).get());test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dst));
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,ConduitType.POWER.token,16,0,0,true,80),"Make power cable route");
        for(int i=0;i<120;i++)core.logistics.tick(core);
        var l=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,l)&&rack.getEnergyStored()==MachineEntity.ENERGY_CAP&&level.getBlockState(a.approach()).getValue(TubeSegmentBlock.TYPE)==ConduitType.POWER,"Power cable builds and transfers FE");
        int stored=rack.getEnergyStored();l.enabled=false;for(int i=0;i<20;i++)core.logistics.tick(core);
        test.assertTrue(rack.getEnergyStored()==stored,"Paused cable sends no energy");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void waterCoolingAndDataCable(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(2,1,1),src=new BlockPos(1,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        test.setBlock(src,Industry.MACHINES.get(Industry.Kind.RESEARCH).get());test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var table=(MachineEntity)level.getBlockEntity(test.absolutePos(src));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dst));
        rack.itemCapability().insertItem(0,new ItemStack(Industry.PARTS.get("tier1_memory").get()),false);
        rack.itemCapability().insertItem(1,new ItemStack(Industry.PARTS.get("tier1_processor").get()),false);
        rack.receiveEnergy(1000,false);
        var fluid=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000);
        var action=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        test.assertTrue(rack.fluidCapability().fill(fluid,action)==1000,"Rack receives water");
        table.refreshResearch();test.assertTrue(table.research.racks==0,"Remote rack requires a cable");
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,ConduitType.DATA.token,16,0,0,true,80),"Create data cable");
        for(int i=0;i<140;i++)core.logistics.tick(core);
        var l=core.logistics.lines.getFirst();table.refreshResearch();
        test.assertTrue(TubeNetwork.valid(core,l)&&table.research.racks==1&&table.research.capacity==8000,"Remote rack storage appears through data cable");
        test.runAfterDelay(25,()->{
            table.refreshResearch();test.assertTrue(rack.processingRate()==1&&rack.fluidCapability().getFluidInTank(0).getAmount()==1000&&table.research.cpu==1,"Tier 1 powered CPU provides 1 RU/min; coolant is retained until liquid cooling research");
            l.enabled=false;table.refreshResearch();test.assertTrue(table.research.racks==0,"Paused data cable disconnects rack");test.succeed();
        });
    }
    @GameTest(template="furnace_test")
    public static void liquidPipeTransport(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2),tankPos=src.below();
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(tankPos,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        test.setBlock(src,Industry.MACHINES.get(Industry.Kind.PORT).get());test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var port=(MachineEntity)level.getBlockEntity(test.absolutePos(src));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dst));
        var fluid=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000);
        var action=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        test.assertTrue(port.fluidCapability().fill(fluid,action)==1000&&port.insertNanites(100)==0,"Water-filled universal tank cannot accept nanites");
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,ConduitType.LIQUID.token,16,0,0,true,80),"Make liquid pipe");
        for(int i=0;i<120;i++)core.logistics.tick(core);
        var l=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,l)&&rack.fluidCapability().getFluidInTank(0).getAmount()==1000&&port.fluidCapability().getFluidInTank(0).isEmpty(),"Liquid transfers without duplication");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void fluidPumpTransport(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        test.setBlock(src.below(),net.minecraft.world.level.block.Blocks.WATER);
        test.setBlock(src,NanoPumpBlock.form(GrayMatter.MATERIAL.get().defaultBlockState().setValue(NaniteBlock.PAID,true),Direction.DOWN));
        test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dst));
        test.assertTrue(!ResearchProject.LIQUID_PIPES.prerequisites(0)&&!ResearchProject.LIQUID_PIPES.prerequisites(ResearchProject.FLUID_PUMP.bit())&&ResearchProject.LIQUID_PIPES.prerequisites(ResearchProject.FLUID_PUMP.bit()|ResearchProject.NANOTUBES.bit())&&ResearchProject.FLUID_PUMP.prerequisites(ResearchProject.BUILD.bit()),"Pump is prerequisite for liquid transport");
        var draft=RouteDraft.EMPTY.toggle(true,test.absolutePos(src),Direction.UP).toggle(false,test.absolutePos(dst),Direction.UP).settings(ConduitType.LIQUID.token,16,0,0,true,80,false);
        test.assertTrue(RouteDraft.load(draft.save()).equals(draft),"Pump draft survives reload");
        test.assertTrue(core.logistics.addDraft(java.util.UUID.randomUUID(),draft),"Connect source pump to rack");
        for(int i=0;i<120;i++)core.logistics.tick(core);
        var l=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,l)&&l.tubePaid==TubeNetwork.cost(l.tubeCells.size()),"Intake has funded tube and pump head");
        test.assertTrue(level.getBlockState(test.absolutePos(src)).is(GrayMatter.PUMP.get())&&level.getBlockState(test.absolutePos(src)).getValue(NaniteBlock.PAID)&&!UtilityTransport.endpoint(core,new CoreLogistics.Endpoint(test.absolutePos(src),Direction.DOWN),ConduitType.LIQUID,true),"Physical paid pump retains intake orientation");
        test.assertTrue(rack.fluidCapability().getFluidInTank(0).getAmount()==1000&&UtilityTransport.sourceFluid(core,test.absolutePos(src.below())).isEmpty()&&l.pumpBuffer.isEmpty(),"Finite source extracted exactly once");
        test.setBlock(src.below(),net.minecraft.world.level.block.Blocks.WATER);
        for(int i=0;i<20&&l.pumpBuffer.isEmpty();i++)core.logistics.tick(core);
        test.assertTrue(l.pumpBuffer.getFluidAmount()==500,"Partial bucket held in pump buffer");
        var save=core.logistics.save(level.registryAccess());core.logistics.load(save,level.registryAccess());l=core.logistics.lines.getFirst();
        test.assertTrue(UtilityTransport.pumpSource(core,l.inputs.getFirst()).equals(test.absolutePos(src.below()))&&l.pumpBuffer.getFluidAmount()==500,"Intake and buffered liquid persist");
        for(int i=0;i<30;i++)core.logistics.tick(core);
        test.assertTrue(rack.fluidCapability().getFluidInTank(0).getAmount()==2000&&l.pumpBuffer.isEmpty(),"Reload resumes delivery without duplicating water");
        var fluid=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,2000);
        rack.fluidCapability().fill(fluid,net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        test.setBlock(src.below(),net.minecraft.world.level.block.Blocks.WATER);
        for(int i=0;i<30;i++)core.logistics.tick(core);
        test.assertTrue(!UtilityTransport.sourceFluid(core,test.absolutePos(src.below())).isEmpty(),"Full rack does not drain another source");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void sharedMultiLiquidNetwork(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(2,1,2),src=new BlockPos(1,1,1),a=new BlockPos(2,1,1),b=new BlockPos(1,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(src.below(),Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());
        test.setBlock(src,Industry.MACHINES.get(Industry.Kind.PORT).get());test.setBlock(a,Industry.MACHINES.get(Industry.Kind.RACK).get());test.setBlock(b,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var port=(MachineEntity)level.getBlockEntity(test.absolutePos(src));
        var r1=(MachineEntity)level.getBlockEntity(test.absolutePos(a));var r2=(MachineEntity)level.getBlockEntity(test.absolutePos(b));
        var fluid=new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000);
        var execute=net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        test.assertTrue(port.fluidCapability().fill(fluid,execute)==1000,"Fill source tank");
        var draft=RouteDraft.EMPTY.toggle(true,test.absolutePos(src),Direction.UP).toggle(false,test.absolutePos(a),Direction.UP).toggle(false,test.absolutePos(b),Direction.UP).settings(ConduitType.LIQUID.token,16,0,0,true,80,false);
        test.assertTrue(draft.outputs().size()==2&&draft.equals(RouteDraft.load(draft.save())),"Multi-selection persists");
        test.assertTrue(draft.toggle(false,test.absolutePos(a),Direction.UP).outputs().size()==1,"Click a selected output to remove it");
        test.assertTrue(core.logistics.addDraft(java.util.UUID.randomUUID(),draft),"One liquid program, two destinations");
        for(int i=0;i<180;i++)core.logistics.tick(core);
        var l=core.logistics.lines.getFirst();
        test.assertTrue(core.logistics.lines.size()==1&&l.outputs.size()==2&&TubeNetwork.valid(core,l),"Multiple outputs share one constructed network");
        test.assertTrue(r1.fluidCapability().getFluidInTank(0).getAmount()==500&&r2.fluidCapability().getFluidInTank(0).getAmount()==500&&port.fluidCapability().getFluidInTank(0).isEmpty(),"Water is conserved and shared across both racks");
        BlockPos junction=test.absolutePos(src.above());
        test.assertTrue(TubeSegmentBlock.directions(level.getBlockState(junction)).size()==3,"Source pipe forms a real three-way junction");
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());l=core.logistics.lines.getFirst();
        test.assertTrue(l.outputs.size()==2&&l.tubeMasks.get(junction)!=null&&TubeNetwork.valid(core,l),"Network topology and endpoints survive reload");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void editMissingEndpoint(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),keep=new BlockPos(2,1,2),old=new BlockPos(0,1,1),replacement=new BlockPos(1,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        test.setBlock(src,Industry.MACHINES.get(Industry.Kind.BURNER).get());
        for(var pos:java.util.List.of(keep,old,replacement))test.setBlock(pos,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var owner=java.util.UUID.randomUUID();
        BlockPos source=test.absolutePos(src),retained=test.absolutePos(keep),missing=test.absolutePos(old),added=test.absolutePos(replacement);
        var initial=RouteDraft.EMPTY.toggle(true,source,Direction.UP).toggle(false,retained,Direction.UP).toggle(false,missing,Direction.UP)
            .settings(ConduitType.POWER.token,16,0,0,true,80,false).named("Power distribution");
        test.assertTrue(core.logistics.addDraft(owner,initial),"Add route with two outputs");
        for(int i=0;i<160;i++)core.logistics.tick(core);
        var line=core.logistics.lines.getFirst();int id=line.id;
        test.assertTrue(TubeNetwork.valid(core,line)&&line.tubeCells.contains(missing.above()),"Original output has a physical branch");
        test.setBlock(old,Blocks.AIR);
        test.assertTrue(!TubeNetwork.valid(core,line),"Destroyed destination invalidates old physical route");
        var edited=core.logistics.editDraft(line);
        test.assertTrue(edited.focusPosition(false,missing,Direction.UP).output().equals(missing),"Select saved endpoint by exact position even when destroyed");
        edited=edited.remove(false,missing,Direction.UP);
        test.assertTrue(edited.outputs().size()==1&&edited.output().equals(retained)&&edited.remove(false,missing,Direction.UP).equals(edited),"Remove stale output idempotently without touching retained output");
        var incomplete=edited.remove(true,source,Direction.UP);
        test.assertTrue(RouteDraft.load(incomplete.save()).equals(incomplete)&&incomplete.inputs().isEmpty()&&!core.logistics.queueEdit(core,owner,incomplete),"Empty source is a saved incomplete draft, not an invalid live route");
        edited=edited.toggle(false,added,Direction.UP);
        test.assertTrue(RouteDraft.load(edited.save()).equals(edited)&&core.logistics.queueEdit(core,owner,edited),"Save replacement endpoint on existing route");
        for(int i=0;i<300;i++)core.logistics.tick(core);
        test.assertTrue(line.id==id&&line.pendingEdit==null&&line.displayName().equals("Power distribution")&&line.outputs.size()==2&&line.outputs.stream().noneMatch(e->e.pos().equals(missing))&&line.outputs.stream().anyMatch(e->e.pos().equals(added)),"Route retains identity and replaces missing output");
        test.assertTrue(TubeNetwork.valid(core,line)&&!line.tubeCells.contains(missing.above())&&line.tubeCells.contains(added.above()),"Stale pipe branch reclaimed; new endpoint connected");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void sharedConduitClaims(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(src,Industry.MACHINES.get(Industry.Kind.BURNER).get());test.setBlock(dst,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var owner=java.util.UUID.randomUUID();
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP);
        test.assertTrue(core.logistics.add(owner,a,b,ConduitType.POWER.token,16,0,0,true,80),"Create power cable");
        test.assertTrue(core.logistics.add(owner,a,b,"minecraft:coal",16,0,0,true,80),"Create separate item program on same path");
        for(int i=0;i<200;i++)core.logistics.tick(core);
        var power=core.logistics.lines.get(0);var item=core.logistics.lines.get(1);
        test.assertTrue(TubeNetwork.valid(core,power)&&TubeNetwork.valid(core,item)&&new java.util.HashSet<>(power.tubeCells).equals(new java.util.HashSet<>(item.tubeCells)),"Programs share physical cells");
        var segment=(TubeSegmentEntity)level.getBlockEntity(a.approach());
        test.assertTrue(segment.claimCount()==2&&segment.getBlockState().getValue(TubeSegmentBlock.BUNDLED),"Two transport channels in one bundled segment");
        test.assertTrue(!segment.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),true),"Isolated routes cannot use occupied shared cells");
        test.assertTrue(!segment.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),false,ConduitType.LIQUID,false)&&segment.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),false,ConduitType.LIQUID,true),"Different conduit types require bundling research");
        // Round-trip the segment's persisted claims with the core's existing route tokens.
        var saved=segment.saveWithoutMetadata(level.registryAccess());segment.loadAdditional(saved,level.registryAccess());
        test.assertTrue(segment.claimCount()==2&&TubeNetwork.valid(core,item)&&TubeNetwork.valid(core,power),"Both ownership claims persist");
        core.logistics.remove(core,item);
        for(int i=0;i<160;i++)core.logistics.tick(core);
        test.assertTrue(core.logistics.lines.size()==1&&TubeNetwork.valid(core,power)&&segment.claimCount()==1&&!segment.getBlockState().getValue(TubeSegmentBlock.BUNDLED),"Removing one channel preserves the other");
        test.assertTrue(segment.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),false,ConduitType.POWER,false)&&!segment.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),false,ConduitType.DATA,false),"Same-type reuse remains available before bundling");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void multiItemSlotsAndIsolation(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),s1=new BlockPos(2,1,1),s2=new BlockPos(1,1,2),d1=new BlockPos(2,1,2),d2=new BlockPos(0,1,1);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());
        for(var p:java.util.List.of(s1,s2,d1,d2))test.setBlock(p,Blocks.BARREL);
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));
        var from1=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(s1));var from2=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(s2));
        var to1=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(d1));var to2=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(d2));
        from1.setItem(1,new ItemStack(Items.STONE,4));from2.setItem(2,new ItemStack(Items.STONE,4));from1.setItem(0,new ItemStack(Items.COAL,8));from2.setItem(0,new ItemStack(Items.STONE,8));
        var draft=RouteDraft.EMPTY.toggle(true,test.absolutePos(s1),Direction.UP).slot(true,Direction.UP,1)
            .toggle(true,test.absolutePos(s2),Direction.UP).focus(true,1).slot(true,Direction.UP,2)
            .toggle(false,test.absolutePos(d1),Direction.UP).slot(false,Direction.UP,3)
            .toggle(false,test.absolutePos(d2),Direction.UP).focus(false,1).slot(false,Direction.UP,4)
            .settings("minecraft:stone",2,4,0,true,100,false).isolation(true);
        var owner=java.util.UUID.randomUUID();test.assertTrue(core.logistics.addDraft(owner,draft),"Two inputs and two outputs in one isolated route");
        for(int i=0;i<300;i++)core.logistics.tick(core);
        var line=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,line)&&line.isolated&&line.inputs.size()==2&&line.outputs.size()==2,"Multi-input isolated network constructed");
        test.assertTrue(to1.getItem(3).getCount()==4&&to2.getItem(4).getCount()==4&&from1.getItem(0).getCount()==8&&from2.getItem(0).getCount()==8,"Endpoint slot filters and targets remain independent");
        var seg=(TubeSegmentEntity)level.getBlockEntity(line.tubeCells.getFirst());
        test.assertTrue(!seg.compatible(core.getBlockPos(),java.util.UUID.randomUUID(),false),"Other shared routes must avoid an isolated channel");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void routeOrganizingAndEditing(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));
        var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        source.setItem(0,new ItemStack(Items.STONE,8));source.setItem(1,new ItemStack(Items.COAL,5));
        var owner=java.util.UUID.randomUUID();var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP,0);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP,0);
        test.assertTrue(RouteDraft.EMPTY.sourceSlot()==-1&&RouteDraft.EMPTY.outputSlot()==-1,"Default is any accessible slot");
        int folder=core.logistics.folders.create("Smeltery");
        test.assertTrue(folder>0&&core.logistics.folders.create("smeltery")==-1&&core.logistics.folders.rename(folder,"Furnaces"),"Named folders have stable IDs and unique names");
        test.assertTrue(core.logistics.add(owner,a,b,"minecraft:stone",3,0,0,false,80),"Create courier");
        var line=core.logistics.lines.getFirst();int id=line.id;
        for(int t=0;t<80&&line.phase!=CoreLogistics.CARRYING;t++)core.logistics.tick(core);
        test.assertTrue(line.phase==CoreLogistics.CARRYING&&line.cargo.getCount()==3,"Route is carrying old configuration cargo");
        RouteDraft d=core.logistics.editDraft(line).slot(true,Direction.UP,1).slot(false,Direction.UP,4).settings("minecraft:coal",2,2,0,false,80,false).metadata(id,"Furnace fuel",folder);
        test.assertTrue(core.logistics.queueEdit(core,owner,d)&&line.pendingEdit!=null&&!line.working(),"An in-flight edit queues without discarding cargo");
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();
        test.assertTrue(line.id==id&&line.pendingEdit!=null&&line.folder==folder&&core.logistics.folders.list().getFirst().name().equals("Furnaces"),"Queued edits and folder metadata persist");
        for(int t=0;t<200;t++)core.logistics.tick(core);
        test.assertTrue(line.pendingEdit==null&&line.id==id&&line.displayName().equals("Furnace fuel")&&line.from.slot()==1&&line.to.slot()==4,"Edit replaces same route in place");
        test.assertTrue(source.getItem(0).getCount()==5&&output.getItem(0).getCount()==3&&output.getItem(0).is(Items.STONE),"Old cargo delivered exactly once");
        test.assertTrue(source.getItem(1).getCount()==3&&output.getItem(4).getCount()==2&&output.getItem(4).is(Items.COAL),"Edited route uses new slot and target");
        test.assertTrue(core.logistics.queueEdit(core,owner,core.logistics.editDraft(line).named("Fuel backup").inFolder(0))&&line.pendingEdit==null&&line.displayName().equals("Fuel backup"),"Name and folder changes do not restart a route");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void preciseLogisticsSlots(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);test.setBlock(cp.above(),Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));
        var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        source.setItem(0,new ItemStack(Items.STONE,9));source.setItem(4,new ItemStack(Items.STONE,7));output.setItem(0,new ItemStack(Items.STONE,20));
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),Direction.UP,4);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),Direction.UP,6);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,"minecraft:stone",4,3,0,false,80),"Set up exact-slot courier");
        for(int i=0;i<160;i++)core.logistics.tick(core);
        test.assertTrue(source.getItem(0).getCount()==9&&source.getItem(4).getCount()==4,"Only selected extraction slot used: "+core.logistics.lines.getFirst().status+" (slot 0="+source.getItem(0).getCount()+", slot 4="+source.getItem(4).getCount()+")");
        test.assertTrue(output.getItem(0).getCount()==20&&output.getItem(6).getCount()==3,"Target counts only selected output slot");
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());
        var line=core.logistics.lines.getFirst();test.assertTrue(line.from.slot()==4&&line.to.slot()==6,"Exact slots survive save/load");
        test.setBlock(dst,Blocks.FURNACE);
        var furnace=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));var pos=test.absolutePos(dst);
        var input=CoreLogistics.handler(core,new CoreLogistics.Endpoint(pos,Direction.UP,0));
        var fuel=CoreLogistics.handler(core,new CoreLogistics.Endpoint(pos,Direction.EAST,0));
        test.assertTrue(input!=null&&fuel!=null&&input.insertItem(0,new ItemStack(Items.RAW_IRON,2),false).isEmpty()&&fuel.insertItem(0,new ItemStack(Items.COAL,3),false).isEmpty(),"Respect furnace input and fuel capability slots");
        test.assertTrue(furnace.getItem(0).is(Items.RAW_IRON)&&furnace.getItem(1).is(Items.COAL),"Items reached correct physical furnace slots");
        furnace.setItem(2,new ItemStack(Items.IRON_INGOT,2));
        var result=CoreLogistics.handler(core,new CoreLogistics.Endpoint(pos,Direction.DOWN,0));
        test.assertTrue(result!=null&&result.extractItem(0,1,false).is(Items.IRON_INGOT)&&furnace.getItem(2).getCount()==1,"Extract specifically from furnace result");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void creativeMaterialPort(GameTestHelper test){
        BlockPos tp=new BlockPos(1,1,1),pp=new BlockPos(2,1,1);var level=test.getLevel();
        test.setBlock(tp,Industry.MACHINES.get(Industry.Kind.CREATIVE_MATERIAL_TANK).get());
        test.setBlock(pp,Industry.MACHINES.get(Industry.Kind.PORT).get());
        var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(tp));var port=(MachineEntity)level.getBlockEntity(test.absolutePos(pp));
        tank.selectCreativeMaterial(new ItemStack(Items.STONE));
        for(int i=0;i<100;i++)test.assertTrue(port.withdrawMaterial("minecraft:stone",6400,false)==6400,"Creative material cannot run out");
        test.assertTrue(port.withdrawMaterial("minecraft:stone",100,true)==100,"Creative tank retains selected material");
        tank.selectCreativeMaterial(new ItemStack(Items.COAL));test.assertTrue(port.withdrawMaterial("minecraft:coal",100,false)==100,"Creative tank can change material");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void courierDispatchAndReroute(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2),np=new BlockPos(1,1,2),pp=new BlockPos(1,2,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        test.setBlock(np,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(pp,Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(np));tank.refundLocalNanites(500);
        source.setItem(0,new ItemStack(Items.STONE,8));core.receiveEnergy(100,false);
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),net.minecraft.core.Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),net.minecraft.core.Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,"minecraft:stone",8,0,0,false,40),"Courier route setup failed");
        core.logistics.tick(core);var line=core.logistics.lines.getFirst();
        test.assertTrue(line.phase==CoreLogistics.OUTBOUND&&source.getItem(0).getCount()==8&&output.getItem(0).isEmpty(),"Courier must reach input before pickup");
        test.assertTrue(line.workers==200&&tank.localNanites(1000,true)==300&&line.carryingCapacity()==4,"Deploy 200 nanites, four item carrying capacity");
        boolean shuttled=false,docked=false;
        for(int t=0;t<80;t++){
            core.logistics.tick(core);
            if(line.phase==CoreLogistics.SHUTTLE&&output.getItem(0).getCount()==4){
                shuttled=true;test.assertTrue(line.workers==200,"Delivery does not consume nanites");
            }
            if(line.phase==CoreLogistics.HOME)docked=true;
        }
        test.assertTrue(shuttled&&docked,"Reuse and return stages must occur");
        test.assertTrue(source.getItem(0).isEmpty()&&output.getItem(0).getCount()==8&&line.cargo.isEmpty(),"Courier delivers all eight items over two trips");
        test.assertTrue(line.phase==CoreLogistics.IDLE&&line.workers==0&&tank.localNanites(1000,true)==500,"All workers returned, no degradation before 40 ticks");
        test.assertTrue(core.getEnergyStored()==84,"Charge power only for payload");
        source.setItem(0,new ItemStack(Items.STONE,8));
        for(int i=0;i<15&&line.phase==CoreLogistics.IDLE;i++)core.logistics.tick(core);
        test.assertTrue(line.phase==CoreLogistics.OUTBOUND,"New work wakes docked courier");
        line.enabled=false;
        for(int i=0;i<50;i++)core.logistics.tick(core);
        test.assertTrue(line.phase==CoreLogistics.IDLE&&tank.localNanites(1000,true)==500&&source.getItem(0).getCount()==8,"Pausing recalls the swarm with no material cost");
        var from=test.absolutePos(src).above();var to=test.absolutePos(dst).above();
        var straight=TransportPath.find(core,from,to);test.assertTrue(!straight.isEmpty(),"Clear path is available");
        test.setBlock(dst.above(),Blocks.STONE);
        test.assertTrue(!TransportPath.valid(core,straight)&&TransportPath.find(core,from,to).isEmpty(),"Path must not cross an obstruction");
        test.setBlock(dst.above(),Blocks.AIR);test.assertTrue(!TransportPath.find(core,from,to).isEmpty(),"Path reconnects after removal");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void courierDecayAndReinforcement(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),src=new BlockPos(2,1,1),dst=new BlockPos(2,1,2),np=new BlockPos(1,1,2),pp=new BlockPos(1,2,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        test.setBlock(np,Industry.MACHINES.get(Industry.Kind.NANITE_TANK).get());test.setBlock(pp,Industry.MACHINES.get(Industry.Kind.PORT).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        var tank=(MachineEntity)level.getBlockEntity(test.absolutePos(np));tank.refundLocalNanites(500);
        for(int i=0;i<8;i++)source.setItem(i,new ItemStack(Items.STONE,64));core.receiveEnergy(2000,false);
        var a=new CoreLogistics.Endpoint(test.absolutePos(src),net.minecraft.core.Direction.UP);var b=new CoreLogistics.Endpoint(test.absolutePos(dst),net.minecraft.core.Direction.UP);
        test.assertTrue(core.logistics.add(java.util.UUID.randomUUID(),a,b,"minecraft:stone",64,0,0,false,40),"Courier route setup failed");
        core.logistics.tick(core);var line=core.logistics.lines.getFirst();
        test.assertTrue(line.workers==200&&line.workerAge==0,"New swarm starts at full capacity and zero deployed age");
        for(int i=0;i<39;i++)core.logistics.tick(core);
        test.assertTrue(line.workers==200&&line.workerAge==39,"No premature degradation during deliveries");
        core.logistics.tick(core);
        test.assertTrue(line.workers==195&&line.workerAge==0&&line.carryingCapacity()==3,"Exactly 5 nanites lost each 40 ticks");
        boolean reducedLoad=false;
        for(int i=0;i<900&&line.phase!=CoreLogistics.REINFORCING;i++){
            int before=line.phase;
            core.logistics.tick(core);
            if(before!=CoreLogistics.CARRYING&&line.phase==CoreLogistics.CARRYING){
                test.assertTrue(line.cargo.getCount()<=line.carryingCapacity(),"Each pickup is bounded by reusable capacity");
                if(line.cargo.getCount()==3)reducedLoad=true;
            }
        }
        test.assertTrue(reducedLoad,"Degradation reduces capacity for future trips");
        test.assertTrue(line.phase==CoreLogistics.REINFORCING&&line.workers==100&&line.recruits==100&&tank.localNanites(1000,true)==200,"Reinforcement launches 100 units at 100 remaining");
        // Block the rendezvous to keep the two deployed groups separate across another decay interval.
        test.setBlock(src.above(),Blocks.STONE);
        for(int i=0;i<20;i++)core.logistics.tick(core);
        var workAge=line.workerAge;var recruitAge=line.recruitAge;
        var position=line.position;var recruiter=line.recruitPosition;
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();
        test.assertTrue(workAge==line.workerAge&&recruitAge==line.recruitAge&&position.equals(line.position)&&recruiter.equals(line.recruitPosition),"Degradation clocks and swarm positions survive reload");
        for(int i=0;i<20;i++)core.logistics.tick(core);
        test.assertTrue(line.workers==95&&line.recruits==95,"Both deployed groups degrade independently, even while blocked");
        test.setBlock(src.above(),Blocks.AIR);line.enabled=false;
        for(int i=0;i<100&&line.phase!=CoreLogistics.IDLE;i++)core.logistics.tick(core);
        test.assertTrue(line.phase==CoreLogistics.IDLE&&line.workers==0&&line.recruits==0,"Surviving group docks after reinforcement and pause");
        test.assertTrue(tank.localNanites(1000,true)==390,"Only timed degradation is lost; every surviving nanite returned");
        test.assertTrue(!output.getItem(0).isEmpty(),"Many successful deliveries occurred without material charges");
        test.succeed();
    }

    @GameTest(template="furnace_test")
    public static void requestingInventoryMultipleRules(GameTestHelper test){
        var level=test.getLevel();BlockPos cp=new BlockPos(1,1,1),a=new BlockPos(2,1,1),b=new BlockPos(2,1,2),dst=new BlockPos(1,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(a,Blocks.BARREL);test.setBlock(b,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var sa=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(a));var sb=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(b));var out=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        sa.setItem(0,new ItemStack(Items.SLIME_BALL,3));sb.setItem(0,new ItemStack(Items.SLIME_BALL,8));sb.setItem(1,new ItemStack(Items.PRISMARINE_SHARD,12));
        var dest=new CoreLogistics.Endpoint(test.absolutePos(dst),net.minecraft.core.Direction.UP);var owner=java.util.UUID.randomUUID();
        test.assertTrue(!core.logistics.addRequest(owner,dest,"*",16,4,0,40),"Requests need an exact item ID");
        test.assertTrue(core.logistics.addRequest(owner,dest,"minecraft:slime_ball",16,5,0,40)&&core.logistics.addRequest(owner,dest,"minecraft:prismarine_shard",16,3,0,40),"One chest may have multiple requests");
        for(int i=0;i<500;i++)core.logistics.tick(core);
        int slime=0,prismarine=0;for(int i=0;i<out.getContainerSize();i++){var stack=out.getItem(i);if(stack.is(Items.SLIME_BALL))slime+=stack.getCount();if(stack.is(Items.PRISMARINE_SHARD))prismarine+=stack.getCount();}
        test.assertTrue(slime==5&&prismarine==3,"Requests automatically source exact amounts without explicit inputs");
        test.assertTrue(core.logistics.lines.stream().allMatch(l->l.request&&l.phase==CoreLogistics.IDLE),"Satisfied request jobs dock");
        var data=core.logistics.save(level.registryAccess());core.logistics.load(data,level.registryAccess());
        test.assertTrue(core.logistics.lines.size()==2&&core.logistics.lines.stream().allMatch(l->l.request),"Request rules survive reload");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void faceSelectionAndResearch(GameTestHelper test){
        BlockPos pos=test.absolutePos(new BlockPos(1,1,1));
        var d=RouteDraft.EMPTY.toggle(true,pos,Direction.NORTH).toggle(true,pos,Direction.UP).toggle(false,pos,Direction.DOWN);
        test.assertTrue(d.inputs().size()==2&&d.outputs().size()==1&&RouteDraft.load(d.save()).equals(d),"Distinct faces persist on one block");
        var selected=d.focusPosition(true,pos,Direction.UP).slot(true,Direction.UP,2);
        test.assertTrue(selected.sourceFace()==Direction.UP&&selected.sourceSlot()==2&&selected.remove(true,pos,Direction.NORTH).inputs().size()==1,"Focus and remove one exact side");
        var l=new CoreLogistics();
        test.assertTrue(l.addDraft(java.util.UUID.randomUUID(),d),"Different input/output faces can share a block");
        test.assertTrue(!ResearchProject.BUNDLED_CONDUITS.hardware&&ResearchProject.NANOTUBES.hardware&&ResearchProject.POWER_CABLES.hardware&&ResearchProject.DATA_CABLES.hardware&&ResearchProject.FLUID_PUMP.hardware&&ResearchProject.LIQUID_PIPES.hardware,"Research categories");
        test.assertTrue(!ResearchProject.POWER_CABLES.prerequisites(0)&&ResearchProject.DATA_CABLES.prerequisites(ResearchProject.NANOTUBES.bit())&&!ResearchProject.BUNDLED_CONDUITS.prerequisites(0),"Conduit dependencies");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void buildResearchProgression(GameTestHelper test){
        var base=ResearchProject.BUILD.bit();
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());
        test.assertTrue(ControllerItem.install(tablet,base)&&ControllerItem.storageUsed(tablet)==1500,"Existing base Build research is preserved");
        long bits=ControllerItem.programs(tablet);
        for(var shape:java.util.List.of(BuildShape.SINGLE,BuildShape.RECLAIM,BuildShape.SELECT,BuildShape.AREA,BuildShape.DELETE))
            test.assertTrue(ResearchProject.canUse(bits,shape,false,false),"Starting tool allowed: "+shape);
        for(var shape:java.util.List.of(BuildShape.LINE,BuildShape.PLANE,BuildShape.SOLID,BuildShape.CIRCLE,BuildShape.CYLINDER,BuildShape.SPHERE,BuildShape.HOLLOW,BuildShape.MIMIC))
            test.assertTrue(!ResearchProject.canUse(bits,shape,false,false),"Starting tablet cannot equip: "+shape);
        test.assertTrue(ResearchProject.BUILD_LINE.prerequisites(bits)&&!ResearchProject.BUILD_PLANE.prerequisites(bits)&&ResearchProject.APPEARANCE.prerequisites(bits),"Root research branches");
        bits|=ResearchProject.BUILD_LINE.bit();
        test.assertTrue(ResearchProject.canUse(bits,BuildShape.LINE,false,false)&&ResearchProject.BUILD_PLANE.prerequisites(bits)&&!ResearchProject.BUILD_CUBOID.prerequisites(bits),"Line leads to plane");
        bits|=ResearchProject.BUILD_PLANE.bit();
        test.assertTrue(ResearchProject.BUILD_CUBOID.prerequisites(bits)&&ResearchProject.BUILD_CIRCLE.prerequisites(bits)&&ResearchProject.BUILD_HOLLOW.prerequisites(bits)&&!ResearchProject.BUILD_CYLINDER.prerequisites(bits),"Plane splits into cuboid, circle and hollow");
        test.assertTrue(!ResearchProject.canUse(bits,BuildShape.PLANE,false,true),"Packet hollow modifier cannot bypass research");
        bits|=ResearchProject.BUILD_HOLLOW.bit();
        test.assertTrue(ResearchProject.canUse(bits,BuildShape.PLANE,false,true)&&!ResearchProject.canUse(bits,BuildShape.HOLLOW,false,false),"Hollow modifier never grants cuboid construction");
        bits|=ResearchProject.BUILD_CIRCLE.bit();
        test.assertTrue(ResearchProject.BUILD_CYLINDER.prerequisites(bits)&&!ResearchProject.BUILD_SPHERE.prerequisites(bits),"Circle leads to cylinder, not sphere");
        bits|=ResearchProject.BUILD_CYLINDER.bit();
        test.assertTrue(ResearchProject.BUILD_SPHERE.prerequisites(bits)&&!ResearchProject.canUse(bits,BuildShape.SPHERE,false,false),"Cylinder unlocks sphere research, not construction");
        test.assertTrue(!ResearchProject.canUse(bits|ResearchProject.PLACEMENT.bit(),BuildShape.SOLID,true,false),"Placement cannot bypass geometry unlock");
        test.assertTrue(!ResearchProject.canUse(ResearchProject.BUILD_SPHERE.bit(),BuildShape.SPHERE,false,false),"Transfer of advanced program still needs Build app");
        long creative=ControllerItem.programs(new ItemStack(GrayMatter.CREATIVE_CONTROLLER.get()));
        for(var shape:BuildShape.values())if(shape.placement())test.assertTrue(ResearchProject.canUse(creative,shape,false,true)&&ResearchProject.canUse(creative,shape,true,true),"Creative tablet grants all shapes: "+shape);
        test.assertTrue(ResearchProject.values().length<64,"Stable bitset has room for all projects");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void buildInLiquids(GameTestHelper test){
        var level=test.getLevel();
        var water=test.absolutePos(new BlockPos(1,1,1));var lava=test.absolutePos(new BlockPos(2,2,2));
        var solid=test.absolutePos(new BlockPos(1,1,2));var wet=test.absolutePos(new BlockPos(2,1,1));
        level.setBlock(water,Blocks.WATER.defaultBlockState(),3);
        level.setBlock(lava,Blocks.LAVA.defaultBlockState(),3);
        level.setBlock(solid,Blocks.STONE.defaultBlockState(),3);
        level.setBlock(wet,Blocks.OAK_FENCE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true),3);
        test.assertTrue(ConstructionSpace.open(level.getBlockState(water))&&ConstructionSpace.open(level.getBlockState(lava))&&ConstructionSpace.open(Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,4)),"Sources and flowing liquid are open");
        test.assertTrue(!ConstructionSpace.open(level.getBlockState(solid))&&!ConstructionSpace.open(level.getBlockState(wet)),"Solid and waterlogged blocks remain obstacles");
        var player=new net.minecraft.server.level.ServerPlayer(level.getServer(),level,
            new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"LiquidBuildTest"),net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(water.getX()+.5,water.getY()+3,water.getZ()+.5);
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var tablet=new ItemStack(GrayMatter.CONTROLLER.get());ControllerItem.charge(tablet,10);
        ControllerItem.install(tablet,ResearchProject.BUILD.bit());player.setItemInHand(hand,tablet);
        var tank=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(tank,10);player.getInventory().setItem(1,tank);
        test.assertTrue(AssemblyJobs.canBuildAt(player,water,hand,false,false,null)&&AssemblyJobs.canBuildAt(player,lava,hand,false,false,null),"Ordinary Build accepts both liquids without destructive research");
        test.assertTrue(!AssemblyJobs.canBuildAt(player,solid,hand,false,false,null)&&!AssemblyJobs.canBuildAt(player,wet,hand,false,false,null),"Ordinary Build does not overwrite solid blocks");
        test.assertTrue(AssemblyJobs.finish(level,water,player,hand)!=null&&AssemblyJobs.finish(level,lava,player,hand)!=null,"Nanomaterial actually displaces water and lava");
        test.assertTrue(level.getBlockState(water).is(GrayMatter.MATERIAL.get())&&level.getBlockState(lava).is(GrayMatter.MATERIAL.get()),"Both placed blocks exist");
        test.assertTrue(ReservoirItem.amount(tank)==8&&ControllerItem.energy(tablet)==8,"One nanite and one FE per placed block, no extra excavation cost");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void manualWetRoutes(GameTestHelper test){
        var level=test.getLevel();var cp=new BlockPos(1,1,1);var src=new BlockPos(2,1,1);var dst=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(src,Blocks.BARREL);test.setBlock(dst,Blocks.BARREL);
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));
        var source=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(src));var output=(net.minecraft.world.Container)level.getBlockEntity(test.absolutePos(dst));
        var a=test.absolutePos(src.above());var b=test.absolutePos(dst.above());
        var n1=a.above();var n2=b.above();
        level.setBlockAndUpdate(a,Blocks.AIR.defaultBlockState());level.setBlockAndUpdate(b,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(n1,Blocks.WATER.defaultBlockState());level.setBlockAndUpdate(n2,Blocks.AIR.defaultBlockState());
        var route=RouteDraft.EMPTY.toggle(true,test.absolutePos(src),Direction.UP).toggle(false,test.absolutePos(dst),Direction.UP)
            .settings("minecraft:stone",2,2,0,true,100,false).addWaypoint(n1).addWaypoint(n2);
        test.assertTrue(RouteDraft.load(route.save()).equals(route)&&route.named("Wet").waypoints().equals(route.waypoints()),"Ordered waypoints survive draft storage and metadata edits");
        var owner=java.util.UUID.randomUUID();test.assertTrue(core.logistics.addDraft(owner,route),"Create waypoint tube");
        var line=core.logistics.lines.getFirst();var cells=TubeNetwork.find(core,line);
        test.assertTrue(cells.equals(java.util.List.of(a,n1,n2,b)),"Tube cannot shortcut selected nodes");
        var swim=TransportPath.through(core,net.minecraft.world.phys.Vec3.atCenterOf(a),route.waypoints(),b);
        test.assertTrue(swim.size()==4&&swim.get(1).equals(net.minecraft.world.phys.Vec3.atCenterOf(n1)),"Courier travels through water and ordered nodes");
        source.setItem(0,new ItemStack(Items.STONE,2));
        for(int t=0;t<300;t++)core.logistics.tick(core);
        test.assertTrue(TubeNetwork.valid(core,line)&&level.getBlockState(n1).getValue(TubeSegmentBlock.WATERLOGGED),"Wet tube forms and retains source water");
        test.assertTrue(output.getItem(0).getCount()==2,"Items delivered along the manual wet tube");
        var saved=core.logistics.save(level.registryAccess());core.logistics.load(saved,level.registryAccess());line=core.logistics.lines.getFirst();
        test.assertTrue(line.waypoints.equals(route.waypoints()),"Completed route retains ordered nodes after reload");
        test.assertTrue(core.logistics.queueEdit(core,owner,core.logistics.editDraft(line).withWaypoints(java.util.List.of()))&&line.pendingEdit!=null,"Removing waypoints schedules a geometry edit");
        test.succeed();
    }
    @GameTest(template="furnace_test")
    public static void directMachinePlacement(GameTestHelper test){
        var level=test.getLevel();var cp=new BlockPos(1,1,1);var wp=new BlockPos(2,1,1);var dp=new BlockPos(2,1,2);
        test.setBlock(cp,Industry.MACHINES.get(Industry.Kind.CREATIVE_CORE).get());test.setBlock(dp,Industry.MACHINES.get(Industry.Kind.RACK).get());
        var core=(MachineEntity)level.getBlockEntity(test.absolutePos(cp));var rack=(MachineEntity)level.getBlockEntity(test.absolutePos(dp));
        var water=test.absolutePos(wp);var pump=water.above();var manual=test.absolutePos(new BlockPos(1,2,2));var blocked=test.absolutePos(new BlockPos(1,1,2));
        level.setBlockAndUpdate(water,Blocks.WATER.defaultBlockState());level.setBlockAndUpdate(pump,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pump.above(),Blocks.AIR.defaultBlockState());level.setBlockAndUpdate(manual,Blocks.AIR.defaultBlockState());level.setBlockAndUpdate(blocked,Blocks.STONE.defaultBlockState());
        var player=new net.minecraft.server.level.ServerPlayer(level.getServer(),level,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"MachinePlacementTest"),net.minecraft.server.level.ClientInformation.createDefault());
        player.setPos(water.getX()+.5,water.getY()+6,water.getZ()+.5);
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;var tablet=new ItemStack(GrayMatter.CONTROLLER.get());ControllerItem.charge(tablet,10);player.setItemInHand(hand,tablet);
        var supply=new ItemStack(GrayMatter.STORAGE.get());ReservoirItem.set(supply,1);player.getInventory().setItem(1,supply);
        test.assertTrue(!PumpPlacement.form(player,hand,null,manual,Direction.DOWN,false).success()&&ReservoirItem.amount(supply)==1,"Unresearched machine placement denied without payment");
        test.assertTrue(ControllerItem.install(tablet,ResearchProject.BUILD.bit()|ResearchProject.FLUID_PUMP.bit()),"Install pump blueprint locally");
        test.assertTrue(!PumpPlacement.form(player,hand,null,blocked,Direction.DOWN,false).success()&&level.getBlockState(blocked).is(Blocks.STONE),"Solid blocks are not overwritten");
        test.assertTrue(PumpPlacement.form(player,hand,null,manual,Direction.DOWN,false).success()&&level.getBlockState(manual).is(GrayMatter.PUMP.get()),"Place pump directly without a core or intermediate cube");
        test.assertTrue(level.getBlockState(manual).getValue(NaniteBlock.PAID)&&ReservoirItem.amount(supply)==0&&ControllerItem.energy(tablet)==9,"Direct placement uses one paid nanite and one FE");
        test.assertTrue(PumpPlacement.form(player,hand,null,manual,Direction.NORTH,false).success()&&level.getBlockState(manual).getValue(NanoPumpBlock.INTAKE)==Direction.NORTH,"Existing pump can reorient without more stock");
        test.assertTrue(PumpPlacement.form(player,hand,null,manual,Direction.NORTH,true).success()&&level.getBlockState(manual).is(GrayMatter.MATERIAL.get())&&level.getBlockState(manual).getValue(NaniteBlock.PAID),"Reverting preserves paid material");
        var draft=RouteDraft.EMPTY.toggle(false,test.absolutePos(dp),Direction.UP).settings(ConduitType.LIQUID.token,16,0,0,true,100,false);
        var denied=PumpPlacement.selectWater(player,hand,core,draft,water,Direction.UP);
        test.assertTrue(denied.draft().equals(draft)&&level.getBlockState(pump).isAir(),"Water selection with empty inventory creates nothing");
        ReservoirItem.set(supply,1);
        var selected=PumpPlacement.selectWater(player,hand,core,draft,water,Direction.UP);draft=selected.draft();
        test.assertTrue(draft.source().equals(pump)&&draft.sourceFace()==Direction.UP&&!draft.inputs().getFirst().pump(),"Auto placement selects real pump top outlet");
        test.assertTrue(level.getBlockState(pump).getValue(NanoPumpBlock.INTAKE)==Direction.DOWN&&level.getBlockState(water).is(Blocks.WATER)&&ReservoirItem.amount(supply)==0&&ControllerItem.energy(tablet)==8,"Automatic pump preserves source and pays only once");
        var removed=PumpPlacement.selectWater(player,hand,core,draft,water,Direction.UP);
        test.assertTrue(removed.draft().inputs().isEmpty()&&level.getBlockState(pump).is(GrayMatter.PUMP.get()),"Removing endpoint leaves paid pump");
        draft=PumpPlacement.selectWater(player,hand,core,removed.draft(),water,Direction.UP).draft();
        test.assertTrue(draft.source().equals(pump)&&ReservoirItem.amount(supply)==0&&ControllerItem.energy(tablet)==8,"Reuse installed pump without charging again");
        test.assertTrue(core.logistics.addDraft(player.getUUID(),draft),"Activate physical pump route");
        for(int i=0;i<180;i++)core.logistics.tick(core);
        var line=core.logistics.lines.getFirst();
        test.assertTrue(TubeNetwork.valid(core,line)&&line.tubePaid==TubeNetwork.cost(line.tubeCells.size()),"Automatic pump uses regular tube construction cost");
        test.assertTrue(rack.fluidCapability().getFluidInTank(0).getAmount()==1000&&UtilityTransport.sourceFluid(core,water).isEmpty(),"Formed pump actually transfers the source fluid");
        test.succeed();
    }
}



