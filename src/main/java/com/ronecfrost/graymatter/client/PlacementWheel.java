package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.BuildShape;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Placement-only radial menu. Hollow is an independent modifier, not another shape. */
final class PlacementWheel extends TabletScreen {
    private BuildShape[] shapes;
    private int x,y,w,h,cx,cy,r;
    private Button back,home,hollow,movement,destructive;
    private final boolean inventory;
    PlacementWheel(){this(false);}
    PlacementWheel(boolean inventory){super(Component.literal("Placement tools"));this.inventory=inventory;}
    @Override public boolean isPauseScreen(){return false;}
    private String hollowLabel(){return "Hollow: "+(ControllerClient.hollowEnabled()?"ON":"OFF");}
    private String destructiveLabel(){return ControllerClient.destructive?"Replace: ON":"Replace: OFF";}
    private String movementLabel(){return "Legs: "+(ControllerClient.movementEnabled?"ON":"OFF");}
    @Override protected void init(){
        shapes=ControllerClient.unlockedShapes(inventory);
        w=Math.min(356,width-12);h=Math.min(244,height-12);x=(width-w)/2;y=(height-h)/2;
        cx=x+w/2;cy=y+32+(h-65)/2;r=Math.max(12,Math.min(85,Math.min(w/2-12,(h-69)/2)));
        back=addRenderableWidget(TechUi.button(Component.literal("<"),b->minecraft.setScreen(new ToolWheel(inventory?ToolWheel.Page.PLACEMENT:ToolWheel.Page.BUILD))).bounds(x+9,y+8,20,18).build());
        home=addRenderableWidget(TechUi.button(Component.literal("Home"),b->{ToolWheel.home();minecraft.setScreen(new PhoneScreen());}).bounds(x+33,y+8,38,18).build());
        movement=addRenderableWidget(TechUi.button(Component.literal(movementLabel()),b->{ControllerClient.toggleMovement();b.setMessage(Component.literal(movementLabel()));}).bounds(x+w-73,y+8,64,18).build());
        int buttonWidth=Math.min(144,(w-28)/2);
        hollow=addRenderableWidget(TechUi.button(Component.literal(hollowLabel()),b->{ControllerClient.hollow=!ControllerClient.hollow;b.setMessage(Component.literal(hollowLabel()));}).bounds(inventory?cx-57:cx-buttonWidth-3,y+h-26,inventory?114:buttonWidth,19).build());
        hollow.visible=hollow.active=ControllerClient.unlocked(com.ronecfrost.graymatter.ResearchProject.BUILD_HOLLOW);
        if(!inventory)destructive=addRenderableWidget(TechUi.button(Component.literal(destructiveLabel()),b->{ControllerClient.destructive=!ControllerClient.destructive;b.setMessage(Component.literal(destructiveLabel()));}).bounds(cx+3,y+h-26,buttonWidth,19).build());
        if(destructive!=null)destructive.visible=destructive.active=ControllerClient.unlocked(com.ronecfrost.graymatter.ResearchProject.DESTRUCTIVE);
    }
    private int sector(double xx,double yy){
        double a=Math.atan2(yy-cy,xx-cx)+Math.PI/2+Math.PI/shapes.length;
        return (int)Math.floor(((a%(2*Math.PI)+2*Math.PI)%(2*Math.PI))*shapes.length/(2*Math.PI));
    }
    private int hover(double xx,double yy){
        double d=Math.hypot(xx-cx,yy-cy);return shapes.length>0&&d>=r*.33&&d<=r?sector(xx,yy):-1;
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"PLACEMENT",x+w/2,y+13,TechUi.ACCENT);
        int hover=hover(mx,my);
        for(int yy=-r;yy<=r;yy++){
            int last=0,start=-r;
            for(int xx=-r;xx<=r+1;xx++){
                double d=Math.hypot(xx,yy);int color=0;
                if(shapes.length>0&&xx<=r&&d<=r&&d>=r*.33){
                    int s=sector(cx+xx,cy+yy);
                    double a=Math.atan2(yy,xx)+Math.PI/2+Math.PI/shapes.length;
                    double f=((a/(2*Math.PI)*shapes.length)%1+1)%1;
                    color=d>r-2||d<r*.33+2||f<.02||f>.98?0xff78b7c0:s==hover?0xff497f8b:shapes[s]==(inventory?ControllerClient.inventoryShape:ControllerClient.placement)?0xff365b65:TechUi.PANEL;
                }
                if(color!=last){if(last!=0)g.fill(cx+start,cy+yy,cx+xx,cy+yy+1,last);start=xx;last=color;}
            }
        }
        for(int i=0;i<shapes.length;i++){
            double a=i*2*Math.PI/shapes.length-Math.PI/2;
            g.drawCenteredString(font,shapes[i].label,cx+(int)(Math.cos(a)*r*.70),cy+(int)(Math.sin(a)*r*.70)-4,TechUi.TEXT);
        }
        g.drawCenteredString(font,shapes.length==0?"LOCKED":ControllerClient.hollowEnabled()?"HOLLOW":"SOLID",cx,cy-4,TechUi.ACCENT);
        back.render(g,mx,my,partial);home.render(g,mx,my,partial);movement.render(g,mx,my,partial);hollow.render(g,mx,my,partial);if(destructive!=null)destructive.render(g,mx,my,partial);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        int i=hover(mx,my);
        if(button==0&&i>=0){if(inventory)ControllerClient.selectInventoryTool(shapes[i]);else ControllerClient.selectTool(shapes[i]);minecraft.setScreen(null);return true;}
        return false;
    }
}



