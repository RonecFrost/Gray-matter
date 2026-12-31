package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Edit the saved endpoint list directly, including missing or unloaded blocks. */
public final class RouteEndpointsScreen extends TabletScreen {
    private RouteDraft draft;
    private LogisticsSnapshot state;
    private boolean input,waiting,openingSlots;
    private int x,y,w,h,rows,page,clock;
    private static final int ROW=32;
    private String message="";
    private Button inputs,outputs,add,back,previous,next;
    private final List<Button> remove=new ArrayList<>(),slots=new ArrayList<>();
    RouteEndpointsScreen(RouteDraft draft,boolean input){
        super(Component.literal("Route endpoints"));this.draft=draft;this.input=input;
    }
    private Button button(String caption,int bx,int by,int bw,int bh,Runnable action){
        return addRenderableWidget(TechUi.button(Component.literal(caption),b->action.run()).bounds(bx,by,bw,bh).build());
    }
    private void request(){PacketDistributor.sendToServer(LogisticsCommand.simple(0,0));}
    private List<RouteDraft.Port> ports(){return draft.connectionNetwork()?draft.connectionPoints():draft.ports(input);}
    private int lastPage(){return Math.max(0,(ports().size()-1)/Math.max(1,rows));}
    private RouteDraft.Port row(int i){int n=page*rows+i;return n<ports().size()?ports().get(n):null;}
    private LogisticsSnapshot.EndpointInfo info(RouteDraft.Port port){
        if(state!=null)for(var e:state.endpoints())if((draft.connectionNetwork()||e.input()==input)&&e.pos().equals(port.pos())&&e.face()==port.face())return e;
        return null;
    }
    private void switchSide(boolean value){input=value;page=0;message="";}
    private void edit(int action,int i){
        var port=row(i);if(port==null||waiting||state==null||!state.editable())return;
        waiting=true;openingSlots=action==24;message=openingSlots?"Opening slots...":"Removing endpoint...";
        PacketDistributor.sendToServer(LogisticsCommand.endpointEdit(action,draft.connectionNetwork()?draft.contains(true,port.pos(),port.face()):input,port.pos(),port.face(),draft.editingId()));
    }
    void receive(LogisticsSnapshot response){
        state=response;draft=response.draft();page=Math.clamp(page,0,lastPage());
        if(!response.status().isEmpty()){
            message=response.status();waiting=false;
            if(openingSlots&&message.equals("Endpoint focused")){
                openingSlots=false;minecraft.setScreen(new RouteSlotScreen(draft,input?1:2,true));return;
            }
            openingSlots=false;
        }
    }
    @Override protected void init(){
        waiting=false;openingSlots=false;
        w=Math.min(380,width-8);h=Math.min(246,height-8);x=(width-w)/2;y=(height-h)/2;
        rows=Math.max(1,(h-100)/ROW);
        back=button("Back",x+8,y+7,48,18,()->navigateBack());
        int tw=(w-100)/2;
        inputs=button("Inputs",x+8,y+33,tw,18,()->switchSide(true));
        outputs=button("Outputs",x+12+tw,y+33,tw,18,()->switchSide(false));
        add=button("Add +",x+w-76,y+33,68,18,()->LogisticsScreen.beginSelection(minecraft,input?1:2,ConduitType.of(draft.filter()),draft,true));
        remove.clear();slots.clear();
        for(int i=0;i<rows;i++){
            final int n=i;int by=y+56+i*ROW+6;
            slots.add(button("Slots",x+w-118,by,47,19,()->edit(24,n)));
            remove.add(button("Remove",x+w-68,by,60,19,()->edit(23,n)));
        }
        previous=button("<",x+w-59,y+h-26,23,18,()->page=Math.max(0,page-1));
        next=button(">",x+w-32,y+h-26,24,18,()->page=Math.min(lastPage(),page+1));
        request();
    }
    @Override public void tick(){if(++clock%40==0&&!waiting)request();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void navigateBack(){if(!waiting)minecraft.setScreen(new LogisticsScreen(draft));}
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(dy!=0&&!waiting&&mx>=x&&mx<x+w&&my>=y+53&&my<y+h-42){page=Math.clamp(page+(dy>0?-1:1),0,lastPage());return true;}
        return super.mouseScrolled(mx,my,dx,dy);
    }
    private void text(GuiGraphics g,String value,int bx,int by,int limit,int color){g.drawString(font,font.plainSubstrByWidth(value,Math.max(0,limit)),bx,by,color,false);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"ROUTE ENDPOINTS",x+w/2,y+13,TechUi.ACCENT);
        boolean canEdit=!waiting&&state!=null&&state.editable()&&!state.core().isEmpty(),item=ConduitType.of(draft.filter())==ConduitType.ITEMS&&!CourierMaterial.isBulk(draft.filter());
        inputs.setMessage(Component.literal(draft.connectionNetwork()?"Points "+draft.connectionPoints().size():"Inputs "+draft.inputs().size()+(draft.tube()&&item?"/8":"")));
        outputs.setMessage(Component.literal("Outputs "+draft.outputs().size()+(!draft.tube()?"/1":"")));outputs.visible=!draft.connectionNetwork();
        inputs.active=!waiting&&!input;outputs.active=!waiting&&input;back.active=!waiting;
        add.active=canEdit&&!(input&&draft.request())&&ports().size()<(draft.connectionNetwork()?RouteDraft.MAX_PORTS:draft.endpointLimit(input));
        page=Math.clamp(page,0,lastPage());previous.active=!waiting&&page>0;next.active=!waiting&&page<lastPage();
        for(int i=0;i<rows;i++){
            var port=row(i);Button removeButton=remove.get(i),slotButton=slots.get(i);
            removeButton.visible=port!=null;slotButton.visible=port!=null&&item;
            removeButton.active=canEdit&&port!=null;slotButton.active=false;
            if(port==null)continue;
            var details=info(port);int yy=y+56+i*ROW;int color=details==null?TechUi.MUTED:details.accessible()?TechUi.GREEN:TechUi.RED;
            TechUi.strip(g,x+8,yy,w-16,ROW-3,false);
            g.fill(x+8,yy,x+10,yy+ROW-3,color);
            int area=w-(item?134:84);
            String label=details==null?(port.pump()?"Fluid intake":"Saved endpoint"):details.label();
            String status=details==null?"Checking...":details.status();
            text(g,label+" | "+port.pos().toShortString(),x+14,yy+3,area,TechUi.TEXT);
            String slot=port.pump()?"Pump":item?(port.slot()<0?"Any slot":"Slot "+(port.slot()+1)):CourierMaterial.isBulk(draft.filter())?"Bulk contents":"Utility";
            text(g,port.face().getName()+" | "+slot+" | "+status,x+14,yy+15,area,color);
            slotButton.active=canEdit&&item&&details!=null&&details.accessible();
        }
        if(ports().isEmpty())text(g,input&&draft.request()?"Requests search inventories automatically.":"No endpoints. Use Add + to select blocks.",x+12,y+64,w-24,TechUi.MUTED);
        String status=!message.isEmpty()?message:state==null?"Reading saved endpoints...":"Remove works even when the block no longer exists.";
        text(g,status,x+8,y+h-40,w-16,TechUi.AMBER);
        text(g,draft.editingId()>0?"Back, then Apply changes.":"Back, then Activate.",x+8,y+h-20,w-82,TechUi.MUTED);
        g.drawCenteredString(font,(page+1)+"/"+(lastPage()+1),x+w-78,y+h-20,TechUi.MUTED);
        super.render(g,mx,my,partial);
        if(mx>=x+8&&mx<x+w-(item?122:70)&&my>=y+56&&my<y+56+rows*ROW){
            var port=row((my-y-56)/ROW);if(port!=null){var detail=info(port);
                List<Component> tooltip=List.of(Component.literal(detail==null?"Saved endpoint":detail.label()),Component.literal(port.pos().toShortString()+" | "+port.face().getName()),Component.literal(detail==null?"Checking...":detail.status()));
                g.renderComponentTooltip(font,tooltip,mx,my);
            }
        }
    }
}
