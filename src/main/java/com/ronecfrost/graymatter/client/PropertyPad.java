package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

/** Global state catalogue, independent of whatever block the player is currently targeting. */
final class PropertyPad extends TabletScreen {
    private static final String ROTATION="(rotate)";
    private final List<RegionCommand.Region> targets;
    private final ToolWheel.Page parent;
    private final SortedMap<String,SortedSet<String>> catalogue=new TreeMap<>();
    private List<String> properties=List.of(),values=List.of();
    private final List<Button> widgets=new ArrayList<>();
    private String property=ControllerClient.stateAction==8?ControllerClient.stateProperty:ROTATION;
    private String value=ControllerClient.stateAction==2?"clockwise_90":ControllerClient.stateAction==3?"counterclockwise_90":ControllerClient.stateValue;
    private EditBox search;
    private Button use,pPrev,pNext,vPrev,vNext,movement;
    private int x,y,w,h,rows,gridY,left,right,colW,pOffset,vOffset;
    PropertyPad(List<RegionCommand.Region> targets,ToolWheel.Page parent){
        super(Component.literal("Nanomaterial state brush"));this.targets=List.copyOf(targets);this.parent=parent;
    }
    @Override public boolean isPauseScreen(){return false;}
    private Button button(String label,int x,int y,int w,int h,Runnable run){
        Button b=addRenderableWidget(TechUi.button(Component.literal(label),v->run.run()).bounds(x,y,w,h).build());widgets.add(b);return b;
    }
    private void loadCatalogue(){
        if(!catalogue.isEmpty())return;
        catalogue.put(ROTATION,new TreeSet<>(List.of("clockwise_90","counterclockwise_90")));
        for(Block block:BuiltInRegistries.BLOCK){
            if(!MimicBlock.supported(block.defaultBlockState()))continue;
            for(Property<?> p:block.getStateDefinition().getProperties()){
                catalogue.computeIfAbsent(p.getName(),k->new TreeSet<>()).addAll(StateBrush.values(p));
            }
        }
    }
    private String pretty(String s){
        if(s.equals(ROTATION))return "Rotation";
        return s.replace('_',' ');
    }
    private String movementLabel(){return "Legs: "+(ControllerClient.movementEnabled?"ON":"OFF");}
    private void filter(){
        String q=search.getValue().trim().toLowerCase(Locale.ROOT).replace(' ','_');
        properties=catalogue.entrySet().stream().filter(e->e.getKey().contains(q)||e.getValue().stream().anyMatch(v->v.contains(q))).map(Map.Entry::getKey).toList();
        pOffset=Math.clamp(pOffset,0,Math.max(0,properties.size()-rows));
        if(!properties.contains(property)&&!properties.isEmpty()){property=properties.getFirst();value="";vOffset=0;}
        values=properties.isEmpty()?List.of():new ArrayList<>(catalogue.getOrDefault(property,Collections.emptySortedSet()));
        if(!values.contains(value))value=values.isEmpty()?"":values.getFirst();
        vOffset=Math.clamp(vOffset,0,Math.max(0,values.size()-rows));
        updateButtons();
    }
    private void updateButtons(){
        if(use==null)return;
        use.active=!properties.isEmpty()&&!value.isEmpty();
        pPrev.active=pOffset>0;pNext.active=pOffset+rows<properties.size();
        vPrev.active=vOffset>0;vNext.active=vOffset+rows<values.size();
    }
    private void selectProperty(String p){property=p;value="";vOffset=0;filter();}
    private void apply(){
        if(value.isEmpty()||properties.isEmpty())return;
        int action=property.equals(ROTATION)?value.equals("clockwise_90")?2:3:8;
        if(targets.isEmpty())ControllerClient.chooseStateBrush(property,value,action);
        else ControllerClient.regions(targets,action,MimicCommand.NONE,0,property+"="+value);
        minecraft.setScreen(null);
    }
    @Override protected void init(){
        widgets.clear();use=null;loadCatalogue();
        w=Math.min(350,width-12);h=Math.min(246,height-12);x=(width-w)/2;y=(height-h)/2;
        left=x+12;colW=(w-30)/2;right=left+colW+6;gridY=y+67;rows=Math.max(1,(h-135)/16);
        button("<",x+9,y+8,20,18,()->minecraft.setScreen(new ToolWheel(parent)));
        button("Home",x+33,y+8,38,18,()->{ToolWheel.home();minecraft.setScreen(new PhoneScreen());});
        movement=button(movementLabel(),x+w-73,y+8,64,18,()->{ControllerClient.toggleMovement();movement.setMessage(Component.literal(movementLabel()));});
        String prior=search==null?"":search.getValue();
        search=addRenderableWidget(new EditBox(font,x+12,y+32,w-24,18,Component.literal("Search state properties")));
        search.setTextColor(TechUi.TEXT);
        search.setMaxLength(80);search.setHint(Component.literal("Search properties or values..."));search.setValue(prior);
        search.setResponder(v->{pOffset=vOffset=0;filter();});
        int scrollY=gridY+rows*16+3;
        pPrev=button("^",left,scrollY,24,18,()->{pOffset=Math.max(0,pOffset-rows);updateButtons();});
        pNext=button("v",left+colW-24,scrollY,24,18,()->{pOffset=Math.min(Math.max(0,properties.size()-rows),pOffset+rows);updateButtons();});
        vPrev=button("^",right,scrollY,24,18,()->{vOffset=Math.max(0,vOffset-rows);updateButtons();});
        vNext=button("v",right+colW-24,scrollY,24,18,()->{vOffset=Math.min(Math.max(0,values.size()-rows),vOffset+rows);updateButtons();});
        int bw=(w-30)/2;
        use=button(targets.isEmpty()?"Use brush":"Apply to selection",x+12,y+h-26,bw,20,this::apply);
        button("Debug stick mode",x+w-12-bw,y+h-26,bw,20,()->{
            ControllerClient.chooseDebugStick();minecraft.setScreen(null);
            ControllerClient.notifyPlayer("Debug stick: left selects property, right cycles; Shift reverses");
        });
        filter();
        int selected=properties.indexOf(property);if(selected>=0)pOffset=Math.clamp(selected,0,Math.max(0,properties.size()-rows));
        selected=values.indexOf(value);if(selected>=0)vOffset=Math.clamp(selected,0,Math.max(0,values.size()-rows));
        updateButtons();setInitialFocus(search);
    }
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(super.mouseClicked(mx,my,button))return true;
        if(button!=0||my<gridY||my>=gridY+rows*16)return false;
        int row=(int)((my-gridY)/16);
        if(mx>=left&&mx<left+colW&&pOffset+row<properties.size()){selectProperty(properties.get(pOffset+row));return true;}
        if(mx>=right&&mx<right+colW&&vOffset+row<values.size()){value=values.get(vOffset+row);updateButtons();return true;}
        return false;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(dy==0)return super.mouseScrolled(mx,my,dx,dy);
        int step=dy<0?1:-1;
        if(mx>=left&&mx<left+colW&&my>=gridY&&my<gridY+rows*16)pOffset=Math.clamp(pOffset+step,0,Math.max(0,properties.size()-rows));
        else if(mx>=right&&mx<right+colW&&my>=gridY&&my<gridY+rows*16)vOffset=Math.clamp(vOffset+step,0,Math.max(0,values.size()-rows));
        else return super.mouseScrolled(mx,my,dx,dy);
        updateButtons();return true;
    }
    private void column(GuiGraphics g,List<String> list,int offset,int bx,String chosen,int mx,int my){
        for(int i=0;i<rows;i++){
            int yy=gridY+i*16;boolean inside=mx>=bx&&mx<bx+colW&&my>=yy&&my<yy+15;
            String s=offset+i<list.size()?list.get(offset+i):"";
            g.fill(bx,yy,bx+colW,yy+15,s.equals(chosen)&&!s.isEmpty()?0xff24505b:inside&&!s.isEmpty()?0xff37515e:0xff24353e);
            if(!s.isEmpty())g.drawString(font,font.plainSubstrByWidth(pretty(s),colW-8),bx+4,yy+4,TechUi.TEXT,false);
        }
    }
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);
        g.drawCenteredString(font,"STATE BRUSH",x+w/2,y+13,TechUi.ACCENT);
        g.drawString(font,"Property ("+properties.size()+")",left,y+55,TechUi.ACCENT,false);
        g.drawString(font,"Value ("+values.size()+")",right,y+55,TechUi.ACCENT,false);
        column(g,properties,pOffset,left,property,mx,my);column(g,values,vOffset,right,value,mx,my);
        String summary=properties.isEmpty()?"No matches":pretty(property)+": "+pretty(value);
        g.drawCenteredString(font,font.plainSubstrByWidth(summary,w-24),x+w/2,y+h-39,TechUi.MUTED);
        search.render(g,mx,my,partial);for(Button b:widgets)b.render(g,mx,my,partial);
    }
}



