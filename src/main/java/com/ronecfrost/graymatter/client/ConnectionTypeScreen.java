package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Infrastructure type is selected before endpoint or path editing. */
final class ConnectionTypeScreen extends TabletScreen {
    private LogisticsSnapshot snapshot;private final int folder;private int x,y,w,h;private String message="";
    ConnectionTypeScreen(LogisticsSnapshot snapshot,int folder){super(Component.literal("New infrastructure"));this.snapshot=snapshot;this.folder=folder;}
    private Button button(String label,int x,int y,int w,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(label),b->f.run()).bounds(x,y,w,23).build());}
    @Override protected void init(){
        w=Math.min(310,width-8);h=Math.min(200,height-8);x=(width-w)/2;y=(height-h)/2;
        button("Back",x+8,y+7,48,()->navigateBack());
        for(var type:ConduitType.values()){
            boolean unlocked=snapshot!=null&&(type==ConduitType.ITEMS?snapshot.tubeUnlocked():(snapshot.utilityMask()&(1<<type.ordinal()))!=0)||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),type.research());
            String price=type==ConduitType.DATA?"Copper / 8":type==ConduitType.POWER?"Copper / 4":"Steel / 2";
            var b=button(type.label+(unlocked?" | "+price:" | Research locked"),x+12,y+41+type.ordinal()*29,w-24,()->PacketDistributor.sendToServer(new LogisticsCommand(32,type.ordinal(),BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,type.token,16,folder,0,true,40)));
            b.active=unlocked&&snapshot!=null&&snapshot.editable();
        }
    }
    void receive(LogisticsSnapshot s){snapshot=s;message=s.status();if(message.equals("Draft ready"))minecraft.setScreen(new LogisticsScreen(s.draft()));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void navigateBack(){minecraft.setScreen(new LogisticsScreen());}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,"NEW CONNECTION",x+w/2,y+14,TechUi.ACCENT);
        g.drawString(font,font.plainSubstrByWidth(message.isEmpty()?"Choose a material-backed connection type.":message,w-20),x+10,y+h-24,TechUi.MUTED,false);
        super.render(g,mx,my,partial);
    }
}
