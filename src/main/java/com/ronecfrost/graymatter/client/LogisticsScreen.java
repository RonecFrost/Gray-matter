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
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Searchable route manager and persistent, per-tablet, per-network editor. */
public final class LogisticsScreen extends TabletScreen {
    private static int selecting;private static boolean selectingLiquid,selectionReturnToManager;private static RouteDraft selectionDraft;
    private static String selectionNetwork="";private static Direction pumpIntake=Direction.DOWN;private static double nodeDepth=6;private static boolean nodeFree;
    private static int viewMode,folderFilter=-1;private static boolean infrastructure;
    private static String searchText="",viewNetwork="";
    private final boolean draft;
    private LogisticsSnapshot state;
    private RouteDraft current=RouteDraft.EMPTY;
    private boolean initialized,tube,requestMode,confirmDelete,isolated;private ConduitType conduit=ConduitType.ITEMS;private int speed;
    private Button courierTab,infrastructureTab,pathButton,cargoModeButton,requestModeButton,filterButton;private Button inputButton,outputButton,sourceSlots,outputSlots,folderButton,newButton,editButton,pauseButton,deleteButton,isolationButton;
    private final List<Button> viewButtons=new ArrayList<>();
    private int x,y,w,h,page,clock,selected=-1;
    private EditBox batch,target,reserve,routeName,search;
    private String message="";
    public LogisticsScreen(){this(false);}
    LogisticsScreen(boolean draft){super(Component.literal("Logistics"));this.draft=draft;}
    LogisticsScreen(RouteDraft initial){this(true);current=initial;conduit=ConduitType.of(initial.filter());tube=initial.tube();requestMode=initial.request();isolated=initial.isolated();speed=initial.speed();initialized=true;}
    static boolean selecting(){
        var mc=Minecraft.getInstance();var s=ControllerClient.held(mc);
        return selecting>0&&mc.level!=null&&ControllerItem.ready(s)&&(selecting==6||machineSelectionMode()||ControllerItem.hasNetwork(mc.player,s)&&selectionNetwork.equals(ControllerItem.linked(s)));
    }
    static void cancelSelection(){selecting=0;selectingLiquid=false;selectionReturnToManager=false;selectionNetwork="";selectionDraft=null;}
    static Screen finishSelection(Minecraft mc){
        RouteDraft saved=selectionDraft!=null?selectionDraft:heldDraft(mc);boolean manager=selectionReturnToManager;int mode=selecting;cancelSelection();
        return mode==6?new PhoneScreen():mode==3||mode==5?new MachinesScreen(pumpIntake):mode==4?new RouteWaypointScreen(saved):manager?new RouteEndpointsScreen(saved,mode==1):new LogisticsScreen(saved);
    }
    static RouteDraft heldDraft(Minecraft mc){return selecting()&&selectionDraft!=null?selectionDraft:mc.level==null?RouteDraft.EMPTY:ControllerItem.draft(ControllerClient.held(mc),mc.level);}
    private static boolean machineSelectionMode(){return selecting==3||selecting==5;}
    static boolean machineSelection(){return selecting()&&machineSelectionMode();}
    static boolean connectionSelection(){return selecting()&&selecting==6;}
    static boolean waypointSelection(){return selecting()&&selecting==4;}
    static String selectionHelp(){return connectionSelection()?"Shift+right-click conduit | R: home":waypointSelection()?"Right drag: node | wheel: depth | left: undo | R: confirm":machineSelection()?"Shift+right-click: "+(selecting==5?"revert":"place pump")+" | R: done":"Shift+right-click | R: done";}
    static void scrollWaypoint(double amount){nodeFree=true;nodeDepth=Math.clamp(nodeDepth+amount,2,24);}
    static void undoWaypoint(){PacketDistributor.sendToServer(LogisticsCommand.simple(27,-1));}
    static BlockPos waypointTarget(Minecraft mc){
        var hit=mc.player.pick(24,1f,false);
        if(!nodeFree&&hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK)return b.getBlockPos().relative(b.getDirection());
        return BlockPos.containing(mc.player.getEyePosition().add(mc.player.getLookAngle().scale(nodeDepth)));
    }
    static void beginConnectionSelection(Minecraft mc){ConnectionSelectorScreen.clear();beginSelection(mc,6,ConduitType.DATA,RouteDraft.EMPTY,false);}
    static void beginMachine(Minecraft mc,Direction intake,boolean revert){pumpIntake=intake;beginSelection(mc,revert?5:3,ConduitType.LIQUID,heldDraft(mc),false);}
    static BlockPos machineTarget(Minecraft mc){
        if(!machineSelectionMode()||mc.player==null||mc.level==null)return null;
        var hit=mc.player.pick(24,1f,selecting==3);
        if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK){
            var state=mc.level.getBlockState(b.getBlockPos());
            if(selecting==5||state.is(GrayMatter.PUMP.get())||state.is(GrayMatter.MATERIAL.get()))return b.getBlockPos();
            return b.getBlockPos().relative(b.getDirection());
        }
        return selecting==3?BlockPos.containing(mc.player.getEyePosition().add(mc.player.getLookAngle().scale(6))):null;
    }
    static void capture(Minecraft mc){
        if(!selecting())return;
        if(selecting==6){var hit=mc.player.pick(24,1f,false);if(hit instanceof BlockHitResult b&&hit.getType()==HitResult.Type.BLOCK){mc.setScreen(new ConnectionSelectorScreen(b.getBlockPos(),b.getDirection()));}else ControllerClient.notifyPlayer("Aim at a conduit");return;}
        if(selecting==4){PacketDistributor.sendToServer(new LogisticsCommand(26,0,waypointTarget(mc),Direction.UP,BlockPos.ZERO,Direction.UP,"*",16,0,0));return;}
        if(machineSelectionMode()){
            BlockPos pos=machineTarget(mc);
            if(pos==null){ControllerClient.notifyPlayer("Aim at an existing pump");return;}
            PacketDistributor.sendToServer(new LogisticsCommand(25,selecting==5?1:0,pos,pumpIntake,BlockPos.ZERO,Direction.UP,"*",16,0,0));return;
        }
        HitResult hit=mc.player.pick(24,1f,selectingLiquid);
        if(!(hit instanceof BlockHitResult b)||hit.getType()!=HitResult.Type.BLOCK){ControllerClient.notifyPlayer("Aim at a compatible block face");return;}
        PacketDistributor.sendToServer(new LogisticsCommand(selecting==1?4:5,0,b.getBlockPos(),b.getDirection(),BlockPos.ZERO,Direction.UP,"*",16,0,0));
    }
    public static void receive(LogisticsSnapshot p){
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof ConnectionSelectorScreen selector){selector.receive(p);return;}
        if(mc.screen instanceof ConnectionTypeScreen types){types.receive(p);return;}
        if(mc.screen instanceof RouteWaypointScreen nodes){nodes.receive(p);return;}
        if(mc.screen instanceof MachinesScreen machines){machines.receive(p);return;}
        if(mc.screen instanceof RouteEndpointsScreen endpoints){endpoints.receive(p);return;}
        if(mc.screen instanceof CourierFilterScreen filters){filters.receive(p);return;}
        if(mc.screen instanceof RouteSlotScreen editor){editor.receive(p);return;}
        if(mc.screen instanceof RouteFolderScreen folders){folders.receive(p);return;}
        if(mc.screen instanceof MachineScreen m){m.receivePrograms(p);return;}
        if(mc.screen instanceof LogisticsScreen s){
            s.state=p;s.current=p.draft();if(!p.status().isEmpty())s.message=p.status();
            if(!s.draft&&(p.status().equals("Edit opened")||p.status().equals("Draft ready"))){mc.setScreen(new LogisticsScreen(p.draft()));return;}
            if(s.draft&&p.status().equals("Courier mode updated")){mc.setScreen(new LogisticsScreen(p.draft()));return;}
            if(s.draft&&(p.status().equals("Route created")||p.status().equals("Route edit saved"))){infrastructure=s.tube;cancelSelection();mc.setScreen(new LogisticsScreen());return;}
            if(s.draft&&p.status().equals("Route added; configure another")){s.conduit=ConduitType.of(s.current.filter());s.tube=s.current.tube();s.requestMode=s.current.request();s.isolated=s.current.isolated();s.speed=s.current.speed();s.rebuildWidgets();}
            if(folderFilter>0&&p.folders().stream().noneMatch(f->f.id()==folderFilter))folderFilter=-1;
        }else if(selecting()&&!p.status().isEmpty()){
            selectionDraft=p.draft();
            // Keep picking/toggling endpoints until R returns to the saved draft.
            ControllerClient.notifyPlayer(p.status()+" | "+selectionHelp());
        }
    }
    void selectFolder(int id,LogisticsSnapshot snapshot){folderFilter=id;state=snapshot;current=snapshot.draft();page=0;selected=-1;confirmDelete=false;minecraft.setScreen(this);}
    private void request(int action,int id){PacketDistributor.sendToServer(LogisticsCommand.simple(action,id));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void renderBackground(GuiGraphics g,int mx,int my,float partial){}
    private Button button(String name,int bx,int by,int bw,int bh,Runnable f){return addRenderableWidget(TechUi.button(Component.literal(name),b->f.run()).bounds(bx,by,bw,bh).build());}
    private EditBox field(int bx,int by,int bw,String label,String value,int max){var f=addRenderableWidget(new EditBox(font,bx,by,bw,18,Component.literal(label)));f.setMaxLength(max);f.setTextColor(TechUi.TEXT);f.setValue(value);return f;}
    private boolean save(int action){
        try{int b=Integer.parseInt(batch.getValue()),t=Integer.parseInt(target.getValue()),r=Integer.parseInt(reserve.getValue());
            if(b<1||b>CourierMaterial.maxBatch(current.filter())||t<0||r<0||t>1000000||r>1000000){message="Invalid quantities";return false;}
            PacketDistributor.sendToServer(new LogisticsCommand(action,0,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,conduit!=ConduitType.ITEMS?conduit.token:ConduitType.of(current.filter())!=ConduitType.ITEMS?"*":current.filter(),b,t,r,tube,speed,requestMode,routeName.getValue(),isolated));return true;
        }catch(NumberFormatException ex){message="Enter whole numbers";return false;}
    }
    private void editor(int mode){if(save(7))minecraft.setScreen(new RouteSlotScreen(current,mode));}
    private void manage(boolean input){if(save(7))minecraft.setScreen(new RouteEndpointsScreen(current,input));}
    static String filterName(String filter){if(ConduitType.of(filter)!=ConduitType.ITEMS)return ConduitType.of(filter).label;if(filter.equals("*"))return "Any item";if(CourierMaterial.any(filter))return "Any nanomaterial";if(CourierMaterial.nanites(filter))return "Nanites";var id=ResourceLocation.tryParse(CourierMaterial.isBulk(filter)?CourierMaterial.key(filter):filter);return id==null?filter:new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName().getString()+(CourierMaterial.isBulk(filter)?" NM":"");}
    private static ItemStack icon(LogisticsSnapshot.Entry e){
        var type=ConduitType.of(e.filter());if(type!=ConduitType.ITEMS)return new ItemStack(type==ConduitType.POWER?Items.REDSTONE:type==ConduitType.DATA?Items.COMPARATOR:Items.WATER_BUCKET);
        if(!e.filter().equals("*")){var id=ResourceLocation.tryParse(CourierMaterial.isBulk(e.filter())?CourierMaterial.key(e.filter()):e.filter());if(id!=null){var item=BuiltInRegistries.ITEM.get(id);if(item!=Items.AIR)return new ItemStack(item);}}
        return new ItemStack(e.request()?Items.HOPPER:e.tube()?Items.IRON_BARS:Items.CHEST);
    }
    private static String slotName(int slot){return slot<0?"Any slot":"Slot "+(slot+1);}
    private void begin(int mode){if(save(7))beginSelection(minecraft,mode,conduit,null,false);}
    static void beginSelection(Minecraft mc,int mode,ConduitType type,RouteDraft saved,boolean returnToManager){
        selecting=mode;selectingLiquid=mode==1&&type==ConduitType.LIQUID;selectionReturnToManager=returnToManager;
        if(mode==4){nodeDepth=6;nodeFree=false;}
        selectionDraft=saved;selectionNetwork=ControllerItem.linked(ControllerClient.held(mc));mc.setScreen(null);
        ControllerClient.notifyPlayer(mode==6?selectionHelp():mode==3?"Shift + right-click place or reorient pump; intake "+pumpIntake.getName()+" | R: done":mode==5?"Shift + right-click pump to revert | R: done":mode==4?selectionHelp():selectingLiquid?"Shift + right-click water, tank or pump outlet | R: done":type==ConduitType.DATA||type==ConduitType.POWER?"Shift + right-click connection faces | R: done":"Shift + right-click "+(mode==1?"input":"output")+" faces | R: done");
    }
    @Override protected void init(){
        w=Math.min(410,width-8);h=Math.min(266,height-8);x=(width-w)/2;y=(height-h)/2;
        if(!initialized){current=heldDraft(minecraft);conduit=ConduitType.of(current.filter());tube=current.tube();requestMode=current.request();isolated=current.isolated();speed=current.speed();initialized=true;}
        String network=ControllerItem.linked(ControllerClient.held(minecraft));
        if(!network.equals(viewNetwork)){viewNetwork=network;folderFilter=-1;searchText="";page=0;selected=-1;}
        button("Home",x+8,y+7,45,18,()->{if(draft&&!save(7))return;cancelSelection();minecraft.setScreen(new PhoneScreen());});
        if(draft){
            button("Back",x+w-53,y+7,45,18,()->{if(save(7)){cancelSelection();minecraft.setScreen(new LogisticsScreen());}});
            int fw=Math.max(83,w/3);
            routeName=field(x+8,y+29,w-fw-20,"Route name",current.name(),40);routeName.setHint(Component.literal("Route name (optional)"));
            folderButton=button("Unfiled",x+w-fw-8,y+29,fw,18,()->{if(save(7))minecraft.setScreen(new RouteFolderScreen(this,true,state,current.folder()));});
            boolean neutral=current.connectionNetwork(),items=conduit==ConduitType.ITEMS;
            int sw=57;
            inputButton=button("Add +",x+w-sw-8,y+50,sw,19,()->begin(1));sourceSlots=button("Manage",x+w-2*sw-12,y+50,sw,19,()->manage(true));
            outputButton=button("Add +",x+w-sw-8,y+71,sw,19,()->begin(2));outputSlots=button("Manage",x+w-2*sw-12,y+71,sw,19,()->manage(false));
            outputButton.visible=outputSlots.visible=!neutral;
            int bw=(w-24)/3;batch=field(x+8,y+141,bw,"Batch",Integer.toString(current.batch()),4);target=field(x+12+bw,y+141,bw,"Target",Integer.toString(current.target()),7);reserve=field(x+16+2*bw,y+141,bw,"Reserve",Integer.toString(current.reserve()),7);
            batch.visible=target.visible=reserve.visible=items;
            if(!tube){
                int cw=(w-24)/3;
                cargoModeButton=button("Items",x+8,y+92,cw,19,()->{if(save(7))request(33,CourierMaterial.nanites(current.filter())?0:CourierMaterial.isBulk(current.filter())?2:1);});
                requestModeButton=button("Route",x+12+cw,y+92,cw,19,()->{if(save(7))request(34,0);});
                filterButton=button("Filter",x+16+2*cw,y+92,cw,19,()->{if(save(7))minecraft.setScreen(new CourierFilterScreen(current));});
            }
            isolationButton=button(isolated?"Isolated":"Bundled",x+8,y+185,91,19,()->{isolated=!isolated;});
            pathButton=button("Path: Auto",x+104,y+185,w-112,19,()->{if(save(7))minecraft.setScreen(new RouteWaypointScreen(current));});
            int footer=(w-28)/4;
            button("Clear",x+8,y+h-27,footer,19,()->{request(6,0);cancelSelection();minecraft.setScreen(new LogisticsScreen());});
            button("Save draft",x+12+footer,y+h-27,footer,19,()->{if(save(7)){cancelSelection();minecraft.setScreen(new LogisticsScreen());}});
            if(current.editingId()>0)button("Apply changes",x+16+2*footer,y+h-27,2*footer+4,19,()->save(1));
            else{button(tube?"Build":"Activate",x+16+2*footer,y+h-27,footer,19,()->save(1));button("Add + next",x+20+3*footer,y+h-27,footer,19,()->save(15));}
        }else{
            newButton=button("New / resume",x+w-106,y+7,98,18,()->{
                if(current.hasWork()||!infrastructure)request(21,Math.max(0,folderFilter));
                else minecraft.setScreen(new ConnectionTypeScreen(state,Math.max(0,folderFilter)));
            });
            int tw=(w-24)/2;
            courierTab=button("AI Core Couriers",x+8,y+29,tw,18,()->{infrastructure=false;page=0;selected=-1;});
            infrastructureTab=button("Infrastructure Build Orders",x+12+tw,y+29,tw,18,()->{infrastructure=true;page=0;selected=-1;});

            search=field(x+8,y+51,w-164,"Search routes",searchText,64);search.setHint(Component.literal("Search all routes..."));
            search.setResponder(q->{searchText=q;page=0;selected=-1;confirmDelete=false;});
            viewButtons.clear();String[] modes={"Details","List","Icons"};
            for(int i=0;i<3;i++){final int v=i;viewButtons.add(button(modes[i],x+w-151+i*48,y+51,46,18,()->{viewMode=v;page=0;}));}
            folderButton=button("All routes",x+8,y+73,Math.min(w/2,170),18,()->minecraft.setScreen(new RouteFolderScreen(this,false,state,folderFilter)));
            int actionW=(w-84)/3;
            editButton=button("Edit route",x+42,y+h-27,actionW,19,()->{var e=selectedEntry();if(e!=null)request(16,e.id());});
            pauseButton=button("Pause",x+46+actionW,y+h-27,actionW,19,()->{var e=selectedEntry();if(e!=null)request(2,e.id());});
            deleteButton=button("Delete",x+50+2*actionW,y+h-27,actionW,19,()->{var e=selectedEntry();if(e!=null){if(confirmDelete){request(3,e.id());confirmDelete=false;}else confirmDelete=true;}});
            button("<",x+8,y+h-27,28,19,()->page=Math.max(0,page-1));button(">",x+w-36,y+h-27,28,19,()->page=Math.min(lastPage(),page+1));
        }
        request(0,0);
    }
    private boolean tubeUnlocked(){return state!=null&&state.tubeUnlocked()||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),ResearchProject.NANOTUBES);}
    private boolean requestUnlocked(){return state!=null&&state.requestUnlocked()||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),ResearchProject.REQUESTS);}
    private boolean filesUnlocked(){return state!=null&&state.filesUnlocked()||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),ResearchProject.FILE_MANAGEMENT);}
    private boolean utilityUnlocked(ConduitType t){return state!=null&&(state.utilityMask()&(1<<t.ordinal()))!=0||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),t.research());}
    private boolean anyUtility(){return utilityUnlocked(ConduitType.POWER)||utilityUnlocked(ConduitType.DATA)||utilityUnlocked(ConduitType.LIQUID);}
    private void cycleMode(){
        int mode=conduit!=ConduitType.ITEMS?2+conduit.ordinal():requestMode?2:tube?1:0;
        for(int i=1;i<=6;i++){
            int n=(mode+i)%6;
            if(n==0||n==1&&tubeUnlocked()||n==2&&requestUnlocked()||n>=3&&utilityUnlocked(ConduitType.values()[n-2])){
                conduit=n>=3?ConduitType.values()[n-2]:ConduitType.ITEMS;requestMode=n==2;tube=n==1||n>=3;return;
            }
        }
    }
    private String modeLabel(){return conduit!=ConduitType.ITEMS?conduit.label:requestMode?"Mode: Request":tube?"Mode: Item tube":"Mode: Courier";}
    private static String routeType(LogisticsSnapshot.Entry e){var t=ConduitType.of(e.filter());return t!=ConduitType.ITEMS?t.label:e.request()?CourierMaterial.isBulk(e.filter())?"Bulk request":"Request":e.tube()?"Item tube":CourierMaterial.nanites(e.filter())?"Nanite carrier":CourierMaterial.isBulk(e.filter())?"Material carrier":"Courier";}
    private String folderName(int id){if(id<0)return "All routes";if(id==0)return "Unfiled";if(state!=null)for(var f:state.folders())if(f.id()==id)return f.name();return "Folder #"+id;}
    private List<LogisticsSnapshot.Entry> filtered(){
        if(state==null)return List.of();String q=searchText.strip().toLowerCase(Locale.ROOT);
        return state.entries().stream().filter(e->e.tube()==infrastructure).filter(e->q.isEmpty()?(folderFilter<0||folderFilter==e.folder()):(e.name()+" "+e.filter()+" "+filterName(e.filter())+" "+e.from().toShortString()+" "+e.to().toShortString()+" "+folderName(e.folder())).toLowerCase(Locale.ROOT).contains(q)).sorted(Comparator.comparing(e->e.name().toLowerCase(Locale.ROOT))).toList();
    }
    private int columns(){return viewMode==2?Math.max(1,(w-16)/65):1;}
    private int rowHeight(){return viewMode==0?40:viewMode==1?16:40;}
    private int rows(){return Math.max(1,(h-142)/rowHeight());}
    private int perPage(){return rows()*columns();}
    private int lastPage(){return Math.max(0,(filtered().size()-1)/perPage());}
    private LogisticsSnapshot.Entry selectedEntry(){for(var e:filtered())if(e.id()==selected)return e;return null;}
    @Override public void tick(){if(!draft&&++clock%40==0)request(0,0);}
    @Override public void onClose(){if(draft)save(7);cancelSelection();super.onClose();}
    @Override public boolean mouseClicked(double mx,double my,int button){
        if(!draft&&button==0&&mx>=x+8&&mx<x+w-8&&my>=y+96&&my<y+96+rows()*rowHeight()){
            int col=(int)(mx-x-8)/Math.max(1,(w-16)/columns()),row=(int)(my-y-96)/rowHeight();var list=filtered();
            int at=page*perPage()+row*columns()+Math.min(columns()-1,col);
            if(at<list.size()){selected=list.get(at).id();confirmDelete=false;message="";return true;}
        }
        return super.mouseClicked(mx,my,button);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){if(!draft&&dy!=0&&mx>=x&&mx<x+w&&my>=y+96&&my<y+h-43){page=Math.clamp(page+(dy>0?-1:1),0,lastPage());return true;}return super.mouseScrolled(mx,my,dx,dy);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        TechUi.window(g,width,height,x,y,w,h);g.drawCenteredString(font,draft?(current.editingId()>0?"EDIT ROUTE #"+current.editingId():"ROUTE DRAFT"):"LOGISTICS",x+w/2,y+13,TechUi.ACCENT);
        if(draft){
            boolean utility=conduit!=ConduitType.ITEMS,neutral=current.connectionNetwork();
            inputButton.active=!requestMode;outputButton.active=!neutral;
            sourceSlots.active=true;outputSlots.active=!neutral;
            batch.setEditable(!utility);target.setEditable(!utility);reserve.setEditable(!utility);
            folderButton.active=filesUnlocked();folderButton.setMessage(Component.literal(font.plainSubstrByWidth(filesUnlocked()?folderName(current.folder()):"Folders locked",folderButton.getWidth()-6)));
            boolean bundle=tube&&(state!=null&&(state.utilityMask()&32)!=0||ControllerItem.allows(minecraft.player,ControllerClient.held(minecraft),ResearchProject.BUNDLED_CONDUITS));
            isolationButton.visible=bundle;isolationButton.active=bundle;isolationButton.setMessage(Component.literal(isolated?"Isolated":"Bundled"));
            String inputLabel=neutral?"Connection points: "+current.connectionPoints().size():requestMode?"Input: Network request":"Inputs: "+current.inputs().size()+(tube&&!utility?"/8":"")+(current.source()==null?"":" | "+current.source().toShortString());
            g.drawString(font,font.plainSubstrByWidth(inputLabel,w-135),x+8,y+55,TechUi.GREEN,false);
            if(!neutral)g.drawString(font,font.plainSubstrByWidth("Outputs: "+current.outputs().size()+(!tube?"/1":"")+(current.output()==null?"":" | "+current.output().toShortString()),w-135),x+8,y+76,TechUi.BLUE,false);
            if(tube)g.drawString(font,conduit.label,x+8,y+96,TechUi.ACCENT,false);
            else{
                cargoModeButton.setMessage(Component.literal(CourierMaterial.nanites(current.filter())?"Nanites":CourierMaterial.isBulk(current.filter())?"Nanomaterial":"Items"));
                requestModeButton.setMessage(Component.literal(requestMode?"Request":"Transfer"));requestModeButton.active=requestUnlocked()||requestMode;
                requestModeButton.setTooltip(Tooltip.create(Component.literal(requestUnlocked()?"Search network for a specific material/item":"Research Requesting inventories")));
                filterButton.setMessage(Component.literal(font.plainSubstrByWidth("Filter: "+filterName(current.filter()),filterButton.getWidth()-6)));
                filterButton.active=!CourierMaterial.nanites(current.filter());
                g.drawString(font,font.plainSubstrByWidth(filterName(current.filter()),w-16),x+8,y+113,TechUi.MUTED,false);
            }
            if(tube)g.drawString(font,conduit==ConduitType.DATA?"2 copper NM / cell":conduit==ConduitType.POWER?"5 copper NM / cell":"20 steel NM / cell",x+8,y+108,TechUi.MUTED,false);
            if(!utility){int bw=(w-24)/3;g.drawString(font,CourierMaterial.isBulk(current.filter())?"Max "+(CourierMaterial.nanites(current.filter())?"N":"NM")+" (1-6400)":"Max batch (1-64)",x+8,y+128,TechUi.MUTED,false);g.drawString(font,requestMode?"Exact target":"Keep at dest.",x+12+bw,y+128,TechUi.MUTED,false);g.drawString(font,"Source reserve",x+16+2*bw,y+128,TechUi.MUTED,false);}
            String hint=utility?(conduit==ConduitType.POWER?"80 FE/t per network":conduit==ConduitType.DATA?"Connect data endpoints":"100 mB/t per network"):tube?"200 + 40/cell; 5 N per stack":CourierMaterial.isBulk(current.filter())?"50 workers per 100 units | loses 5 every 2s":"50 N/item | loses 5 every 2s";
            pathButton.setMessage(Component.literal(current.waypoints().isEmpty()?"Path: Automatic":"Path: "+current.waypoints().size()+" nodes"));
            pathButton.setTooltip(Tooltip.create(Component.literal(hint+" | Set manual waypoints")));
            g.drawString(font,font.plainSubstrByWidth(message,w-16),x+8,y+h-43,TechUi.AMBER,false);
        }else{
            var list=filtered();page=Math.clamp(page,0,lastPage());var chosen=selectedEntry();
            boolean edit=state!=null&&state.editable()&&!state.core().isEmpty();
            courierTab.active=infrastructure;infrastructureTab.active=!infrastructure;newButton.active=edit;newButton.setMessage(Component.literal(current.hasWork()?"Resume draft":infrastructure?"New connection":"New courier"));
            editButton.active=edit&&chosen!=null&&!chosen.busy();pauseButton.active=edit&&chosen!=null&&!chosen.busy();deleteButton.active=edit&&chosen!=null;
            pauseButton.setMessage(Component.literal(chosen!=null&&!chosen.enabled()?"Resume":"Pause"));deleteButton.setMessage(Component.literal(confirmDelete?"Confirm":infrastructure?"Reclaim":"Delete"));
            for(int i=0;i<viewButtons.size();i++)viewButtons.get(i).active=viewMode!=i;
            folderButton.active=state!=null&&!state.core().isEmpty();
            folderButton.setMessage(Component.literal(font.plainSubstrByWidth(searchText.isBlank()?"Folder: "+folderName(folderFilter):"Search: all folders",folderButton.getWidth()-6)));
            String stat=state==null?"Connecting...":state.core().isEmpty()?state.status():list.size()+" routes | "+state.energy()+" FE";
            g.drawString(font,font.plainSubstrByWidth(stat,Math.max(0,w-folderButton.getWidth()-25)),x+folderButton.getWidth()+15,y+79,TechUi.MUTED,false);
            int cw=(w-16)/columns();
            if(list.isEmpty())g.drawString(font,state==null?"Contacting core...":searchText.isBlank()?"No routes in this view":"No matching routes",x+10,y+103,TechUi.MUTED,false);
            for(int n=0;n<perPage()&&page*perPage()+n<list.size();n++){
                var e=list.get(page*perPage()+n);int bx=x+8+n%columns()*cw,by=y+96+(n/columns())*rowHeight();boolean sel=e.id()==selected;int c=e.enabled()&&!e.busy()?TechUi.GREEN:TechUi.AMBER;
                TechUi.strip(g,bx,by,cw-2,rowHeight()-2,sel);
                if(viewMode==0){
                    g.renderItem(icon(e),bx+4,by+5);g.drawString(font,font.plainSubstrByWidth(e.name(),cw-30),bx+24,by+3,TechUi.TEXT,false);
                    g.drawString(font,font.plainSubstrByWidth(routeType(e)+(ConduitType.of(e.filter())!=ConduitType.ITEMS?" | "+e.status():" | "+filterName(e.filter())+" | "+e.batch()+" max | Target "+e.target()+" / Reserve "+e.reserve()),cw-30),bx+24,by+14,TechUi.MUTED,false);
                    g.drawString(font,font.plainSubstrByWidth((ConduitType.of(e.filter())==ConduitType.POWER||ConduitType.of(e.filter())==ConduitType.DATA)?(e.inputs()+e.outputs())+" connection points":(e.request()?"Network":e.inputs()>1?e.inputs()+" inputs":e.from().toShortString()+" "+slotName(e.fromSlot()))+" > "+(e.outputs()>1?e.outputs()+" outputs":e.to().toShortString()+" "+slotName(e.toSlot()))+(e.tube()?(e.isolated()?" | Isolated":" | Shared"):""),cw-30),bx+24,by+25,TechUi.MUTED,false);
                    g.fill(bx+cw-5,by+3,bx+cw-3,by+rowHeight()-5,c);
                }else if(viewMode==1){
                    g.fill(bx+3,by+4,bx+5,by+12,c);g.drawString(font,font.plainSubstrByWidth(e.name(),cw-15),bx+9,by+4,TechUi.TEXT,false);
                }else{
                    g.renderItem(icon(e),bx+(cw-16)/2,by+4);g.drawCenteredString(font,font.plainSubstrByWidth(e.name(),cw-6),bx+cw/2,by+23,TechUi.TEXT);g.fill(bx+3,by+3,bx+5,by+8,c);
                }
            }
            String bottom=!message.isEmpty()?message:chosen==null?"Page "+(page+1)+"/"+(lastPage()+1)+" | Select a route":chosen.name()+" | "+folderName(chosen.folder())+" | "+chosen.status();
            g.drawString(font,font.plainSubstrByWidth(bottom,w-16),x+8,y+h-40,bottom.contains("Error:")?0xFFFF7777:TechUi.MUTED,false);
        }
        super.render(g,mx,my,partial);
    }
}

