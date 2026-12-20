package com.ronecfrost.graymatter.client;
import com.ronecfrost.graymatter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Core program list and a persistent, per-tablet, per-network draft editor. */
public final class LogisticsScreen extends Screen {
    private static int selecting;
    private static String selectionNetwork="";
    private final boolean draft;
    private LogisticsSnapshot state;
    private RouteDraft current=RouteDraft.EMPTY;
    private boolean initialized,tube,requestMode;private int speed;private Button modeButton,inputButton;
    private int x,y,w,h,page,clock;
    private EditBox batch,target,reserve;
    private Button filterButton,sourceSlots,outputSlots;
    private String message="";
    public LogisticsScreen(){this(false);}
    LogisticsScreen(boolean draft){super(Component.literal("Logistics"));this.draft=draft;}
    LogisticsScreen(RouteDraft initial){this(true);current=initial;tube=initial.tube();requestMode=initial.request();speed=initial.speed();initialized=true;}
    static boolean selecting(){
        var mc=Minecraft.getInstance();var s=ControllerClient.held(mc);
        return selecting>0&&mc.level!=null&&ControllerItem.hasNetwork(mc.player,s)&&selectionNetwork.equals(ControllerItem.linked(s));
    }
    static void cancelSelection(){selecting=0;selectionNetwork="";}
    static RouteDraft heldDraft(Minecraft mc){return mc.level==null?RouteDraft.EMPTY:ControllerItem.draft(ControllerClient.held(mc),mc.level);}
    static void capture(Minecraft mc){
        if(!selecting())return;
        HitResult hit=mc.player.pick(24,1f,false);
        if(!(hit instanceof BlockHitResult b)||hit.getType()!=HitResult.Type.BLOCK){ControllerClient.notifyPlayer("Aim at an inventory");return;}
        PacketDistributor.sendToServer(new LogisticsCommand(selecting==1?4:5,0,b.getBlockPos(),b.getDirection(),BlockPos.ZERO,Direction.UP,"*",16,0,0));
    }
    public static void receive(LogisticsSnapshot p){
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof RouteSlotScreen editor){editor.receive(p);return;}
        if(mc.screen instanceof MachineScreen m){m.receivePrograms(p);return;}
        if(mc.screen instanceof LogisticsScreen s){
            s.state=p;s.current=p.draft();if(!p.status().isEmpty())s.message=p.status();
            if(s.draft&&p.status().equals("Route created")){cancelSelection();mc.setScreen(new LogisticsScreen());}
            else if(!s.draft||p.status().equals("Route added; configure another"))s.rebuildWidgets();
        }else if(selecting()&&!p.status().isEmpty()){
            if(p.status().equals("Input selected")||p.status().equals("Output selected")){
                boolean input=p.status().startsWith("Input");cancelSelection();mc.setScreen(new RouteSlotScreen(p.draft(),input?1:2));
            }else ControllerClient.notifyPlayer(p.status()+" | R: draft");
        }
    }
    private void request(int action,int id){PacketDistributor.sendToServer(LogisticsCommand.simple(action,id));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private Button button(String name,int bx,int by,int bw,int bh,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(name),b->f.run()).bounds(bx,by,bw,bh).build());}
    private EditBox field(int bx,int by,int bw,String label,String value,int max){var f=addRenderableWidget(new EditBox(font,bx,by,bw,18,Component.literal(label)));f.setMaxLength(max);f.setTextColor(TechUi.TEXT);f.setValue(value);return f;}
    private boolean save(int action){
        try{int b=Integer.parseInt(batch.getValue()),t=Integer.parseInt(target.getValue()),r=Integer.parseInt(reserve.getValue());
            if(b<1||b>64||t<0||r<0||t>1000000||r>1000000){message="Invalid quantities or filter";return false;}
            PacketDistributor.sendToServer(new LogisticsCommand(action,0,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,current.filter(),b,t,r,tube,speed,requestMode));return true;
        }catch(NumberFormatException ex){message="Enter whole numbers";return false;}
    }
    private void editor(int mode){if(save(7))minecraft.setScreen(new RouteSlotScreen(current,mode));}
    static String filterName(String filter){if(filter.equals("*"))return "Any item";var id=ResourceLocation.tryParse(filter);return id==null?filter:new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName().getString();}
    private static String slotName(int slot){return slot<0?"Any slot":"Slot "+(slot+1);}
    private void begin(int mode){if(!save(7))return;selecting=mode;selectionNetwork=ControllerItem.linked(ControllerClient.held(minecraft));minecraft.setScreen(null);ControllerClient.notifyPlayer("Shift + right-click "+(mode==1?"input":"output")+" inventory | R: draft");}
    @Override protected void init(){
        w=Math.min(340,width-8);h=Math.min(248,height-8);x=(width-w)/2;y=(height-h)/2;
        if(!initialized){current=heldDraft(minecraft);tube=current.tube();requestMode=current.request();speed=current.speed();initialized=true;}
        button("Home",x+8,y+7,45,18,()->{if(draft&&!save(7))return;cancelSelection();minecraft.setScreen(new PhoneScreen());});
        if(draft){
            button("Back",x+w-53,y+7,45,18,()->{if(save(7)){cancelSelection();minecraft.setScreen(new LogisticsScreen());}});
            int sw=57;
            inputButton=button("Select",x+w-sw-8,y+31,sw,19,()->begin(1));
            sourceSlots=button("Slots",x+w-2*sw-12,y+31,sw,19,()->editor(1));
            button("Select",x+w-sw-8,y+54,sw,19,()->begin(2));
            outputSlots=button("Slots",x+w-2*sw-12,y+54,sw,19,()->editor(2));
            filterButton=button("Choose item sample",x+31,y+90,w-39,19,()->editor(0));
            int bw=(w-24)/3;batch=field(x+8,y+128,bw,"Batch",Integer.toString(current.batch()),2);target=field(x+12+bw,y+128,bw,"Target",Integer.toString(current.target()),7);reserve=field(x+16+2*bw,y+128,bw,"Reserve",Integer.toString(current.reserve()),7);
            modeButton=button(modeLabel(),x+8,y+151,110,19,()->{if(requestMode){requestMode=false;tube=false;}else if(tube){tube=false;requestMode=requestUnlocked();}else if(tubeUnlocked())tube=true;else if(requestUnlocked())requestMode=true;modeButton.setMessage(Component.literal(modeLabel()));});
            addRenderableWidget(new TechUi.Slider(x+122,y+151,w-130,19,Component.literal("Speed: "+speed+"%"),speed/100.0){
                @Override protected void updateMessage(){setMessage(Component.literal("Speed: "+Math.round(value*100)+"%"));}
                @Override protected void applyValue(){speed=(int)Math.round(value*100);}
            });
            int footer=(w-28)/4;
            button("Clear",x+8,y+h-27,footer,19,()->{request(6,0);cancelSelection();minecraft.setScreen(new LogisticsScreen());});
            button("Save draft",x+12+footer,y+h-27,footer,19,()->{if(save(7)){cancelSelection();minecraft.setScreen(new LogisticsScreen());}});
            button("Activate",x+16+2*footer,y+h-27,footer,19,()->save(1));
            button("Add + next",x+20+3*footer,y+h-27,footer,19,()->save(15));
        }else{
            button("New / resume draft",x+w-115,y+7,107,18,()->minecraft.setScreen(new LogisticsScreen(true))).active=state!=null&&state.editable()&&!state.core().isEmpty();
            int rows=rows();if(state!=null)page=Math.clamp(page,0,Math.max(0,(state.entries().size()-1)/rows));
            if(state!=null)for(int i=0;i<rows&&i+page*rows<state.entries().size();i++){var e=state.entries().get(i+page*rows);int yy=y+61+i*57;
                button(e.enabled()?"Pause":"Resume",x+w-69,yy+3,58,17,()->request(2,e.id())).active=state.editable();
                button("Delete",x+w-69,yy+20,58,17,()->request(3,e.id())).active=state.editable();
                button(e.request()?"Request":e.tube()?"To courier":tubeUnlocked()?"To tube":"Locked",x+w-69,yy+37,58,17,()->request(9,e.id())).active=state.editable()&&!e.request()&&(e.tube()||tubeUnlocked());
                var slider=addRenderableWidget(new TechUi.Slider(x+13,yy+36,w-90,17,Component.literal("Speed: "+e.speed()+"%"),e.speed()/100.0){
                    @Override protected void updateMessage(){setMessage(Component.literal("Speed: "+Math.round(value*100)+"%"));}
                    @Override protected void applyValue(){}
                    @Override public void onRelease(double mx,double my){super.onRelease(mx,my);PacketDistributor.sendToServer(new LogisticsCommand(10,e.id(),BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,"*",1,0,0,e.tube(),(int)Math.round(value*100)));}
                });slider.active=state.editable();}
            button("<",x+8,y+h-25,30,18,()->{page=Math.max(0,page-1);rebuildWidgets();});
            button(">",x+w-38,y+h-25,30,18,()->{if(state!=null)page=Math.min(Math.max(0,(state.entries().size()-1)/rows()),page+1);rebuildWidgets();});
        }
        if(state==null)request(0,0);
    }
    private boolean tubeUnlocked(){return state!=null&&state.tubeUnlocked()||ControllerItem.allows(ControllerClient.held(minecraft),ResearchProject.NANOTUBES);}
    private boolean requestUnlocked(){return state!=null&&state.requestUnlocked()||ControllerItem.allows(ControllerClient.held(minecraft),ResearchProject.REQUESTS);}
    private String modeLabel(){return requestMode?"Mode: Request":tube?"Mode: Tube":"Mode: Courier";}
    private int rows(){return Math.max(1,(h-90)/57);}
    @Override public void tick(){if(!draft&&++clock%40==0)request(0,0);}
    @Override public void onClose(){if(draft&&!save(7))return;cancelSelection();super.onClose();}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,draft?"ROUTE DRAFT":"LOGISTICS",x+w/2,y+13,TechUi.ACCENT);
        if(draft){
            if(inputButton!=null)inputButton.active=!requestMode;
            sourceSlots.active=!requestMode&&current.source()!=null;outputSlots.active=current.output()!=null;
            filterButton.setMessage(Component.literal(font.plainSubstrByWidth("Filter: "+filterName(current.filter())+" (choose sample)",w-45)));
            if(modeButton!=null)modeButton.active=tube||requestMode||tubeUnlocked()||requestUnlocked();
            g.drawString(font,font.plainSubstrByWidth(requestMode?"Input: Any matching inventory":"Input: "+(current.source()==null?"Not selected":current.source().toShortString()+" / "+slotName(current.sourceSlot())),w-135),x+8,y+36,TechUi.GREEN,false);
            g.drawString(font,font.plainSubstrByWidth("Output: "+(current.output()==null?"Not selected":current.output().toShortString()+" / "+slotName(current.outputSlot())),w-135),x+8,y+59,TechUi.BLUE,false);
            g.drawString(font,"Item filter (sample from your inventory)",x+8,y+77,TechUi.MUTED,false);
            TechUi.slot(g,x+8,y+90,19,19,false);var id=ResourceLocation.tryParse(current.filter());if(!current.filter().equals("*")&&id!=null)g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(id)),x+9,y+91);
            int bw=(w-24)/3;g.drawString(font,"Max batch (1-64)",x+8,y+115,TechUi.MUTED,false);g.drawString(font,requestMode?"Exact target":"Keep at dest.",x+12+bw,y+115,TechUi.MUTED,false);g.drawString(font,"Source reserve",x+16+2*bw,y+115,TechUi.MUTED,false);
            g.drawString(font,requestMode?"Item sample + target | network searches sources":tube?"Tube | 200 nanites + 40 per cell":tubeUnlocked()||requestUnlocked()?"Courier: 50 nanites/item | loses 5 every 2s":"Courier | research upgrades at research table",x+8,y+174,TechUi.MUTED,false);
            g.drawString(font,font.plainSubstrByWidth(message,w-16),x+8,y+h-43,TechUi.AMBER,false);
        }else{
            String top=state==null?"Contacting core...":state.core().isEmpty()?state.status():state.core()+" | "+state.energy()+" FE";
            g.drawString(font,font.plainSubstrByWidth(top,w-16),x+8,y+34,TechUi.TEXT,false);
            if(current.source()!=null||current.output()!=null)g.drawString(font,"Unfinished draft saved on tablet",x+8,y+47,TechUi.AMBER,false);
            if(state!=null&&state.entries().isEmpty())g.drawString(font,state.core().isEmpty()?"Connect to a network":"No active routes. Create a draft.",x+8,y+72,TechUi.MUTED,false);
            if(state!=null)for(int i=0;i<rows()&&i+page*rows()<state.entries().size();i++){var e=state.entries().get(i+page*rows());int yy=y+61+i*57;TechUi.strip(g,x+8,yy,w-16,54,e.enabled());
                g.drawString(font,font.plainSubstrByWidth((e.request()?"Request":e.tube()?"Tube":"Courier")+" | "+filterName(e.filter())+" | "+e.batch()+" max/trip",w-84),x+13,yy+3,TechUi.TEXT,false);
                g.drawString(font,font.plainSubstrByWidth((e.request()?"Network":e.from().toShortString()+" "+slotName(e.fromSlot()))+" > "+e.to().toShortString()+" "+slotName(e.toSlot()),w-84),x+13,yy+14,TechUi.MUTED,false);
                g.drawString(font,font.plainSubstrByWidth((e.enabled()?e.status():"Paused | "+e.status())+" | Target "+e.target()+" / Reserve "+e.reserve(),w-84),x+13,yy+26,e.enabled()?TechUi.ACCENT:TechUi.MUTED,false);}
            g.drawCenteredString(font,font.plainSubstrByWidth(message.isEmpty()?"Routes: "+(state==null?0:state.entries().size()):message,w-84),x+w/2,y+h-20,TechUi.MUTED);
        }
        super.render(g,mx,my,partial);
    }
}

