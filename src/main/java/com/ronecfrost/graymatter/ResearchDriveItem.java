package com.ronecfrost.graymatter;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;

/** The actual memory module is the persistent drive. Ejecting or moving it moves all program files. */
public final class ResearchDriveItem extends Item {
    private final boolean unlimited;
    public ResearchDriveItem(boolean unlimited){super(new Properties().stacksTo(1));this.unlimited=unlimited;}
    private static CompoundTag data(ItemStack stack){return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();}
    private static void write(ItemStack stack,CompoundTag t){stack.set(DataComponents.CUSTOM_DATA,CustomData.of(t));}
    public static boolean isDrive(ItemStack stack){return stack.getItem() instanceof ResearchDriveItem;}
    public static boolean unlimited(ItemStack stack){return stack.getItem() instanceof ResearchDriveItem d&&d.unlimited;}
    public static int capacity(ItemStack stack){return isDrive(stack)&&!unlimited(stack)?MemorySize.TIER1:0;}
    static String id(ItemStack stack){var t=data(stack);return t.hasUUID("DriveId")?t.getUUID("DriveId").toString():"";}
    public static String name(ItemStack stack){return data(stack).getString("DriveName");}
    static void identify(ItemStack stack,String name,boolean newId){var t=data(stack);if(newId||!t.hasUUID("DriveId"))t.putUUID("DriveId",UUID.randomUUID());if(t.getString("DriveName").isBlank())t.putString("DriveName",name);write(stack,t);}
    static void rename(ItemStack stack,String name){var t=data(stack);t.putString("DriveName",name);write(stack,t);}
    static CompoundTag files(ItemStack stack){return data(stack).getCompound("DriveFiles");}
    static void files(ItemStack stack,CompoundTag files){var t=data(stack);t.put("DriveFiles",files);write(stack,t);}
    static long corruptMask(CompoundTag files){long n=0;for(var p:ResearchProject.values())if(p.available()&&files.getCompound(p.name()).getBoolean("Corrupted"))n|=p.bit();return n;}
    static boolean corrupt(ItemStack stack,ResearchProject project,long tick){
        if(!isDrive(stack)||unlimited(stack))return false;
        var root=data(stack);var files=root.getCompound("DriveFiles");
        if(!files.contains(project.name(),net.minecraft.nbt.Tag.TAG_COMPOUND))return false;
        var file=files.getCompound(project.name());if(file.getBoolean("Corrupted"))return false;
        file.putBoolean("Corrupted",true);file.putBoolean("Done",false);file.putBoolean("Running",false);
        file.putLong("CorruptionTick",tick);files.put(project.name(),file);root.put("DriveFiles",files);
        root.putInt("CorruptionCount",(int)Math.min(Integer.MAX_VALUE,(long)root.getInt("CorruptionCount")+1));
        root.putString("LastCorruptedFile",project.name());root.putLong("LastCorruptionTick",tick);write(stack,root);return true;
    }
    static long mask(CompoundTag files){long bits=0;for(var project:ResearchProject.values())if(project.available()&&files.contains(project.name(),net.minecraft.nbt.Tag.TAG_COMPOUND))bits|=project.bit();return bits;}
    static int used(CompoundTag files){return ResearchProject.memory(mask(files));}
    public static int used(ItemStack stack){return used(files(stack));}
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag){
        lines.add(Component.literal("Storage capacity: "+(unlimited?"Unlimited":MemorySize.format(capacity(stack)))));
        lines.add(Component.literal("Drive: "+(name(stack).isBlank()?"Unassigned":name(stack))+" | "+MemorySize.format(used(stack))+" used"));
        var files=files(stack);var health=data(stack);
        long corrupted=corruptMask(files);
        if(corrupted!=0)lines.add(Component.literal("WARNING: "+Long.bitCount(corrupted)+" corrupted file(s)").withStyle(net.minecraft.ChatFormatting.RED));
        if(health.getInt("CorruptionCount")>0){
            String last=health.getString("LastCorruptedFile");
            try{last=ResearchProject.valueOf(last).label;}catch(IllegalArgumentException ignored){}
            lines.add(Component.literal("Thermal corruption history: "+health.getInt("CorruptionCount")+" | Last: "+last).withStyle(net.minecraft.ChatFormatting.GOLD));
        }
        for(var p:ResearchProject.values())if(p.available()&&files.contains(p.name())){
            var file=files.getCompound(p.name());lines.add(Component.literal(p.label+" | "+(file.getBoolean("Corrupted")?"CORRUPTED":file.getBoolean("Done")?"Complete":file.getInt("Progress")+"/"+p.cost+" RU")).withStyle(file.getBoolean("Corrupted")?net.minecraft.ChatFormatting.RED:net.minecraft.ChatFormatting.GRAY));
        }
    }
}

