package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.InventoryPlacement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

final class InventoryPalette extends TabletScreen {
    private record Entry(ResourceLocation id,ItemStack icon,int count){}
    private List<Entry> entries=List.of();
    private final List<Button> buttons=new ArrayList<>();
    private EditBox search;
    private Button prev,next,use;
    private ResourceLocation selected;
    private int x,y,w,h,columns,rows,page;
    InventoryPalette(){super(Component.literal("Inventory blocks"));selected=ControllerClient.inventoryItem;}
    @Override public boolean isPauseScreen(){return false;}
    private Button button(String label,int x,int y,int w,int h,Runnable action){
        Button b=addRenderableWidget(TechUi.button(Component.literal(label),v->action.run()).bounds(x,y,w,h).build());buttons.add(b);return b;
    }
    private void refresh(){
        if(minecraft.player==null){entries=List.of();return;}
        Map<ResourceLocation,Entry> map=new HashMap<>();
        for(int i=0;i<minecraft.player.getInventory().getContainerSize();i++){
            ItemStack stack=minecraft.player.getInventory().getItem(i);
            if(stack.isEmpty()||!InventoryPlacement.supported(stack.getItem()))continue;
            ResourceLocation id=BuiltInRegistries.ITEM.getKey(stack.getItem());Entry old=map.get(id);
            map.put(id,new Entry(id,new ItemStack(stack.getItem()),stack.getCount()+(old==null?0:old.count)));
        }
        String q=search.getValue().toLowerCase(Locale.ROOT);
        entries=map.values().stream().filter(e->e.icon.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)||e.id.toString().contains(q))
            .sorted(Comparator.comparing(e->e.icon.getHoverName().getString(),String.CASE_INSENSITIVE_ORDER)).toList();
        page=Math.clamp(page,0,maxPage());
    }
    private int perPage(){return Math.max(1,columns*rows);}
    private int maxPage(){return Math.max(0,(entries.size()-1)/perPage());}
    @Override protected void init(){
        buttons.clear();w=Math.min(350,width-12);h=Math.min(244,height-12);x=(width-w)/2;y=(height-h)/2;
        columns=Math.max(1,(w-24)/25);rows=Math.max(1,(h-116)/25);
        button("<",x+9,y+8,20,18,()->minecraft.setScreen(new ToolWheel(ToolWheel.Page.PLACEMENT)));
        button("Home",x+33,y+8,38,18,()->{ToolWheel.home();minecraft.setScreen(new PhoneScreen());});
        button("Legs: "+(ControllerClient.movementEnabled?"ON":"OFF"),x+w-73,y+8,64,18,()->{ControllerClient.toggleMovement();rebuildWidgets();});
        search=addRenderableWidget(new EditBox(font,x+12,y+36,w-24,20,Component.literal("Search inventory")));
        search.setTextColor(TechUi.TEXT);
        search.setHint(Component.literal("Search available blocks..."));search.setMaxLength(80);
        search.setResponder(v->{page=0;refresh();});
        prev=button("<",x+12,y+h-30,24,22,()->page=Math.max(0,page-1));
        next=button(">",x+40,y+h-30,24,22,()->page=Math.min(maxPage(),page+1));
        use=button("Choose shape",x+w-134,y+h-30,122,22,()->{
            if(InventoryPlacement.count(minecraft.player,selected)>0){
                ControllerClient.inventoryItem=selected;minecraft.setScreen(new PlacementWheel(true));
            }
        });
        refresh();setInitialFocus(search);
    }
    @Override public void tick(){refresh();}
    private int hover(double mx,double my){
        int c=(int)((mx-x-12)/25),r=(int)((my-y-62)/25);
        if(mx<x+12||my<y+62||c>=columns||r>=rows)return -1;
        int i=page*perPage()+r*columns+c;return i<entries.size()?i:-1;
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        int i=hover(mx,my);if(button==0&&i>=0){selected=entries.get(i).id;return true;}return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(dy!=0){page=Math.clamp(page+(dy<0?1:-1),0,maxPage());return true;}return super.mouseScrolled(mx,my,dx,dy);
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"INVENTORY BLOCKS",x+w/2,y+13,TechUi.ACCENT);
        int hover=hover(mx,my);
        for(int i=0;i<perPage();i++){
            int index=page*perPage()+i;if(index>=entries.size())break;Entry e=entries.get(index);
            int xx=x+12+(i%columns)*25,yy=y+62+(i/columns)*25;
            g.fill(xx,yy,xx+24,yy+24,e.id.equals(selected)?0xff24505b:index==hover?0xff294452:TechUi.PANEL);
            g.renderItem(e.icon,xx+4,yy+2);
            g.drawString(font,Integer.toString(e.count),xx+23-font.width(Integer.toString(e.count)),yy+15,0xffffff,true);
        }
        if(entries.isEmpty())g.drawCenteredString(font,"No matching placeable blocks",x+w/2,y+75,TechUi.MUTED);
        var item=InventoryPlacement.item(selected);int n=InventoryPlacement.count(minecraft.player,selected);
        String label=item==null?"Choose a block | Page "+(page+1)+"/"+(maxPage()+1):item.getDescription().getString()+" | "+n+" available";
        g.drawString(font,font.plainSubstrByWidth(label,w-24),x+12,y+h-45,TechUi.ACCENT,false);
        prev.active=page>0;next.active=page<maxPage();use.active=n>0;
        search.render(g,mx,my,partial);for(Button b:buttons)b.render(g,mx,my,partial);
        if(hover>=0){Entry e=entries.get(hover);g.renderTooltip(font,Component.literal(e.icon.getHoverName().getString()+" ("+e.count+")"),mx,my);}
    }
}



