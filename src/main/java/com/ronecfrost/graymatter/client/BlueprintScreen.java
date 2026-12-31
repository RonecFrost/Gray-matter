package com.ronecfrost.graymatter.client;
import java.nio.file.Path;
import java.util.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.ronecfrost.graymatter.*;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

final class BlueprintScreen extends TabletScreen{
    private final CompoundTag captured;
    private final ToolWheel.Page parent;
    private final List<AbstractWidget> widgets=new ArrayList<>();
    private List<Path> all=List.of(),filtered=List.of();
    private EditBox search;
    private Button use,prev,next;
    private BlueprintLibrary.Loaded selected;
    private String status="";
    private int loadRevision;
    private static boolean reading;
    private int x,y,w,h,rows,page;
    BlueprintScreen(){this(null,ToolWheel.Page.BLUEPRINTS);}
    BlueprintScreen(CompoundTag captured,ToolWheel.Page parent){super(Component.literal("Blueprints"));this.captured=captured;this.parent=parent;}
    static void capture(BlockPos a,BlockPos b,ToolWheel.Page parent){
        try{net.minecraft.client.Minecraft.getInstance().setScreen(new BlueprintScreen(BlueprintLibrary.capture(a,b),parent));}
        catch(Exception e){ControllerClient.notifyPlayer(e.getMessage());}
    }
    @Override public boolean isPauseScreen(){return false;}
    private Button button(String label,int x,int y,int w,int h,Runnable action){Button b=addRenderableWidget(TechUi.button(Component.literal(label),v->action.run()).bounds(x,y,w,h).build());widgets.add(b);return b;}
    private void refresh(){
        try{all=BlueprintLibrary.list();status="";}catch(Exception e){all=List.of();status=e.getMessage();}
        filter();
    }
    private void filter(){String q=search.getValue().toLowerCase(Locale.ROOT);filtered=all.stream().filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).contains(q)).toList();page=Math.clamp(page,0,maxPage());}
    private int maxPage(){return Math.max(0,(filtered.size()-1)/Math.max(1,rows));}
    @Override protected void init(){
        widgets.clear();w=Math.min(350,width-12);h=Math.min(244,height-12);x=(width-w)/2;y=(height-h)/2;rows=Math.max(1,(h-147)/19);
        button("<",x+9,y+8,20,18,()->minecraft.setScreen(new ToolWheel(parent)));
        button("Home",x+33,y+8,38,18,()->{ToolWheel.home();minecraft.setScreen(new PhoneScreen());});
        button("Legs: "+(ControllerClient.movementEnabled?"ON":"OFF"),x+w-73,y+8,64,18,()->{ControllerClient.toggleMovement();rebuildWidgets();});
        search=addRenderableWidget(new EditBox(font,x+12,y+37,w-24,20,Component.literal(captured==null?"Search":"Name")));
        search.setTextColor(TechUi.TEXT);
        search.setMaxLength(80);search.setHint(Component.literal(captured==null?"Search blueprints...":"Blueprint name"));
        if(captured!=null){
            search.setValue("Blueprint");button("Save",x+12,y+h-30,(w-30)/2,22,()->{
                try{String name=BlueprintLibrary.save(search.getValue(),captured);ControllerClient.notifyPlayer("Saved "+name);minecraft.setScreen(new BlueprintScreen());}catch(Exception e){status=e.getMessage();}
            });
            button("Cancel",x+w-12-(w-30)/2,y+h-30,(w-30)/2,22,()->minecraft.setScreen(null));
        }else{
            search.setResponder(v->{page=0;filter();});
            int bw=(w-30)/3;
            button("Capture area",x+12,y+63,bw,20,()->{ControllerClient.selectTool(BuildShape.BLUEPRINT_CAPTURE);minecraft.setScreen(null);});
            button("Open folder",x+15+bw,y+63,bw,20,()->{try{Util.getPlatform().openFile(BlueprintLibrary.folder().toFile());}catch(Exception e){status=e.getMessage();}});
            button("Refresh",x+18+2*bw,y+63,bw,20,this::refresh);
            prev=button("<",x+12,y+h-30,24,22,()->page=Math.max(0,page-1));
            next=button(">",x+40,y+h-30,24,22,()->page=Math.min(maxPage(),page+1));
            use=button("Equip blueprint",x+w-137,y+h-30,125,22,()->{if(selected!=null){if(BlueprintLibrary.equip(selected)){ControllerClient.selectTool(BuildShape.BLUEPRINT_PLACE);minecraft.setScreen(null);}}});
            refresh();
        }
        setInitialFocus(search);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        if(captured!=null||button!=0||mx<x+12||mx>x+w-12||my<y+88||my>=y+88+rows*19)return false;
        int index=page*rows+(int)((my-y-88)/19);
        if(index<filtered.size()){
            if(minecraft.level==null)return false;
            if(reading){status="Waiting for current schematic to finish reading";return true;}
            reading=true;
            Path file=filtered.get(index);
            var mc=minecraft;var level=mc.level;
            var registry=level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK);
            int revision=++loadRevision;selected=null;status="Reading "+file.getFileName()+"...";
            java.util.concurrent.CompletableFuture.supplyAsync(()->{
                try{return BlueprintLibrary.load(file,registry);}
                catch(java.io.IOException ex){throw new java.util.concurrent.CompletionException(ex);}
            },Util.backgroundExecutor()).whenComplete((loaded,error)->mc.execute(()->{
                reading=false;
                if(mc.screen!=this||mc.level!=level||revision!=loadRevision)return;
                if(error==null){selected=loaded;status="";}
                else{selected=null;Throwable cause=error.getCause()==null?error:error.getCause();status=String.valueOf(cause.getMessage());}
            }));
            return true;
        }return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(captured==null&&dy!=0){page=Math.clamp(page+(dy<0?1:-1),0,maxPage());return true;}return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,captured==null?"BLUEPRINTS":"SAVE BLUEPRINT",x+w/2,y+13,TechUi.ACCENT);
        if(captured!=null){
            BlockPos size=BlueprintData.position(captured.getList("size",net.minecraft.nbt.Tag.TAG_INT));
            g.drawCenteredString(font,"Save selected area as a schematic?",x+w/2,y+68,TechUi.TEXT);
            g.drawCenteredString(font,size.getX()+" x "+size.getY()+" x "+size.getZ()+" | "+captured.getList("blocks",net.minecraft.nbt.Tag.TAG_COMPOUND).size()+" blocks",x+w/2,y+85,TechUi.ACCENT);
        }else{
            for(int i=0;i<rows;i++){
                int n=page*rows+i;if(n>=filtered.size())break;Path p=filtered.get(n);int yy=y+88+i*19;
                g.fill(x+12,yy,x+w-12,yy+18,selected!=null&&selected.name().equals(p.getFileName().toString())?0xff24505b:TechUi.PANEL);
                g.drawString(font,font.plainSubstrByWidth(p.getFileName().toString(),w-32),x+16,yy+5,TechUi.TEXT,false);
            }
            use.active=selected!=null;prev.active=page>0;next.active=page<maxPage();
            if(selected!=null){
                var plan=selected.plan();var z=plan.size();
                g.drawString(font,z.getX()+" x "+z.getY()+" x "+z.getZ()+" | "+plan.blocks().size()+" printable | "+plan.skipped()+" skipped",x+12,y+h-45,TechUi.ACCENT,false);
            }else g.drawString(font,"Page "+(page+1)+"/"+(maxPage()+1)+" | "+filtered.size()+" files",x+12,y+h-45,TechUi.MUTED,false);
        }
        if(!status.isEmpty())g.drawCenteredString(font,font.plainSubstrByWidth(status,w-24),x+w/2,y+h-57,0xff8888);
        search.render(g,mx,my,partial);for(var widget:widgets)widget.render(g,mx,my,partial);
    }
}



