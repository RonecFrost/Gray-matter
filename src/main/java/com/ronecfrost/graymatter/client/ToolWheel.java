package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A tablet launcher. Each page owns its widgets; no late blur/background pass. */
public final class ToolWheel extends TabletScreen {
    enum Page{HOME,BUILD,ACTIONS,AREAS,MOVEMENT,MINING,BLUEPRINTS,GATHER,PLACEMENT}
    private final Page page;
    private static Page lastPage=Page.HOME;
    private static final ArrayDeque<Page> history=new ArrayDeque<>();
    static void resetPage(){lastPage=Page.HOME;history.clear();}
    static void home(){history.clear();lastPage=Page.HOME;}
    static Page backPage(){return history.isEmpty()?Page.HOME:history.removeLast();}
    private static void visit(Page p){if(lastPage!=p){history.addLast(lastPage);while(history.size()>16)history.removeFirst();lastPage=p;}}
    private static final BuildShape[] TOOLS={BuildShape.AREA,BuildShape.SELECT,BuildShape.RECLAIM,BuildShape.MIMIC,BuildShape.ROTATE};
    private final List<net.minecraft.client.gui.components.AbstractWidget> widgets=new ArrayList<>();
    private int x,y,w,h,listPage;
    private Button movementToggle,movementPageToggle;
    private String toggleLabel(){return "Legs: "+(ControllerClient.movementEnabled?"ON":"OFF");}
    private void toggle(){ControllerClient.toggleMovement();updateToggle();}
    private void updateToggle(){
        if(movementToggle!=null)movementToggle.setMessage(Component.literal(toggleLabel()));
        if(movementPageToggle!=null)movementPageToggle.setMessage(Component.literal(ControllerClient.movementEnabled?"Disable movement":"Enable movement"));
    }
    public ToolWheel(){this(lastPage);}
    ToolWheel(Page page){super(Component.literal("Nanite Tablet"));this.page=page;visit(page);}
    @Override public boolean isPauseScreen(){return false;}
    private void go(Page p){if(p==Page.HOME)minecraft.setScreen(new PhoneScreen());else minecraft.setScreen(new ToolWheel(p));}
    private Button button(String text,int bx,int by,int bw,int bh,Runnable action){
        Button b=addRenderableWidget(TechUi.button(Component.literal(text),v->action.run()).bounds(bx,by,bw,bh).build());widgets.add(b);return b;
    }
    @Override protected void init(){
        widgets.clear();movementToggle=null;movementPageToggle=null;w=Math.min(356,width-12);h=Math.min(244,height-12);x=(width-w)/2;y=(height-h)/2;
        int left=x+13,right=x+w-13,top=y+36,mid=x+w/2;
        button("<",left,y+8,20,18,()->{Page p=backPage();lastPage=p;go(p);}).active=page!=Page.HOME;
        button("Home",left+24,y+8,38,18,()->{home();go(Page.HOME);});
        movementToggle=button(toggleLabel(),right-88,y+8,64,18,this::toggle);movementToggle.active=ControllerClient.unlocked(ResearchProject.MOVEMENT);
        button("X",right-20,y+8,20,18,()->minecraft.setScreen(null));
        if(page==Page.HOME){
            int appW=(w-34)/2, appH=Math.max(15,Math.min(26,(h-82)/5-3));
            int step=appH+4, first=top+22;
            button("BUILD",left,first,appW,appH,()->go(Page.BUILD));
            button("PLACE ITEMS",right-appW,first,appW,appH,()->go(Page.PLACEMENT));
            button("MINING",left,first+step,appW,appH,()->go(Page.MINING));
            button("GATHER",right-appW,first+step,appW,appH,()->go(Page.GATHER));
            button("SELECT / ACTIONS",left,first+2*step,appW,appH,()->go(Page.ACTIONS));
            button("AREAS ("+AreaStore.areas.size()+")",right-appW,first+2*step,appW,appH,()->go(Page.AREAS));
            button("BLUEPRINTS",left,first+3*step,appW,appH,()->go(Page.BLUEPRINTS));
            button("MOVEMENT",right-appW,first+3*step,appW,appH,()->go(Page.MOVEMENT));
            button("LOCAL NETWORKS",left,first+4*step,w-26,appH,()->minecraft.setScreen(new NetworkScreen()));
        }else if(page==Page.MINING){
            BuildShape[] mining={BuildShape.MINE_SINGLE,BuildShape.MINE_PLANE,BuildShape.MINE_BOX};
            String[] names={"Single","Plane","Cuboid"};
            for(int i=0;i<3;i++){BuildShape m=mining[i];button(names[i],left,top+5+i*25,w-26,21,()->{ControllerClient.selectTool(m);minecraft.setScreen(null);});}
            button("Auto Gather: "+(ControllerClient.autoGather?"ON":"OFF"),left,top+82,w-26,22,()->{ControllerClient.autoGather=!ControllerClient.autoGather;rebuildWidgets();}).active=ControllerClient.unlocked(ResearchProject.GATHER);
        }else if(page==Page.PLACEMENT){
            button("Choose inventory block",left,top+26,w-26,24,()->minecraft.setScreen(new InventoryPalette()));
            button("Shape: "+ControllerClient.inventoryShape.label,left,top+56,w-26,24,()->minecraft.setScreen(new PlacementWheel(true))).active=InventoryPlacement.count(minecraft.player,ControllerClient.inventoryItem)>0;
            int sw=Math.min(230,w-26);
            var slider=addRenderableWidget(new TechUi.Slider(mid-sw/2,y+h-29,sw,20,Component.empty(),ControllerClient.speed/100.0){
                {updateMessage();}
                @Override protected void updateMessage(){setMessage(Component.literal("Placement speed: "+Math.round(value*100)+"%"));}
                @Override protected void applyValue(){ControllerClient.speed=(int)Math.round(value*100);}
            });widgets.add(slider);
        }else if(page==Page.GATHER){
            button("Gather nearby items",left,top+36,w-26,27,()->{ControllerClient.gather(false);minecraft.setScreen(null);});
            button("Cancel gathering",left,top+70,w-26,24,()->{ControllerClient.gather(true);minecraft.setScreen(null);});
        }else if(page==Page.BLUEPRINTS){
            int step=Math.max(17,Math.min(30,(h-48)/5)),bh=Math.min(24,step-3);
            button("Open blueprint library",left,top+4,w-26,bh,()->minecraft.setScreen(new BlueprintScreen()));
            button("Capture new area",left,top+4+step,w-26,bh,()->{ControllerClient.selectTool(BuildShape.BLUEPRINT_CAPTURE);minecraft.setScreen(null);});
            button("Equip last blueprint",left,top+4+2*step,w-26,bh,()->{ControllerClient.selectTool(BuildShape.BLUEPRINT_PLACE);minecraft.setScreen(null);}).active=BlueprintLibrary.active!=null&&BlueprintLibrary.staged==null;
            button("Adjust positioned blueprint",left,top+4+3*step,w-26,bh,()->minecraft.setScreen(new BlueprintAdjustScreen(Page.BLUEPRINTS))).active=BlueprintLibrary.staged!=null;
            button("Cancel fabrication",left,top+4+4*step,w-26,bh,()->{BlueprintLibrary.cancelPrint();minecraft.setScreen(null);});
        }else if(page==Page.MOVEMENT){
            int bw=Math.min(176,w-26);
            movementPageToggle=button(ControllerClient.movementEnabled?"Disable movement":"Enable movement",mid-bw/2,top+42,bw,26,this::toggle);
        }else if(page==Page.BUILD){
            int cols=3,bw=(w-26-(cols-1)*4)/cols;
            int bh=Math.max(15,Math.min(21,(h-107)/5)),stride=bh+3;
            record Option(String label,Runnable action){}
            List<Option> options=new ArrayList<>();
            for(BuildShape shape:ControllerClient.unlockedShapes(false))
                options.add(new Option((shape==ControllerClient.placement?"> ":"")+shape.label,()->{ControllerClient.selectTool(shape);minecraft.setScreen(null);}));
            if(ControllerClient.unlocked(ResearchProject.BUILD)){
                options.add(new Option("Reclaim",()->{ControllerClient.selectTool(BuildShape.RECLAIM);minecraft.setScreen(null);}));
                options.add(new Option("Select",()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);}));
                options.add(new Option("Areas >",()->go(Page.AREAS)));
            }
            if(ControllerClient.unlockedShapes(false).length>1)options.add(new Option("Shape wheel",()->minecraft.setScreen(new PlacementWheel())));
            if(ControllerClient.unlocked(ResearchProject.BUILD_HOLLOW))options.add(new Option("Hollow: "+(ControllerClient.hollowEnabled()?"ON":"OFF"),()->{ControllerClient.hollow=!ControllerClient.hollow;rebuildWidgets();}));
            if(ControllerClient.unlocked(ResearchProject.APPEARANCE))options.add(new Option("Mimic",()->minecraft.setScreen(new MimicPalette(null,null))));
            if(ControllerClient.unlocked(ResearchProject.DESTRUCTIVE))options.add(new Option("Replace: "+(ControllerClient.destructive?"ON":"OFF"),()->{ControllerClient.destructive=!ControllerClient.destructive;rebuildWidgets();}));
            if(ControllerClient.unlocked(ResearchProject.STATE))options.add(new Option("State brush",()->minecraft.setScreen(new PropertyPad(List.of(),Page.BUILD))));
            for(int i=0;i<options.size();i++){var option=options.get(i);button(option.label(),left+(i%cols)*(bw+4),top+(i/cols)*stride,bw,bh,option.action());}
            int sw=Math.min(230,w-26);
            var slider=addRenderableWidget(new TechUi.Slider(mid-sw/2,y+h-29,sw,20,Component.empty(),ControllerClient.speed/100.0){
                {updateMessage();}
                @Override protected void updateMessage(){setMessage(Component.literal("Assembly speed: "+Math.round(value*100)+"%"));}
                @Override protected void applyValue(){ControllerClient.speed=(int)Math.round(value*100);}
            });widgets.add(slider);
        }else if(page==Page.ACTIONS){
            int bw=(w-30)/2,by=top+29;
            int bh=Math.max(15,Math.min(22,(h-94)/5-2)),step=bh+3;
            boolean selected=ControllerClient.hasSelection();
            button("Select tool",left,by,w-26,bh,()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);});
            button("Reclaim",left,by+step,bw,bh,()->ControllerClient.areaAction(BuildShape.DELETE)).active=selected&&ControllerClient.unlocked(ResearchProject.BUILD);
            if(ControllerClient.unlocked(ResearchProject.MINING))button("Mine",right-bw,by+step,bw,bh,()->ControllerClient.areaAction(BuildShape.MINE)).active=selected&&ControllerClient.unlocked(ResearchProject.MINING);
            if(ControllerClient.unlocked(ResearchProject.APPEARANCE))button("Mimic appearance",left,by+2*step,bw,bh,()->ControllerClient.mimic(false)).active=selected&&ControllerClient.unlocked(ResearchProject.APPEARANCE);
            if(ControllerClient.unlocked(ResearchProject.STATE))button("State brush",right-bw,by+2*step,bw,bh,()->minecraft.setScreen(new PropertyPad(AreaStore.regions(),Page.ACTIONS))).active=selected&&ControllerClient.unlocked(ResearchProject.STATE);
            button("Deselect",left,by+3*step,bw,bh,()->{AreaStore.clear();minecraft.setScreen(null);}).active=selected;
            button("Delete area marker",right-bw,by+3*step,bw,bh,()->{ControllerClient.selectTool(BuildShape.SELECT);ControllerClient.delete();}).active=AreaStore.selected!=null;
            if(ControllerClient.unlocked(ResearchProject.BLUEPRINTS))button("Save as blueprint",left,by+4*step,w-26,bh,()->{var a=AreaStore.selected; if(a!=null)BlueprintScreen.capture(a.a(),a.b(),Page.ACTIONS);}).active=AreaStore.count()==1&&AreaStore.selectedBlocks.isEmpty();
            button("Build >",left,y+h-25,bw,18,()->go(Page.BUILD));
            button("Areas >",right-bw,y+h-25,bw,18,()->go(Page.AREAS));
        }else{
            button("Build >",left,top,(w-30)/2,18,()->go(Page.BUILD));
            button("Select tool",right-(w-30)/2,top,(w-30)/2,18,()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);});
            int rows=Math.max(1,(h-103)/22),maxPage=Math.max(0,(AreaStore.areas.size()-1)/rows);
            listPage=Math.min(listPage,maxPage);
            for(int i=0;i<rows;i++){int idx=listPage*rows+i;if(idx>=AreaStore.areas.size())break;
                AreaStore.Area a=AreaStore.areas.get(idx);
                button((AreaStore.isSelected(a)?"> ":"")+a.name()+" | "+a.dimensions()+" ("+a.volume()+")",left,top+23+i*22,w-26,20,()->{if(Screen.hasControlDown()){AreaStore.toggle(a);rebuildWidgets();}else{if(!AreaStore.isSelected(a))AreaStore.select(a);ControllerClient.selectTool(BuildShape.SELECT);go(Page.ACTIONS);}});
            }
            button("<",left,y+h-27,34,18,()->{if(listPage>0){listPage--;rebuildWidgets();}}).active=listPage>0;
            button("Draw area",mid-45,y+h-27,90,18,()->{ControllerClient.selectTool(BuildShape.AREA);minecraft.setScreen(null);});
            button(">",right-34,y+h-27,34,18,()->{if(listPage<maxPage){listPage++;rebuildWidgets();}}).active=listPage<maxPage;
        }
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        String title=switch(page){case HOME->"TABLET";case BUILD->"BUILD";case ACTIONS->"SELECT";case AREAS->"AREAS";case MOVEMENT->"MOVE";case MINING->"MINE";case BLUEPRINTS->"BLUEPRINTS";case GATHER->"GATHER";case PLACEMENT->"PLACEMENT";};
        int titleLeft=x+78,titleRight=x+w-105;
        g.drawCenteredString(font,title,(titleLeft+titleRight)/2,y+13,TechUi.ACCENT);
        updateToggle();
        if(page==Page.HOME){
            var tablet=ControllerClient.held(minecraft);
            String power=tablet.isEmpty()?"Tablet not held":((ControllerItem)tablet.getItem()).unlocksAllPrograms()?"Unlimited power":ControllerItem.energy(tablet)+" FE";
            g.drawCenteredString(font,"Nanites: "+(minecraft.player==null?"--":Supplies.display(minecraft.player))+"  |  "+power,x+w/2,y+39,TechUi.TEXT);
            g.drawCenteredString(font,"Choose an app or use the quick wheel",x+w/2,y+49,TechUi.MUTED);
            
        }else if(page==Page.PLACEMENT){
            g.drawCenteredString(font,font.plainSubstrByWidth(ControllerClient.inventoryLabel()+" | "+InventoryPlacement.count(minecraft.player,ControllerClient.inventoryItem)+" available",w-26),x+w/2,y+42,TechUi.ACCENT);
            g.drawCenteredString(font,"Real blocks from inventory",x+w/2,y+h-57,TechUi.MUTED);
            g.drawCenteredString(font,"Left-click cancels unfinished placement",x+w/2,y+h-44,TechUi.MUTED);
        }else if(page==Page.GATHER){
            g.drawCenteredString(font,"Collect loose items within 24 blocks",x+w/2,y+43,TechUi.ACCENT);
            g.drawCenteredString(font,"Real items carried by nanite swarms",x+w/2,y+56,TechUi.MUTED);
            g.drawCenteredString(font,"Full inventory: drop at your feet",x+w/2,y+h-30,TechUi.MUTED);
        }else if(page==Page.MINING){
            g.drawCenteredString(font,"Single: hold right-click to mine",x+w/2,y+h-37,TechUi.MUTED);
            g.drawCenteredString(font,"Plane / Cuboid: drag and release",x+w/2,y+h-25,TechUi.MUTED);
            g.drawCenteredString(font,"Left-click cancels mining",x+w/2,y+h-13,TechUi.MUTED);
        }else if(page==Page.MOVEMENT){
            g.drawCenteredString(font,"NANOTUBE MOVEMENT",x+w/2,y+40,TechUi.ACCENT);
            g.drawCenteredString(font,ControllerClient.movementEnabled?"Status: ENABLED":"Status: DISABLED",x+w/2,y+57,ControllerClient.movementEnabled?TechUi.ACCENT:TechUi.MUTED);
            g.drawCenteredString(font,"WASD: move | Space / Shift: rise / descend",x+w/2,y+h-45,TechUi.MUTED);
            g.drawCenteredString(font,"V (default): toggle anywhere",x+w/2,y+h-31,TechUi.MUTED);
            g.drawCenteredString(font,"Build and area tools remain active",x+w/2,y+h-17,TechUi.MUTED);
        }else if(page==Page.ACTIONS){
            String label=AreaStore.summary();
            g.drawCenteredString(font,label,x+w/2,y+39,TechUi.MUTED);
            if(AreaStore.count()==1&&AreaStore.selectedBlocks.isEmpty())g.drawCenteredString(font,AreaStore.selected.volume()+" total blocks (X x Y x Z)",x+w/2,y+49,TechUi.MUTED);
        }
        for(var widget:widgets)widget.render(g,mx,my,partial);
    }
}




