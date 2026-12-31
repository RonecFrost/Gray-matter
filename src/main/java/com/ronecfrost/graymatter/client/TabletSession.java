package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.ControllerItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import java.util.*;

/** Client-only application state; intentionally not serialized to the world or tablet. */
public final class TabletSession {
    private static TabletScreen last,resuming;
    private static String network="",alert="";
    private static Object level;
    private static List<String> edits=List.of();
    private static long alertUntil;
    private static boolean unread;
    private TabletSession(){}
    static void reset(){last=resuming=null;network="";level=null;edits=List.of();alert="";alertUntil=0;unread=false;}
    static void remember(TabletScreen screen){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null)return;
        last=screen;level=mc.level;network=ControllerItem.linked(ControllerClient.held(mc));
        edits=screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).map(EditBox::getValue).toList();
    }
    static void reopen(Minecraft mc){
        if(last!=null&&level==mc.level&&network.equals(ControllerItem.linked(ControllerClient.held(mc)))){
            resuming=last;mc.setScreen(last);
        }else{ToolWheel.home();mc.setScreen(new PhoneScreen());}
        if(unread){alertUntil=System.currentTimeMillis()+10000;unread=false;}
    }
    static void initialized(net.minecraft.client.gui.screens.Screen screen){
        if(screen!=resuming)return;
        resuming=null;int i=0;
        for(var child:screen.children())if(child instanceof EditBox box&&i<edits.size()){String value=edits.get(i++);if(!box.getValue().equals(value))box.setValue(value);}
    }
    public static void alert(String message){
        Minecraft mc=Minecraft.getInstance();
        if(message.equals(alert)&&System.currentTimeMillis()<alertUntil)return;
        alert=message;alertUntil=System.currentTimeMillis()+10000;
        unread=!(mc.screen instanceof TabletScreen);
        if(mc.player!=null)mc.player.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.RED),true);
    }
    static void render(GuiGraphics g,TabletScreen screen){
        if(alert.isEmpty()||System.currentTimeMillis()>=alertUntil)return;
        Minecraft mc=Minecraft.getInstance();
        String msg=mc.font.plainSubstrByWidth(alert,Math.max(20,screen.width-20));
        int w=mc.font.width(msg)+12,x=(screen.width-w)/2,y=2;
        g.fill(x,y,x+w,y+13,0xEE35171C);
        g.fill(x,y,x+2,y+13,0xFFF46C75);
        g.drawString(mc.font,msg,x+6,y+3,0xFFFF9B9B,false);
    }
}
