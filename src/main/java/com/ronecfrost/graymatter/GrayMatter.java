package com.ronecfrost.graymatter;

import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(GrayMatter.ID)
public final class GrayMatter {
    public static final String ID = "graymatter";
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES =
        DeferredRegister.create(Registries.PARTICLE_TYPE, ID);
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,ID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    public static final net.neoforged.neoforge.registries.DeferredBlock<NaniteBlock> MATERIAL =
        BLOCKS.register("nanomaterial", () -> new NaniteBlock(BlockBehaviour.Properties.of().strength(2.0f, 6.0f).noLootTable()));
    public static final net.neoforged.neoforge.registries.DeferredBlock<NanoPumpBlock> PUMP =
        BLOCKS.register("nano_pump", () -> new NanoPumpBlock(BlockBehaviour.Properties.of().strength(2f,6f).noLootTable()));
    public static final net.neoforged.neoforge.registries.DeferredBlock<MimicBlock> MIMIC =
        BLOCKS.register("mimic_nanomaterial",()->new MimicBlock(BlockBehaviour.Properties.of().strength(2f,6f).noLootTable().noOcclusion().dynamicShape()));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.world.level.block.entity.BlockEntityType<?>,net.minecraft.world.level.block.entity.BlockEntityType<MimicEntity>> MIMIC_ENTITY =
        BLOCK_ENTITIES.register("mimic_nanomaterial",()->net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(MimicEntity::new,MIMIC.get()).build(null));
    public static final net.neoforged.neoforge.registries.DeferredItem<ReservoirItem> STORAGE =
        ITEMS.register("nanite_storage", () -> new ReservoirItem(false));
    public static final net.neoforged.neoforge.registries.DeferredItem<ReservoirItem> CREATIVE_STORAGE =
        ITEMS.register("creative_nanite_storage", () -> new ReservoirItem(true));
    public static final net.neoforged.neoforge.registries.DeferredItem<ResourceTankItem> CREATIVE_RESOURCES=ITEMS.register("creative_resource_tank",()->new ResourceTankItem());
    public static final net.neoforged.neoforge.registries.DeferredItem<OreLocatorItem> ORE_LOCATOR =
        ITEMS.register("creative_ore_locator",OreLocatorItem::new);
    public static final net.neoforged.neoforge.registries.DeferredItem<ControllerItem> CONTROLLER =
        ITEMS.register("nanite_controller",()->new ControllerItem());
    public static final net.neoforged.neoforge.registries.DeferredItem<ControllerItem> CREATIVE_CONTROLLER =
        ITEMS.register("creative_nanite_controller",()->new ControllerItem(true));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> SWARM =
        PARTICLES.register("nanite", () -> new SimpleParticleType(false));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> TENDRIL =
        PARTICLES.register("tendril", () -> new SimpleParticleType(false));
    public static final net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.core.particles.ParticleType<?>, SimpleParticleType> FAST_SWARM =
        PARTICLES.register("fast_nanite", () -> new SimpleParticleType(false));
    public GrayMatter(IEventBus bus,net.neoforged.fml.ModContainer container) {
        container.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT,SwarmConfig.SPEC);
        if(net.neoforged.fml.loading.FMLEnvironment.dist==net.neoforged.api.distmarker.Dist.CLIENT)com.ronecfrost.graymatter.client.SwarmConfigScreen.register(container);
        bus.addListener(AreaCommand::register);
        Industry.register(); MachineMenu.TYPES.register(bus); bus.addListener(Industry::capabilities);
        BLOCKS.register(bus); BLOCK_ENTITIES.register(bus); ITEMS.register(bus); PARTICLES.register(bus); TABS.register(bus);
        TABS.register("tools", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.graymatter.tools"))
            .icon(() -> new ItemStack(CONTROLLER.get()))
            .displayItems((params, out) -> {
                out.accept(STORAGE.get()); out.accept(CREATIVE_STORAGE.get()); out.accept(CREATIVE_RESOURCES.get()); out.accept(CONTROLLER.get()); out.accept(CREATIVE_CONTROLLER.get()); out.accept(ORE_LOCATOR.get()); Industry.DISPLAY.forEach(i->out.accept(i.get()));
            }).build());
        NeoForge.EVENT_BUS.addListener(Industry::portInteract);
        NeoForge.EVENT_BUS.addListener(AssemblyJobs::tick);
        NeoForge.EVENT_BUS.addListener(TabletUpgrade::tick);
        NeoForge.EVENT_BUS.addListener(TabletUpgrade::logout);
        NeoForge.EVENT_BUS.addListener(TabletUpgrade::stopping);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,ItemTransport::drops);
        NeoForge.EVENT_BUS.addListener(ItemTransport::joined);
        NeoForge.EVENT_BUS.addListener(ItemTransport::logout);
        NeoForge.EVENT_BUS.addListener(ItemTransport::stopping);
        NeoForge.EVENT_BUS.addListener(AssemblyJobs::stop);
        NeoForge.EVENT_BUS.addListener(AssemblyJobs::broken);
        NeoForge.EVENT_BUS.addListener(Movement::tick);
        NeoForge.EVENT_BUS.addListener(Movement::logout);
        NeoForge.EVENT_BUS.addListener(Movement::login);
        NeoForge.EVENT_BUS.addListener(Movement::shutdown);
    }
}


