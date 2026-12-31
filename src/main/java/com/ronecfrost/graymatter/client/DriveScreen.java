package com.ronecfrost.graymatter.client;

import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

public final class DriveScreen extends Screen {
    private final MachineMenu menu;
    private final Screen parent;
    private ResearchSnapshot state;
    private String selectedId,message="";
    private ResearchProject project=ResearchProject.NANOTUBES;
    private String filter="",targetId="";
    private List<ResearchProject> projects(){var d=selected();long mask=(d==null?0:d.files())|(state==null?0:state.tablet());return Arrays.stream(ResearchProject.values()).filter(p->p.available()&&(mask&p.bit())!=0&&p.label.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))).toList();}
    private int x,y,w,h,lw,rows,page,filePage,clock;
    private EditBox name;
    private Button rename,install,copy,delete,uninstall,target,copyDrive,moveDrive;
    private boolean confirmDelete,confirmUninstall;
    public DriveScreen(MachineMenu menu,Screen parent,String id){super(Component.literal("Memory Drives"));this.menu=menu;this.parent=parent;selectedId=id;}
    private ResearchSnapshot.DriveInfo selected(){if(state!=null)for(var d:state.drives())if(d.id().equals(selectedId))return d;return null;}
    private void select(String id){selectedId=id;var d=selected();if(name!=null)name.setValue(d==null?"":d.name());confirmDelete=confirmUninstall=false;message="";}
    public static void receive(ResearchSnapshot m){
        if(Minecraft.getInstance().screen instanceof DriveScreen s&&s.menu.containerId==m.menu()){
            boolean first=s.state==null;s.state=m;
            if(s.selected()==null)s.select(m.drives().isEmpty()?"":m.drives().get(0).id());
            else if(first&&s.name!=null)s.name.setValue(s.selected().name());
            if(!m.status().isEmpty())s.message=m.status();
        }
    }
    private void send(int a){PacketDistributor.sendToServer(new ResearchCommand(a,project.ordinal(),selectedId,a==5?name.getValue():a==8||a==9?targetId:""));}
    private Button button(String label,int bx,int by,int bw,int bh,Runnable r){return addRenderableWidget(TechUi.button(Component.literal(label),b->r.run()).bounds(bx,by,bw,bh).build());}
    @Override protected void init(){
        w=Math.min(510,width-8);h=Math.min(310,height-8);x=(width-w)/2;y=(height-h)/2;lw=Math.min(126,w/3);rows=Math.max(1,(h-68)/28);
        button("Back",x+w-52,y+6,44,17,()->onClose());
        button("<",x+8,y+h-27,20,18,()->page=Math.max(0,page-1));
        button(">",x+lw-22,y+h-27,20,18,()->{if(state!=null)page=Math.min(Math.max(0,(state.drives().size()-1)/rows),page+1);});
        int rx=x+lw+8,rw=w-lw-16,bw=(rw-4)/2;
        name=addRenderableWidget(new EditBox(font,rx,y+32,rw-54,18,Component.literal("Drive name")));
        name.setMaxLength(24);name.setTextColor(TechUi.TEXT);name.setFilter(s->s.chars().allMatch(c->c>=32&&c<127));name.setValue(selected()==null?"":selected().name());
        rename=button("Name",rx+rw-50,y+32,50,18,()->send(5));
        var search=addRenderableWidget(new EditBox(font,rx,y+53,rw,16,Component.literal("Search files")));
        search.setTextColor(TechUi.TEXT);search.setMaxLength(40);search.setValue(filter);search.setHint(Component.literal("Search files..."));search.setResponder(q->{filter=q;filePage=0;});
        target=button("Target: none",rx,y+h-104,rw,17,()->{if(state==null)return;var targets=state.drives().stream().filter(d->!d.id().equals(selectedId)).toList();if(targets.isEmpty()){targetId="";return;}int index=-1;for(int i=0;i<targets.size();i++)if(targets.get(i).id().equals(targetId))index=i;targetId=targets.get((index+1)%targets.size()).id();});
        copyDrive=button("Copy to drive",rx,y+h-85,bw,17,()->send(8));
        moveDrive=button("Move to drive",rx+bw+4,y+h-85,bw,17,()->send(9));
        install=button("Install file",rx,y+h-66,bw,18,()->send(3));
        copy=button("Copy from tablet",rx+bw+4,y+h-66,bw,18,()->send(4));
        delete=button("Delete file",rx,y+h-47,bw,18,()->{if(confirmDelete){confirmDelete=false;send(6);}else confirmDelete=true;});
        uninstall=button("Remove from tablet",rx+bw+4,y+h-47,bw,18,()->{if(confirmUninstall){confirmUninstall=false;send(7);}else confirmUninstall=true;});
        send(0);
    }
    @Override public void tick(){if(minecraft.player==null||minecraft.player.containerMenu!=menu){minecraft.setScreen(null);return;}if(++clock%20==0)send(0);}
    @Override public void onClose(){if(parent instanceof ResearchScreen s)s.selectDrive(selectedId);minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private void text(GuiGraphics g,String s,int bx,int by,int max,int c){g.drawString(font,font.plainSubstrByWidth(s,Math.max(0,max)),bx,by,c,false);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        text(g,"MEMORY DRIVES",x+8,y+9,w-68,TechUi.ACCENT);
        g.fill(x+lw+3,y+27,x+lw+4,y+h-7,TechUi.EDGE);
        var list=state==null?List.<ResearchSnapshot.DriveInfo>of():state.drives();
        page=Math.clamp(page,0,Math.max(0,(list.size()-1)/rows));
        if(list.isEmpty())text(g,state==null?"Scanning...":"No linked drives",x+8,y+34,lw-10,TechUi.MUTED);
        for(int i=0;i<rows&&page*rows+i<list.size();i++){
            var d=list.get(page*rows+i);int yy=y+30+i*28;boolean selected=d.id().equals(selectedId);
            TechUi.strip(g,x+6,yy,lw-5,25,selected);
            text(g,d.name()+(d.corrupted()!=0?"  !":""),x+10,yy+3,lw-14,d.corrupted()!=0?TechUi.RED:selected?TechUi.ACCENT:TechUi.TEXT);
            text(g,MemorySize.format(d.used())+" / "+MemorySize.format(d.unlimited()?Long.MAX_VALUE:d.capacity()),x+10,yy+14,lw-14,TechUi.MUTED);
        }
        g.drawCenteredString(font,(page+1)+"/"+Math.max(1,(list.size()+rows-1)/rows),x+lw/2,y+h-22,TechUi.MUTED);
        var d=selected();int rx=x+lw+8,rw=w-lw-16;
        text(g,d==null?"Connect a rack with memory":("Rack "+d.rack().toShortString()+" | Slot "+(d.slot()+1)),rx,y+23,rw,TechUi.MUTED);

        var projects=projects();if(!projects.contains(project)&&!projects.isEmpty())project=projects.get(0);int fileRows=Math.max(1,(h-178)/18);
        filePage=Math.clamp(filePage,0,Math.max(0,(projects.size()-1)/Math.max(1,fileRows)));
        for(int i=0;i<fileRows&&filePage*fileRows+i<projects.size();i++){
            var p=projects.get(filePage*fileRows+i);int yy=y+73+i*18;boolean isSelected=p==project;
            TechUi.strip(g,rx,yy,rw,17,isSelected);g.renderItem(new net.minecraft.world.item.ItemStack(p.iconItem()),rx+3,yy);
            text(g,p.label,rx+22,yy+1,rw-29,isSelected?TechUi.ACCENT:TechUi.TEXT);
            String status=d==null||(d.files()&p.bit())==0?"Not stored":(d.corrupted()&p.bit())!=0?"Corrupted":(d.completed()&p.bit())!=0?"Complete":(d.active()&p.bit())!=0?"Researching":"Paused";
            text(g,status+" | "+MemorySize.format(p.memory),rx+22,yy+9,rw-29,status.equals("Corrupted")?TechUi.RED:TechUi.MUTED);
        }
        text(g,message.isEmpty()?"Click a file to manage it":message,rx,y+h-24,rw,message.isEmpty()?TechUi.MUTED:TechUi.AMBER);
        boolean tablet=state!=null&&state.hasTablet();
        var destination=state==null?null:state.drives().stream().filter(t->t.id().equals(targetId)&&!t.id().equals(selectedId)).findFirst().orElse(null);
        target.active=state!=null&&state.drives().size()>1;target.setMessage(Component.literal(font.plainSubstrByWidth("Target: "+(destination==null?"none":destination.name()),rw-10)));
        copyDrive.active=moveDrive.active=destination!=null&&d!=null&&(d.completed()&project.bit())!=0;
        rename.active=d!=null;install.setMessage(Component.literal(project.tabletTier()>0?"Upgrade tablet":"Install file"));
        install.active=d!=null&&tablet&&(d.completed()&project.bit())!=0&&(project.tabletTier()==0||state.tabletCapacity()==((long)MemorySize.TIER1<<(project.tabletTier()-2)));
        copy.active=d!=null&&tablet&&(state.tablet()&project.bit())!=0;
        delete.active=d!=null&&(d.files()&project.bit())!=0;uninstall.active=tablet&&project.tabletTier()==0&&(state.tablet()&project.bit())!=0;
        delete.setMessage(Component.literal(confirmDelete?"Confirm delete":"Delete file"));
        uninstall.setMessage(Component.literal(confirmUninstall?"Confirm remove":"Remove from tablet"));
        super.render(g,mx,my,partial);if(parent instanceof ResearchScreen)DesktopPreferences.overlay(g,x,y,w,h);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&state!=null){
            if(mx>=x+6&&mx<x+lw+1&&my>=y+30&&my<y+30+rows*28){int i=page*rows+(int)(my-y-30)/28;if(i<state.drives().size()){select(state.drives().get(i).id());return true;}}
            var projects=projects();int count=Math.max(1,(h-178)/18);if(mx>=x+lw+8&&mx<x+w-8&&my>=y+73&&my<y+73+count*18){int i=filePage*count+(int)(my-y-73)/18;if(i<projects.size()){project=projects.get(i);confirmDelete=confirmUninstall=false;return true;}}
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){if(dy!=0){if(mx<x+lw+4&&state!=null)page=Math.clamp(page+(dy>0?-1:1),0,Math.max(0,(state.drives().size()-1)/rows));else filePage=Math.clamp(filePage+(dy>0?-1:1),0,Math.max(0,(projects().size()-1)/Math.max(1,(h-178)/18)));return true;}return super.mouseScrolled(mx,my,dx,dy);}
}

