package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

final class ScannerScreen extends TabletScreen {
    private int x,y,w,h,page;
    ScannerScreen(){super(Component.literal("Material Scanner"));}
    @Override protected void init(){
        w=Math.min(260,width-8);h=Math.min(216,height-8);x=(width-w)/2;y=(height-h)/2;
        addRenderableWidget(TechUi.button(Component.literal("Scan aimed block"),b->PacketDistributor.sendToServer(new MaterialScanCommand(-1))).bounds(x+8,y+24,125,18).build());
        addRenderableWidget(TechUi.button(Component.literal("Back"),b->minecraft.setScreen(new PhoneScreen())).bounds(x+w-54,y+24,46,18).build());
        addRenderableWidget(TechUi.button(Component.literal("<"),b->page=Math.max(0,page-1)).bounds(x+8,y+h-24,22,18).build());
        addRenderableWidget(TechUi.button(Component.literal(">"),b->page++).bounds(x+w-30,y+h-24,22,18).build());
    }
    private int gridX(){return x+8;}
    private int gridY(){return y+58;}
    private int rows(){return Math.max(1,(h-145)/11);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawString(font,"MATERIAL SCANNER",x+8,y+8,TechUi.ACCENT,false);
        g.drawString(font,"Click a carried sample to scan it.",x+8,y+46,TechUi.MUTED,false);
        if(minecraft.player==null)return;
        for(int i=0;i<36;i++){
            int xx=gridX()+18*(i%9),yy=gridY()+18*(i/9);
            TechUi.slot(g,xx,yy,18,18,mx>=xx&&mx<xx+18&&my>=yy&&my<yy+18);
            var stack=minecraft.player.getInventory().getItem(i);g.renderItem(stack,xx+1,yy+1);
        }
        var entries=MaterialScans.entries(ControllerClient.held(minecraft));
        int listY=gridY()+75;
        page=Math.clamp(page,0,Math.max(0,(entries.size()-1)/rows()));
        for(int i=0;i<rows()&&page*rows()+i<entries.size();i++){
            var id=entries.get(page*rows()+i);g.drawString(font,font.plainSubstrByWidth(id,w-16),x+8,listY+i*11,TechUi.TEXT,false);
        }
        g.drawCenteredString(font,entries.size()+" discoveries | "+(page+1),x+w/2,y+h-19,TechUi.MUTED);
        super.render(g,mx,my,partial);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        if(button==0&&mx>=gridX()&&mx<gridX()+162&&my>=gridY()&&my<gridY()+72){int slot=(int)((my-gridY())/18)*9+(int)((mx-gridX())/18);PacketDistributor.sendToServer(new MaterialScanCommand(slot));return true;}
        return false;
    }
}
