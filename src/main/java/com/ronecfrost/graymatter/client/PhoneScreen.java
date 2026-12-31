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
    private boolean drawer,waiting,auto,network,memoryDrawer;private int clock;private long availablePrograms;private ResearchProject upgrade;
    private int x,y,w,h,cols,cellW,cellH,netPage,netRows,appPage,appRows,pressed=-1,last=-1,memPage;
    private long lastClick;private boolean externalPresent;private boolean moved,swiping;private double downX,downY;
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
        pressed=-1;swiping=false;last=-1;
        w=Math.min(286,width-8);h=Math.min(240,height-8);x=(width-w)/2;y=(height-h)/2;
        var stack=tablet();externalPresent=ControllerItem.hasExternal(stack);linked=ControllerItem.linked(stack);home=ControllerItem.home(stack);auto=ControllerItem.autoConnect(stack);network=ControllerItem.hasNetwork(minecraft.player,stack);availablePrograms=ControllerItem.accessiblePrograms(minecraft.player,stack);upgrade=availableUpgrade();
        addRenderableWidget(TechUi.button(Component.literal(drawer?"Apps":"Networks v"),b->{if(search!=null)query=search.getValue();drawer=!drawer;memoryDrawer=false;rebuildWidgets();if(drawer)request(1,BlockPos.ZERO);}).bounds(x+w-94,y+7,85,20).build());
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
        addRenderableWidget(TechUi.button(Component.literal(memoryDrawer?"Home":"Memory"),b->{memoryDrawer=!memoryDrawer;rebuildWidgets();}).bounds(x+w-66,y+h-25,58,18).build());
        if(memoryDrawer){
            addRenderableWidget(TechUi.button(Component.literal("Eject drive"),b->PacketDistributor.sendToServer(new CoreCommand(8,BlockPos.ZERO,""))).bounds(x+8,y+65,86,18).build()).active=ControllerItem.hasExternal(tablet());
            return;
        }
        apps.clear();
        push("Scanner",null,new ItemStack(Items.SPYGLASS),()->minecraft.setScreen(new ScannerScreen()));
        if(network)push("Logistics",ResearchProject.LOGISTICS,new ItemStack(Items.HOPPER),()->minecraft.setScreen(new LogisticsScreen()));
        app("Build",ResearchProject.BUILD,ToolWheel.Page.BUILD);
        push("Machines",ResearchProject.BUILD,new ItemStack(Items.PISTON),()->minecraft.setScreen(new MachinesScreen()));
        app("Placement",ResearchProject.PLACEMENT,ToolWheel.Page.PLACEMENT);
        app("Mining",ResearchProject.MINING,ToolWheel.Page.MINING);
        push("Areas",ResearchProject.BUILD,new ItemStack(Items.COMPASS),()->minecraft.setScreen(new ToolWheel(ToolWheel.Page.AREAS)));
        push("Select",ResearchProject.BUILD,new ItemStack(Items.COMPASS),()->{ControllerClient.selectTool(BuildShape.SELECT);minecraft.setScreen(null);});
        app("Gather",ResearchProject.GATHER,ToolWheel.Page.GATHER);
        app("Blueprints",ResearchProject.BLUEPRINTS,ToolWheel.Page.BLUEPRINTS);
        app("Movement",ResearchProject.MOVEMENT,ToolWheel.Page.MOVEMENT);
        push("Mimic",ResearchProject.APPEARANCE,new ItemStack(Items.GLASS),()->minecraft.setScreen(new MimicPalette(null,null)));
        push("State brush",ResearchProject.STATE,new ItemStack(Items.REPEATER),()->minecraft.setScreen(new PropertyPad(List.of(),ToolWheel.Page.BUILD)));
        cols=4;cellW=Math.min(54,(w-20)/cols);cellH=36;appRows=Math.min(3,Math.max(1,(h-88)/cellH));
        apps.sort(Comparator.comparingInt(a->DesktopPreferences.slot("tablet",a.name,1000)));
        appPage=Math.clamp(appPage,0,Math.max(0,(apps.size()-1)/(cols*appRows)));
        addRenderableWidget(TechUi.button(Component.literal("<"),b->changePage(-1)).bounds(x+57,y+h-25,20,18).build());
        addRenderableWidget(TechUi.button(Component.literal(">"),b->changePage(1)).bounds(x+w-88,y+h-25,20,18).build());
    }
    private void changePage(int delta){appPage=Math.clamp(appPage+delta,0,Math.max(0,(apps.size()-1)/perPage()));last=-1;}
    private int perPage(){return Math.max(1,cols*appRows);}
    private int appX(int i){return x+(w-cols*cellW)/2+((i%perPage())%cols)*cellW;}
    private int appY(int i){return y+47+((i%perPage())/cols)*cellH;}
    private int hit(double mx,double my){
        for(int i=appPage*perPage();i<Math.min(apps.size(),(appPage+1)*perPage());i++)if(mx>=appX(i)&&mx<appX(i)+cellW&&my>=appY(i)&&my<appY(i)+cellH)return i;return -1;
    }
    private java.util.List<Integer> carriedDrives(){
        var list=new ArrayList<Integer>();if(minecraft.player!=null)for(int i=0;i<36;i++)if(ResearchDriveItem.isDrive(minecraft.player.getInventory().getItem(i)))list.add(i);return list;
    }
    private List<CoreList.Entry> filtered(){
        String q=query.toLowerCase(Locale.ROOT).trim();
        return networks.stream().filter(e->(e.name()+" "+e.pos().toShortString()).toLowerCase(Locale.ROOT).contains(q)).toList();
    }
    @Override public void tick(){if(++clock%10==0){var stack=tablet();boolean available=ControllerItem.hasNetwork(minecraft.player,stack);linked=available?ControllerItem.linked(stack):"Not connected";home=ControllerItem.home(stack);if(!drawer&&(externalPresent!=ControllerItem.hasExternal(stack)||available!=network||availablePrograms!=ControllerItem.accessiblePrograms(minecraft.player,stack)||upgrade!=availableUpgrade()))rebuildWidgets();}}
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
        }else if(memoryDrawer){
            boolean inserted=ControllerItem.hasExternal(stack);
            g.drawString(font,"Internal: "+MemorySize.format(ControllerItem.internalCapacity(stack)),x+8,y+37,TechUi.TEXT,false);
            g.drawString(font,inserted?"External: "+MemorySize.format(ControllerItem.externalCapacity(stack)):"External slot empty",x+8,y+50,TechUi.TEXT,false);
            if(inserted){
                g.drawString(font,font.plainSubstrByWidth(ControllerItem.externalName(stack),w-108),x+100,y+70,TechUi.ACCENT,false);
                g.drawString(font,"Eject to return the physical drive.",x+8,y+92,TechUi.MUTED,false);
            }else{
                var ds=carriedDrives();int rows=Math.max(1,(h-114)/24);memPage=Math.clamp(memPage,0,Math.max(0,(ds.size()-1)/rows));
                for(int i=0;i<rows&&memPage*rows+i<ds.size();i++){
                    var d=minecraft.player.getInventory().getItem(ds.get(memPage*rows+i));int yy=y+90+i*24;
                    TechUi.strip(g,x+8,yy,w-16,22,false);g.renderItem(d,x+12,yy+3);
                    g.drawString(font,font.plainSubstrByWidth((ResearchDriveItem.name(d).isBlank()?"Memory drive":ResearchDriveItem.name(d))+" | "+(ResearchDriveItem.unlimited(d)?"Unlimited":MemorySize.format(ResearchDriveItem.capacity(d))),w-38),x+33,yy+7,TechUi.TEXT,false);
                }
                if(ds.isEmpty())g.drawString(font,"Carry a memory drive to insert it.",x+8,y+93,TechUi.MUTED,false);
            }
        }else{
            long shared=ControllerItem.networkPrograms(minecraft.player,stack)&~ControllerItem.programs(stack);
            String suffix=network?" | "+Long.bitCount(shared)+" shared":"";
            g.drawString(font,font.plainSubstrByWidth("Link: "+linked,w-16-font.width(suffix))+suffix,x+8,y+34,TechUi.MUTED,false);
            if(apps.isEmpty())g.drawCenteredString(font,"Connect to a core or install programs",x+w/2,y+118,TechUi.MUTED);
            for(int i=appPage*perPage();i<Math.min(apps.size(),(appPage+1)*perPage());i++){
                App a=apps.get(i);int xx=appX(i),yy=appY(i);if(i==pressed&&moved){xx=mx-cellW/2;yy=my-12;}
                boolean hover=mx>=xx&&mx<xx+cellW&&my>=yy&&my<yy+cellH;
                if(hover||i==last)g.fill(xx+1,yy,xx+cellW-1,yy+cellH-2,0x80375565);
                g.fill(xx+cellW/2-12,yy+2,xx+cellW/2+12,yy+26,0xff264452);g.renderItem(a.icon,xx+cellW/2-8,yy+6);
                g.drawCenteredString(font,font.plainSubstrByWidth(a.name,cellW-2),xx+cellW/2,yy+27,TechUi.TEXT);
            }
            int pages=Math.max(1,(apps.size()+perPage()-1)/perPage());
            g.drawCenteredString(font,font.plainSubstrByWidth("Page "+(appPage+1)+"/"+pages+" | "+Supplies.display(minecraft.player),w-174),x+w/2,y+h-18,TechUi.TEXT);
        }
        super.render(g,mx,my,partial);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        if(button==0&&!drawer&&memoryDrawer&&!ControllerItem.hasExternal(tablet())&&mx>=x+8&&mx<x+w-8&&my>=y+90&&my<y+h-26){
            int rows=Math.max(1,(h-114)/24),i=memPage*rows+(int)(my-y-90)/24;var ds=carriedDrives();
            if(i<ds.size()){PacketDistributor.sendToServer(new CoreCommand(7,new BlockPos(ds.get(i),0,0),""));return true;}
        }
        if(button==0&&!drawer&&!memoryDrawer){pressed=hit(mx,my);downX=mx;downY=my;moved=false;if(pressed>=0)return true;if(mx>=x&&mx<x+w&&my>=y+47&&my<y+h-28){swiping=true;return true;}}
        if(drawer&&button==0&&mx>=x+8&&mx<x+w-8&&my>=y+68&&my<y+68+netRows*31){
            var list=filtered();int i=(int)((my-y-68)/31)+netPage*netRows;
            if(i<list.size()){
                var e=list.get(i);if(mx>=x+w-40)request(4,e.pos());else request(2,e.pos());return true;
            }
        }
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(!drawer&&memoryDrawer&&dy!=0){int rows=Math.max(1,(h-114)/24);memPage=Math.clamp(memPage+(dy>0?-1:1),0,Math.max(0,(carriedDrives().size()-1)/rows));return true;}
        if(!drawer&&!memoryDrawer&&dy!=0){appPage=Math.clamp(appPage+(dy>0?-1:1),0,Math.max(0,(apps.size()-1)/perPage()));last=-1;return true;}
        if(drawer&&dy!=0){netPage=Math.clamp(netPage+(dy>0?-1:1),0,Math.max(0,(filtered().size()-1)/netRows));return true;}
        return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){
        if(button==0&&swiping)return true;
        if(button==0&&pressed>=0){moved|=Math.hypot(mx-downX,my-downY)>4;return true;}
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int button){
        if(button==0&&swiping){swiping=false;if(Math.abs(mx-downX)>24)changePage(mx<downX?1:-1);return true;}
        if(button==0&&pressed>=0){
            int i=pressed;pressed=-1;if(i>=apps.size())return true;
            if(moved){int target=hit(mx,my);if(target<0&&mx>x+w-18)target=Math.min(apps.size()-1,(appPage+1)*perPage());else if(target<0&&mx<x+18)target=Math.max(0,appPage*perPage()-1);if(target>=0&&target!=i){var a=apps.remove(i);apps.add(target,a);for(int j=0;j<apps.size();j++)DesktopPreferences.setSlot("tablet",apps.get(j).name,j);appPage=target/perPage();}last=-1;}
            else{long now=System.currentTimeMillis();if(last==i&&now-lastClick<420){last=-1;apps.get(i).open.run();}else{last=i;lastClick=now;}}return true;
        }
        return super.mouseReleased(mx,my,button);
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(!drawer&&!memoryDrawer&&(key==263||key==262)){appPage=Math.clamp(appPage+(key==263?-1:1),0,Math.max(0,(apps.size()-1)/perPage()));return true;}
        if(ControllerClient.MENU.matches(key,scan)&&!drawer){onClose();return true;}
        return super.keyPressed(key,scan,mods);
    }
}

