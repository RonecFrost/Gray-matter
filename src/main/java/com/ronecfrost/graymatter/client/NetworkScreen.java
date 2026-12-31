package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class NetworkScreen extends TabletScreen{
    private List<CoreList.Entry> entries=List.of();
    private String linked="Not connected";
    private boolean received,waiting;
    private int page,x,y,w,h,rows;
    public NetworkScreen(){super(Component.literal("Local Networks"));}
    private boolean ready(){return ControllerItem.ready(ControllerClient.held(minecraft));}
    private void request(int action,BlockPos pos){
        if(!ready())return;
        waiting=true;PacketDistributor.sendToServer(new CoreCommand(action,pos,""));
    }
    public static void receive(CoreList result){
        if(Minecraft.getInstance().screen instanceof NetworkScreen screen){
            screen.entries=result.entries();screen.linked=result.linked();screen.received=true;screen.waiting=false;screen.rebuildWidgets();
        }
    }
    private Button button(String t,int bx,int by,int bw,Runnable fn){return addRenderableWidget(TechUi.button(Component.literal(t),b->fn.run()).bounds(bx,by,bw,20).build());}
    @Override protected void init(){
        w=Math.min(350,width-12);h=Math.min(238,height-12);x=(width-w)/2;y=(height-h)/2;
        rows=Math.max(1,(h-85)/35);page=Math.clamp(page,0,Math.max(0,(entries.size()-1)/rows));
        button("Back",x+8,y+8,45,()->minecraft.setScreen(new AppWheel()));
        button("Scan",x+w-105,y+8,45,()->request(1,BlockPos.ZERO)).active=ready();
        button("Unlink",x+w-56,y+8,48,()->request(3,BlockPos.ZERO)).active=ready();
        for(int i=0;i<rows&&i+page*rows<entries.size();i++){
            var e=entries.get(i+page*rows);
            button("Connect",x+w-68,y+60+i*35,56,()->request(2,e.pos())).active=ready();
        }
        button("<",x+8,y+h-26,34,()->{page--;rebuildWidgets();}).active=page>0;
        button(">",x+w-42,y+h-26,34,()->{page++;rebuildWidgets();}).active=(page+1)*rows<entries.size();
        if(!received){received=true;linked=ControllerItem.linked(ControllerClient.held(minecraft));if(ready())request(1,BlockPos.ZERO);}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"LOCAL NETWORKS",x+w/2-23,y+14,TechUi.ACCENT);
        g.drawString(font,font.plainSubstrByWidth("Linked: "+linked,w-16),x+8,y+35,TechUi.TEXT,false);
        g.drawString(font,waiting?"Scanning / connecting...":"64-block signal range | "+entries.size()+" found",x+8,y+47,TechUi.MUTED,false);
        if(!ready())g.drawString(font,"Hold a charged tablet to connect",x+8,y+67,TechUi.AMBER,false);
        else if(entries.isEmpty()&&!waiting)g.drawString(font,"No cores discovered in range",x+8,y+67,TechUi.MUTED,false);
        for(int i=0;i<rows&&i+page*rows<entries.size();i++){
            var e=entries.get(i+page*rows);int yy=y+55+i*35;
            TechUi.strip(g,x+8,yy,w-16,31,false);
            boolean online=e.creative()||e.energy()>0;
            g.fill(x+13,yy+5,x+17,yy+9,online?TechUi.GREEN:TechUi.AMBER);
            g.drawString(font,font.plainSubstrByWidth(e.name(),w-100),x+22,yy+4,TechUi.TEXT,false);
            String detail=e.pos().toShortString()+" | "+(e.creative()?"Creative":String.format(Locale.ROOT,"%,d FE",e.energy()));
            g.drawString(font,font.plainSubstrByWidth(detail,w-91),x+13,yy+17,online?TechUi.MUTED:TechUi.AMBER,false);
        }
        g.drawCenteredString(font,(page+1)+" / "+Math.max(1,(entries.size()+rows-1)/rows),x+w/2,y+h-20,TechUi.MUTED);
        super.render(g,mx,my,partial);
    }
}


