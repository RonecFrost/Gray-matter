package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.network.PacketDistributor;

/** Read-only creative-style catalogue, not a source of actual item stacks. */
public final class MimicPalette extends TabletScreen {
    private record Entry(ResourceLocation id,ItemStack stack,String search){}
    private final List<RegionCommand.Region> targets;
    private final List<Entry> all=new ArrayList<>();
    private List<Entry> filtered=List.of();
    private Entry selected;
    private EditBox search;
    private Button back,home,movement,apply,prev,next,rotate,unmimic;
    private int turns;
    private boolean brush(){return targets.isEmpty();}
    private String rotationLabel(){return "Rotate: "+(turns*90)+"°";}
    private int x,y,w,h,cols,rows,page,gridY,gridX;
    public MimicPalette(BlockPos a,BlockPos b){this(a==null?List.of():List.of(new RegionCommand.Region(a,b)));}
    public MimicPalette(List<RegionCommand.Region> targets){super(Component.literal("Mimicry palette"));this.targets=List.copyOf(targets);turns=brush()?ControllerClient.brushRotation:0;}
    @Override public boolean isPauseScreen(){return false;}
    private String moveLabel(){return "Legs: "+(ControllerClient.movementEnabled?"ON":"OFF");}
    @Override protected void init(){
        w=Math.min(350,width-12);h=Math.min(248,height-12);x=(width-w)/2;y=(height-h)/2;
        gridY=y+77;cols=Math.max(1,(w-26)/20);rows=Math.max(1,(h-126)/20);gridX=x+(w-cols*20)/2;
        if(all.isEmpty()){
            for(Block block:BuiltInRegistries.BLOCK){
                if(!MimicBlock.supported(block.defaultBlockState()))continue;
                ResourceLocation id=BuiltInRegistries.BLOCK.getKey(block);ItemStack stack=new ItemStack(block);
                all.add(new Entry(id,stack,(stack.getHoverName().getString()+" "+id).toLowerCase(Locale.ROOT)));
            }
            all.sort(Comparator.comparing(e->e.stack.getHoverName().getString(),String.CASE_INSENSITIVE_ORDER));
            if(brush()&&ControllerClient.brushMaterial!=null)selected=all.stream().filter(e->e.id.equals(ControllerClient.brushMaterial)).findFirst().orElse(null);
        }
        String prior=search==null?"":search.getValue();
        back=addRenderableWidget(TechUi.button(Component.literal("< Back"),btn->minecraft.setScreen(new ToolWheel(brush()?ToolWheel.Page.BUILD:ToolWheel.Page.ACTIONS))).bounds(x+9,y+8,42,18).build());
        home=addRenderableWidget(TechUi.button(Component.literal("Home"),btn->{ToolWheel.home();minecraft.setScreen(new PhoneScreen());}).bounds(x+55,y+8,38,18).build());
        movement=addRenderableWidget(TechUi.button(Component.literal(moveLabel()),btn->{ControllerClient.toggleMovement();btn.setMessage(Component.literal(moveLabel()));}).bounds(x+w-73,y+8,64,18).build());
        unmimic=addRenderableWidget(TechUi.button(Component.literal("Unmimic - restore silver"),btn->{
            if(brush())ControllerClient.chooseBrush(MimicCommand.NONE,0,"Unmimic");
            else ControllerClient.regions(targets,1,MimicCommand.NONE,0,"");
            minecraft.setScreen(null);
        }).bounds(x+12,y+32,w-24,18).build());
        search=addRenderableWidget(new EditBox(font,x+12,y+54,w-24,18,Component.literal("Search blocks")));
        search.setTextColor(TechUi.TEXT);
        search.setMaxLength(80);search.setHint(Component.literal("Search blocks..."));search.setValue(prior);
        search.setResponder(v->{page=0;filter();});
        prev=addRenderableWidget(TechUi.button(Component.literal("<"),btn->{page=Math.max(0,page-1);buttons();}).bounds(x+12,y+h-25,25,18).build());
        next=addRenderableWidget(TechUi.button(Component.literal(">"),btn->{page=Math.min(maxPage(),page+1);buttons();}).bounds(x+41,y+h-25,25,18).build());
        rotate=addRenderableWidget(TechUi.button(Component.literal(rotationLabel()),btn->{turns=(turns+1)%4;btn.setMessage(Component.literal(rotationLabel()));}).bounds(x+w-104,y+h-48,92,18).build());
        apply=addRenderableWidget(TechUi.button(Component.literal(brush()?"Use brush":"Apply"),btn->{
            if(selected==null)return;
            if(brush()){ControllerClient.chooseBrush(selected.id,turns,selected.stack.getHoverName().getString());minecraft.setScreen(null);return;}
            if(ControllerClient.held(minecraft).isEmpty())return;
            ControllerClient.regions(targets,0,selected.id,turns,"");minecraft.setScreen(null);
        }).bounds(x+w-86,y+h-25,74,18).build());
        filter();setInitialFocus(search);
    }
    private int maxPage(){return Math.max(0,(filtered.size()-1)/(cols*rows));}
    private void buttons(){if(prev!=null){prev.active=page>0;next.active=page<maxPage();apply.active=selected!=null;}}
    private void filter(){
        String q=search.getValue().toLowerCase(Locale.ROOT).trim();
        filtered=all.stream().filter(e->e.search.contains(q)).toList();page=Math.min(page,maxPage());buttons();
    }
    private Entry at(double mx,double my){
        if(mx<gridX||my<gridY||mx>=gridX+cols*20||my>=gridY+rows*20)return null;
        int i=page*cols*rows+(int)((my-gridY)/20)*cols+(int)((mx-gridX)/20);
        return i<filtered.size()?filtered.get(i):null;
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        Entry e=at(mx,my);
        if(button==0&&e!=null){selected=e;buttons();return true;}return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(dy!=0){page=Math.clamp(page+(dy<0?1:-1),0,maxPage());buttons();return true;}return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"MIMIC",x+w/2+9,y+13,TechUi.ACCENT);
        int count=cols*rows;
        for(int n=0;n<count;n++){
            int i=page*count+n,cx=gridX+(n%cols)*20,cy=gridY+(n/cols)*20;
            Entry e=i<filtered.size()?filtered.get(i):null;
            boolean hover=mx>=cx&&mx<cx+20&&my>=cy&&my<cy+20;
            g.fill(cx,cy,cx+19,cy+19,e!=null&&e==selected?0xff81bec9:hover?0xff547781:TechUi.PANEL);
            if(e!=null)g.renderItem(e.stack,cx+2,cy+2);
        }
        g.drawString(font,"Page "+(page+1)+"/"+(maxPage()+1)+" | "+filtered.size()+" blocks",x+12,y+h-45,TechUi.MUTED,false);
        if(selected!=null){
            String name=selected.stack.getHoverName().getString();g.drawString(font,font.plainSubstrByWidth(name,Math.max(10,w-166)),x+75,y+h-20,TechUi.ACCENT,false);
        }
        movement.setMessage(Component.literal(moveLabel()));
        back.render(g,mx,my,partial);home.render(g,mx,my,partial);unmimic.render(g,mx,my,partial);movement.render(g,mx,my,partial);search.render(g,mx,my,partial);
        prev.render(g,mx,my,partial);next.render(g,mx,my,partial);rotate.render(g,mx,my,partial);apply.render(g,mx,my,partial);
        Entry hovered=at(mx,my);if(hovered!=null)g.renderTooltip(font,hovered.stack,mx,my);
    }
}



