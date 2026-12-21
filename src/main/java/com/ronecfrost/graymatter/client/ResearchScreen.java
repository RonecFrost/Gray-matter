package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class ResearchScreen extends AbstractContainerScreen<MachineMenu>{
    private ResearchSnapshot state;
    private boolean hardware=true,focused;
    private int x,y,w,h,scroll,clock,viewW,viewH=94;
    private ResearchProject selected=ResearchProject.NANOTUBES;
    private EditBox search;
    private Button run,download,upload,driveChoice,crossTab;
    private String driveId="";
    void selectDrive(String id){driveId=id;}
    private String driveName(){if(state!=null)for(var d:state.drives())if(d.id().equals(driveId))return d.name();return "Auto";}
    private String message="",query="";
    public ResearchScreen(MachineMenu menu,Inventory inventory,Component title){super(menu,inventory,title);imageWidth=320;imageHeight=228;}
    private void send(int action,int project){PacketDistributor.sendToServer(new ResearchCommand(action,project,driveId,""));}
    public static void receive(ResearchSnapshot m){
        if(Minecraft.getInstance().screen instanceof ResearchScreen s&&s.menu.containerId==m.menu()){
            s.state=m;if(m.drives().stream().noneMatch(d->d.id().equals(s.driveId)))s.driveId="";if(!m.status().isEmpty())s.message=m.status();
        }
    }
    @Override protected void init(){
        imageWidth=Math.min(480,width-8);imageHeight=Math.min(250,height-8);
        super.init();x=leftPos;y=topPos;w=imageWidth;h=imageHeight;viewW=w-16;viewH=Math.max(65,h-137);
        button("Drives",x+w-60,y+5,52,18,()->minecraft.setScreen(new DriveScreen(menu,this,driveId)));
        button("Hardware",x+8,y+28,66,18,()->{hardware=true;scroll=0;focused=false;selected=ResearchProject.NANOTUBES;});
        button("Software",x+77,y+28,66,18,()->{hardware=false;scroll=0;focused=false;selected=ResearchProject.BUILD;});
        search=addRenderableWidget(new EditBox(font,x+149,y+28,w-157,18,Component.literal("Search technology")));
        search.setTextColor(TechUi.TEXT);search.setHint(Component.literal("Search..."));search.setMaxLength(40);search.setValue(query);
        search.setResponder(s->{query=s;scroll=0;for(var p:ResearchProject.values())if(p.available()&&!s.isBlank()&&matches(p)){focus(p);break;}});
        button("<",x+8,y+50+viewH,22,17,()->scroll=Math.max(0,scroll-100));
        button(">",x+w-30,y+50+viewH,22,17,()->scroll=Math.min(maxScroll(),scroll+100));
        crossTab=button("",x+35,y+50+viewH,w-70,17,()->{var req=crossRequirement();if(req!=null)focus(req);});
        driveChoice=button("Save: Auto",x+w-89,y+h-74,81,18,()->{if(state==null)return;var ds=state.drives();int i=-1;for(int j=0;j<ds.size();j++)if(ds.get(j).id().equals(driveId))i=j;driveId=i+1<ds.size()?ds.get(i+1).id():"";});
        run=button("Start",x+w-89,y+h-53,81,20,()->{if(state!=null&&(state.active()&selected.bit())!=0)send(2,selected.ordinal());else send(1,selected.ordinal());});
        int bw=(w-28)/2;
        download=button("Install to tablet",x+8,y+h-25,bw,19,()->send(3,selected.ordinal()));
        upload=button("Import from tablet",x+12+bw,y+h-25,bw,19,()->send(4,selected.ordinal()));
        send(0,0);
    }
    private Button button(String t,int bx,int by,int bw,int bh,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(t),b->f.run()).bounds(bx,by,bw,bh).build());}
    @Override protected void containerTick(){super.containerTick();if(++clock%20==0)send(0,0);}
    private boolean completed(ResearchProject p){return state!=null&&(state.completed()&p.bit())!=0;}
    private boolean active(ResearchProject p){return state!=null&&(state.active()&p.bit())!=0;}
    private int progress(ResearchProject p){return state==null?0:state.progress()[p.ordinal()];}
    private static String nodeName(ResearchProject p){return switch(p){
        case BUILD->"Build / Areas";case BUILD_LINE->"Line";case BUILD_PLANE->"Plane";case BUILD_CUBOID->"Cuboid";case BUILD_CIRCLE->"Circle";case BUILD_HOLLOW->"Hollow";case BUILD_CYLINDER->"Cylinder";case BUILD_SPHERE->"Sphere";case REQUESTS->"Requests";case FILE_MANAGEMENT->"Folders";case BUNDLED_CONDUITS->"Bundling";case LIQUID_PIPES->"Liquid pipes";default->p.label;
    };}
    private boolean matches(ResearchProject p){String q=query.toLowerCase(Locale.ROOT);return q.isBlank()||(p.label+" "+nodeName(p)).toLowerCase(Locale.ROOT).contains(q);}
    private int maxScroll(){int cols=0;for(var p:ResearchProject.values())if(visible(p))cols=Math.max(cols,p.column+1);return Math.max(0,cols*100+5-viewW);}
    private void focus(ResearchProject p){selected=p;focused=true;hardware=p.hardware;message="";scroll=Math.clamp(p.column*100+45-viewW/2,0,maxScroll());}
    private ResearchProject crossRequirement(){for(var req:selected.dependencies())if(req.hardware!=selected.hardware)return req;return null;}
    private int nx(ResearchProject p){return x+13+p.column*100-scroll;}
    private boolean visible(ResearchProject p){return p.available()&&p.hardware==hardware;}
    private int ny(ResearchProject p){return y+51+p.row*(viewH/4);}
    private boolean depends(ResearchProject p,ResearchProject req){if(p==req)return true;for(var r:p.dependencies())if(depends(r,req))return true;return false;}
    private boolean relevant(ResearchProject p){return !focused||depends(selected,p)||depends(p,selected);}
    private int linkColor(ResearchProject from,ResearchProject to){return relevant(from)&&relevant(to)?completed(from)?TechUi.ACCENT:0xff547a8b:0xff26333b;}
    private int nh(){return Math.max(16,viewH/4-3);}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){g.fill(0,0,width,height,0x84070c13);renderBg(g,partial,mx,my);}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        TechUi.panel(g,x,y,w,h);
        g.drawString(font,"RESEARCH TABLE",x+8,y+6,TechUi.ACCENT,false);
        String cpu=state==null?"--":state.instant()?"Instant":String.format(Locale.ROOT,"%,d RU/s",state.cpu());
        String ram=state==null?"--":MemorySize.format(state.used())+" / "+MemorySize.format(state.unlimited()?Long.MAX_VALUE:state.capacity());
        g.drawString(font,font.plainSubstrByWidth(cpu+"   |   Memory: "+ram,w-76),x+8,y+17,TechUi.TEXT,false);
        g.fill(x+8,y+49,x+w-8,y+49+viewH,TechUi.SLOT);
        g.enableScissor(x+8,y+49,x+w-8,y+49+viewH);
        for(var p:ResearchProject.values())if(visible(p)){
            for(var req:p.dependencies())if(visible(req)){
                int ex=nx(req)+91,ey=ny(req)+nh()/2,sx=nx(p),sy=ny(p)+nh()/2,mid=ex+4;
                int color=linkColor(req,p);
                if(p.column-req.column>1){
                    int lane=ny(p)-2,entry=sx-4;
                    g.fill(ex,ey,mid+1,ey+1,color);
                    g.fill(mid,Math.min(ey,lane),mid+1,Math.max(ey,lane)+1,color);
                    g.fill(mid,lane,entry+1,lane+1,color);
                    g.fill(entry,lane,entry+1,sy+1,color);
                    g.fill(entry,sy,sx+1,sy+1,color);continue;
                }
                g.fill(Math.min(ex,mid),ey,Math.max(ex,mid)+1,ey+1,color);
                g.fill(mid,Math.min(ey,sy),mid+1,Math.max(ey,sy)+1,color);
                g.fill(Math.min(mid,sx),sy,Math.max(mid,sx)+1,sy+1,color);
            }
        }
        for(var p:ResearchProject.values())if(visible(p)){
            int bx=nx(p),by=ny(p),bh=nh();boolean hilite=p==selected;
            TechUi.strip(g,bx,by,91,bh,hilite);
            int c=p.planned?TechUi.MUTED:completed(p)?TechUi.GREEN:active(p)?TechUi.AMBER:state!=null&&p.prerequisites(state.completed())?TechUi.ACCENT:TechUi.MUTED;
            g.fill(bx,by,bx+2,by+bh,c);g.renderItem(new ItemStack(p.iconItem()),bx+4,by+Math.max(0,(bh-16)/2));
            g.drawString(font,font.plainSubstrByWidth((Arrays.stream(p.dependencies()).anyMatch(req->req.hardware!=p.hardware)?"> ":"")+nodeName(p),66),bx+22,by+Math.max(2,(bh-8)/2),matches(p)?TechUi.TEXT:0xff677b86,false);
            
            if(active(p))TechUi.meter(g,bx+3,by+bh-3,85,3,progress(p),p.cost,c,false);
            if(!relevant(p)||!matches(p))g.fill(bx,by,bx+91,by+bh,0xb0081018);
        }
        g.disableScissor();
        if(crossRequirement()==null)g.drawCenteredString(font,hardware?"HARDWARE / CONDUITS & MEMORY":"SOFTWARE / CONSTRUCTION & LOGISTICS",x+w/2,y+53+viewH,TechUi.MUTED);
        int dy=y+h-70;
        g.drawString(font,font.plainSubstrByWidth(selected.label,w-100),x+8,dy,TechUi.ACCENT,false);
        String info=selected.planned?"Future upgrade":completed(selected)?"Completed":String.format(Locale.ROOT,"%,d / %,d RU | %s",progress(selected),selected.cost,MemorySize.format(selected.memory));
        g.drawString(font,font.plainSubstrByWidth(info,w-100),x+8,dy+11,TechUi.TEXT,false);
        String req=selected.dependencies().length==0?"No prerequisites":"Requires: "+String.join(" + ",Arrays.stream(selected.dependencies()).map(p->p==ResearchProject.FLUID_PUMP?"Pump":p==ResearchProject.NANOTUBES?"Nanotubes":p.label).toList());
        g.drawString(font,font.plainSubstrByWidth(message.isEmpty()?req:message,w-100),x+8,dy+23,message.isEmpty()?TechUi.MUTED:TechUi.AMBER,false);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        if(run!=null){var cross=crossRequirement();crossTab.visible=cross!=null;crossTab.active=cross!=null;if(cross!=null)crossTab.setMessage(Component.literal(font.plainSubstrByWidth("Requires "+(cross.hardware?"Hardware: ":"Software: ")+nodeName(cross)+" >",crossTab.getWidth()-6)));run.setMessage(Component.literal(active(selected)?"Pause":completed(selected)?"Complete":selected.planned?"Planned":"Research"));
            run.active=state!=null&&selected.available()&&!selected.planned&&!completed(selected)&&(active(selected)||selected.prerequisites(state.completed()));driveChoice.setMessage(Component.literal(font.plainSubstrByWidth("Save: "+driveName(),75)));driveChoice.active=state!=null&&!state.drives().isEmpty();download.setMessage(Component.literal(selected.tabletTier()>0?"Upgrade tablet":"Install to tablet"));
            download.active=state!=null&&state.hasTablet()&&state.tabletCapacity()!=Long.MAX_VALUE&&completed(selected)&&(selected.tabletTier()==0||state.tabletCapacity()==((long)MemorySize.TIER1<<(selected.tabletTier()-2)));
            upload.active=state!=null&&state.hasTablet()&&(state.tablet()&selected.bit())!=0;}
        super.render(g,mx,my,partial);
        if(mx>=x+8&&mx<x+w-8&&my>=y+49&&my<y+49+viewH){
            for(var p:ResearchProject.values())if(visible(p)&&mx>=nx(p)&&mx<nx(p)+91&&my>=ny(p)&&my<ny(p)+nh()){
                List<Component> lines=new ArrayList<>();lines.add(Component.literal(p.label));lines.add(Component.literal(p==ResearchProject.NANOTUBES?"Permanent item tubes; 5 N per stack":p==ResearchProject.REQUESTS?"Output-only exact inventory requests":p==ResearchProject.FILE_MANAGEMENT?"Universal program folders and organization":p==ResearchProject.POWER_CABLES?"Transmit Forge Energy between machines":p==ResearchProject.DATA_CABLES?"Connect remote racks, cores and research":p==ResearchProject.LIQUID_PIPES?"Transfer fluids and cool server racks":p==ResearchProject.FLUID_PUMP?"Convert a placed nanomaterial cube into a pump":p==ResearchProject.BUNDLED_CONDUITS?"Share a physical network across conduit types":p==ResearchProject.BUILD?"Unlock Build & Areas: Single, Reclaim, Select":p==ResearchProject.BUILD_HOLLOW?"Adds hollow outlines/shells to researched forms":p==ResearchProject.APPEARANCE?"Apply or restore the appearance of nanomaterial":p.name().startsWith("BUILD_")?"Unlock "+nodeName(p)+" in the Build app":p.tabletTier()>0?"Permanent upgrade | deploy 10 N, consume 1 N":""));lines.add(Component.literal(p.planned?"Not yet implemented":p.cost+" RU | "+MemorySize.format(p.memory)));for(var req:p.dependencies())lines.add(Component.literal((completed(req)?"Complete: ":"Requires: ")+req.label+(req.hardware!=p.hardware?(req.hardware?" (Hardware)":" (Software)"):"")));g.renderComponentTooltip(font,lines,mx,my);break;
            }
        }
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&mx>=x+8&&mx<x+w-8&&my>=y+49&&my<y+49+viewH){
            for(var p:ResearchProject.values())if(visible(p)&&mx>=nx(p)&&mx<nx(p)+91&&my>=ny(p)&&my<ny(p)+nh()){selected=p;focused=true;message="";return true;}
        }
        if(button==0&&mx>=x+8&&mx<x+w-8&&my>=y+49&&my<y+49+viewH){focused=false;return true;}
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(mx>=x&&mx<x+w&&my>=y+49&&my<y+49+viewH+20&&(dy!=0||dx!=0)){scroll=Math.clamp(scroll+(dy>0||dx<0?-70:70),0,maxScroll());return true;}
        return super.mouseScrolled(mx,my,dx,dy);
    }
}


