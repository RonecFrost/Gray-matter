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

/** Vanilla-sized inventories, a consistent instrumentation layer, and exact server telemetry. */
public final class MachineScreen extends AbstractContainerScreen<MachineMenu> {
    private EditBox coreName;
    private boolean nameLoaded,programs; private int programPage,programClock;private LogisticsSnapshot programData;
    void receivePrograms(LogisticsSnapshot data){if(programs)programData=data;}
    private void queryPrograms(){PacketDistributor.sendToServer(LogisticsCommand.simple(8,0));}
    public MachineScreen(MachineMenu menu,Inventory inventory,Component title){
        super(menu,inventory,title);
        imageWidth=176;imageHeight=menu.rowsTop+82;inventoryLabelY=menu.rowsTop-11;
    }
    @Override protected void init(){
        super.init();coreName=null;
        if(!menu.recovery&&is(Industry.Kind.RACK)){
            addRenderableWidget(TechUi.button(Component.literal("Safe"),btn->thermalMode(0)).bounds(leftPos+8,topPos+136,49,15).build());
            addRenderableWidget(TechUi.button(Component.literal("Fast"),btn->thermalMode(1)).bounds(leftPos+60,topPos+136,49,15).build());
            addRenderableWidget(TechUi.button(Component.literal("Manual"),btn->thermalMode(2)).bounds(leftPos+112,topPos+136,55,15).build());
        }
        if(!menu.recovery&&is(Industry.Kind.CORE,Industry.Kind.CREATIVE_CORE)){
            if(programs){
                addRenderableWidget(TechUi.button(Component.literal("Core"),b->{programs=false;rebuildWidgets();}).bounds(leftPos+8,topPos+65,51,16).build());
                addRenderableWidget(TechUi.button(Component.literal("<"),b->programPage=Math.max(0,programPage-1)).bounds(leftPos+113,topPos+65,23,16).build());
                addRenderableWidget(TechUi.button(Component.literal(">"),b->{if(programData!=null)programPage=Math.min(Math.max(0,(programData.entries().size()-1)),programPage+1);}).bounds(leftPos+140,topPos+65,23,16).build());queryPrograms();return;
            }
            addRenderableWidget(TechUi.button(Component.literal("Programs"),b->{programs=true;programPage=0;rebuildWidgets();}).bounds(leftPos+8,topPos+75,68,16).build());
            addRenderableWidget(TechUi.button(Component.literal("Drives"),b->minecraft.setScreen(new DriveScreen(menu,this,""))).bounds(leftPos+80,topPos+75,64,16).build());
            coreName=addRenderableWidget(new EditBox(font,leftPos+8,topPos+29,112,18,Component.literal("Network name")));
            coreName.setMaxLength(24);coreName.setFilter(s->s.chars().allMatch(c->c>=32&&c<127));coreName.setTextColor(TechUi.TEXT);nameLoaded=false;
            addRenderableWidget(TechUi.button(Component.literal("Save"),b->PacketDistributor.sendToServer(new CoreCommand(0,net.minecraft.core.BlockPos.ZERO,coreName.getValue()))).bounds(leftPos+124,topPos+29,44,18).build());
        }
    }
    private void thermalMode(int mode){if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,mode);}
    @Override protected void containerTick(){
        super.containerTick();if(programs&&++programClock%20==0)queryPrograms();
        if(coreName!=null&&!nameLoaded&&!menu.coreName().isEmpty()){coreName.setValue(menu.coreName());nameLoaded=true;}
    }
    private void rect(GuiGraphics g,int x,int y,int w,int h,int color){g.fill(leftPos+x,topPos+y,leftPos+x+w,topPos+y+h,color);}
    private void text(GuiGraphics g,String s,int x,int y,int color){g.drawString(font,s,leftPos+x,topPos+y,color,false);}
    private void trim(GuiGraphics g,String s,int x,int y,int w,int color){text(g,font.plainSubstrByWidth(s,Math.max(0,w)),x,y,color);}
    private void label(GuiGraphics g,String s,int x,int y){text(g,s,x,y,TechUi.MUTED);}
    private void value(GuiGraphics g,String s,int x,int y){text(g,s,x,y,TechUi.TEXT);}
    private void bar(GuiGraphics g,int x,int y,int w,int h,int n,int max,int color,boolean vertical){
        TechUi.meter(g,leftPos+x,topPos+y,w,h,n,max,color,vertical);
    }
    private void materialBar(GuiGraphics g,int x,int y,int w,int h){
        rect(g,x,y,w,h,0xff27333d);int total=Math.max(4096,v(MachineMenu.MATERIAL)),used=0;
        for(int i=0;i<8;i++){
            int id=v(MachineMenu.MATERIALS+2*i),n=v(MachineMenu.MATERIALS+2*i+1);
            if(n<=0)continue;
            int a=used*w/total;used+=n;int b=used*w/total;
            String key=BuiltInRegistries.ITEM.getKey(BuiltInRegistries.ITEM.byId(id)).toString();
            if(b>a)rect(g,x+a,y,b-a,h,0xff000000|TankRenderer.color(key));
        }
    }
    private static String rate(int n){return String.format(Locale.ROOT,"%.1f",n/10.0);}
    private static String fmt(int n){return String.format(Locale.ROOT,"%,d",n);}
    private int v(int i){return menu.value(i);}
    private boolean is(Industry.Kind... kinds){return Arrays.asList(kinds).contains(menu.kind);}
    private String materialLabel(){
        if(v(MachineMenu.MATERIAL)==0)return "Empty";
        if(v(MachineMenu.MATERIALS+3)>0)return "Mixed materials";
        return BuiltInRegistries.ITEM.byId(v(MachineMenu.MATERIALS)).getDescription().getString();
    }
    private String tankLabel(){
        int type=v(MachineMenu.PORT_TYPE);
        return type<0?"Multiple materials":type==0?"Materials":BuiltInRegistries.ITEM.byId(type).getDescription().getString();
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){g.fill(0,0,width,height,0x84070c13);renderBg(g,partial,mx,my);}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        // Keep the original 9-column inventory size and slot ordering.
        TechUi.panel(g,leftPos,topPos,imageWidth,imageHeight);
        rect(g,3,3,imageWidth-6,15,TechUi.PANEL);
        rect(g,3,18,imageWidth-6,1,TechUi.EDGE);
        rect(g,3,19,imageWidth-6,11,TechUi.BACK);
        rect(g,3,menu.rowsTop-14,imageWidth-6,imageHeight-menu.rowsTop+11,TechUi.PANEL);
        rect(g,7,menu.rowsTop-15,imageWidth-14,1,TechUi.EDGE);
        for(var slot:menu.slots)TechUi.slot(g,leftPos+slot.x-1,topPos+slot.y-1,18,18,false);
        if(menu.recovery)return;
        if(is(Industry.Kind.BURNER,Industry.Kind.CREATIVE_BURNER)){
            label(g,"FUEL",13,23);label(g,"TABLET",74,23);label(g,"FE",145,23);
            bar(g,40,37,10,18,v(MachineMenu.BURN),1600,TechUi.AMBER,true);
            bar(g,145,35,20,39,v(MachineMenu.ENERGY),64000,TechUi.BLUE,true);
            boolean burning=v(MachineMenu.ACTIVE)>0;
            text(g,is(Industry.Kind.CREATIVE_BURNER)?"CREATIVE":burning?"BURNING":"IDLE",9,58,burning?TechUi.AMBER:TechUi.MUTED);
            var charge=menu.slots.get(1).getItem();
            if(charge.getItem() instanceof ControllerItem){
                int n=ControllerItem.energy(charge);
                label(g,(n*100/ControllerItem.CAPACITY)+"% charge",66,58);
                bar(g,66,69,65,7,n,ControllerItem.CAPACITY,TechUi.ACCENT,false);
            }else label(g,"Insert tablet",66,58);
            value(g,fmt(v(MachineMenu.ENERGY))+" FE",9,70);
        }else if(is(Industry.Kind.RACK)){
            for(int i=0;i<4;i++)text(g,Integer.toString(i+1),4,29+i*19,TechUi.MUTED);
            int heat=v(MachineMenu.HEAT);
            String thermal=heat>=900?"OVERHEAT":heat>=750?"CRITICAL":heat>=500?"HOT":heat>=300?"WARM":"NORMAL";
            int color=heat>=750?0xffff5454:heat>=500?0xffff962f:heat>=300?TechUi.AMBER:TechUi.GREEN;
            String status=v(MachineMenu.THROTTLED)>0?"COOLING PAUSE":v(MachineMenu.CPU)==0&&v(MachineMenu.BROKEN_CPU)>0?"FAILED CPU":v(MachineMenu.ACTIVE)>0?"ONLINE":v(MachineMenu.CPU)+v(MachineMenu.MEMORY)>0?"NO POWER":"OFFLINE";
            text(g,status,35,23,status.equals("ONLINE")?TechUi.GREEN:status.equals("FAILED CPU")?TechUi.RED:TechUi.AMBER);
            if(v(MachineMenu.BROKEN_CPU)>0)text(g,"CPU "+v(MachineMenu.CPU)+" | "+v(MachineMenu.BROKEN_CPU)+" failed",35,35,TechUi.RED);
            else label(g,"CPU "+v(MachineMenu.CPU)+"  RAM "+v(MachineMenu.MEMORY),35,35);
            value(g,v(MachineMenu.CREATIVE_CPU)>0?"Instant":fmt(v(MachineMenu.COMPUTE))+" RU/min",35,46);
            label(g,v(MachineMenu.CREATIVE_MEMORY)>0?"Unlimited RAM":MemorySize.format(v(MachineMenu.MEMORY)*MemorySize.TIER1)+" RAM",35,57);
            text(g,thermal+" "+String.format(Locale.ROOT,"%.1f",heat/10.0)+"%",35,69,color);
            bar(g,35,80,108,5,heat,1000,color,false);
            label(g,"Heat "+rate(v(MachineMenu.HEATING))+" + "+rate(v(MachineMenu.RISING)),35,89);
            label(g,"Cooling "+rate(v(MachineMenu.COOLING))+" HU/s",52,100);
            label(g,"FANS",9,101);
            label(g,"Airflow "+v(MachineMenu.AIRFLOW)+"%",52,113);
            label(g,"Mode: "+switch(v(MachineMenu.THERMAL_MODE)){case 1->"Performance";case 2->"Manual";default->"Safe";},52,124);
            label(g,"FE",151,19);bar(g,151,27,14,56,v(MachineMenu.ENERGY),64000,TechUi.BLUE,true);
            
        }else if(is(Industry.Kind.DISASSEMBLER)){
            label(g,"ITEM",9,24);label(g,"NANITES",44,24);label(g,"TANK",87,24);label(g,"DRIVE",125,24);
            label(g,"Matter: "+fmt(v(MachineMenu.MATERIAL))+" / 4096 NM",9,58);
            trim(g,materialLabel(),9,69,150,TechUi.TEXT);materialBar(g,9,81,155,7);
            label(g,"Swarm: "+fmt(v(MachineMenu.NANITES))+" N",9,91);
            label(g,fmt(v(MachineMenu.ENERGY))+" FE",9,103);
            bar(g,115,101,49,8,v(MachineMenu.PROGRESS),20,TechUi.ACCENT,false);
        }else if(is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)){
            label(g,"FEED",9,22);label(g,"TIN",51,22);label(g,"IN",92,22);label(g,"OUT",129,22);
            rect(g,8,53,160,1,TechUi.EDGE);
            label(g,"MATERIAL",9,57);trim(g,materialLabel(),83,57,84,TechUi.ACCENT);
            value(g,fmt(v(MachineMenu.MATERIAL))+" / 4,096 NM",9,68);
            materialBar(g,103,65,64,10);
            label(g,"Tin "+fmt(v(MachineMenu.TIN))+" / 32,768",9,81);
            bar(g,115,79,32,8,v(MachineMenu.TIN),32768,TechUi.AMBER,false);
            label(g,fmt(v(MachineMenu.ENERGY))+" / 64k FE",9,92);
            bar(g,151,79,16,50,v(MachineMenu.ENERGY),64000,TechUi.BLUE,true);
            rect(g,8,104,139,1,TechUi.EDGE);
            label(g,"NANITE OUTPUT",38,109);value(g,fmt(v(MachineMenu.NANITES))+" N",38,121);
            bar(g,94,123,52,7,v(MachineMenu.PROGRESS),100,TechUi.ACCENT,false);
        }else if(is(Industry.Kind.PORT)){
            int connected=v(MachineMenu.CONNECTED);
            text(g,connected>0?connected+" tank cell(s) connected":"NO ADJACENT TANK",9,22,connected>0?TechUi.GREEN:TechUi.AMBER);
            if(v(MachineMenu.PORT_FLUID)>0){
                var fluid=BuiltInRegistries.FLUID.byId(v(MachineMenu.PORT_FLUID_TYPE));var id=BuiltInRegistries.FLUID.getKey(fluid);
                trim(g,id==null?"Liquid storage":id.getPath().replace('_',' '),9,36,155,TechUi.ACCENT);
                trim(g,fmt(v(MachineMenu.PORT_FLUID))+" / "+fmt(v(MachineMenu.PORT_FLUID_CAP))+" mB",9,48,155,TechUi.TEXT);
                bar(g,9,60,156,10,v(MachineMenu.PORT_FLUID),v(MachineMenu.PORT_FLUID_CAP),TechUi.BLUE,false);
            }else{
                label(g,"Nanites",9,34);trim(g,v(MachineMenu.PORT_N)==Integer.MAX_VALUE?"Unlimited":fmt(v(MachineMenu.PORT_N))+" / "+fmt(v(MachineMenu.PORT_N_CAP)),55,34,110,TechUi.TEXT);
                bar(g,9,45,156,8,v(MachineMenu.PORT_N),v(MachineMenu.PORT_N_CAP),TechUi.ACCENT,false);
                trim(g,tankLabel(),9,56,90,TechUi.GREEN);trim(g,v(MachineMenu.PORT_M)==Integer.MAX_VALUE?"Unlimited":fmt(v(MachineMenu.PORT_M))+" / "+fmt(v(MachineMenu.PORT_M_CAP)),94,56,72,TechUi.TEXT);
                bar(g,9,67,156,8,v(MachineMenu.PORT_M),v(MachineMenu.PORT_M_CAP),TechUi.GREEN,false);
            }
            label(g,"Deposit",9,85);label(g,"Withdraw",70,85);
            label(g,"Insert portable tanks to transfer",9,99);
        }else{
            if(programs){
                label(g,"CORE PROGRAMS",8,20);
                if(programData==null)label(g,"Loading...",8,34);
                else if(programData.entries().isEmpty())label(g,"No programs configured",8,34);
                else{programPage=Math.clamp(programPage,0,programData.entries().size()-1);var e=programData.entries().get(programPage);
                    trim(g,(ConduitType.of(e.filter())!=ConduitType.ITEMS?ConduitType.of(e.filter()).label+" ":e.request()?"Request ":e.tube()?"Tube ":"Courier ")+(programPage+1)+"/"+programData.entries().size()+" | "+(e.enabled()?"Active":"Paused"),8,32,160,TechUi.ACCENT);
                    trim(g,e.name()+" | "+(ConduitType.of(e.filter())!=ConduitType.ITEMS?e.status():e.batch()+"/trip"),8,43,160,TechUi.TEXT);
                    trim(g,(e.request()?"Network":e.from().toShortString())+" > "+e.to().toShortString(),8,54,160,TechUi.MUTED);}
                return;
            }
            label(g,"NETWORK NAME",8,20);label(g,"Range: 65 x 65 x 65",8,54);
            label(g,is(Industry.Kind.CREATIVE_CORE)?"Creative | unlimited":fmt(v(MachineMenu.ENERGY))+" / 64,000 FE",8,67);
            bar(g,150,51,15,28,v(MachineMenu.ENERGY),64000,TechUi.BLUE,true);
        }
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){
        g.drawString(font,font.plainSubstrByWidth(title.getString(),160),8,6,TechUi.ACCENT,false);
        g.drawString(font,playerInventoryTitle,8,inventoryLabelY,TechUi.MUTED,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        // AbstractContainerScreen renders its own background; never apply blur twice.
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
        int x=mx-leftPos,y=my-topPos;List<Component> lines=new ArrayList<>();
        if(menu.recovery||programs)return;
        if((is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)&&x>=8&&x<=168&&y>=53&&y<=75)||(is(Industry.Kind.DISASSEMBLER)&&x>=8&&x<=168&&y>=58&&y<=89)){
            lines.add(Component.literal("Internal materials: "+fmt(v(MachineMenu.MATERIAL))+" / 4,096 NM"));
            for(int i=0;i<8;i++){
                int id=v(MachineMenu.MATERIALS+i*2),n=v(MachineMenu.MATERIALS+i*2+1);
                if(n>0)lines.add(Component.literal(BuiltInRegistries.ITEM.byId(id).getDescription().getString()+": "+fmt(n)));
            }
        }else if(is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)&&x>=8&&x<=147&&y>=77&&y<=89){
            lines.add(Component.literal(fmt(v(MachineMenu.TIN))+" / 32,768 tin units"));
        }else if(is(Industry.Kind.FABRICATOR,Industry.Kind.CREATIVE_FABRICATOR)&&x>=94&&x<=146&&y>=120&&y<=131){
            lines.add(Component.literal("Fabrication progress: "+v(MachineMenu.PROGRESS)+"%"));
        }else if(is(Industry.Kind.PORT)&&x>=8&&x<=166&&y>=34&&y<=78){
            if(v(MachineMenu.PORT_FLUID)>0)lines.add(Component.literal("Fluid: "+fmt(v(MachineMenu.PORT_FLUID))+" / "+fmt(v(MachineMenu.PORT_FLUID_CAP))+" mB"));
            else lines.add(Component.literal(y<55?"Nanites: "+fmt(v(MachineMenu.PORT_N))+" / "+fmt(v(MachineMenu.PORT_N_CAP)):"Materials: "+fmt(v(MachineMenu.PORT_M))+" / "+fmt(v(MachineMenu.PORT_M_CAP))));
        }else if(is(Industry.Kind.BURNER,Industry.Kind.CREATIVE_BURNER)&&x>=40&&x<=50&&y>=37&&y<=55){
            lines.add(Component.literal("Remaining fuel: "+fmt(v(MachineMenu.BURN))+" ticks"));
        }else if(is(Industry.Kind.RACK)&&x>=35&&x<=145&&y>=69&&y<=130){
            lines.add(Component.literal("Heat generation + rising waste heat, in HU/s"));
            lines.add(Component.literal("Cooling depends on installed fans, power and airflow"));
            lines.add(Component.literal("Safe stops at Warm; Fast stops at Critical; Manual risks damage"));
        }else if(!is(Industry.Kind.PORT)&&x>=145&&x<=167&&y>=25&&y<=130){
            lines.add(Component.literal(fmt(v(MachineMenu.ENERGY))+" / 64,000 FE"));
        }
        if(!lines.isEmpty())g.renderComponentTooltip(font,lines,mx,my);
    }
}


