package com.ronecfrost.graymatter.client;

import java.util.*;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.lwjgl.glfw.GLFW;

/** D-pad: horizontal arrows select a state property, vertical arrows cycle its allowed values. */
final class PropertyPad extends Screen {
    private final List<RegionCommand.Region> targets;
    private final ToolWheel.Page parent;
    private final List<Button> widgets=new ArrayList<>();
    private final SortedMap<String,String> properties=new TreeMap<>();
    private int x,y,w,h,index;
    private String current="";
    private Button up,down,left,right;
    PropertyPad(List<RegionCommand.Region> targets,ToolWheel.Page parent){
        super(Component.literal("Nanomaterial D-pad"));this.targets=List.copyOf(targets);this.parent=parent;
    }
    @Override public boolean isPauseScreen(){return false;}
    private Button button(String label,int x,int y,int w,int h,Runnable run){
        Button b=addRenderableWidget(Button.builder(Component.literal(label),v->run.run()).bounds(x,y,w,h).build());widgets.add(b);return b;
    }
    private static <T extends Comparable<T>> String value(BlockState s,Property<T> p){return p.getName(s.getValue(p));}
    private void scan(){
        properties.clear();if(minecraft.level==null)return;
        Set<BlockPos> seen=new HashSet<>();
        outer:for(var region:targets)for(BlockPos pos:BuildShape.SOLID.blocks(region.a(),region.b())){
            if(!seen.add(pos))continue;if(seen.size()>BuildShape.MAX_BLOCKS)break outer;
            if(minecraft.level.getBlockEntity(pos) instanceof MimicEntity e){
                BlockState state=e.appearance();
                for(Property<?> p:state.getProperties()){
                    String v=value(state,p);properties.merge(p.getName(),v,(a,b)->a.equals(b)?a:"Mixed");
                }
            }
        }
        if(!properties.containsKey(current)){index=Math.min(index,Math.max(0,properties.size()-1));current=properties.isEmpty()?"":new ArrayList<>(properties.keySet()).get(index);}
        else index=new ArrayList<>(properties.keySet()).indexOf(current);
    }
    private void choose(int d){scan();if(properties.isEmpty())return;index=Math.floorMod(index+d,properties.size());current=new ArrayList<>(properties.keySet()).get(index);}
    private void apply(int action){if((action==4||action==5)&&current.isEmpty())return;ControllerClient.regions(targets,action,MimicCommand.NONE,0,current);}
    @Override protected void init(){
        widgets.clear();w=Math.min(330,width-12);h=Math.min(218,height-12);x=(width-w)/2;y=(height-h)/2;int mid=x+w/2,cy=y+Math.min(103,h/2+3);
        button("<",x+9,y+8,20,18,()->minecraft.setScreen(new ToolWheel(parent)));
        button("Home",x+33,y+8,38,18,()->{ToolWheel.home();minecraft.setScreen(new ToolWheel());});
        button("Legs: "+(ControllerClient.movementEnabled?"ON":"OFF"),x+w-73,y+8,64,18,()->{ControllerClient.toggleMovement();rebuildWidgets();});
        up=button("^",mid-18,cy-27,36,22,()->apply(4));down=button("v",mid-18,cy+23,36,22,()->apply(5));
        left=button("<",mid-60,cy-2,36,22,()->choose(-1));right=button(">",mid+24,cy-2,36,22,()->choose(1));
        int bw=Math.min(112,(w-30)/2);
        button("Rotate -90",mid-bw-3,y+h-31,bw,20,()->apply(3));
        button("Rotate +90",mid+3,y+h-31,bw,20,()->apply(2));
        scan();
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        switch(key){case GLFW.GLFW_KEY_LEFT->choose(-1);case GLFW.GLFW_KEY_RIGHT->choose(1);case GLFW.GLFW_KEY_UP->apply(4);case GLFW.GLFW_KEY_DOWN->apply(5);default->{return super.keyPressed(key,scan,modifiers);}}
        return true;
    }
    @Override public void tick(){scan();boolean active=!properties.isEmpty();up.active=down.active=left.active=right.active=active;}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        g.fill(0,0,width,height,0x70080c10);g.fill(x,y,x+w,y+h,0xff52616a);g.fill(x+4,y+4,x+w-4,y+h-4,0xff17242c);
        g.drawCenteredString(font,"D-PAD",x+w/2,y+13,0x9ce2e9);
        g.drawCenteredString(font,targets.size()+" target region(s) | nanomaterial only",x+w/2,y+36,0xc4d9df);
        g.drawCenteredString(font,current.isEmpty()?"No editable properties":current+": "+properties.get(current),x+w/2,y+49,0xffffff);
        g.drawCenteredString(font,"Property",x+w/2,y+Math.min(103,h/2+3)+5,0x9ce2e9);
        for(Button b:widgets)b.render(g,mx,my,partial);
    }
}
