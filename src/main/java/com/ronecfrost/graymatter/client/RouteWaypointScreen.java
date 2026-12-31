package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Ordered world-space routing nodes are saved in the current route draft. */
final class RouteWaypointScreen extends TabletScreen {
    private RouteDraft draft;private String status="";private int x,y,w,h,page,rows,selected=-1;private Button remove;
    RouteWaypointScreen(RouteDraft draft){super(Component.literal("Route waypoints"));this.draft=draft;}
    void receive(LogisticsSnapshot snapshot){draft=snapshot.draft();status=snapshot.status();selected=Math.min(selected,draft.waypoints().size()-1);page=Math.min(page,lastPage());}
    private void request(int action,int id){PacketDistributor.sendToServer(LogisticsCommand.simple(action,id));}
    private Button button(String name,int x,int y,int w,Runnable action){return addRenderableWidget(TechUi.button(Component.literal(name),b->action.run()).bounds(x,y,w,19).build());}
    private int lastPage(){return Math.max(0,(draft.waypoints().size()-1)/rows);}
    @Override protected void init(){
        w=Math.min(320,width-8);h=Math.min(230,height-8);x=(width-w)/2;y=(height-h)/2;rows=Math.max(1,(h-119)/16);
        button("Back",x+8,y+6,45,()->navigateBack());
        button("Place nodes",x+w-99,y+6,91,()->LogisticsScreen.beginSelection(minecraft,4,ConduitType.of(draft.filter()),draft,false));
        button("<",x+8,y+h-55,25,()->page=Math.max(0,page-1));
        button(">",x+37,y+h-55,25,()->page=Math.min(lastPage(),page+1));
        remove=button("Remove node",x+67,y+h-55,(w-78)/2,()->{if(selected>=0)request(27,selected);});
        button("Clear / Auto",x+71+(w-78)/2,y+h-55,(w-90)/2,()->request(28,0));
        button("Confirm path",x+8,y+h-25,w-16,()->navigateBack());request(0,0);
    }
    private void navigateBack(){minecraft.setScreen(new LogisticsScreen(draft));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&mx>=x+8&&mx<x+w-8&&my>=y+55&&my<y+55+rows*16){int i=page*rows+(int)(my-y-55)/16;if(i<draft.waypoints().size()){selected=i;return true;}}
        return super.mouseClicked(mx,my,button);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,"ROUTE PATH",x+w/2,y+12,TechUi.ACCENT);
        g.drawString(font,draft.waypoints().isEmpty()?"Automatic route":"Manual | "+draft.waypoints().size()+"/"+RouteDraft.MAX_WAYPOINTS+" nodes",x+8,y+34,TechUi.TEXT,false);
        g.drawString(font,font.plainSubstrByWidth("Input > ordered nodes > output",w-16),x+8,y+44,TechUi.MUTED,false);
        for(int n=0;n<rows&&page*rows+n<draft.waypoints().size();n++){int i=page*rows+n,yy=y+55+n*16;TechUi.strip(g,x+8,yy,w-16,15,i==selected);g.drawString(font,(i+1)+".  "+draft.waypoints().get(i).toShortString(),x+13,yy+3,TechUi.TEXT,false);}
        remove.active=selected>=0;
        g.drawString(font,font.plainSubstrByWidth(status.isBlank()?"Place nodes in world, then press R.":status,w-16),x+8,y+h-33,TechUi.AMBER,false);
        super.render(g,mx,my,partial);
    }
}
