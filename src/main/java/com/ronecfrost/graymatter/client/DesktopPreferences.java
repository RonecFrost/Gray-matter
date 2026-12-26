package com.ronecfrost.graymatter.client;

import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.fml.loading.FMLPaths;
import java.nio.file.*;
import java.util.Properties;

/** Client-side preferences only; neither research nor machine state is saved here. */
final class DesktopPreferences {
    private static final Properties values=new Properties();
    private static final Path path=FMLPaths.CONFIGDIR.get().resolve("graymatter-desktop.properties");
    static {try(var in=Files.newInputStream(path)){values.load(in);}catch(Exception ignored){}}
    static boolean crt(){return Boolean.parseBoolean(values.getProperty("crt","false"));}
    static void crt(boolean enabled){values.setProperty("crt",Boolean.toString(enabled));save();}
    static int slot(String group,String id,int fallback){
        try{return Integer.parseInt(values.getProperty(group+"."+id,Integer.toString(fallback)));}catch(NumberFormatException e){return fallback;}
    }
    static void setSlot(String group,String id,int position){values.setProperty(group+"."+id,Integer.toString(position));save();}
    private static void save(){try{Files.createDirectories(path.getParent());try(var out=Files.newOutputStream(path)){values.store(out,"Gray Matter desktop preferences");}}catch(Exception ignored){}}
    static void overlay(GuiGraphics g,int x,int y,int w,int h){
        if(!crt())return;for(int i=y+1;i<y+h-1;i+=3)g.fill(x+1,i,x+w-1,i+1,0x36000000);
        g.fill(x+1,y+1,x+w-1,y+h-1,0x0800b077);
    }
}
