package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class LogisticsScreen extends Screen {
    private static BlockPos source,destination;
    private static Direction sourceFace,destinationFace;
    private static int selecting;
    private final boolean draft;
    private LogisticsSnapshot state;
    private int x,y,w,h,page,clock;
    private EditBox filter,batch,target,reserve;
    private String message="";
    public LogisticsScreen(){this(false);}
    private LogisticsScreen(boolean draft){super(Component.literal("Logistics"));this.draft=draft;}
    static boolean selecting(){return selecting>0;}
    static void cancelSelection(){selecting=0;source=null;destination=null;}
    static void begin(){cancelSelection();selecting=1;Minecraft.getInstance().setScreen(null);ControllerClient.notifyPlayer("Logistics: right-click source inventory | Left-click cancel");}
    static void capture(Minecraft mc){
        if(selecting==0||mc.player==null)return;
        HitResult hit=mc.player.pick(24,1f,false);
        if(!(hit instanceof BlockHitResult b)||hit.getType()!=HitResult.Type.BLOCK){ControllerClient.notifyPlayer("Aim at an inventory");return;}
        if(selecting==1){source=b.getBlockPos();sourceFace=b.getDirection();selecting=2;ControllerClient.notifyPlayer("Source selected: right-click destination");}
        else if(!b.getBlockPos().equals(source)){destination=b.getBlockPos();destinationFace=b.getDirection();selecting=0;mc.setScreen(new LogisticsScreen(true));}
    }
    public static void receive(LogisticsSnapshot p){
        if(Minecraft.getInstance().screen instanceof LogisticsScreen s){
            s.state=p;if(!p.status().isEmpty())s.message=p.status();
            if(s.draft&&p.status().equals("Route created")){cancelSelection();s.minecraft.setScreen(new LogisticsScreen());}
            else if(!s.draft)s.rebuildWidgets();
        }
    }
    private void request(int action,int id){PacketDistributor.sendToServer(LogisticsCommand.simple(action,id));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private Button button(String name,int bx,int by,int bw,int bh,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(name),b->f.run()).bounds(bx,by,bw,bh).build());}
    private EditBox field(int bx,int by,int bw,String label,String value,int max){
        var f=addRenderableWidget(new EditBox(font,bx,by,bw,18,Component.literal(label)));f.setMaxLength(max);f.setTextColor(TechUi.TEXT);f.setValue(value);return f;
    }
    @Override protected void init(){
        w=Math.min(340,width-8);h=Math.min(232,height-8);x=(width-w)/2;y=(height-h)/2;
        button("Home",x+8,y+7,45,18,()->{cancelSelection();minecraft.setScreen(new PhoneScreen());});
        if(draft){
            button("Cancel",x+w-63,y+7,55,18,()->{cancelSelection();minecraft.setScreen(new LogisticsScreen());});
            filter=field(x+8,y+79,w-16,"Item ID or *","*",128);
            int bw=(w-24)/3;batch=field(x+8,y+121,bw,"Batch","16",2);target=field(x+12+bw,y+121,bw,"Target","0",7);reserve=field(x+16+2*bw,y+121,bw,"Reserve","0",7);
            button("Create route",x+w-116,y+h-29,108,21,()->{
                try{int b=Integer.parseInt(batch.getValue()),t=Integer.parseInt(target.getValue()),r=Integer.parseInt(reserve.getValue());
                    if(source==null||destination==null||b<1||b>64||t<0||r<0){message="Invalid amount or endpoints";return;}
                    PacketDistributor.sendToServer(new LogisticsCommand(1,0,source,sourceFace,destination,destinationFace,filter.getValue(),b,t,r));
                }catch(NumberFormatException ex){message="Enter whole numbers";}
            });
        }else{
            button("New route",x+w-89,y+7,81,18,LogisticsScreen::begin).active=state!=null&&state.editable()&&!state.core().isEmpty();
            int rows=rows();if(state!=null)page=Math.clamp(page,0,Math.max(0,(state.entries().size()-1)/rows));
            if(state!=null)for(int i=0;i<rows&&i+page*rows<state.entries().size();i++){
                var e=state.entries().get(i+page*rows);int yy=y+50+i*43;
                button(e.enabled()?"Pause":"Resume",x+w-69,yy+3,58,17,()->request(2,e.id())).active=state.editable();
                button("Delete",x+w-69,yy+22,58,17,()->request(3,e.id())).active=state.editable();
            }
            button("<",x+8,y+h-25,30,18,()->{page=Math.max(0,page-1);rebuildWidgets();});
            button(">",x+w-38,y+h-25,30,18,()->{if(state!=null)page=Math.min(Math.max(0,(state.entries().size()-1)/rows()),page+1);rebuildWidgets();});
            if(state==null)request(0,0);
        }
    }
    private int rows(){return Math.max(1,(h-80)/43);}
    @Override public void tick(){if(!draft&&++clock%40==0)request(0,0);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,draft?"NEW ROUTE":"LOGISTICS",x+w/2,y+13,TechUi.ACCENT);
        if(draft){
            g.drawString(font,"Source: "+(source==null?"None":source.toShortString()),x+8,y+36,TechUi.TEXT,false);
            g.drawString(font,"Destination: "+(destination==null?"None":destination.toShortString()),x+8,y+49,TechUi.TEXT,false);
            g.drawString(font,"Item filter (e.g. minecraft:coal or *)",x+8,y+66,TechUi.MUTED,false);
            int bw=(w-24)/3;g.drawString(font,"Batch (1-64)",x+8,y+108,TechUi.MUTED,false);g.drawString(font,"Keep at dest.",x+12+bw,y+108,TechUi.MUTED,false);g.drawString(font,"Source reserve",x+16+2*bw,y+108,TechUi.MUTED,false);
            g.drawString(font,"Target 0: transfer whenever possible",x+8,y+148,TechUi.MUTED,false);
            g.drawString(font,font.plainSubstrByWidth(message,w-16),x+8,y+h-46,TechUi.AMBER,false);
        }else{
            String top=state==null?"Contacting core...":state.core().isEmpty()?state.status():state.core()+" | "+state.energy()+" FE";
            g.drawString(font,font.plainSubstrByWidth(top,w-16),x+8,y+34,TechUi.TEXT,false);
            if(state!=null&&state.entries().isEmpty())g.drawString(font,state.core().isEmpty()?"Use Networks to connect":"Create a route between two inventories",x+8,y+65,TechUi.MUTED,false);
            if(state!=null)for(int i=0;i<rows()&&i+page*rows()<state.entries().size();i++){
                var e=state.entries().get(i+page*rows());int yy=y+50+i*43;
                TechUi.strip(g,x+8,yy,w-16,40,e.enabled());
                g.drawString(font,font.plainSubstrByWidth(e.filter()+" | "+e.batch()+"/trip",w-84),x+13,yy+3,TechUi.TEXT,false);
                g.drawString(font,font.plainSubstrByWidth(e.from().toShortString()+" > "+e.to().toShortString(),w-84),x+13,yy+14,TechUi.MUTED,false);
                g.drawString(font,font.plainSubstrByWidth((e.enabled()?e.status():"Paused")+" | Target "+e.target()+" / Reserve "+e.reserve(),w-84),x+13,yy+26,e.enabled()?TechUi.ACCENT:TechUi.MUTED,false);
            }
            g.drawCenteredString(font,font.plainSubstrByWidth(message.isEmpty()?"Routes: "+(state==null?0:state.entries().size()):message,w-84),x+w/2,y+h-20,TechUi.MUTED);
        }
        super.render(g,mx,my,partial);
    }
}
