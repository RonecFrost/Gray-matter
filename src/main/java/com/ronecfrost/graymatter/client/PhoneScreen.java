package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class PhoneScreen extends Screen {
    private record App(String name, ResearchProject program,ItemStack icon,Runnable open){}
    private final List<App> apps=new ArrayList<>();
    private List<CoreList.Entry> networks=List.of();
    private String linked="Not connected",home="No home core",query="";
    private boolean drawer,waiting,auto,network;private int clock;private long availablePrograms;private ResearchProject upgrade;
    private int x,y,w,h,cols,cellW,cellH,netPage,netRows;
    private EditBox search;
    public PhoneScreen(){super(Component.literal("Nanite Tablet"));}
    private ItemStack tablet(){return ControllerClient.held(minecraft);}
    private boolean ready(){return ControllerItem.ready(tablet());}
    private void request(int action,BlockPos pos){if(ready()){waiting=true;PacketDistributor.sendToServer(new CoreCommand(action,pos,""));}}
    public static void receive(CoreList m){
        if(Minecraft.getInstance().screen instanceof PhoneScreen p){
            p.networks=m.entries();p.linked=m.linked();p.waiting=false;p.netPage=0;
            p.home=ControllerItem.home(p.tablet());p.auto=ControllerItem.autoConnect(p.tablet());
        }
    }
    private ResearchProject availableUpgrade(){
        var next=ControllerItem.nextUpgrade(tablet());
        return next!=null&&(ControllerItem.networkPrograms(minecraft.player,tablet())&next.bit())!=0?next:null;
    }
    private void push(String name,ResearchProject program,ItemStack icon,Runnable fn){if(program==null||ControllerItem.allows(minecraft.player,tablet(),program))apps.add(new App(name,program,icon,fn));}
    private void app(String name,ResearchProject program,ToolWheel.Page page){push(name,program,new ItemStack(program.iconItem()),()->minecraft.setScreen(new ToolWheel(page)));}
    @Override protected void init(){
        w=Math.min(286,width-8);h=Math.min(240,height-8);x=(width-w)/2;y=(height-h)/2;
        var stack=tablet();linked=ControllerItem.linked(stack);home=ControllerItem.home(stack);auto=ControllerItem.autoConnect(stack);network=ControllerItem.hasNetwork(minecraft.player,stack);availablePrograms=ControllerItem.accessiblePrograms(minecraft.player,stack);upgrade=availableUpgrade();
        addRenderableWidget(TechUi.button(Component.literal(drawer?"Apps":"Networks v"),b->{if(search!=null)query=search.getValue();drawer=!drawer;rebuildWidgets();if(drawer)request(1,BlockPos.ZERO);}).bounds(x+w-94,y+7,85,20).build());
        addRenderableWidget(TechUi.button(Component.literal("Close"),b->onClose()).bounds(x+8,y+h-25,46,18).build());
        if(drawer){
            search=addRenderableWidget(new EditBox(font,x+8,y+34,w-16,18,Component.literal("Search networks")));
            search.setMaxLength(60);search.setTextColor(TechUi.TEXT);search.setValue(query);search.setResponder(s->{query=s;netPage=0;});search.setHint(Component.literal("Search name or coordinates"));
            int bw=(w-24)/3;
            netRows=Math.max(1,(h-112)/31);
            addRenderableWidget(TechUi.button(Component.literal("Scan"),b->request(1,BlockPos.ZERO)).bounds(x+8,y+h-50,bw,18).build());
            addRenderableWidget(TechUi.button(Component.literal("Unlink"),b->request(3,BlockPos.ZERO)).bounds(x+12+bw,y+h-50,bw,18).build());
            addRenderableWidget(TechUi.button(Component.literal("Auto "+(auto?"ON":"OFF")),b->{request(5,BlockPos.ZERO);auto=!auto;b.setMessage(Component.literal("Auto "+(auto?"ON":"OFF")));}).bounds(x+16+2*bw,y+h-50,bw,18).build());
            addRenderableWidget(TechUi.button(Component.literal("<"),b->netPage=Math.max(0,netPage-1)).bounds(x+w-58,y+h-25,22,18).build());
            addRenderableWidget(TechUi.button(Component.literal(">"),b->netPage=Math.min(Math.max(0,(filtered().size()-1)/netRows),netPage+1)).bounds(x+w-32,y+h-25,22,18).build());
            return;
        }
        search=null;
        if(upgrade!=null)addRenderableWidget(TechUi.button(Component.literal("Upgrade "+MemorySize.format((long)MemorySize.TIER1<<(upgrade.tabletTier()-1))),b->{
            PacketDistributor.sendToServer(new CoreCommand(6,BlockPos.ZERO,""));minecraft.setScreen(null);
        }).bounds(x+w-96,y+h-25,88,18).build());
        apps.clear();
        if(network)push("Logistics",null,new ItemStack(Items.HOPPER),()->minecraft.setScreen(new LogisticsScreen()));
        app("Build",ResearchProject.BUILD,ToolWheel.Page.BUILD);
        if(network)push("Machines",ResearchProject.BUILD,new ItemStack(Items.PISTON),()->minecraft.setScreen(new MachinesScreen()));
        app("Placement",ResearchProject.PLACEMENT,ToolWheel.Page.PLACEMENT);
        app("Mining",ResearchProject.MINING,ToolWheel.Page.MINING);
        push("Areas",ResearchProject.BUILD,new ItemStack(Items.COMPASS),()->minecraft.setScreen(new ToolWheel(ToolWheel.Page.AREAS)));
        push("Select",ResearchProject.BUILD,new ItemStack(Items.COMPASS),()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);});
        app("Gather",ResearchProject.GATHER,ToolWheel.Page.GATHER);
        app("Blueprints",ResearchProject.BLUEPRINTS,ToolWheel.Page.BLUEPRINTS);
        app("Movement",ResearchProject.MOVEMENT,ToolWheel.Page.MOVEMENT);
        push("Mimic",ResearchProject.APPEARANCE,new ItemStack(Items.GLASS),()->minecraft.setScreen(new MimicPalette(null,null)));
        push("State brush",ResearchProject.STATE,new ItemStack(Items.REPEATER),()->minecraft.setScreen(new PropertyPad(List.of(),ToolWheel.Page.BUILD)));
        cols=3;int rows=Math.max(1,(apps.size()+cols-1)/cols);
        cellW=Math.min(76,(w-24)/cols);cellH=Math.min(43,Math.max(26,(h-83)/rows));
        int left=x+(w-cols*cellW)/2;
        for(int i=0;i<apps.size();i++){
            final App app=apps.get(i);
            addRenderableWidget(new Tile(left+(i%cols)*cellW+2,y+49+(i/cols)*cellH,cellW-4,cellH-3,app));
        }
    }
    private List<CoreList.Entry> filtered(){
        String q=query.toLowerCase(Locale.ROOT).trim();
        return networks.stream().filter(e->(e.name()+" "+e.pos().toShortString()).toLowerCase(Locale.ROOT).contains(q)).toList();
    }
    private final class Tile extends Button{
        final App app;
        Tile(int x,int y,int w,int h,App app){super(x,y,w,h,Component.literal(app.name),b->app.open.run(),s->s.get());this.app=app;}
        @Override public void renderWidget(GuiGraphics g,int mx,int my,float part){
            int bx=getX(),by=getY(),bw=getWidth(),bh=getHeight();
            TechUi.slot(g,bx,by,bw,bh,isHoveredOrFocused());
            g.renderItem(app.icon,bx+bw/2-8,by+3);
            g.drawCenteredString(font,font.plainSubstrByWidth(app.name,bw-4),bx+bw/2,by+bh-11,TechUi.TEXT);
        }
    }
    @Override public void tick(){if(++clock%10==0){var stack=tablet();boolean available=ControllerItem.hasNetwork(minecraft.player,stack);linked=available?ControllerItem.linked(stack):"Not connected";home=ControllerItem.home(stack);if(!drawer&&(available!=network||availablePrograms!=ControllerItem.accessiblePrograms(minecraft.player,stack)||upgrade!=availableUpgrade()))rebuildWidgets();}}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawString(font,"NANITE TABLET",x+8,y+8,TechUi.ACCENT,false);
        var stack=tablet();String power=stack.getItem() instanceof ControllerItem c&&c.unlocksAllPrograms()?"Unlimited":ControllerItem.energy(stack)+" FE";
        g.drawString(font,font.plainSubstrByWidth(power+" | "+MemorySize.format(ControllerItem.storageUsed(stack))+" / "+MemorySize.format(ControllerItem.storageCapacity(stack)),w-110),x+8,y+19,TechUi.MUTED,false);
        if(drawer){
            List<CoreList.Entry> list=filtered();netPage=Math.clamp(netPage,0,Math.max(0,(list.size()-1)/netRows));
            String info=waiting?"Scanning / connecting...":"Home: "+home;
            g.drawString(font,font.plainSubstrByWidth(info,w-16),x+8,y+56,TechUi.MUTED,false);
            for(int i=0;i<netRows&&netPage*netRows+i<list.size();i++){
                var e=list.get(netPage*netRows+i);int yy=y+68+i*31;
                boolean active=linked.endsWith(" "+e.pos().toShortString()),favorite=home.endsWith(" "+e.pos().toShortString());
                TechUi.strip(g,x+8,yy,w-16,28,active);
                g.drawString(font,font.plainSubstrByWidth(e.name(),w-110),x+13,yy+3,active?TechUi.ACCENT:TechUi.TEXT,false);
                String detail=e.pos().toShortString()+" | "+(e.creative()?"Creative":e.energy()+" FE");
                g.drawString(font,font.plainSubstrByWidth(detail,w-109),x+13,yy+15,TechUi.MUTED,false);
                TechUi.slot(g,x+w-91,yy+5,46,18,false);TechUi.slot(g,x+w-40,yy+5,29,18,favorite);
                g.drawCenteredString(font,active?"Linked":"Link",x+w-68,yy+10,TechUi.TEXT);
                g.drawCenteredString(font,"Home",x+w-26,yy+10,favorite?TechUi.ACCENT:TechUi.TEXT);
            }
            if(list.isEmpty()&&!waiting)g.drawString(font,ready()?"No matching networks":"Hold a charged tablet",x+12,y+80,TechUi.AMBER,false);
            g.drawCenteredString(font,(netPage+1)+"/"+Math.max(1,(list.size()+netRows-1)/netRows),x+w/2,y+h-19,TechUi.MUTED);
        }else{
            long shared=ControllerItem.networkPrograms(minecraft.player,stack)&~ControllerItem.programs(stack);
            String suffix=network?" | "+Long.bitCount(shared)+" shared":"";
            g.drawString(font,font.plainSubstrByWidth("Link: "+linked,w-16-font.width(suffix))+suffix,x+8,y+34,TechUi.MUTED,false);
            if(apps.isEmpty())g.drawCenteredString(font,"Connect to a core or install programs",x+w/2,y+118,TechUi.MUTED);
            g.drawCenteredString(font,font.plainSubstrByWidth("Nanites: "+Supplies.display(minecraft.player),upgrade==null?w-110:w-156),upgrade==null?x+w/2:x+54+(w-150)/2,y+h-18,TechUi.TEXT);
        }
        super.render(g,mx,my,partial);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        if(drawer&&button==0&&mx>=x+8&&mx<x+w-8&&my>=y+68&&my<y+68+netRows*31){
            var list=filtered();int i=(int)((my-y-68)/31)+netPage*netRows;
            if(i<list.size()){
                var e=list.get(i);if(mx>=x+w-40)request(4,e.pos());else request(2,e.pos());return true;
            }
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(drawer&&dy!=0){netPage=Math.clamp(netPage+(dy>0?-1:1),0,Math.max(0,(filtered().size()-1)/netRows));return true;}
        return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(ControllerClient.MENU.matches(key,scan)&&!drawer){onClose();return true;}
        return super.keyPressed(key,scan,mods);
    }
}

