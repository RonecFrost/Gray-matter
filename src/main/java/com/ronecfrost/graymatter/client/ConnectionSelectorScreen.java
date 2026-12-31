package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Default tablet utility: select a physical channel and manage its core-owned record. */
final class ConnectionSelectorScreen extends TabletScreen {
    private static List<BlockPos> highlighted=List.of();
    private static String network="";
    private static net.minecraft.world.level.Level world;
    private final BlockPos hit;private final Direction face;private LogisticsSnapshot snapshot;
    private String message="";private boolean confirm;private int selected,x,y,w,h;
    private Button previous,next,edit,reclaim,show,area;
    ConnectionSelectorScreen(){this(null,Direction.UP);}
    ConnectionSelectorScreen(BlockPos hit,Direction face){super(Component.literal("Selector"));this.hit=hit;this.face=face;}
    static void clear(){highlighted=List.of();network="";world=null;}
    static List<BlockPos> highlights(Minecraft mc){
        if(mc.level!=world||!ControllerItem.linked(ControllerClient.held(mc)).equals(network)){clear();return List.of();}
        return highlighted;
    }
    private Button button(String label,int bx,int by,int bw,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(label),b->f.run()).bounds(bx,by,bw,20).build());}
    private void request(int action,int id){if(hit!=null)PacketDistributor.sendToServer(new LogisticsCommand(action,id,hit,face,BlockPos.ZERO,Direction.UP,"*",16,0,0));}
    private LogisticsSnapshot.Entry entry(){if(snapshot!=null)for(var e:snapshot.entries())if(e.id()==selected)return e;return null;}
    private void step(int amount){if(snapshot==null||snapshot.entries().isEmpty())return;int i=0;for(int n=0;n<snapshot.entries().size();n++)if(snapshot.entries().get(n).id()==selected)i=n;request(30,snapshot.entries().get(Math.floorMod(i+amount,snapshot.entries().size())).id());confirm=false;}
    @Override protected void init(){
        w=Math.min(320,width-8);h=Math.min(200,height-8);x=(width-w)/2;y=(height-h)/2;
        button("Home",x+8,y+7,48,()->navigateBack());
        button("Pick connection",x+8,y+33,w-16,()->LogisticsScreen.beginConnectionSelection(minecraft));
        if(hit==null){
            area=button("Select build area",x+8,y+59,w-16,()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);});
            area.active=ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),ResearchProject.BUILD);
            button("Clear highlight",x+8,y+85,w-16,()->{clear();message="Highlight cleared";});
        }else{
            previous=button("<",x+8,y+65,24,()->step(-1));next=button(">",x+w-32,y+65,24,()->step(1));
            edit=button("Edit",x+8,y+118,(w-24)/2,()->PacketDistributor.sendToServer(LogisticsCommand.simple(16,selected)));
            reclaim=button("Reclaim",x+12+(w-24)/2,y+118,(w-24)/2,()->{if(confirm)request(31,selected);else confirm=true;});
            show=button("Highlight in world",x+8,y+143,w-16,()->{LogisticsScreen.cancelSelection();minecraft.setScreen(null);});
            request(30,selected);
        }
    }
    void receive(LogisticsSnapshot s){
        if(s.status().equals("Edit opened")){clear();LogisticsScreen.cancelSelection();minecraft.setScreen(new LogisticsScreen(s.draft()));return;}
        message=s.status();snapshot=s;
        if(s.status().equals("Reclamation requested")){clear();selected=0;confirm=false;return;}
        selected=s.selectedRoute();if(selected>0){highlighted=s.selectedCells();world=minecraft.level;network=ControllerItem.linked(ControllerClient.held(minecraft));}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void navigateBack(){LogisticsScreen.cancelSelection();minecraft.setScreen(new PhoneScreen());}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,"SELECTOR",x+w/2,y+13,TechUi.ACCENT);
        if(hit!=null){
            var e=entry();boolean found=e!=null;
            previous.active=next.active=found&&snapshot.entries().size()>1;edit.active=found&&snapshot.editable()&&!e.busy();reclaim.active=found&&snapshot.editable()&&!e.busy();show.active=found;
            reclaim.setMessage(Component.literal(confirm?"Confirm reclaim":"Reclaim"));
            g.drawCenteredString(font,font.plainSubstrByWidth(found?e.name():"No connection selected",w-75),x+w/2,y+71,TechUi.TEXT);
            if(found){g.drawCenteredString(font,ConduitType.of(e.filter()).label+" | "+snapshot.selectedCells().size()+" cells",x+w/2,y+91,TechUi.MUTED);g.drawCenteredString(font,font.plainSubstrByWidth(e.status(),w-18),x+w/2,y+103,TechUi.MUTED);}
        }
        g.drawString(font,font.plainSubstrByWidth(message.isEmpty()?(hit==null?"Select infrastructure belonging to your connected core.":"Inspecting..."):message,w-18),x+8,y+h-23,TechUi.AMBER,false);
        super.render(g,mx,my,partial);
    }
}
