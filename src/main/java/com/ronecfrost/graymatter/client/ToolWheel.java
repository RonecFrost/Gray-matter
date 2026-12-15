package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.BuildShape;
import java.util.Arrays;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Radial tool selection and independent movement toggle. Never render the vanilla blur after the wheel. */
public final class ToolWheel extends Screen {
    private static final BuildShape[] TOOLS=Arrays.stream(BuildShape.values()).filter(t->t!=BuildShape.MOVEMENT).toArray(BuildShape[]::new);
    private Button movement;
    private AbstractSliderButton speedSlider;
    public ToolWheel(){super(Component.literal("Nanite Controller"));}
    @Override public boolean isPauseScreen(){return false;}
    private boolean compact(){return width<365;}
    private int cx(){return compact()?width/2:(width-132)/2;}
    private int cy(){return compact()?height/2-12:height/2-4;}
    private int radius(){return Math.max(30,Math.min(110,Math.min(compact()?width/2-8:(width-150)/2-8,height/2-(compact()?51:38))));}
    private Component movementLabel(){return Component.literal("Movement: "+(ControllerClient.movementEnabled?"ON":"OFF"));}
    @Override protected void init(){
        int w=Math.min(220,width-12);
        speedSlider=addRenderableWidget(new AbstractSliderButton((width-w)/2,height-23,w,20,Component.empty(),ControllerClient.speed/100.0){
            {updateMessage();}
            @Override protected void updateMessage(){setMessage(Component.literal("Assembly speed: "+Math.round(value*100)+"%"));}
            @Override protected void applyValue(){ControllerClient.speed=(int)Math.round(value*100);}
        });
        int bx=compact()?(width-116)/2:Math.min(width-122,cx()+radius()+10);
        int by=compact()?height-48:cy()-10;
        movement=addRenderableWidget(Button.builder(movementLabel(),b->{
            ControllerClient.toggleMovement();b.setMessage(movementLabel());
        }).bounds(bx,by,116,20).build());
    }
    private int sector(double x,double y){
        double a=Math.atan2(y-cy(),x-cx())+Math.PI/2+Math.PI/TOOLS.length;
        return (int)Math.floor(((a%(2*Math.PI)+2*Math.PI)%(2*Math.PI))*TOOLS.length/(2*Math.PI));
    }
    private int hover(double x,double y){
        double d=Math.hypot(x-cx(),y-cy());
        return d>=radius()*.32&&d<=radius()?sector(x,y):-1;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        int cx=cx(),cy=cy(),r=radius(),h=hover(mouseX,mouseY);
        g.fill(0,0,width,height,0x700a1015);
        for(int y=-r;y<=r;y++){
            int last=0,start=-r;
            for(int x=-r;x<=r+1;x++){
                double d=Math.hypot(x,y);int color=0;
                if(x<=r&&d<=r&&d>=r*.32){
                    int s=sector(cx+x,cy+y);
                    double theta=Math.atan2(y,x)+Math.PI/2+Math.PI/TOOLS.length;
                    double fraction=((theta/(2*Math.PI)*TOOLS.length)%1+1)%1;
                    color=d>r-2||d<r*.32+2||fraction<.025||fraction>.975?0xff78c7cf:
                        s==h?0xff3f8995:TOOLS[s]==ControllerClient.tool?0xff365960:0xff23323c;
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
        g.drawCenteredString(font,h<0?"Choose a tool":TOOLS[h].label,cx,Math.max(3,cy-r-14),0xffffff);
        if(!compact())g.drawCenteredString(font,ControllerClient.MOVEMENT.getTranslatedKeyMessage().getString()+" to toggle",movement.getX()+58,movement.getY()+25,0xc4d4db);
        // Screen.render includes renderBackground in 1.21.1. Render only widgets, after our own dim layer.
        speedSlider.render(g,mouseX,mouseY,partial);
        movement.render(g,mouseX,mouseY,partial);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(super.mouseClicked(x,y,button))return true;
        int i=hover(x,y);
        if(button==0&&i>=0){minecraft.setScreen(null);ControllerClient.selectTool(TOOLS[i]);return true;}
        return false;
    }
}
