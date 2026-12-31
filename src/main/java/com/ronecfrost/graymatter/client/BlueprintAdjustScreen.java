package com.ronecfrost.graymatter.client;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class BlueprintAdjustScreen extends TabletScreen{
    private final ToolWheel.Page parent;
    private final List<Button> widgets=new ArrayList<>();
    private int x,y,w,h,blocked;
    private Button fabricate,cancel,mode;
    BlueprintAdjustScreen(ToolWheel.Page parent){super(Component.literal("Adjust blueprint"));this.parent=parent;}
    @Override public boolean isPauseScreen(){return false;}
    private Button button(String label,int x,int y,int w,int h,Runnable run){
        Button b=addRenderableWidget(TechUi.button(Component.literal(label),v->run.run()).bounds(x,y,w,h).build());widgets.add(b);return b;
    }
    private void nudge(int x,int y,int z){BlueprintLibrary.nudge(x,y,z);blocked=BlueprintLibrary.obstructed();}
    private void rotate(int d){BlueprintLibrary.rotateStaged(d);blocked=BlueprintLibrary.obstructed();}
    @Override protected void init(){
        widgets.clear();w=Math.min(350,width-12);h=Math.min(246,height-12);x=(width-w)/2;y=(height-h)/2;
        int left=x+12,right=x+w-12,bw=(w-30)/2,mid=x+w/2;
        button("<",x+9,y+8,20,18,()->minecraft.setScreen(new ToolWheel(parent)));
        button("Home",x+33,y+8,38,18,()->{ToolWheel.home();minecraft.setScreen(new ToolWheel());});
        button("Legs: "+(ControllerClient.movementEnabled?"ON":"OFF"),x+w-73,y+8,64,18,()->{ControllerClient.toggleMovement();rebuildWidgets();});
        int nudgeY=y+76,nb=(w-36)/3;
        button("X -",left,nudgeY,nb,20,()->nudge(-1,0,0));button("X +",left,nudgeY+23,nb,20,()->nudge(1,0,0));
        button("Y -",left+nb+6,nudgeY,nb,20,()->nudge(0,-1,0));button("Y +",left+nb+6,nudgeY+23,nb,20,()->nudge(0,1,0));
        button("Z -",left+2*(nb+6),nudgeY,nb,20,()->nudge(0,0,-1));button("Z +",left+2*(nb+6),nudgeY+23,nb,20,()->nudge(0,0,1));
        button("Rotate -90",left,y+124,bw,20,()->rotate(-1));button("Rotate +90",right-bw,y+124,bw,20,()->rotate(1));
        button("Reposition",left,y+149,bw,20,()->{BlueprintLibrary.startReposition();minecraft.setScreen(null);});
        mode=button(BlueprintLibrary.modeLabel(),right-bw,y+149,bw,20,()->{if(!BlueprintLibrary.busy()){BlueprintLibrary.constructionMode=(BlueprintLibrary.constructionMode+1)%3;mode.setMessage(Component.literal(BlueprintLibrary.modeLabel()));}});
        cancel=button("Cancel hologram",left,y+h-30,bw,22,()->{BlueprintLibrary.cancel();minecraft.setScreen(null);});
        fabricate=button("Fabricate",right-bw,y+h-30,bw,22,()->{
            if(BlueprintLibrary.constructionMode==0){if(BlueprintLibrary.fabricate())minecraft.setScreen(null);return;}
            int chosen=BlueprintLibrary.constructionMode;
            minecraft.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(ok->{
                minecraft.setScreen(this);
                if(ok&&BlueprintLibrary.constructionMode==chosen&&BlueprintLibrary.fabricate())minecraft.setScreen(null);
            },Component.literal(chosen==2?"Excavate entire schematic footprint?":"Mine conflicting blocks?"),
                Component.literal(chosen==2?"Breaks terrain inside the bounds, including schematic air. Protected blocks stay. This cannot be undone.":"Breaks occupied print positions and returns their drops. Protected blocks stay. This cannot be undone.")));
        });
        blocked=BlueprintLibrary.obstructed();
    }
    @Override public void tick(){
        if(BlueprintLibrary.staged==null){minecraft.setScreen(null);return;}
        boolean busy=BlueprintLibrary.busy();
        cancel.active=!busy;fabricate.active=!busy;mode.active=!busy;
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"BLUEPRINT",x+w/2,y+13,TechUi.ACCENT);
        var p=BlueprintLibrary.staged;
        if(p!=null){
            var s=p.plan().size();
            g.drawCenteredString(font,font.plainSubstrByWidth(p.source().name(),w-24),x+w/2,y+32,TechUi.TEXT);
            g.drawCenteredString(font,s.getX()+" x "+s.getY()+" x "+s.getZ()+" | "+p.turns()*90+"° | "+p.plan().blocks().size()+" blocks",x+w/2,y+44,TechUi.ACCENT);
            g.drawCenteredString(font,"Origin: "+p.origin().toShortString()+" | Nudge 1 block",x+w/2,y+57,TechUi.MUTED);
            String check=p.plan().blocks().size()>BlueprintLibrary.CHECK_LIMIT?"First "+BlueprintLibrary.CHECK_LIMIT+": "+blocked+" occupied / unloaded":blocked>0?blocked+" occupied / unloaded positions":"Preview only - no blocks changed";
            g.drawCenteredString(font,check,x+w/2,y+h-44,blocked>0?0xffa580:TechUi.ACCENT);
        }
        for(Button b:widgets)b.render(g,mx,my,partial);
    }
}



