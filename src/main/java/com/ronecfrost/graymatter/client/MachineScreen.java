package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class MachineScreen extends AbstractContainerScreen<MachineMenu> {
    private static final int INK=0x404040, GREEN=0xff4eaa63, RED=0xffdb5247, BLUE=0xff579fd0;
    private EditBox coreName;
    private boolean nameLoaded;
    public MachineScreen(MachineMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);imageWidth=176;imageHeight=menu.rowsTop+82;inventoryLabelY=menu.rowsTop-11;
    }
    @Override protected void init(){
        super.init();
        if(!menu.recovery&&(menu.kind==Industry.Kind.CORE||menu.kind==Industry.Kind.CREATIVE_CORE)){
            coreName=addRenderableWidget(new EditBox(font,leftPos+8,topPos+28,112,18,Component.literal("Network name")));
            coreName.setMaxLength(24);coreName.setFilter(s->s.chars().allMatch(c->c>=32&&c<127));nameLoaded=false;
            addRenderableWidget(Button.builder(Component.literal("Save"),b->PacketDistributor.sendToServer(new CoreCommand(0,net.minecraft.core.BlockPos.ZERO,coreName.getValue()))).bounds(leftPos+124,topPos+28,44,18).build());
        }
    }
    @Override protected void containerTick(){
        super.containerTick();
        if(coreName!=null&&!nameLoaded&&!menu.coreName().isEmpty()){coreName.setValue(menu.coreName());nameLoaded=true;}
    }
    private void rectangle(GuiGraphics g,int x,int y,int w,int h,int color){g.fill(leftPos+x,topPos+y,leftPos+x+w,topPos+y+h,color);}
    private void bevel(GuiGraphics g,int x,int y,int w,int h){
        rectangle(g,x,y,w,h,0xff8b8b8b);rectangle(g,x+1,y+1,w-1,h-1,0xffffffff);rectangle(g,x+1,y+1,w-2,h-2,0xffb7b7b7);
    }
    private void caption(GuiGraphics g,String t,int x,int y){g.drawString(font,t,leftPos+x,topPos+y,INK,false);}
    private void shortCaption(GuiGraphics g,String t,int x,int y,int w){caption(g,font.plainSubstrByWidth(t,w),x,y);}
    private void bar(GuiGraphics g,int x,int y,int w,int h,int n,int max,int color){
        bevel(g,x,y,w,h);rectangle(g,x+2,y+2,w-4,h-4,0xff30383c);
        int filled=max<=0?0:(int)Math.round((h-4)*Math.clamp(n/(double)max,0,1));
        if(filled>0)rectangle(g,x+2,y+h-2-filled,w-4,filled,color);
    }
    private static String fmt(int n){return String.format(Locale.ROOT,"%,d",n);}
    private int v(int i){return menu.value(i);}
    private boolean is(Industry.Kind... kinds){return Arrays.asList(kinds).contains(menu.kind);}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        rectangle(g,0,0,imageWidth,imageHeight,0xff202020);
        rectangle(g,1,1,imageWidth-2,imageHeight-2,0xff555555);
        rectangle(g,2,2,imageWidth-4,imageHeight-4,0xffc6c6c6);
        rectangle(g,3,3,imageWidth-6,1,0xffeeeeee);
        for(var slot:menu.slots)bevel(g,slot.x-1,slot.y-1,18,18);
        if(menu.recovery){caption(g,"Remove saved items",8,44);return;}
        if(is(Industry.Kind.BURNER,Industry.Kind.CREATIVE_BURNER)){
            caption(g,"Fuel",20,26);caption(g,"Charge",72,26);caption(g,"Power",127,26);
            bar(g,146,37,15,37,v(MachineMenu.ENERGY),64000,RED);
            bar(g,43,39,9,18,v(MachineMenu.BURN),1600,0xffe79939);
            caption(g,v(MachineMenu.ACTIVE)>0?"Burning":"Idle",10,62);
            caption(g,fmt(v(MachineMenu.ENERGY))+" FE",66,62);
        }else if(is(Industry.Kind.RACK)){
            for(int i=0;i<4;i++)caption(g,Integer.toString(i+1),4,24+i*19);
            caption(g,v(MachineMenu.ACTIVE)>0?"Powered":"Offline",39,20);
            caption(g,"CPU: "+v(MachineMenu.CPU),39,34);
            caption(g,"RAM: "+v(MachineMenu.MEMORY),39,46);
            caption(g,"Compute: "+fmt(v(MachineMenu.ACTIVE)>0?v(MachineMenu.CPU)*1000:0)+"/s",39,58);
            caption(g,"Memory: "+fmt(v(MachineMenu.MEMORY)*1024),39,70);
            caption(g,"Transfer: 0 B/s",39,82);
            bar(g,151,19,15,70,v(MachineMenu.ENERGY),64000,RED);
        }else if(is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)){
            caption(g,"Feed",11,18);caption(g,"Tin",55,18);caption(g,"Materials",82,18);caption(g,"FE",154,18);
            bar(g,81,30,14,36,v(MachineMenu.MATERIAL),4096,GREEN);
            bar(g,154,30,13,36,v(MachineMenu.ENERGY),64000,RED);
            bar(g,75,30,6,18,v(MachineMenu.TIN),32768,BLUE);
            rectangle(g,100,33,49,6,0xff707070);rectangle(g,100,33,(int)(49*Math.clamp(v(MachineMenu.PROGRESS)/100.0,0,1)),6,0xff74c4d0);
            caption(g,fmt(v(MachineMenu.MATERIAL))+"/4096",98,44);
            String content=v(MachineMenu.MATERIAL)==0?"Empty":v(MachineMenu.MATERIALS+3)>0?"Mixed":BuiltInRegistries.ITEM.byId(v(MachineMenu.MATERIALS)).getDescription().getString();
            shortCaption(g,content,98,55,51);
            caption(g,"Tank in",8,67);caption(g,"Tank out",49,67);caption(g,"Nanites out",101,67);
            caption(g,fmt(v(MachineMenu.NANITES))+" N",100,100);
            caption(g,fmt(v(MachineMenu.ENERGY))+" FE",8,100);
        }else if(is(Industry.Kind.PORT)){
            caption(g,v(MachineMenu.CONNECTED)>0?v(MachineMenu.CONNECTED)+" connected tank(s)":"No adjacent tank",8,18);
            caption(g,"Nanites: "+fmt(v(MachineMenu.PORT_N)),8,31);
            int type=v(MachineMenu.PORT_TYPE);
            String label=type<0?"Multiple materials":type==0?"Materials":BuiltInRegistries.ITEM.byId(type).getDescription().getString();
            shortCaption(g,label+": "+fmt(v(MachineMenu.PORT_M)),8,45,130);
            bar(g,150,17,15,33,v(MachineMenu.PORT_N),v(MachineMenu.PORT_N_CAP),BLUE);
            bar(g,150,53,15,38,v(MachineMenu.PORT_M),v(MachineMenu.PORT_M_CAP),GREEN);
            caption(g,"Deposit",13,56);caption(g,"Withdraw",68,56);
        }else{
            caption(g,"Network name",8,18);caption(g,"Signal: 64 blocks",8,53);
            caption(g,is(Industry.Kind.CREATIVE_CORE)?"Creative | unlimited":fmt(v(MachineMenu.ENERGY))+" / 64,000 FE",8,65);
            bar(g,151,49,15,24,v(MachineMenu.ENERGY),64000,RED);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g,mx,my,partial);
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
        int x=mx-leftPos,y=my-topPos;
        List<Component> lines=new ArrayList<>();
        if(!menu.recovery&&is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)&&x>=81&&x<=149&&y>=30&&y<=66){
            lines.add(Component.literal("Internal materials: "+fmt(v(MachineMenu.MATERIAL))+" / 4,096"));
            for(int i=0;i<8;i++){int id=v(MachineMenu.MATERIALS+i*2),n=v(MachineMenu.MATERIALS+i*2+1);if(n>0)lines.add(Component.literal(BuiltInRegistries.ITEM.byId(id).getDescription().getString()+": "+fmt(n)));}
        }else if(!menu.recovery&&is(Industry.Kind.PORT)&&x>=150&&x<=165&&y>=17&&y<=91){
            lines.add(Component.literal(y<51?"Nanites: "+fmt(v(MachineMenu.PORT_N))+" / "+fmt(v(MachineMenu.PORT_N_CAP)):"Materials: "+fmt(v(MachineMenu.PORT_M))+" / "+fmt(v(MachineMenu.PORT_M_CAP))));
        }else if(!menu.recovery&&x>=146&&x<=167&&y>=19&&y<=90)lines.add(Component.literal(fmt(v(MachineMenu.ENERGY))+" / 64,000 FE"));
        if(!lines.isEmpty())g.renderComponentTooltip(font,lines,mx,my);
    }
}
