package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.network.PacketDistributor;
import com.mojang.math.Axis;
import java.util.*;
import static com.ronecfrost.graymatter.ResearchProject.*;

/** Original desktop shell and a single, spatial research atlas. Research state comes from real drives. */
public final class ResearchScreen extends AbstractContainerScreen<MachineMenu> {
    private enum View { DESKTOP, RESEARCH, SETTINGS, DIAGNOSTICS, MATERIALS }
    private record Node(String label,int x,int y,int size,ResearchProject... ranks){}
    private static final Node FOUNDATION=new Node("Foundations",0,0,50);
    private static final List<Node> NODES=List.of(
        FOUNDATION,
        new Node("Build",-158,-78,46,BUILD,BUILD_LINE,BUILD_PLANE,BUILD_CUBOID),
        new Node("Curved forms",-304,-140,34,BUILD_CIRCLE,BUILD_CYLINDER,BUILD_SPHERE),
        new Node("Hollow",-310,-58,34,BUILD_HOLLOW),
        new Node("Mimicry",-158,-180,34,APPEARANCE),
        new Node("State brush",-158,-265,34,STATE),
        new Node("Placement",-300,18,42,PLACEMENT),
        new Node("Blueprints",-380,-225,44,BLUEPRINTS),
        new Node("Spatial mapping",-60,-220,34,MAPPING),
        new Node("Mining",-55,-330,44,MINING),
        new Node("Disassembly",-55,-425,34,DISASSEMBLY),
        new Node("Harvester",-55,-515,44,HARVEST),
        new Node("Destructive build",-280,-330,34,DESTRUCTIVE),
        new Node("Logistics",138,2,44,LOGISTICS),
        new Node("Item transport",275,-76,34,NANOTUBES),
        new Node("Power cable",405,-165,34,POWER_CABLES),
        new Node("Data cable",405,-70,34,DATA_CABLES),
        new Node("Bundling",550,-28,34,BUNDLED_CONDUITS),
        new Node("Pump",-142,52,34,FLUID_PUMP),
        new Node("Liquid transport",275,52,34,LIQUID_PIPES),
        new Node("Requests",150,115,44,REQUESTS),
        new Node("Folders",10,139,34,FILE_MANAGEMENT),
        new Node("Compute speed",0,-120,26,OPTIMIZATION_1,OPTIMIZATION_2,OPTIMIZATION_3),
        new Node("Power systems",-96,182,34,POWER),
        new Node("Fabrication",-192,182,44,FABRICATION),
        new Node("Compute hardware",-192,288,44,COMPUTE),
        new Node("Silicon wafers",-192,390,34,WAFERS),
        new Node("Power density",-88,286,34,POWER_2),
        new Node("Mobility hardware",-320,180,34,MOBILITY),
        new Node("Movement",-320,280,44,MOVEMENT),
        new Node("Interconnects",130,268,44,INTERCONNECT),
        new Node("Gathering",260,268,44,GATHER),
        new Node("Relays",130,368,34,NETWORK_2),
        new Node("Advanced logistics",260,368,34,LOGISTICS_2)
    );
    private static final String[] APPS={"Research","Files","Diagnostics","Settings","Materials"};
    private static final Item[] ICONS={Items.BOOK,Items.CHEST,Items.COMPARATOR,Items.REDSTONE,Items.SPYGLASS};
    private View view=View.DESKTOP;
    private ResearchSnapshot state;
    private Node selected=FOUNDATION;
    private int materialPage;
    private int rank,clock,x,y,w,h,mapX,mapY,mapW,mapH,dragIcon=-1,lastIcon=-1;
    private long lastClick;
    private double panX,panY,zoom=.5,downX,downY;
    private boolean dragging,iconMoved;
    private String driveId="",message="",query="";
    private EditBox search;
    private Button run,install,drive,previous,next;
    public ResearchScreen(MachineMenu menu,Inventory inventory,Component title){super(menu,inventory,title);}
    void selectDrive(String id){driveId=id;}
    private void send(int a,int p){PacketDistributor.sendToServer(new ResearchCommand(a,p,driveId,""));}
    public static void receive(ResearchSnapshot m){
        if(Minecraft.getInstance().screen instanceof ResearchScreen s&&s.menu.containerId==m.menu()){
            s.state=m;if(m.drives().stream().noneMatch(d->d.id().equals(s.driveId)))s.driveId="";
            if(!m.status().isEmpty())s.message=m.status();
        }
    }
    private void open(View v){view=v;message="";rebuildWidgets();}
    private void app(int i){switch(i){case 0->open(View.RESEARCH);case 1->minecraft.setScreen(new DriveScreen(menu,this,driveId));case 2->open(View.DIAGNOSTICS);case 3->open(View.SETTINGS);case 4->open(View.MATERIALS);}}
    private Button button(String t,int bx,int by,int bw,int bh,Runnable r){return addRenderableWidget(TechUi.button(Component.literal(t),b->r.run()).bounds(bx,by,bw,bh).build());}
    @Override protected void init(){
        imageWidth=Math.max(180,width-12);imageHeight=Math.max(150,height-12);
        super.init();x=leftPos;y=topPos;w=imageWidth;h=imageHeight;
        run=install=drive=previous=next=null;search=null;
        button("Close",x+w-55,y+h-23,48,18,this::onClose);
        if(view==View.DESKTOP){
            for(int i=0;i<APPS.length;i++){int n=i;button(APPS[i],x+7+i*Math.max(20,Math.min(66,(w-70)/5)),y+h-23,Math.max(18,Math.min(64,(w-70)/5)),18,()->app(n));}
        }else{
            button("Desktop",x+7,y+h-23,65,18,()->open(View.DESKTOP));
            if(view==View.SETTINGS)button(DesktopPreferences.crt()?"CRT effect: ON":"CRT effect: OFF",x+15,y+59,Math.min(170,w-30),22,()->{DesktopPreferences.crt(!DesktopPreferences.crt());rebuildWidgets();});
            if(view==View.MATERIALS){
                button("Upload tablet",x+8,y+28,100,18,()->send(10,0));
                button("<",x+w-56,y+28,22,18,()->materialPage=Math.max(0,materialPage-1));
                button(">",x+w-30,y+28,22,18,()->materialPage++);
            }
            if(view==View.RESEARCH){
                int side=Math.min(174,Math.max(112,w/3));
                mapX=x+7;mapY=y+48;mapW=w-side-20;mapH=h-80;
                search=addRenderableWidget(new EditBox(font,mapX,y+26,Math.max(40,mapW-94),18,Component.literal("Search revealed research")));
                search.setTextColor(TechUi.TEXT);search.setMaxLength(40);search.setValue(query);search.setHint(Component.literal("Search research..."));
                search.setResponder(q->{query=q;if(!q.isBlank())for(Node n:NODES)if(revealed(n)&&matches(n)){select(n);panX=-n.x*zoom;panY=-n.y*zoom;break;}});
                button("Fit",mapX+mapW-88,y+26,46,18,this::fit);
                button("Files",mapX+mapW-39,y+26,39,18,()->minecraft.setScreen(new DriveScreen(menu,this,driveId)));
                int sx=mapX+mapW+8,sw=x+w-sx-8;
                previous=button("<",sx,y+Math.min(79,h-119),22,18,()->{rank=Math.max(0,rank-1);message="";});
                next=button(">",sx+sw-22,y+Math.min(79,h-119),22,18,()->{rank=Math.min(selected.ranks.length-1,rank+1);message="";});
                drive=button("Save: Auto",sx,y+h-94,sw,18,()->{if(state==null)return;int i=-1;for(int j=0;j<state.drives().size();j++)if(state.drives().get(j).id().equals(driveId))i=j;driveId=i+1<state.drives().size()?state.drives().get(i+1).id():"";});
                run=button("Research",sx,y+h-72,sw,18,()->{var p=project();if(p!=null)send(active(p)||blocked(p)?2:1,p.ordinal());});
                install=button("Install to tablet",sx,y+h-50,sw,18,()->{var p=project();if(p!=null)send(3,p.ordinal());});
            }
        }
        send(0,0);
    }
    @Override protected void containerTick(){super.containerTick();if(++clock%20==0)send(0,0);}
    private long bits(){return state==null?0:state.completed();}
    private boolean done(ResearchProject p){return (bits()&p.bit())!=0;}
    private String haltReason(){
        if(state==null)return "Scanning hardware";
        if(state.instant())return "Instant research";
        if(state.racks()==0)return "No connected server racks";
        if(state.installedCpu()==0)return state.brokenCpu()>0?"All installed processors failed":"No working processors installed";
        if(state.cpu()==0&&state.lastWork()==0){
            if(state.pausedCpu()>0&&state.unpoweredCpu()>0)return "Cooling pause and power shortage";
            if(state.pausedCpu()>0)return "Thermal protection active";
            return "Processors have no power";
        }
        return state.scheduler()?"Computing available":"Shared scheduler: "+state.owner().toShortString();
    }
    private boolean blocked(ResearchProject p){return state!=null&&(state.blocked()&p.bit())!=0;}
    private boolean corrupted(ResearchProject p){return state!=null&&(state.corrupted()&p.bit())!=0;}
    private boolean active(ResearchProject p){return state!=null&&(state.active()&p.bit())!=0;}
    private boolean revealed(Node n){
        if(n==FOUNDATION)return true;for(var p:n.ranks){
            if(done(p)||active(p)||blocked(p)||corrupted(p))return true;
            var deps=p.dependencies();if(deps.length==0)return true;
            for(var d:deps)if(done(d))return true;
        }return false;
    }
    private boolean matches(Node n){String q=query.toLowerCase(Locale.ROOT).trim();if(q.isEmpty()||n.label.toLowerCase(Locale.ROOT).contains(q))return true;for(var p:n.ranks)if(p.label.toLowerCase(Locale.ROOT).contains(q))return true;return false;}
    private ResearchProject project(){return selected.ranks.length==0?null:selected.ranks[Math.clamp(rank,0,selected.ranks.length-1)];}
    private void fit(){
        int minX=0,maxX=0,minY=0,maxY=0;
        for(Node n:NODES)if(revealed(n)){minX=Math.min(minX,n.x);maxX=Math.max(maxX,n.x);minY=Math.min(minY,n.y);maxY=Math.max(maxY,n.y);}
        zoom=Math.clamp(Math.min((mapW-55.)/Math.max(1,maxX-minX),(mapH-40.)/Math.max(1,maxY-minY)),.20,1.0);
        panX=-(minX+maxX)*zoom/2;panY=-(minY+maxY)*zoom/2;
    }
    private void select(Node n){selected=n;rank=0;while(rank+1<n.ranks.length&&done(n.ranks[rank]))rank++;message="";}
    private Node node(ResearchProject p){for(Node n:NODES)for(var r:n.ranks)if(r==p)return n;return FOUNDATION;}
    private boolean ancestor(ResearchProject p,ResearchProject req){if(p==req)return true;for(var d:p.dependencies())if(ancestor(d,req))return true;return false;}
    private boolean relevant(Node n){if(selected==FOUNDATION||n==selected||n==FOUNDATION)return true;for(var a:selected.ranks)for(var b:n.ranks)if(ancestor(a,b)||ancestor(b,a))return true;return false;}
    private int nx(Node n){return (int)Math.round(mapX+mapW/2.+panX+n.x*zoom);}
    private int ny(Node n){return (int)Math.round(mapY+mapH/2.+panY+n.y*zoom);}
    private int ns(Node n){return Math.max(12,(int)Math.round(n.size*zoom));}
    private boolean inMap(double mx,double my){return mx>=mapX&&mx<mapX+mapW&&my>=mapY&&my<mapY+mapH;}
    private int progress(ResearchProject p){return state==null?0:state.progress()[p.ordinal()];}
    private String driveName(){if(state!=null)for(var d:state.drives())if(d.id().equals(driveId))return d.name();return "Auto";}
    private void text(GuiGraphics g,String s,int xx,int yy,int max,int color){g.drawString(font,font.plainSubstrByWidth(s,Math.max(0,max)),xx,yy,color,false);}
    private void line(GuiGraphics g,int ax,int ay,int bx,int by,int c){
        double length=Math.hypot(bx-ax,by-ay);if(length<1)return;
        g.pose().pushPose();g.pose().translate(ax,ay,0);g.pose().mulPose(Axis.ZP.rotation((float)Math.atan2(by-ay,bx-ax)));g.fill(0,0,(int)length,1,c);g.pose().popPose();
    }
    private static int totalDone(Node n,long mask){int i=0;for(var p:n.ranks)if((mask&p.bit())!=0)i++;return i;}
    private int color(Node n){
        if(n==FOUNDATION)return TechUi.ACCENT;
        int count=totalDone(n,bits());if(count==n.ranks.length)return TechUi.GREEN;
        for(var p:n.ranks)if(active(p))return TechUi.AMBER;
        for(var p:n.ranks)if(!done(p)&&p.available()&&p.canResearch(bits()))return TechUi.ACCENT;
        return TechUi.MUTED;
    }
    private int desktopCols(){return Math.max(2,(w-16)/70);}
    private int desktopRows(){return Math.max(1,(h-60)/56);}
    private int desktopSlot(int i){return Math.clamp(DesktopPreferences.slot("pc",APPS[i],i),0,desktopCols()*desktopRows()-1);}
    private int iconX(int i){return x+10+(desktopSlot(i)%desktopCols())*70;}
    private int iconY(int i){return y+34+(desktopSlot(i)/desktopCols())*56;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){g.fill(0,0,width,height,0x84070c13);renderBg(g,partial,mx,my);}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        TechUi.panel(g,x,y,w,h);
        text(g,"GRAY MATTER  /  "+switch(view){case DESKTOP->"WORKSTATION";case RESEARCH->"RESEARCH ATLAS";case SETTINGS->"SETTINGS";case DIAGNOSTICS->"DIAGNOSTICS";case MATERIALS->"MATERIAL DATABASE";},x+8,y+8,w-16,TechUi.ACCENT);
        if(view==View.DESKTOP){
            g.fillGradient(x+2,y+30,x+w-2,y+h-28,0xff152e3b,0xff08151e);
            for(int n=0;n<7;n++){int off=n*19;line(g,x+w/2+off,y+31,x+w-3,y+h/2+off/3,0xff204653);line(g,x+w/2+off,y+31,x+w/2+off-35,y+77,0xff204653);}
            g.drawCenteredString(font,"GRAY MATTER",x+w*3/4,y+h/2,0xff487780);
            for(int i=0;i<APPS.length;i++){
                int xx=iconX(i),yy=iconY(i);if(i==dragIcon&&iconMoved){xx=mx-30;yy=my-16;}
                boolean hover=mx>=xx&&mx<xx+62&&my>=yy&&my<yy+48;
                if(hover||i==lastIcon)g.fill(xx,yy,xx+62,yy+48,0x88437180);
                g.fill(xx+19,yy+4,xx+43,yy+28,0xff294e60);g.renderItem(new ItemStack(ICONS[i]),xx+23,yy+8);
                g.drawCenteredString(font,APPS[i],xx+31,yy+33,TechUi.TEXT);
            }
            text(g,"Double-click to open  |  Drag to arrange",x+10,y+h-39,w-20,TechUi.MUTED);
        }else if(view==View.SETTINGS){
            text(g,"Display",x+15,y+38,w-30,TechUi.TEXT);
            text(g,"Optional scanlines and subtle phosphor tint.",x+15,y+87,w-30,TechUi.MUTED);
            text(g,"Saved locally. Default: off.",x+15,y+100,w-30,TechUi.MUTED);
        }else if(view==View.DIAGNOSTICS){
            String[] rows=state==null?new String[]{"Scanning connected hardware..."}:new String[]{
                haltReason(),
                "Connected racks: "+state.racks()+" | Drives: "+state.drives().size(),
                "Healthy CPUs: "+state.installedCpu()+" | Failed: "+state.brokenCpu(),
                "Cooling pause: "+state.pausedCpu()+" | No power: "+state.unpoweredCpu(),
                "Available: "+(state.instant()?"Instant":String.format(Locale.ROOT,"%.2f RU/min",state.cpu()*ResearchProject.efficiency(bits())/100.0)),
                state.scheduler()?String.format(Locale.ROOT,"Last second: %.2f RU/min | Next RU: %.0f%%",state.lastWork()*ResearchProject.efficiency(bits())/2000.0,state.fractionalWork()/1200.0):"Scheduler PC: "+state.owner().toShortString(),
                "Optimization: "+ResearchProject.efficiency(bits())+"%",
                "Storage: "+MemorySize.format(state.used())+" / "+MemorySize.format(state.unlimited()?Long.MAX_VALUE:state.capacity()),
                "Active: "+Long.bitCount(state.active())+" | Waiting for prerequisites: "+Long.bitCount(state.blocked()),
                "Stored programs: "+Long.bitCount(bits())+" | Corrupted: "+Long.bitCount(state.corrupted())
            };
            for(int i=0;i<rows.length&&y+38+i*12<y+h-27;i++)text(g,rows[i],x+16,y+38+i*12,w-30,i==0&&state!=null&&state.cpu()==0&&!state.instant()?TechUi.AMBER:TechUi.TEXT);
        }else if(view==View.MATERIALS){
            var materials=state==null?List.<String>of():state.materials();
            int rows=Math.max(1,(h-86)/12);materialPage=Math.clamp(materialPage,0,Math.max(0,(materials.size()-1)/rows));
            text(g,materials.size()+" discoveries on connected drives",x+8,y+49,w-16,TechUi.MUTED);
            for(int i=0;i<rows&&materialPage*rows+i<materials.size();i++)text(g,materials.get(materialPage*rows+i),x+8,y+62+12*i,w-16,TechUi.TEXT);
            text(g,message,x+80,y+h-19,w-140,TechUi.ACCENT);
        }else drawMap(g,mx,my);
    }
    private void drawMap(GuiGraphics g,int mx,int my){
        g.fill(mapX,mapY,mapX+mapW,mapY+mapH,0xff09141e);
        g.enableScissor(mapX,mapY,mapX+mapW,mapY+mapH);
        for(int i=mapX+Math.floorMod((int)panX,26);i<mapX+mapW;i+=26)for(int j=mapY+Math.floorMod((int)panY,26);j<mapY+mapH;j+=26)g.fill(i,j,i+1,j+1,0xff223743);
        Set<String> edges=new HashSet<>();
        for(Node n:NODES)if(n!=FOUNDATION&&revealed(n)){
            for(var p:n.ranks){
                var deps=p.dependencies();if(deps.length==0)edge(g,FOUNDATION,n,edges);
                for(var d:deps){Node a=node(d);if(a!=n&&revealed(a))edge(g,a,n,edges);}
            }
        }
        for(Node n:NODES)if(revealed(n)){
            int a=nx(n),b=ny(n),r=ns(n)/2,c=color(n);boolean hi=n==selected;
            g.fill(a-r-2,b-r-2,a+r+2,b+r+2,hi?TechUi.TEXT:0xff25404d);
            g.fill(a-r,b-r,a+r,b+r,0xff182b37);
            g.fill(a-r,b-r,a+r,b-r+2,c);
            if(n==FOUNDATION)g.drawCenteredString(font,"F",a,b-4,c);
            else if(r>=9)g.renderItem(new ItemStack(n.ranks[0].iconItem()),a-8,b-8);
            if(n.ranks.length>1)g.drawCenteredString(font,totalDone(n,bits())+"/"+n.ranks.length,a,b+r-7,TechUi.TEXT);
            if(!matches(n)||!relevant(n))g.fill(a-r-2,b-r-2,a+r+2,b+r+2,0x9909141e);
            g.drawCenteredString(font,n.label,a,b+r+3,matches(n)&&relevant(n)?TechUi.TEXT:0xff536d79);
        }
        g.disableScissor();
        int sx=mapX+mapW+8,sw=x+w-sx-8;
        var p=project();
        text(g,selected.label,sx,y+30,sw,TechUi.ACCENT);
        if(p==null){text(g,"Handcrafted systems",sx,y+46,sw,TechUi.TEXT);text(g,"Explore revealed branches.",sx,y+59,sw,TechUi.MUTED);}
        else{
            text(g,p.label,sx,y+45,sw,TechUi.TEXT);
            String status=done(p)?p.continuous(bits())?"Stored / complete":"Stored / missing ancestry":active(p)?state.cpu()==0&&state.lastWork()==0&&!state.instant()?"Waiting for compute":"Researching":blocked(p)?"Missing prerequisite":corrupted(p)?"Corrupted - redo":!p.available()?"Future technology":p.canResearch(bits())?"Available":"Prerequisites missing";
            text(g,status,sx,y+58,sw,done(p)?TechUi.GREEN:TechUi.AMBER);
            g.drawCenteredString(font,(rank+1)+" / "+selected.ranks.length,sx+sw/2,y+Math.min(79,h-119)+5,TechUi.TEXT);
            if(h>=207){
                double fraction=state!=null&&state.scheduler()&&active(p)&&Long.bitCount(state.active())==1?state.fractionalWork()/120000.0:0;
                text(g,String.format(Locale.ROOT,"%,.2f / %,d RU",progress(p)+fraction,p.cost),sx,y+101,sw,TechUi.TEXT);
            }
            if(h>=220)text(g,MemorySize.format(p.memory)+" storage",sx,y+112,sw,TechUi.MUTED);
            if(h>=235)TechUi.meter(g,sx,y+124,sw,6,progress(p),p.cost,TechUi.GREEN,false);
            if(h>=250){int yy=y+138;for(var d:p.dependencies()){text(g,(d.continuous(bits())?"OK: ":"Need: ")+d.label,sx,yy,sw,d.continuous(bits())?TechUi.GREEN:TechUi.AMBER);yy+=10;if(yy>y+h-110)break;}}
        }
        if(!message.isBlank())text(g,message,x+80,y+h-18,w-141,TechUi.AMBER);
        else text(g,"Drag map  |  Scroll zoom  |  "+Math.round(zoom*100)+"%",x+80,y+h-18,w-141,TechUi.MUTED);
        if(state!=null)text(g,(state.instant()?"Instant":String.format(Locale.ROOT,"%.2f RU/min",state.cpu()*ResearchProject.efficiency(bits())/100.0))+" | "+MemorySize.format(state.used())+" / "+MemorySize.format(state.unlimited()?Long.MAX_VALUE:state.capacity()),mapX,y+15,mapW,TechUi.MUTED);
    }
    private void edge(GuiGraphics g,Node a,Node b,Set<String> edges){
        if(!edges.add(a.label+"|"+b.label))return;
        line(g,nx(a),ny(a),nx(b),ny(b),relevant(a)&&relevant(b)?color(a):0xff263743);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(run!=null){
            var p=project();run.active=p!=null&&state!=null&&p.available()&&!done(p)&&(active(p)||blocked(p)||p.canResearch(bits()));run.setMessage(Component.literal(p!=null&&(active(p)||blocked(p))?"Pause":p!=null&&done(p)?"Complete":p!=null&&corrupted(p)?"Re-research":"Research"));
            install.active=p!=null&&state!=null&&state.hasTablet()&&done(p);
            drive.active=state!=null&&!state.drives().isEmpty();drive.setMessage(Component.literal(font.plainSubstrByWidth("Save: "+driveName(),drive.getWidth()-10)));
            previous.active=rank>0;next.active=rank+1<selected.ranks.length;
        }
        super.render(g,mx,my,partial);
        DesktopPreferences.overlay(g,x,y,w,h);
        if(view==View.RESEARCH&&inMap(mx,my))for(Node n:NODES)if(revealed(n)&&Math.abs(mx-nx(n))<=ns(n)/2+2&&Math.abs(my-ny(n))<=ns(n)/2+2){
            List<Component> tooltip=new ArrayList<>();tooltip.add(Component.literal(n.label));for(var p:n.ranks)tooltip.add(Component.literal((done(p)?"Stored: ":p.available()?"Research: ":"Planned: ")+p.label+" | "+p.cost+" RU | "+MemorySize.format(p.memory)));g.renderComponentTooltip(font,tooltip,mx,my);break;
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&view==View.DESKTOP){for(int i=0;i<APPS.length;i++)if(mx>=iconX(i)&&mx<iconX(i)+62&&my>=iconY(i)&&my<iconY(i)+48){dragIcon=i;downX=mx;downY=my;iconMoved=false;return true;}}
        if(button==0&&view==View.RESEARCH&&inMap(mx,my)){
            for(Node n:NODES)if(revealed(n)&&Math.abs(mx-nx(n))<=ns(n)/2+2&&Math.abs(my-ny(n))<=ns(n)/2+2){select(n);return true;}
            dragging=true;return true;
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseDragged(double mx,double my,int button,double dx,double dy){
        if(button==0&&dragging){panX+=dx;panY+=dy;return true;}
        if(button==0&&dragIcon>=0){iconMoved|=Math.hypot(mx-downX,my-downY)>4;return true;}
        return super.mouseDragged(mx,my,button,dx,dy);
    }
    @Override public boolean mouseReleased(double mx,double my,int button){
        if(button==0&&dragging){dragging=false;return true;}
        if(button==0&&dragIcon>=0){int i=dragIcon;dragIcon=-1;
            if(iconMoved){int target=Math.clamp((int)((mx-x-10)/70),0,desktopCols()-1)+Math.clamp((int)((my-y-34)/56),0,desktopRows()-1)*desktopCols();int prior=desktopSlot(i);for(int j=0;j<APPS.length;j++)if(j!=i&&desktopSlot(j)==target)DesktopPreferences.setSlot("pc",APPS[j],prior);DesktopPreferences.setSlot("pc",APPS[i],target);lastIcon=-1;}
            else{long now=System.currentTimeMillis();if(lastIcon==i&&now-lastClick<420){lastIcon=-1;app(i);}else{lastIcon=i;lastClick=now;}}return true;
        }
        return super.mouseReleased(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(view==View.RESEARCH&&inMap(mx,my)&&dy!=0){
            double old=zoom;zoom=Math.clamp(zoom*Math.pow(1.16,dy),.20,1.8);
            double cx=mx-mapX-mapW/2.,cy=my-mapY-mapH/2.;
            panX=cx-(cx-panX)*zoom/old;panY=cy-(cy-panY)*zoom/old;return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }
}
