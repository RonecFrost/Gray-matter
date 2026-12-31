package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Folder browser, creation/rename/deletion, and route folder picker. */
public final class RouteFolderScreen extends TabletScreen {
    private final LogisticsScreen parent;
    private final boolean assign;
    private LogisticsSnapshot state;
    private int selected,page,x,y,w,h,rows;
    private EditBox name;
    private Button open,create,rename,delete,prev,next;
    private String status="";
    public RouteFolderScreen(LogisticsScreen parent,boolean assign,LogisticsSnapshot state,int selected){super(Component.literal("Program folders"));this.parent=parent;this.assign=assign;this.state=state;this.selected=selected;}
    private Button button(String label,int bx,int by,int bw,int bh,Runnable run){return addRenderableWidget(TechUi.button(Component.literal(label),b->run.run()).bounds(bx,by,bw,bh).build());}
    private void send(int action,int id,String name){PacketDistributor.sendToServer(LogisticsCommand.named(action,id,name));}
    public void receive(LogisticsSnapshot p){
        state=p;if(!p.status().isEmpty()&&!p.status().equals("Draft saved"))status=p.status();
        if(p.status().equals("Folder selected")){minecraft.setScreen(new LogisticsScreen(p.draft()));return;}
        if(p.status().equals("Folder deleted")){selected=assign?0:-1;if(name!=null)name.setValue("");}
        if(p.status().equals("Folder created")){var folder=p.folders().stream().max(Comparator.comparingInt(ProgramFolders.Folder::id)).orElse(null);if(folder!=null){selected=folder.id();name.setValue(folder.name());page=Math.max(0,(entries().size()-1)/rows);}}
    }
    private List<ProgramFolders.Folder> entries(){
        var list=new ArrayList<ProgramFolders.Folder>();if(!assign)list.add(new ProgramFolders.Folder(-1,"All routes"));list.add(new ProgramFolders.Folder(0,"Unfiled"));
        if(state!=null)list.addAll(state.folders());return list;
    }
    private boolean ability(){return state!=null&&state.filesUnlocked()&&state.editable();}
    @Override protected void init(){
        w=Math.min(330,width-8);h=Math.min(240,height-8);x=(width-w)/2;y=(height-h)/2;rows=Math.max(1,(h-110)/19);
        button("Back",x+8,y+7,45,18,()->navigateBack());
        name=addRenderableWidget(new EditBox(font,x+8,y+h-67,w-105,18,Component.literal("Folder name")));
        name.setHint(Component.literal("Folder name"));name.setMaxLength(ProgramFolders.NAME_LIMIT);name.setTextColor(TechUi.TEXT);
        open=button(assign?"Assign":"Open",x+w-93,y+h-67,85,18,()->{if(assign)send(20,selected,"");else if(state!=null)parent.selectFolder(selected,state);});
        int bw=(w-24)/3;
        create=button("Create",x+8,y+h-44,bw,18,()->send(17,0,name.getValue()));
        rename=button("Rename",x+12+bw,y+h-44,bw,18,()->send(18,selected,name.getValue()));
        delete=button("Delete empty",x+16+2*bw,y+h-44,bw,18,()->send(19,selected,""));
        prev=button("<",x+8,y+h-23,30,16,()->page=Math.max(0,page-1));next=button(">",x+w-38,y+h-23,30,16,()->page=Math.min(Math.max(0,(entries().size()-1)/rows),page+1));
        send(0,0,"");
    }
    private void navigateBack(){if(assign&&state!=null)minecraft.setScreen(new LogisticsScreen(state.draft()));else minecraft.setScreen(parent);}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(button==0&&mx>=x+8&&mx<x+w-8&&my>=y+31&&my<y+31+rows*19){
            int i=page*rows+(int)(my-y-31)/19;var list=entries();if(i<list.size()){var f=list.get(i);selected=f.id();name.setValue(selected>0?f.name():"");return true;}
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,assign?"CHOOSE FOLDER":"PROGRAM FOLDERS",x+w/2,y+13,TechUi.ACCENT);
        List<ProgramFolders.Folder> list=entries();page=Math.clamp(page,0,Math.max(0,(list.size()-1)/rows));
        if(list.stream().noneMatch(f->f.id()==selected))selected=assign?0:-1;
        for(int r=0;r<rows&&page*rows+r<list.size();r++){var f=list.get(page*rows+r);int yy=y+31+r*19;TechUi.strip(g,x+8,yy,w-16,17,selected==f.id());
            long count=state==null?0:state.entries().stream().filter(e->f.id()<0||e.folder()==f.id()).count();
            g.drawString(font,font.plainSubstrByWidth(f.name(),w-64),x+13,yy+4,TechUi.TEXT,false);g.drawString(font,Long.toString(count),x+w-32,yy+4,TechUi.MUTED,false);}
        boolean enabled=ability();open.active=state!=null&&(!assign||enabled);create.active=enabled&&!name.getValue().isBlank();rename.active=enabled&&selected>0&&!name.getValue().isBlank();delete.active=enabled&&selected>0;
        prev.active=page>0;next.active=(page+1)*rows<list.size();
        String hint=!status.isEmpty()?status:state==null?"Contacting core...":enabled?"Organize your routes":"Research File management (200 RU, 700 MB)";
        g.drawCenteredString(font,font.plainSubstrByWidth(hint,w-84),x+w/2,y+h-19,TechUi.MUTED);super.render(g,mx,my,partial);
    }
}

