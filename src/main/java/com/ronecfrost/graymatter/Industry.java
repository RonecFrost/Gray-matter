package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.registries.*;
import net.neoforged.neoforge.capabilities.*;

public final class Industry {
    public enum Kind { BURNER, FABRICATOR, RACK, CORE, CREATIVE_CORE, CREATIVE_BURNER, CREATIVE_FABRICATOR, NANITE_TANK, MATERIAL_TANK, PORT, RESEARCH, CREATIVE_NANITE_TANK, CREATIVE_MATERIAL_TANK, DISASSEMBLER }
    public static boolean isTank(Kind k){return k==Kind.NANITE_TANK||k==Kind.MATERIAL_TANK||k==Kind.CREATIVE_NANITE_TANK||k==Kind.CREATIVE_MATERIAL_TANK;}
    static final Map<String,DeferredItem<Item>> PARTS=new LinkedHashMap<>();
    static final Map<String,DeferredBlock<Block>> ORES=new LinkedHashMap<>();
    static final Map<Kind,DeferredBlock<MachineBlock>> MACHINES=new EnumMap<>(Kind.class);
    static final Map<Kind,DeferredItem<BlockItem>> MACHINE_ITEMS=new EnumMap<>(Kind.class);
    static final List<DeferredItem<?>> DISPLAY=new ArrayList<>();
    public static DeferredHolder<BlockEntityType<?>,BlockEntityType<MachineEntity>> ENTITY;
    public static DeferredItem<ResourceTankItem> PORTABLE_MATERIAL;
    static DeferredBlock<SteelFrameBlock> STEEL_FRAME;
    public static DeferredBlock<TubeSegmentBlock> TUBE;
    public static DeferredHolder<BlockEntityType<?>,BlockEntityType<TubeSegmentEntity>> TUBE_ENTITY;
    static void register(){
        TUBE=GrayMatter.BLOCKS.register("nanotube_segment",()->new TubeSegmentBlock(BlockBehaviour.Properties.of().strength(.4f).noOcclusion().noLootTable().replaceable().sound(net.minecraft.world.level.block.SoundType.METAL)));
        TUBE_ENTITY=GrayMatter.BLOCK_ENTITIES.register("nanotube_segment",()->BlockEntityType.Builder.of(TubeSegmentEntity::new,TUBE.get()).build(null));
        for(String metal:List.of("tin","molybdenum")){
            part("raw_"+metal);part(metal+"_ingot");
            for(String prefix:List.of("","deepslate_")){
                String name=prefix+metal+"_ore";
                var b=GrayMatter.BLOCKS.register(name,()->new Block(BlockBehaviour.Properties.of().strength(prefix.isEmpty()?3f:4.5f,3f).requiresCorrectToolForDrops()));
                ORES.put(name,b);DISPLAY.add(GrayMatter.ITEMS.register(name,()->new BlockItem(b.get(),new Item.Properties())));
            }
        }
        storageBlock("raw_tin_block",5f);storageBlock("tin_block",4f);
        STEEL_FRAME=GrayMatter.BLOCKS.register("steel_frame",()->new SteelFrameBlock(BlockBehaviour.Properties.of().strength(4f,6f).requiresCorrectToolForDrops().noOcclusion().sound(net.minecraft.world.level.block.SoundType.METAL)));
        DISPLAY.add(GrayMatter.ITEMS.register("steel_frame",()->new BlockItem(STEEL_FRAME.get(),new Item.Properties())));
        for(String p:List.of("steel_ingot","carbon_charged_iron","silicon","euv_mirror","tier1_processor","tier1_memory","creative_processor","creative_memory","tier1_cooling_fan","broken_tier1_processor"))part(p);
        machine(Kind.BURNER,"coal_burner");machine(Kind.FABRICATOR,"nanofabricator");machine(Kind.DISASSEMBLER,"disassembler");
        machine(Kind.RACK,"server_rack");machine(Kind.RESEARCH,"research_table");machine(Kind.CORE,"nanite_core");
        machine(Kind.CREATIVE_CORE,"creative_nanite_core");machine(Kind.CREATIVE_BURNER,"creative_power_supply");
        machine(Kind.CREATIVE_FABRICATOR,"creative_nanofabricator");
        machine(Kind.NANITE_TANK,"nanite_tank");machine(Kind.MATERIAL_TANK,"material_tank");machine(Kind.PORT,"nano_port");machine(Kind.CREATIVE_NANITE_TANK,"creative_nanite_tank");machine(Kind.CREATIVE_MATERIAL_TANK,"creative_material_tank");
        PORTABLE_MATERIAL=GrayMatter.ITEMS.register("resource_tank",()->new ResourceTankItem(false));DISPLAY.add(PORTABLE_MATERIAL);
        ENTITY=GrayMatter.BLOCK_ENTITIES.register("industry",()->BlockEntityType.Builder.of(MachineEntity::new,MACHINES.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));
    }
    private static void storageBlock(String name,float hardness){
        var b=GrayMatter.BLOCKS.register(name,()->new Block(BlockBehaviour.Properties.of().strength(hardness,6f).requiresCorrectToolForDrops()));
        DISPLAY.add(GrayMatter.ITEMS.register(name,()->new BlockItem(b.get(),new Item.Properties())));
    }
    private static void part(String name){
        var p=GrayMatter.ITEMS.register(name,()->{
            if(name.equals("tier1_memory")||name.equals("creative_memory"))return new ResearchDriveItem(name.equals("creative_memory"));
            if(name.equals("tier1_processor")||name.equals("creative_processor"))return new Item(new Item.Properties()){
                @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
                    lines.add(net.minecraft.network.chat.Component.literal(name.equals("creative_processor")?"Processing power: Instant research":"Processing power: 1 RU/min | Heat: 10 HU/s"));
                }
            };
            if(name.equals("broken_tier1_processor"))return new Item(new Item.Properties()){
                @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
                    lines.add(net.minecraft.network.chat.Component.literal("FAILED: Thermal damage").withStyle(net.minecraft.ChatFormatting.RED));
                    lines.add(net.minecraft.network.chat.Component.literal("Processing power: 0 RU/min | Replace this component"));
                }
            };
            if(name.equals("tier1_cooling_fan"))return new Item(new Item.Properties()){
                @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){lines.add(net.minecraft.network.chat.Component.literal("Cooling: 25 HU/s at full airflow"));}
            };
            return new Item(new Item.Properties());
        });PARTS.put(name,p);DISPLAY.add(p);
    }
    private static void machine(Kind kind,String name){
        var b=GrayMatter.BLOCKS.register(name,()->kind==Kind.PORT?new NanoPortBlock(BlockBehaviour.Properties.of().strength(4f,6f).requiresCorrectToolForDrops().noOcclusion()):kind==Kind.RACK?new ServerRackBlock(BlockBehaviour.Properties.of().strength(4f,6f).requiresCorrectToolForDrops().noOcclusion()):kind==Kind.RESEARCH?new PersonalComputerBlock(BlockBehaviour.Properties.of().strength(4f,6f).requiresCorrectToolForDrops().noOcclusion()):new MachineBlock(kind,BlockBehaviour.Properties.of().strength(4f,6f).requiresCorrectToolForDrops().noOcclusion()));
        MACHINES.put(kind,b);DeferredItem<BlockItem> i=GrayMatter.ITEMS.register(name,()->new BlockItem(b.get(),new Item.Properties()){
            @Override public void appendHoverText(ItemStack stack,Item.TooltipContext ctx,List<net.minecraft.network.chat.Component> lines,TooltipFlag flag){
                if(kind==Kind.CREATIVE_NANITE_TANK){lines.add(net.minecraft.network.chat.Component.literal("Unlimited nanites"));return;}
                if(kind==Kind.CREATIVE_MATERIAL_TANK){lines.add(net.minecraft.network.chat.Component.literal("Unlimited selected material | use a sample item on the tank"));return;}
                if(kind!=Kind.NANITE_TANK&&kind!=Kind.MATERIAL_TANK)return;
                var data=stack.get(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA);
                var tag=data==null?new net.minecraft.nbt.CompoundTag():data.copyTag();
                int n=tag.getInt("Stock");String id=tag.getString("Material");if(!id.isEmpty()&&!id.startsWith("!"))n=MaterialRecipes.migrated(n,tag.getBoolean("MaterialUnitsV2"),4096);
                if(n<=0){if(tag.contains("Liquid")&&!tag.getCompound("Liquid").isEmpty())lines.add(net.minecraft.network.chat.Component.literal("Liquid reservoir | inspect via port"));else lines.add(net.minecraft.network.chat.Component.literal("Empty | 1,000,000 N, 409,600 NM or 16,000 mB"));}
                else {
                    boolean nanites=id.isEmpty()||id.equals(MachineEntity.NANITE_RESOURCE);
                    lines.add(net.minecraft.network.chat.Component.literal((nanites?"Nanites":id)+": "+n+" / "+(nanites?MachineEntity.NANITE_CAP:MachineEntity.MAT_CAP)));
                }
            }
        });MACHINE_ITEMS.put(kind,i);if(kind!=Kind.MATERIAL_TANK)DISPLAY.add(i);
    }
    static void portInteract(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e){
        var level=e.getLevel();if(!(level.getBlockEntity(e.getPos()) instanceof MachineEntity be))return;
        ItemStack s=e.getItemStack();if(s.isEmpty())return;
        if((be.kind()==Kind.PORT||be.kind()==Kind.RACK||be.tank())&&s.getItem() instanceof BucketItem){
            if(!level.isClientSide)net.neoforged.neoforge.fluids.FluidUtil.interactWithFluidHandler(e.getEntity(),e.getHand(),level,e.getPos(),e.getFace());
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);e.setCanceled(true);return;
        }
        if(be.kind()!=Kind.PORT||!e.getEntity().isShiftKeyDown())return;if(!(s.getItem() instanceof ResourceTankItem)&&!(s.getItem() instanceof ReservoirItem)&&!ResourceTankItem.validMaterial(s))return;
        if(!level.isClientSide)be.portUse(e.getEntity(),s);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);e.setCanceled(true);
    }
    static void capabilities(RegisterCapabilitiesEvent event){
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,ENTITY.get(),(be,side)->be.energyCapability());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,ENTITY.get(),(be,side)->be.itemCapability());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,ENTITY.get(),(be,side)->be.fluidCapability());
    }
    /** Only Gray Matter's own ore blocks, not other mods' shared material tags. */
    public static int locatorOreType(net.minecraft.world.level.block.state.BlockState s){
        if(s.is(ORES.get("tin_ore").get())||s.is(ORES.get("deepslate_tin_ore").get()))return 1;
        if(s.is(ORES.get("molybdenum_ore").get())||s.is(ORES.get("deepslate_molybdenum_ore").get()))return 2;
        return 0;
    }
    public static Item steelIngot(){return PARTS.get("steel_ingot").get();}
    public static Block researchBlock(){return MACHINES.get(Kind.RESEARCH).get();}
    public static Block coreBlock(boolean creative){return MACHINES.get(creative?Kind.CREATIVE_CORE:Kind.CORE).get();}
    static boolean inTag(ItemStack stack,String tag){return stack.is(net.minecraft.tags.TagKey.create(Registries.ITEM,net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c",tag)));}
}



