package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.BuildShape;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/** Mouse-selected radial sectors, drawn without external assets. */
public final class ToolWheel extends Screen {
    private static final BuildShape[] TOOLS=BuildShape.values();
    public ToolWheel(){super(Component.literal("Nanite Controller"));}
    @Override public boolean isPauseScreen(){return false;}
    private int radius(){return Math.max(40,Math.min(114,Math.min(width/2-6,height/2-42)));}
    @Override protected void init(){
        int w=Math.min(220,width-12);
        addRenderableWidget(new AbstractSliderButton((width-w)/2,height-23,w,20,Component.empty(),ControllerClient.speed/100.0){
            {updateMessage();}
            @Override protected void updateMessage(){setMessage(Component.literal("Assembly speed: "+Math.round(value*100)+"%"));}
            @Override protected void applyValue(){ControllerClient.speed=(int)Math.round(value*100);}
        });
    }
    private int sector(double x,double y){
        double a=Math.atan2(y-height/2.,x-width/2.)+Math.PI/2+Math.PI/TOOLS.length;
        return (int)Math.floor(((a%(2*Math.PI)+2*Math.PI)%(2*Math.PI))*TOOLS.length/(2*Math.PI));
    }
    private int hover(double x,double y){
        double d=Math.hypot(x-width/2.,y-height/2.);
        return d>=radius()*.32&&d<=radius()?sector(x,y):-1;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        int cx=width/2,cy=height/2,r=radius(),h=hover(mouseX,mouseY);
        g.fill(0,0,width,height,0x700a1015);
        // Compress contiguous pixels into horizontal runs; no custom shader.
        for(int y=-r;y<=r;y++){
            int last=0,start=-r;
            for(int x=-r;x<=r+1;x++){
                double d=Math.hypot(x,y);int color=0;
                if(x<=r&&d<=r&&d>=r*.32){
                    int s=sector(cx+x,cy+y);
                    double theta=Math.atan2(y,x)+Math.PI/2+Math.PI/TOOLS.length;
                    double fraction=((theta/(2*Math.PI)*TOOLS.length)%1+1)%1;
                    color=d>r-2||d<r*.32+2||fraction<.025||fraction>.975?0xff78c7cf:
                        s==h?0xee3f8995:TOOLS[s]==ControllerClient.tool?0xdd365960:0xdd23323c;
                }
                if(color!=last){if(last!=0)g.fill(cx+start,cy+y,cx+x,cy+y+1,last);start=x;last=color;}
            }
        }
        for(int i=0;i<TOOLS.length;i++){
            double a=i*2*Math.PI/TOOLS.length-Math.PI/2;
            int x=cx+(int)(Math.cos(a)*r*.71),y=cy+(int)(Math.sin(a)*r*.71);
            String label=TOOLS[i]==BuildShape.DELETE?"Delete":TOOLS[i].label;
            g.drawCenteredString(font,label,x,y-4,i==h?0xffffff:0xb9e3e6);
        }
        g.drawCenteredString(font,"NANITES",cx,cy-4,0x9be5e9);
        g.drawCenteredString(font,h<0?"Choose a tool":TOOLS[h].label,cx,Math.max(5,cy-r-15),0xffffff);
        g.drawCenteredString(font,"Click to select  |  Esc to close",cx,Math.min(height-34,cy+r+7),0xc4d4db);
        super.render(g,mouseX,mouseY,partial);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        int i=hover(x,y);
        if(button==0&&i>=0&&y<height-25){
            minecraft.setScreen(null);ControllerClient.selectTool(TOOLS[i]);return true;
        }
        return super.mouseClicked(x,y,button);
    }
}
