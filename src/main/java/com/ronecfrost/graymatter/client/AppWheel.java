package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Fast, direct mode selection. Right-clicking a sector opens its full configuration. */
final class AppWheel extends TabletScreen {
    private enum App {
        BUILD("Build","NANOMATERIAL"),PLACE("Place","INVENTORY PLACEMENT"),MINE("Mine","MINING"),
        SELECT("Select","SELECTION"),AREAS("Areas","SAVED AREAS"),PLANS("Plans","BLUEPRINTS"),
        GATHER("Gather","COLLECTION"),LINK("Link","CORE NETWORKS"),MOVE("Move","MOVEMENT");
        final String label,description;
        App(String label,String description){this.label=label;this.description=description;}
    }
    private static final App[] APPS=App.values();
    private record Span(int x1,int x2,int y,int sector,int style){}
    private final List<Span> spans=new ArrayList<>();
    private int x,y,w,h,cx,cy,r,keyboard=-1,lastMouseX=Integer.MIN_VALUE,lastMouseY=Integer.MIN_VALUE;
    AppWheel(){super(Component.literal("Gray Matter | Quick apps"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        w=Math.min(370,width-10);h=Math.min(250,height-10);x=(width-w)/2;y=(height-h)/2;
        cx=x+w/2;cy=y+32+(h-67)/2;r=Math.max(30,Math.min(91,Math.min(w/2-12,(h-66)/2)));
        keyboard=active().ordinal();spans.clear();
        for(int yy=-r;yy<=r;yy++){
            int previous=-1,start=-r,style=0;
            for(int xx=-r;xx<=r+1;xx++){
                double d=Math.hypot(xx,yy);int s=-1,nextStyle=0;
                if(xx<=r&&d<=r&&d>=r*.34){
                    double a=angle(xx,yy),f=a/(2*Math.PI)*APPS.length;
                    double within=f-Math.floor(f);
                    if(within>.025&&within<.975){
                        s=(int)f;nextStyle=d>=r-1.5||d<=r*.34+1.5?1:0;
                    }
                }else if(xx<=r&&d<r*.34){s=APPS.length;nextStyle=d>=r*.34-1.5?1:0;}
                if(s!=previous||nextStyle!=style){if(previous>=0)spans.add(new Span(start,xx,yy,previous,style));start=xx;previous=s;style=nextStyle;}
            }
        }
        addRenderableWidget(TechUi.button(Component.literal("Apps"),b->openAll()).bounds(x+9,y+8,45,18).build());
        addRenderableWidget(TechUi.button(Component.literal("Close"),b->onClose()).bounds(x+w-54,y+8,45,18).build());
        if(h>=150)addRenderableWidget(TechUi.button(Component.literal("Configure"),b->configure(APPS[Math.max(0,keyboard)])).bounds(cx-37,y+h-25,74,18).build());
    }
    private static double angle(double x,double y){double a=Math.atan2(y,x)+Math.PI/2+Math.PI/APPS.length;return (a%(2*Math.PI)+2*Math.PI)%(2*Math.PI);}
    private int hover(double mx,double my){
        double d=Math.hypot(mx-cx,my-cy);return d>=r*.34&&d<=r?(int)(angle(mx-cx,my-cy)/(2*Math.PI)*APPS.length):-1;
    }
    private static App active(){
        if(ControllerClient.inventoryPlacement())return App.PLACE;
        BuildShape s=ControllerClient.tool;
        if(s.mining())return App.MINE;
        if(s==BuildShape.SELECT)return App.SELECT;
        if(s==BuildShape.AREA)return App.AREAS;
        if(s.blueprint())return App.PLANS;
        return App.BUILD;
    }
    private void openAll(){ToolWheel.home();minecraft.setScreen(new PhoneScreen());}
    private boolean unlocked(App app){return switch(app){
        case BUILD,SELECT,AREAS->ControllerClient.unlocked(ResearchProject.BUILD);
        case PLACE->ControllerClient.unlocked(ResearchProject.PLACEMENT);
        case MINE->ControllerClient.unlocked(ResearchProject.MINING);
        case PLANS->ControllerClient.unlocked(ResearchProject.BLUEPRINTS);
        case GATHER->ControllerClient.unlocked(ResearchProject.GATHER);
        case MOVE->ControllerClient.unlocked(ResearchProject.MOVEMENT);
        case LINK->true;
    };}
    private void choose(App app){
        if(!unlocked(app)){ControllerClient.notifyPlayer("Research this app first");return;}
        switch(app){
            case BUILD->{ControllerClient.selectTool(ControllerClient.placement);onClose();}
            case PLACE->{if(InventoryPlacement.count(minecraft.player,ControllerClient.inventoryItem)>0){ControllerClient.selectInventoryTool(ControllerClient.inventoryShape);onClose();}else minecraft.setScreen(new InventoryPalette());}
            case MINE->{ControllerClient.selectTool(ControllerClient.miningShape);onClose();}
            case SELECT->{ControllerClient.selectTool(BuildShape.SELECT);onClose();}
            case AREAS,PLANS,GATHER,LINK,MOVE->configure(app);
        }
    }
    private void configure(App app){
        if(!unlocked(app)){ControllerClient.notifyPlayer("Research this app first");return;}
        switch(app){
            case LINK->minecraft.setScreen(new NetworkScreen());
            case BUILD->minecraft.setScreen(new ToolWheel(ToolWheel.Page.BUILD));
            case PLACE->minecraft.setScreen(new ToolWheel(ToolWheel.Page.PLACEMENT));
            case MINE->minecraft.setScreen(new ToolWheel(ToolWheel.Page.MINING));
            case SELECT->minecraft.setScreen(new ToolWheel(ToolWheel.Page.ACTIONS));
            case AREAS->minecraft.setScreen(new ToolWheel(ToolWheel.Page.AREAS));
            case PLANS->minecraft.setScreen(new ToolWheel(ToolWheel.Page.BLUEPRINTS));
            case GATHER->minecraft.setScreen(new ToolWheel(ToolWheel.Page.GATHER));
            case MOVE->minecraft.setScreen(new ToolWheel(ToolWheel.Page.MOVEMENT));
        }
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"GRAY MATTER",cx,y+13,TechUi.ACCENT);
        int over=hover(mx,my);
        if(mx!=lastMouseX||my!=lastMouseY){if(over>=0)keyboard=over;lastMouseX=mx;lastMouseY=my;}
        int current=active().ordinal(),selected=keyboard;
        for(Span s:spans){
            int color=s.sector==APPS.length?(s.style==1?TechUi.EDGE:0xff0b141c):
                s.style==1?(s.sector==selected||s.sector==current?TechUi.ACCENT:TechUi.EDGE):
                s.sector==selected?0xff28555f:s.sector==current?0xff1e3d49:TechUi.PANEL;
            g.fill(cx+s.x1,cy+s.y,cx+s.x2,cy+s.y+1,color);
        }
        for(int i=0;i<APPS.length;i++){
            double a=i*2*Math.PI/APPS.length-Math.PI/2;
            int px=cx+(int)Math.round(Math.cos(a)*r*.69),py=cy+(int)Math.round(Math.sin(a)*r*.69);
            if(r>=64){
                // Compact original pixel glyphs for each mode.
                glyph(g,px-5,py-11,i,i==selected||i==current?TechUi.ACCENT:TechUi.MUTED);
                g.drawCenteredString(font,APPS[i].label,px,py+2,!unlocked(APPS[i])?0xff53636a:i==selected?TechUi.TEXT:TechUi.MUTED);
            }else g.drawCenteredString(font,APPS[i].label,px,py-4,TechUi.TEXT);
        }
        g.drawCenteredString(font,APPS[selected].label.toUpperCase(Locale.ROOT),cx,cy-9,TechUi.ACCENT);
        var stack=ControllerClient.held(minecraft);
        String energy=stack.isEmpty()?"Tablet":((ControllerItem)stack.getItem()).unlocksAllPrograms()?"CREATIVE":ControllerItem.energy(stack)+" FE";
        g.drawCenteredString(font,font.plainSubstrByWidth(energy,Math.max(18,(int)(r*.58))),cx,cy+3,TechUi.MUTED);
        if(h>=150){
            g.drawString(font,font.plainSubstrByWidth("Select: L-click",Math.max(10,cx-x-44)),x+9,y+h-19,TechUi.MUTED,false);
            String right="R-click: options";
            if(font.width(right)<=w/2-45)g.drawString(font,right,x+w-9-font.width(right),y+h-19,TechUi.MUTED,false);
        }
        super.render(g,mx,my,partial);
    }
    private static void glyph(GuiGraphics g,int x,int y,int icon,int c){
        // Pixel symbols stay sharp at any Minecraft GUI scale.
        switch(icon){
            case 0->{g.fill(x+1,y+1,x+9,y+2,c);g.fill(x+1,y+8,x+9,y+9,c);g.fill(x+1,y+2,x+2,y+8,c);g.fill(x+8,y+2,x+9,y+8,c);g.fill(x+4,y+2,x+5,y+8,c);}
            case 1->{g.fill(x+1,y+5,x+9,y+9,c);g.fill(x+4,y,x+6,y+6,c);g.fill(x+2,y+2,x+8,y+4,c);}
            case 2->{g.fill(x+1,y+1,x+9,y+3,c);g.fill(x+4,y+3,x+6,y+9,c);g.fill(x+2,y+7,x+4,y+9,c);}
            case 3->{g.fill(x,y+1,x+4,y+2,c);g.fill(x,y+1,x+1,y+5,c);g.fill(x+6,y+1,x+10,y+2,c);g.fill(x+9,y+1,x+10,y+5,c);g.fill(x,y+8,x+4,y+9,c);g.fill(x,y+5,x+1,y+9,c);g.fill(x+6,y+8,x+10,y+9,c);g.fill(x+9,y+5,x+10,y+9,c);}
            case 4->{g.fill(x,y+1,x+5,y+5,c);g.fill(x+5,y+5,x+10,y+9,c);}
            case 5->{g.fill(x+1,y,x+9,y+1,c);g.fill(x+1,y,x+2,y+10,c);g.fill(x+8,y,x+9,y+10,c);g.fill(x+1,y+9,x+9,y+10,c);g.fill(x+3,y+3,x+7,y+4,c);g.fill(x+3,y+6,x+7,y+7,c);}
            case 6->{g.fill(x+1,y+7,x+9,y+9,c);g.fill(x+4,y,x+6,y+6,c);g.fill(x+2,y+4,x+8,y+5,c);}
            case 7->{g.fill(x+1,y+1,x+4,y+4,c);g.fill(x+6,y+6,x+9,y+9,c);g.fill(x+3,y+3,x+7,y+7,c);}
            default->{g.fill(x+2,y+4,x+8,y+6,c);g.fill(x,y+1,x+2,y+4,c);g.fill(x+8,y+1,x+10,y+4,c);g.fill(x,y+6,x+2,y+9,c);g.fill(x+8,y+6,x+10,y+9,c);}
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        int i=hover(mx,my);
        if(i>=0&&(button==0||button==1)){if(button==1)configure(APPS[i]);else choose(APPS[i]);return true;}
        if(button==0&&Math.hypot(mx-cx,my-cy)<r*.34){openAll();return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){if(dy==0)return false;keyboard=Math.floorMod(keyboard+(dy>0?-1:1),APPS.length);return true;}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(ControllerClient.MENU.matches(key,scan)){onClose();return true;}
        if(key==GLFW.GLFW_KEY_ENTER||key==GLFW.GLFW_KEY_KP_ENTER){choose(APPS[keyboard]);return true;}
        if(key==GLFW.GLFW_KEY_LEFT||key==GLFW.GLFW_KEY_UP){keyboard=Math.floorMod(keyboard-1,APPS.length);return true;}
        if(key==GLFW.GLFW_KEY_RIGHT||key==GLFW.GLFW_KEY_DOWN){keyboard=(keyboard+1)%APPS.length;return true;}
        return super.keyPressed(key,scan,modifiers);
    }
}


