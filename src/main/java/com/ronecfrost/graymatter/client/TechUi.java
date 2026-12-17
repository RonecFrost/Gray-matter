package com.ronecfrost.graymatter.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** Shared compact, pixel-aligned Gray Matter interface primitives. */
final class TechUi {
    static final int BACK=0xff101a23, PANEL=0xff172630, SLOT=0xff0b131b,
        EDGE=0xff35515f, ACCENT=0xff68d9df, TEXT=0xffdfeef3, MUTED=0xff9bb3c1,
        AMBER=0xfff1b55d, GREEN=0xff6acb91, BLUE=0xff78b7f4, RED=0xffed777a;
    private TechUi(){}
    static void panel(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x-2,y-2,x+w+2,y+h+2,0xe8070d13);
        g.fill(x,y,x+w,y+h,BACK);
        g.fill(x+1,y+1,x+w-1,y+2,EDGE);
        g.fill(x+1,y+h-2,x+w-1,y+h-1,EDGE);
        g.fill(x+1,y+1,x+2,y+h-1,EDGE);
        g.fill(x+w-2,y+1,x+w-1,y+h-1,EDGE);
        g.fill(x+2,y+2,x+w-2,y+29,PANEL);
        g.fill(x+7,y+29,x+w-7,y+30,EDGE);
        int c=8;
        for(int i=0;i<2;i++){
            int xx=i==0?x:x+w-c;
            g.fill(xx,y,xx+c,y+1,ACCENT);
            g.fill(xx,y+h-1,xx+c,y+h,ACCENT);
        }
        g.fill(x,y,x+1,y+5,ACCENT);g.fill(x+w-1,y,x+w,y+5,ACCENT);
        g.fill(x,y+h-5,x+1,y+h,ACCENT);g.fill(x+w-1,y+h-5,x+w,y+h,ACCENT);
    }
    static void window(GuiGraphics g,int screenW,int screenH,int x,int y,int w,int h){
        g.fill(0,0,screenW,screenH,0x84070c13);panel(g,x,y,w,h);
    }
    static void slot(GuiGraphics g,int x,int y,int w,int h,boolean selected){
        g.fill(x,y,x+w,y+h,selected?ACCENT:EDGE);
        g.fill(x+1,y+1,x+w-1,y+h-1,SLOT);
        g.fill(x+2,y+2,x+w-2,y+3,selected?0xff4b999f:0xff1b3443);
    }
    static void meter(GuiGraphics g,int x,int y,int w,int h,long amount,long max,int color,boolean vertical){
        slot(g,x,y,w,h,false);
        int iw=w-4,ih=h-4;if(iw<=0||ih<=0)return;
        double fraction=max<=0?0:Math.clamp(amount/(double)max,0,1);
        int fill=(int)Math.round((vertical?ih:iw)*fraction);
        if(fill>0){
            if(vertical)g.fill(x+2,y+h-2-fill,x+w-2,y+h-2,color);
            else g.fill(x+2,y+2,x+2+fill,y+h-2,color);
        }
        int count=vertical?ih:iw;
        for(int i=6;i<count;i+=6){
            if(vertical)g.fill(x+2,y+h-2-i,x+w-2,y+h-1-i,0x800a1520);
            else g.fill(x+2+i,y+2,x+3+i,y+h-2,0x800a1520);
        }
    }
    static void strip(GuiGraphics g,int x,int y,int w,int h,boolean selected){
        g.fill(x,y,x+w,y+h,selected?0xff23505b:PANEL);
        g.fill(x,y,x+1,y+h,selected?ACCENT:EDGE);
    }
    static Builder button(Component message,Button.OnPress action){return new Builder(message,action);}
    static final class Builder {
        private final Component message;private final Button.OnPress action;
        private int x,y,w=100,h=20;
        Builder(Component message,Button.OnPress action){this.message=message;this.action=action;}
        Builder bounds(int x,int y,int w,int h){this.x=x;this.y=y;this.w=w;this.h=h;return this;}
        Button build(){return new CircuitButton(x,y,w,h,message,action);}
    }
    static abstract class Slider extends AbstractSliderButton {
        Slider(int x,int y,int w,int h,Component label,double value){super(x,y,w,h,label,value);}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            var font=Minecraft.getInstance().font;
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean focus=active&&isHoveredOrFocused();
            g.fill(x,y,x+w,y+h,focus?ACCENT:EDGE);
            g.fill(x+1,y+1,x+w-1,y+h-1,PANEL);
            meter(g,x+3,y+h-6,w-6,5,(int)Math.round(value*100),100,ACCENT,false);
            int knob=x+3+(int)Math.round((w-10)*value);
            g.fill(knob,y+h-7,knob+4,y+h-2,focus?TEXT:ACCENT);
            g.drawCenteredString(font,font.plainSubstrByWidth(getMessage().getString(),w-8),x+w/2,y+3,active?TEXT:MUTED);
        }
    }
    private static final class CircuitButton extends Button{
        CircuitButton(int x,int y,int w,int h,Component label,OnPress action){super(x,y,w,h,label,action,supplier->supplier.get());}
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float partial){
            var font=Minecraft.getInstance().font;
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean focus=active&&isHoveredOrFocused();
            g.fill(x,y,x+w,y+h,active?(focus?ACCENT:EDGE):0xff293942);
            g.fill(x+1,y+1,x+w-1,y+h-1,active?(focus?0xff28515c:PANEL):0xff172128);
            if(active)g.fill(x+2,y+2,x+4,y+h-2,focus?ACCENT:0xff40606d);
            String label=font.plainSubstrByWidth(getMessage().getString(),Math.max(0,w-10));
            g.drawCenteredString(font,label,x+w/2,y+(h-8)/2,active?TEXT:0xff70848d);
        }
    }
}
