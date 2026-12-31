package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** A read-only remote slot browser and a ghost filter picker. No actual inventory mutation. */
public final class RouteSlotScreen extends TabletScreen {
    private RouteDraft draft;
    private final boolean returnToManager;
    private final int mode; // 0 sample filter, 1 source/extraction, 2 destination/insertion
    private Direction face;
    private LogisticsSnapshot.Inspect inventory;
    private int page,x,y,w,h,gridX,gridY,cell;
    private boolean waiting;
    private String message="";
    private Button any,prev,next,previousEndpoint,nextEndpoint;
    private final List<Button> faces=new ArrayList<>();
    public RouteSlotScreen(RouteDraft draft,int mode){this(draft,mode,false);}
    public RouteSlotScreen(RouteDraft draft,int mode,boolean returnToManager){
        super(Component.literal("Route configuration"));this.draft=draft;this.mode=mode;this.returnToManager=returnToManager;
        face=mode==1?draft.sourceFace():draft.outputFace();
    }
    private Button button(String text,int bx,int by,int bw,int bh,Runnable r){return addRenderableWidget(TechUi.button(Component.literal(text),b->r.run()).bounds(bx,by,bw,bh).build());}
    private void send(int action,int id,int page,int slot){
        PacketDistributor.sendToServer(new LogisticsCommand(action,id,BlockPos.ZERO,face,BlockPos.ZERO,Direction.UP,"*",1,page,slot+1));
    }
    private void focus(int step){waiting=true;send(22,mode,step,-1);}
    private void inspect(){waiting=true;inventory=null;send(11,mode,page,-1);}
    private void choose(int slot){waiting=true;send(12,mode,0,slot);}
    public void receive(LogisticsSnapshot p){
        draft=p.draft();if(!p.status().isEmpty())message=p.status();
        if(p.status().equals("Endpoint focused")&&mode!=0){face=mode==1?draft.sourceFace():draft.outputFace();page=0;inspect();return;}
        if(p.inspect()!=null&&p.inspect().input()==(mode==1)&&p.inspect().face()==face){
            inventory=p.inspect();page=inventory.page();waiting=false;
        }
        if(p.status().equals("Slot selected")&&mode!=0&&draft.ports(mode==1).size()>1){waiting=false;return;}
        if(p.status().equals("Slot selected")||p.status().equals("Filter selected")){returnToEditor();return;}
        if(!p.status().isEmpty()&&!p.status().equals("Draft saved")&&p.inspect()==null)waiting=false;
    }
    @Override protected void init(){
        waiting=false;
        w=Math.min(330,width-8);h=Math.min(224,height-8);x=(width-w)/2;y=(height-h)/2;
        cell=Math.min(22,Math.max(15,(w-24)/9));gridX=x+(w-9*cell)/2;gridY=y+(mode==0?58:78);
        button("Back",x+8,y+7,48,18,()->navigateBack());
        if(mode==0){
            any=button("Clear / any item",x+w-113,y+7,105,18,()->{waiting=true;send(14,0,0,-1);});
            return;
        }
        previousEndpoint=button("<",x+w-62,y+7,25,18,()->focus(-1));nextEndpoint=button(">",x+w-34,y+7,25,18,()->focus(1));
        faces.clear();int fw=(w-26)/6,i=0;
        for(Direction d:Direction.values()){
            faces.add(button(d.getName(),x+8+i*(fw+2),y+33,fw,18,()->{face=d;page=0;message="";inspect();}));i++;
        }
        any=button("Any accessible slot",x+8,y+h-27,110,19,()->choose(-1));
        prev=button("<",x+w-70,y+h-27,26,19,()->{page=Math.max(0,page-1);inspect();});
        next=button(">",x+w-38,y+h-27,26,19,()->{page++;inspect();});
        inspect();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void returnToEditor(){minecraft.setScreen(returnToManager?new RouteEndpointsScreen(draft,mode==1):new LogisticsScreen(draft));}
    private void navigateBack(){returnToEditor();}
    private int playerSlot(int index){return index<27?index+9:index-27;}
    private String title(){return mode==0?"ITEM SAMPLE":mode==1?"EXTRACT FROM SLOT":"INSERT INTO SLOT";}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,title(),x+w/2,y+12,TechUi.ACCENT);
        ItemStack hover=ItemStack.EMPTY;int hoverSlot=-1;
        if(mode==0){
            g.drawString(font,"Choose an item from your inventory.",x+8,y+32,TechUi.TEXT,false);
            g.drawString(font,"The sample is not consumed.",x+8,y+44,TechUi.MUTED,false);
            any.active=!waiting&&!draft.request(); // requests must have a sample
        }else{
            previousEndpoint.active=!waiting&&draft.ports(mode==1).size()>1;nextEndpoint.active=previousEndpoint.active;
            for(int i=0;i<faces.size();i++){faces.get(i).active=Direction.values()[i]==face;faces.get(i).setMessage(Component.literal(Direction.values()[i]==face?"["+face.getName()+"]":Direction.values()[i].getName()));}
            int total=inventory==null?0:inventory.total();
            String name=inventory==null?(waiting?"Reading inventory...":"No item interface"):inventory.label()+" | "+total+" accessible slots";
            BlockPos endpoint=mode==1?draft.source():draft.output();
            g.drawString(font,font.plainSubstrByWidth((endpoint==null?"":endpoint.toShortString()+" | ")+name,w-16),x+8,y+55,TechUi.TEXT,false);
            int slot=mode==1?draft.sourceSlot():draft.outputSlot();Direction chosen=mode==1?draft.sourceFace():draft.outputFace();
            g.drawString(font,"Selected: "+chosen.getName()+" / "+(slot<0?"Any slot":"Slot "+(slot+1))+" | "+draft.ports(mode==1).size()+" endpoints",x+8,y+66,TechUi.MUTED,false);
            any.active=!waiting&&total>0;prev.active=!waiting&&page>0;next.active=!waiting&&(page+1)*LogisticsSnapshot.PAGE_SIZE<total;
            g.drawCenteredString(font,(page+1)+"/"+Math.max(1,(total+35)/36),x+w-92,y+h-21,TechUi.MUTED);
        }
        int count=mode==0?36:inventory==null?0:inventory.stacks().size();
        for(int i=0;i<count;i++){
            int bx=gridX+i%9*cell,by=gridY+i/9*cell;
            ItemStack stack=mode==0?minecraft.player.getInventory().getItem(playerSlot(i)):inventory.stacks().get(i);
            int actual=mode==0?playerSlot(i):page*36+i;
            boolean selected=mode!=0&&((mode==1?draft.sourceSlot():draft.outputSlot())==actual)&&face==(mode==1?draft.sourceFace():draft.outputFace());
            TechUi.slot(g,bx,by,cell-1,cell-1,selected);
            if(!stack.isEmpty()){g.renderItem(stack,bx+(cell-16)/2,by+(cell-16)/2);g.renderItemDecorations(font,stack,bx+(cell-16)/2,by+(cell-16)/2);}
            else if(mode!=0)g.drawCenteredString(font,Integer.toString(actual+1),bx+cell/2,by+(cell-8)/2,TechUi.MUTED);
            if(mx>=bx&&mx<bx+cell&&my>=by&&my<by+cell){hover=stack;hoverSlot=actual;}
        }
        String hint=message.isEmpty()?(mode==0?"Current: "+LogisticsScreen.filterName(draft.filter()):"Choose the exact slot, or allow any accessible slot."):message;
        g.drawString(font,font.plainSubstrByWidth(hint,w-16),x+8,y+h-(mode==0?26:41),TechUi.AMBER,false);
        super.render(g,mx,my,partial);
        if(!hover.isEmpty())g.renderTooltip(font,hover,mx,my);
        else if(hoverSlot>=0&&mode!=0)g.renderTooltip(font,Component.literal("Slot "+(hoverSlot+1)),mx,my);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&!waiting&&mx>=gridX&&mx<gridX+9*cell&&my>=gridY&&my<gridY+4*cell){
            int i=(int)(mx-gridX)/cell+9*((int)(my-gridY)/cell);
            if(mode==0){int slot=playerSlot(i);if(!minecraft.player.getInventory().getItem(slot).isEmpty()){waiting=true;send(13,slot,0,-1);}return true;}
            if(inventory!=null&&i<inventory.stacks().size()){choose(page*36+i);return true;}
        }
        return super.mouseClicked(mx,my,button);
    }
}

