package com.ronecfrost.graymatter;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Stable IDs are persisted by name; ordinal bits are a bounded wire and tablet format. Append new entries. */
public enum ResearchProject {
    POWER("Power systems",true,2000,64,0,0,"redstone",false),
    FABRICATION("Nanite fabrication",true,4000,96,0,1,"nanofabricator",false),
    INTERCONNECT("Interconnects",true,2500,64,0,2,"nano_port",false),
    MOBILITY("Mobility hardware",true,18000,128,1,0,"piston",false,POWER,FABRICATION),
    COMPUTE("Advanced computing",true,0,0,1,1,"tier1_processor",true,FABRICATION),
    POWER_2("High-density power",true,0,0,2,0,"coal_burner",true,POWER),
    WAFERS("Silicon lithography",true,0,0,2,1,"silicon",true,COMPUTE),
    NETWORK_2("Long-range relays",true,0,0,2,2,"nanite_core",true,INTERCONNECT),
    MAPPING("Spatial mapping",false,2500,64,0,0,"compass",false),
    GATHER("Item collection",false,5000,96,0,1,"hopper",false,INTERCONNECT),
    BUILD("Nano construction",false,900,1500,0,0,"bricks",false),
    MINING("Personal mining",false,10000,128,1,1,"iron_pickaxe",false,MAPPING,FABRICATION),
    PLACEMENT("Inventory placement",false,12000,128,2,0,"bricks",false,BUILD,INTERCONNECT),
    APPEARANCE("Mimicry",false,25000,192,2,1,"glass",false,BUILD),
    BLUEPRINTS("Blueprint fabrication",false,50000,256,2,2,"paper",false,BUILD,MAPPING),
    MOVEMENT("Adaptive locomotion",false,40000,256,1,2,"feather",false,MOBILITY),
    STATE("State programming",false,40000,192,3,1,"repeater",false,APPEARANCE),
    DESTRUCTIVE("Destructive construction",false,20000,128,3,0,"tnt",false,BUILD,MINING),
    DISASSEMBLY("Disassembly",false,0,0,3,2,"diamond_pickaxe",true,MINING),
    HARVEST("Environmental harvesting",false,0,0,4,2,"coal",true,DISASSEMBLY),
    LOGISTICS_2("Advanced logistics",false,0,0,4,0,"minecart",true,INTERCONNECT),
    NANOTUBES("Nanotubes",true,600,1000,0,1,"nano_port",false),
    REQUESTS("Requesting inventories",false,1800,4000,0,1,"hopper",false),
    FILE_MANAGEMENT("File management",false,200,700,0,2,"book",false),
    POWER_CABLES("Power cabling",true,800,1000,1,0,"redstone",false,NANOTUBES),
    DATA_CABLES("Data cabling",true,1000,1500,1,1,"tier1_memory",false,NANOTUBES),
    LIQUID_PIPES("Liquid transport",true,1200,1500,2,2,"water_bucket",false),
    FLUID_PUMP("Fluid pump",true,600,1000,1,2,"bucket",false,BUILD),
    TABLET_MEMORY_2("Tablet: 16 GB",true,600,0,0,3,"tier1_memory",false),
    TABLET_MEMORY_3("Tablet: 32 GB",true,2400,0,1,3,"tier1_memory",false,TABLET_MEMORY_2),
    TABLET_MEMORY_4("Tablet: 64 GB",true,9600,0,2,3,"tier1_memory",false,TABLET_MEMORY_3),
    BUNDLED_CONDUITS("Bundled conduits",false,600,1000,1,3,"iron_bars",false,NANOTUBES);

    public final String label,icon; public final boolean hardware,planned;public final int cost,memory,column,row;
    public final ResearchProject[] requires;
    ResearchProject(String label,boolean hardware,int cost,int memory,int column,int row,String icon,boolean planned,ResearchProject... requires){
        this.label=label;this.hardware=hardware;this.cost=cost;this.memory=memory;this.column=column;this.row=row;this.icon=icon;this.planned=planned;this.requires=requires;
    }
    public long bit(){return 1L<<ordinal();}
    public ResearchProject[] dependencies(){return this==LIQUID_PIPES?new ResearchProject[]{NANOTUBES,FLUID_PUMP}:requires;}
    public boolean prerequisites(long bits){for(var p:dependencies())if((bits&p.bit())==0)return false;return true;}
    public boolean available(){return this==BUILD||this==BUNDLED_CONDUITS||this==NANOTUBES||this==REQUESTS||this==FILE_MANAGEMENT||this==POWER_CABLES||this==DATA_CABLES||this==LIQUID_PIPES||this==FLUID_PUMP||tabletTier()>0;}
    public int tabletTier(){return switch(this){case TABLET_MEMORY_2->2;case TABLET_MEMORY_3->3;case TABLET_MEMORY_4->4;default->0;};}
    public static long upgradeMask(){return TABLET_MEMORY_2.bit()|TABLET_MEMORY_3.bit()|TABLET_MEMORY_4.bit();}
    public static long all(){long n=0;for(var p:values())if(p.available())n|=p.bit();return n;}
    public static long creativeAll(){long n=0;for(var p:values())if(!p.planned)n|=p.bit();return n;}
    public static int memory(long mask){int n=0;for(var p:values())if((mask&p.bit())!=0)n+=p.memory;return n;}
    public Item iconItem(){
        if(icon.equals("nanomaterial"))return GrayMatter.MATERIAL.get().asItem();
        var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,icon));
        if(item!=Items.AIR)return item;
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(icon));
    }
    public static ResearchProject forTool(BuildShape s,boolean inventory){
        if(s.placement())return inventory?PLACEMENT:BUILD;
        if(s.mining())return MINING;
        if(s.blueprint())return BLUEPRINTS;
        if(s==BuildShape.MIMIC||s==BuildShape.UNMIMIC)return APPEARANCE;
        if(s==BuildShape.ROTATE)return STATE;
        if(s==BuildShape.SELECT||s==BuildShape.AREA||s==BuildShape.DELETE)return MAPPING;
        if(s==BuildShape.RECLAIM)return BUILD;
        if(s==BuildShape.MOVEMENT)return MOVEMENT;
        return BUILD;
    }
}


