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
    BUILD("Nano construction",false,900,1500,0,1,"bricks",false),
    MINING("Personal mining",false,10000,128,1,1,"iron_pickaxe",false,MAPPING,FABRICATION),
    PLACEMENT("Inventory placement",false,12000,128,2,0,"bricks",false,BUILD,INTERCONNECT),
    APPEARANCE("Mimicry",false,1800,1500,1,2,"glass",false,BUILD),
    BLUEPRINTS("Blueprint fabrication",false,50000,256,2,2,"paper",false,BUILD,MAPPING),
    MOVEMENT("Adaptive locomotion",false,40000,256,1,2,"feather",false,MOBILITY),
    STATE("State programming",false,40000,192,3,1,"repeater",false,APPEARANCE),
    DESTRUCTIVE("Destructive construction",false,20000,128,3,0,"tnt",false,BUILD,MINING),
    DISASSEMBLY("Disassembly",false,0,0,3,2,"diamond_pickaxe",true,MINING),
    HARVEST("Environmental harvesting",false,0,0,4,2,"coal",true,DISASSEMBLY),
    LOGISTICS_2("Advanced logistics",false,0,0,4,0,"minecart",true,INTERCONNECT),
    NANOTUBES("Item transport",true,600,1000,0,1,"nano_port",false),
    REQUESTS("Requesting inventories",false,1800,4000,0,3,"hopper",false),
    FILE_MANAGEMENT("File management",false,200,700,1,3,"book",false),
    POWER_CABLES("Power cabling",true,800,1000,1,0,"redstone",false,NANOTUBES),
    DATA_CABLES("Data cabling",true,1000,1500,1,1,"tier1_memory",false,NANOTUBES),
    LIQUID_PIPES("Liquid transport",true,1200,1500,2,2,"water_bucket",false),
    FLUID_PUMP("Fluid pump",true,600,1000,1,2,"bucket",false,BUILD),
    TABLET_MEMORY_2("Tablet: 16 GB",true,600,0,0,3,"tier1_memory",false),
    TABLET_MEMORY_3("Tablet: 32 GB",true,2400,0,1,3,"tier1_memory",false,TABLET_MEMORY_2),
    TABLET_MEMORY_4("Tablet: 64 GB",true,9600,0,2,3,"tier1_memory",false,TABLET_MEMORY_3),
    BUNDLED_CONDUITS("Bundled conduits",false,600,1000,2,3,"iron_bars",false,NANOTUBES),
    BUILD_LINE("Line construction",false,300,250,1,1,"stick",false,BUILD),
    BUILD_PLANE("Plane construction",false,500,500,2,1,"stone_slab",false,BUILD_LINE),
    BUILD_CUBOID("Cuboid construction",false,800,750,3,0,"stone",false,BUILD_PLANE),
    BUILD_CIRCLE("Circle construction",false,800,500,3,1,"clock",false,BUILD_PLANE),
    BUILD_HOLLOW("Hollow construction",false,600,350,3,2,"glass_pane",false,BUILD_PLANE),
    BUILD_CYLINDER("Cylinder construction",false,1200,750,4,1,"cauldron",false,BUILD_CIRCLE),
    BUILD_SPHERE("Sphere construction",false,1800,1000,5,1,"slime_ball",false,BUILD_CYLINDER),
    OPTIMIZATION_1("Compute optimization I",false,600,250,0,0,"redstone",false),
    OPTIMIZATION_2("Compute optimization II",false,2400,500,0,0,"redstone",false,OPTIMIZATION_1),
    OPTIMIZATION_3("Compute optimization III",false,9600,1000,0,0,"redstone",false,OPTIMIZATION_2),
    LOGISTICS("Logistics",false,200,500,0,0,"hopper",false);

    public final String label,icon; public final boolean hardware,planned;public final int cost,memory,column,row;
    public final ResearchProject[] requires;
    ResearchProject(String label,boolean hardware,int cost,int memory,int column,int row,String icon,boolean planned,ResearchProject... requires){
        this.label=label;this.hardware=hardware;this.cost=cost;this.memory=memory;this.column=column;this.row=row;this.icon=icon;this.planned=planned;this.requires=requires;
    }
    public long bit(){return 1L<<ordinal();}
    public ResearchProject[] dependencies(){return switch(this){
        case NANOTUBES,REQUESTS->new ResearchProject[]{LOGISTICS};
        case LIQUID_PIPES->new ResearchProject[]{NANOTUBES,FLUID_PUMP};
        case BUNDLED_CONDUITS->new ResearchProject[]{NANOTUBES,POWER_CABLES,DATA_CABLES,LIQUID_PIPES};
        default->requires;
    };}
    public boolean prerequisites(long bits){for(var p:dependencies())if((bits&p.bit())==0)return false;return true;}
    public boolean continuous(long bits){return (bits&bit())!=0&&canResearch(bits);}
    public boolean canResearch(long bits){for(var p:dependencies())if(!p.continuous(bits))return false;return true;}
    public static int efficiency(long bits){return (bits&OPTIMIZATION_3.bit())!=0?200:(bits&OPTIMIZATION_2.bit())!=0?150:(bits&OPTIMIZATION_1.bit())!=0?125:100;}
    public boolean available(){return this==LOGISTICS||this==OPTIMIZATION_1||this==OPTIMIZATION_2||this==OPTIMIZATION_3||this==BUILD||this==APPEARANCE||this==BUILD_LINE||this==BUILD_PLANE||this==BUILD_CUBOID||this==BUILD_CIRCLE||this==BUILD_HOLLOW||this==BUILD_CYLINDER||this==BUILD_SPHERE||this==BUNDLED_CONDUITS||this==NANOTUBES||this==REQUESTS||this==FILE_MANAGEMENT||this==POWER_CABLES||this==DATA_CABLES||this==LIQUID_PIPES||this==FLUID_PUMP||tabletTier()>0;}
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
        if(s.placement())return switch(s){
            case LINE->BUILD_LINE;case PLANE->BUILD_PLANE;case SOLID,HOLLOW->BUILD_CUBOID;
            case CIRCLE->BUILD_CIRCLE;case CYLINDER->BUILD_CYLINDER;case SPHERE->BUILD_SPHERE;
            default->inventory?PLACEMENT:BUILD;
        };
        if(s.mining())return MINING;
        if(s.blueprint())return BLUEPRINTS;
        if(s==BuildShape.MIMIC||s==BuildShape.UNMIMIC)return APPEARANCE;
        if(s==BuildShape.ROTATE)return STATE;
        if(s==BuildShape.SELECT||s==BuildShape.AREA||s==BuildShape.DELETE)return BUILD;
        if(s==BuildShape.RECLAIM)return BUILD;
        if(s==BuildShape.MOVEMENT)return MOVEMENT;
        return BUILD;
    }
    /** Research prerequisites govern discovery; installed files govern actual operations.
     *  The Build app is always needed alongside an advanced geometry program. */
    public static long toolMask(BuildShape shape,boolean inventory,boolean hollow){
        long mask=forTool(shape,inventory).bit();
        if(shape.placement()){
            mask|=BUILD.bit();
            if(inventory)mask|=PLACEMENT.bit();
            if(shape==BuildShape.HOLLOW||hollow&&shape.hollowable())mask|=BUILD_HOLLOW.bit();
        }
        if(shape==BuildShape.MIMIC||shape==BuildShape.UNMIMIC)mask|=BUILD.bit();
        return mask;
    }
    public static boolean canUse(long programs,BuildShape shape,boolean inventory,boolean hollow){
        long need=toolMask(shape,inventory,hollow);return (programs&need)==need;
    }
}


