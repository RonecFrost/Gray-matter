package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/** Machine blueprints: place researched machinery directly from portable nanite supplies. */
final class MachinesScreen extends TabletScreen {
    private Direction intake;private String status="";private int x,y,w,h;private Button form,revert,orientation;private boolean allowed;
    MachinesScreen(){this(Direction.DOWN);}
    MachinesScreen(Direction intake){super(Component.literal("Machines"));this.intake=intake;}
    void receive(LogisticsSnapshot p){allowed=p.editable()&&(p.utilityMask()&16)!=0;status=p.status();}
    private Button button(String name,int bx,int by,int bw,Runnable action){return addRenderableWidget(TechUi.button(Component.literal(name),b->action.run()).bounds(bx,by,bw,20).build());}
    @Override protected void init(){
        w=Math.min(292,width-8);h=Math.min(188,height-8);x=(width-w)/2;y=(height-h)/2;
        button("Home",x+8,y+6,48,()->navigateBack());
        orientation=button("Intake: "+intake.getName(),x+8,y+91,w-16,()->{intake=Direction.values()[(intake.ordinal()+1)%6];});
        form=button("Place / reorient pump",x+8,y+117,w-16,()->LogisticsScreen.beginMachine(minecraft,intake,false));
        revert=button("Revert to nanomaterial",x+8,y+141,w-16,()->LogisticsScreen.beginMachine(minecraft,intake,true));
        PacketDistributor.sendToServer(LogisticsCommand.simple(29,0));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void navigateBack(){minecraft.setScreen(new PhoneScreen());}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,"MACHINES",x+w/2,y+12,TechUi.ACCENT);
        TechUi.slot(g,x+8,y+36,28,28,false);g.renderItem(new ItemStack(Items.WATER_BUCKET),x+14,y+42);
        g.drawString(font,"FLUID PUMP",x+42,y+38,TechUi.TEXT,false);
        g.drawString(font,allowed?"Blueprint unlocked | 1 nanite":"Research Fluid pump first",x+42,y+50,allowed?TechUi.GREEN:TechUi.AMBER,false);
        g.drawString(font,"Place directly | Stock: "+Supplies.display(minecraft.player),x+8,y+70,TechUi.MUTED,false);
        g.drawString(font,"All faces except intake are outlets.",x+8,y+80,TechUi.MUTED,false);
        orientation.setMessage(Component.literal("Intake: "+intake.getName()+(intake==Direction.DOWN?" | Top outlet":"")));
        form.active=allowed;revert.active=allowed;orientation.active=allowed;
        g.drawString(font,font.plainSubstrByWidth(status,w-16),x+8,y+h-15,TechUi.AMBER,false);
        super.render(g,mx,my,partial);
    }
}
