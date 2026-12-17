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

public final class NetworkScreen extends Screen{
    private List<CoreList.Entry> entries=List.of();
    private String linked="Searching...";
    private boolean received;
    private int page,x,y,w,h;
    public NetworkScreen(){super(Component.literal("Local Networks"));}
    private void request(int action,BlockPos pos){PacketDistributor.sendToServer(new CoreCommand(action,pos,""));}
    public static void receive(CoreList result){
        if(Minecraft.getInstance().screen instanceof NetworkScreen screen){
            screen.entries=result.entries();screen.linked=result.linked();screen.received=true;screen.rebuildWidgets();
        }
    }
    private Button button(String t,int x,int y,int w,Runnable fn){return addRenderableWidget(Button.builder(Component.literal(t),b->fn.run()).bounds(x,y,w,20).build());}
    @Override protected void init(){
        w=Math.min(318,width-12);h=Math.min(220,height-12);x=(width-w)/2;y=(height-h)/2;
        int rows=Math.max(1,(h-82)/23);page=Math.min(page,Math.max(0,(entries.size()-1)/rows));
        button("Back",x+8,y+8,47,()->minecraft.setScreen(new ToolWheel()));
        button("Refresh",x+w-112,y+8,52,()->request(1,BlockPos.ZERO));
        button("Unlink",x+w-57,y+8,49,()->request(3,BlockPos.ZERO));
        for(int i=0;i<rows&&i+page*rows<entries.size();i++){
            var e=entries.get(i+page*rows);String label=e.name()+" | "+e.pos().toShortString()+(e.creative()?" | Creative":e.energy()>0?" | Online":" | No power");
            button(font.plainSubstrByWidth(label,w-24),x+8,y+54+i*23,w-16,()->request(2,e.pos()));
        }
        button("<",x+8,y+h-26,36,()->{page--;rebuildWidgets();}).active=page>0;
        button(">",x+w-44,y+h-26,36,()->{page++;rebuildWidgets();}).active=(page+1)*rows<entries.size();
        if(!received){received=true;if(ControllerItem.ready(ControllerClient.held(minecraft)))request(1,BlockPos.ZERO);else linked="Charge the tablet first";}
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g,mx,my,partial);
        g.fill(x,y,x+w,y+h,0xff18222a);g.fill(x,y,x+w,y+2,0xff78d4dc);
        g.drawString(font,"LOCAL NETWORKS",x+61,y+14,0x9be5e9,false);
        g.drawString(font,font.plainSubstrByWidth("Linked: "+linked,w-16),x+8,y+33,0xffffff,false);
        if(entries.isEmpty())g.drawString(font,"No cores discovered within 64 blocks",x+8,y+66,0xbfcbd0,false);
        super.render(g,mx,my,partial);
    }
}
