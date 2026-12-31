package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Ghost filter: sample an actual inventory slot; the server resolves its canonical identity without consuming it. */
final class CourierFilterScreen extends TabletScreen{
    private RouteDraft draft;private int x,y,w,h,columns,rows;private boolean waiting;private String message="";
    CourierFilterScreen(RouteDraft draft){super(Component.literal("Courier filter"));this.draft=draft;}
    private Button button(String label,int bx,int by,int bw,Runnable action){return addRenderableWidget(TechUi.button(Component.literal(label),b->action.run()).bounds(bx,by,bw,19).build());}
    @Override protected void init(){
        waiting=false;
        w=Math.min(330,width-12);h=Math.min(235,height-12);x=(width-w)/2;y=(height-h)/2;
        columns=9;rows=(minecraft.player.getInventory().getContainerSize()+columns-1)/columns;
        button("Back",x+8,y+7,50,()->navigateBack());button("Any",x+w-66,y+h-28,58,()->choose(-1));
    }
    private int slot(double mx,double my){
        int left=x+(w-columns*22)/2,top=y+56;
        if(mx<left||my<top||mx>=left+columns*22||my>=top+rows*22)return -1;
        int index=(int)(my-top)/22*columns+(int)(mx-left)/22;return index<minecraft.player.getInventory().getContainerSize()?index:-1;
    }
    private void choose(int i){if(waiting)return;waiting=true;PacketDistributor.sendToServer(LogisticsCommand.simple(i<0?14:13,i));}
    void receive(LogisticsSnapshot response){
        draft=response.draft();
        if(response.status().equals("Filter selected")){minecraft.setScreen(new LogisticsScreen(draft));return;}
        if(!response.status().isBlank()&&!response.status().equals("Draft saved")){waiting=false;message=response.status();}
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        int i=slot(mx,my);if(button==0&&i>=0&&!minecraft.player.getInventory().getItem(i).isEmpty()){choose(i);return true;}return false;
    }
    private void navigateBack(){if(!waiting)minecraft.setScreen(new LogisticsScreen(draft));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,"COURIER FILTER",x+w/2,y+13,TechUi.ACCENT);
        g.drawString(font,CourierMaterial.isBulk(draft.filter())?"Choose a material sample (ore, raw, ingot, nugget).":"Choose an item from your inventory.",x+8,y+34,TechUi.TEXT,false);
        int left=x+(w-columns*22)/2,top=y+56,hover=slot(mx,my);
        for(int i=0;i<minecraft.player.getInventory().getContainerSize();i++){
            int xx=left+(i%columns)*22,yy=top+(i/columns)*22;
            g.fill(xx,yy,xx+21,yy+21,i==hover?0xff294452:TechUi.PANEL);
            ItemStack stack=minecraft.player.getInventory().getItem(i);if(!stack.isEmpty()){g.renderItem(stack,xx+2,yy+2);g.renderItemDecorations(font,stack,xx+2,yy+2);}
        }
        g.drawString(font,font.plainSubstrByWidth(message.isEmpty()?"Sample is not consumed.":message,w-82),x+8,y+h-21,TechUi.MUTED,false);
        super.render(g,mx,my,partial);
        if(hover>=0){var stack=minecraft.player.getInventory().getItem(hover);if(!stack.isEmpty())g.renderTooltip(font,stack,mx,my);}
    }
}
