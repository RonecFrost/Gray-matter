package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

public record LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,String name,boolean isolated) implements CustomPacketPayload {
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request,String name){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,tube,speed,request,name,false);}
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,tube,speed,request,"");}
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,false,40,false);}
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,tube,speed,false);}
    public static final Type<LogisticsCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"logistics_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LogisticsCommand> CODEC=new StreamCodec<>(){
        public LogisticsCommand decode(RegistryFriendlyByteBuf b){return new LogisticsCommand(b.readVarInt(),b.readVarInt(),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readVarInt(),b.readBoolean(),b.readUtf(40),b.readBoolean());}
        public void encode(RegistryFriendlyByteBuf b,LogisticsCommand p){b.writeVarInt(p.action);b.writeVarInt(p.id);b.writeBlockPos(p.from);b.writeByte(p.fromFace.get3DDataValue());b.writeBlockPos(p.to);b.writeByte(p.toFace.get3DDataValue());b.writeUtf(p.filter,128);b.writeVarInt(p.batch);b.writeVarInt(p.target);b.writeVarInt(p.reserve);b.writeBoolean(p.tube);b.writeVarInt(p.speed);b.writeBoolean(p.request);b.writeUtf(p.name,40);b.writeBoolean(p.isolated);}
    };
    public Type<LogisticsCommand> type(){return TYPE;}
    public static LogisticsCommand simple(int action,int id){return new LogisticsCommand(action,id,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,"*",1,0,0);}
    public static LogisticsCommand named(int action,int id,String name){return new LogisticsCommand(action,id,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,"*",1,0,0,false,40,false,name);}
    public static LogisticsCommand endpointEdit(int action,boolean input,BlockPos pos,Direction face,int editingId){
        return new LogisticsCommand(action,input?1:2,pos,face,BlockPos.ZERO,Direction.UP,"*",1,editingId,0);
    }
    private static void send(ServerPlayer p,MachineEntity core,boolean edit,String status,RouteDraft draft){send(p,core,edit,status,draft,null);}
    private static void send(ServerPlayer p,MachineEntity core,boolean edit,String status,RouteDraft draft,LogisticsSnapshot.Inspect inspect){
        sendSelection(p,core,edit,status,draft,core==null?List.of():core.logistics.lines,null,inspect);
    }
    private static void sendSelection(ServerPlayer p,MachineEntity core,boolean edit,String status,RouteDraft draft,List<CoreLogistics.Line> lines,CoreLogistics.Line selected){sendSelection(p,core,edit,status,draft,lines,selected,null);}
    private static void sendSelection(ServerPlayer p,MachineEntity core,boolean edit,String status,RouteDraft draft,List<CoreLogistics.Line> lines,CoreLogistics.Line selected,LogisticsSnapshot.Inspect inspect){
        List<LogisticsSnapshot.Entry> entries=new ArrayList<>();
        for(var line:lines)entries.add(new LogisticsSnapshot.Entry(line.id,line.from.pos(),line.to.pos(),line.filter,line.batch,line.target,line.reserve,line.enabled,line.status.startsWith("Error:")?line.status:line.pendingEdit!=null?"Edit pending":line.status,line.tube,line.speed,line.request,line.from.face(),line.from.slot(),line.to.face(),line.to.slot(),line.displayName(),line.folder,line.deleting||line.switching||line.pendingEdit!=null,line.inputs.size(),line.outputs.size(),line.isolated));
        PacketDistributor.sendToPlayer(p,new LogisticsSnapshot(core==null?"":core.coreName(),core==null?0:core.getEnergyStored(),edit,entries,status,draft,unlocked(p,core,ResearchProject.NANOTUBES),unlocked(p,core,ResearchProject.REQUESTS),inspect,unlocked(p,core,ResearchProject.FILE_MANAGEMENT),core==null?List.of():core.logistics.folders.list(),utilityMask(p,core),describeEndpoints(p,core,draft),selected==null?0:selected.id,selected==null?List.of():selected.tubeCells));
    }
    private static List<LogisticsSnapshot.EndpointInfo> describeEndpoints(ServerPlayer p,MachineEntity core,RouteDraft draft){
        if(core==null)return List.of();
        List<LogisticsSnapshot.EndpointInfo> result=new ArrayList<>();
        var level=core.machineLevel();var type=ConduitType.of(draft.filter());
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        for(boolean input:new boolean[]{true,false})for(var port:draft.ports(input)){
            BlockPos pos=port.pos();boolean loaded=level.hasChunkAt(pos),range=CoreLogistics.range(core,pos);
            String label=port.pump()?"Fluid intake":loaded?level.getBlockState(pos).getBlock().getName().getString():"Saved endpoint";
            boolean valid=range&&loaded&&endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,input,draft.filter());
            String status=!range?"Outside core range":!loaded?"Chunk unloaded":!valid?(level.getBlockState(pos).isAir()?"Block missing":"Incompatible / inaccessible"):type==ConduitType.LIQUID&&UtilityTransport.pumpSource(core,new CoreLogistics.Endpoint(port))!=null&&UtilityTransport.sourceFluid(core,UtilityTransport.pumpSource(core,new CoreLogistics.Endpoint(port))).isEmpty()?"Waiting for liquid":"Ready";
            result.add(new LogisticsSnapshot.EndpointInfo(input,pos,port.face(),label.length()>80?label.substring(0,80):label,status,valid));
        }
        return List.copyOf(result);
    }
    private static int utilityMask(ServerPlayer p,MachineEntity core){int mask=0;for(var type:ConduitType.values())if(type!=ConduitType.ITEMS&&unlocked(p,core,type.research()))mask|=1<<type.ordinal();if(PumpPlacement.researched(p,core,p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem()))mask|=16;if(unlocked(p,core,ResearchProject.BUNDLED_CONDUITS))mask|=32;return mask;}
    private static boolean unlocked(ServerPlayer p,MachineEntity core,ResearchProject project){
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        return core!=null&&(core.creativeCore()||ControllerItem.allows(p,tablet,project)||(core.networkPrograms()&project.bit())!=0);
    }
    private static boolean settingsValid(LogisticsCommand m){return m.batch>=1&&m.batch<=CourierMaterial.maxBatch(m.filter)&&m.target>=0&&m.target<=1000000&&m.reserve>=0&&m.reserve<=1000000;}
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near){return endpoint(p,core,e,tablet,near,ConduitType.ITEMS,true);}
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near,ConduitType type,boolean source){
        return UtilityTransport.endpoint(core,e,type,source)&&p.mayUseItemAt(e.pos(),e.face(),tablet)&&(!near||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(e.pos()))<=25*25);
    }
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near,ConduitType type,boolean source,String filter){
        if(!CourierMaterial.isBulk(filter))return endpoint(p,core,e,tablet,near,type,source);
        return CoreLogistics.bulkEndpoint(core,e,filter,source)&&p.mayUseItemAt(e.pos(),e.face(),tablet)&&(!near||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(e.pos()))<=25*25);
    }
    public static void handle(LogisticsCommand msg,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||p.isSpectator()||!p.isAlive())return;
        // Viewing the block's program list needs no tablet; setup and editing do.
        if(msg.action==8){
            if(p.containerMenu instanceof MachineMenu menu&&menu.machine!=null&&menu.machine.isCore()&&menu.stillValid(p))send(p,menu.machine,false,"",RouteDraft.EMPTY);
            return;
        }
        InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
        var tablet=p.getItemInHand(hand);
        if(!ControllerItem.ready(tablet)){send(p,null,false,"Hold a charged tablet",RouteDraft.EMPTY);return;}
        MachineEntity core=ControllerItem.linkedCore(p,tablet);
        // Personal machine blueprints use physical inventory and ordinary placement permissions.
        // Installed blueprints work offline; network-hosted programs still require their live core.
        if(msg.action==25||msg.action==29){
            String result=msg.action==29?"":PumpPlacement.form(p,hand,core,msg.from,msg.fromFace,msg.id==1).status();
            send(p,core,true,result,ControllerItem.draft(tablet,p.level()));return;
        }
        if(core==null){send(p,null,false,"Connect to an in-range core",RouteDraft.EMPTY);return;}
        if(msg.action==30||msg.action==31){
            var lines=core.logistics;boolean editable=lines.canEdit(p.getUUID());
            if(!CoreLogistics.range(core,msg.from)||!p.level().hasChunkAt(msg.from)||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(msg.from))>25*25||!p.mayUseItemAt(msg.from,msg.fromFace,tablet)||!(p.level().getBlockEntity(msg.from) instanceof TubeSegmentEntity segment)){
                send(p,core,false,"Select a conduit belonging to the linked core",ControllerItem.draft(tablet,p.level()));return;
            }
            var matches=lines.lines.stream().filter(v->v.tube&&segment.owns(core.getBlockPos(),v.tubeToken)&&v.tubeCells.contains(msg.from)).toList();
            var chosen=matches.stream().filter(v->v.id==msg.id).findFirst().orElse(matches.isEmpty()?null:matches.getFirst());
            if(msg.action==31){if(editable&&chosen!=null&&chosen.id==msg.id){lines.remove(core,chosen);core.setChanged();send(p,core,editable,chosen.status.startsWith("Error:")?chosen.status:"Reclamation requested",ControllerItem.draft(tablet,p.level()));}else send(p,core,false,"Connection unavailable or not owned",ControllerItem.draft(tablet,p.level()));return;}
            sendSelection(p,core,editable,chosen==null?"No connection on linked core":"Connection selected",ControllerItem.draft(tablet,p.level()),matches,chosen);return;
        }
        if(!unlocked(p,core,ResearchProject.LOGISTICS)){send(p,core,false,"Research and install Logistics first",RouteDraft.EMPTY);return;}
        var l=core.logistics;boolean edit=l.canEdit(p.getUUID());String status="";
        RouteDraft draft=ControllerItem.draft(tablet,p.level());
        if(msg.action==33||msg.action==34){
            if(!edit||draft.tube())status="Only courier routes support this mode";
            else if(msg.action==33){
                String next=msg.id==1?CourierMaterial.ANY:msg.id==2?CourierMaterial.NANITES:"*";
                draft=draft.settings(next,CourierMaterial.isBulk(next)?400:16,0,0,false,draft.speed(),draft.request());
                status="Courier mode updated";
            }else if(!unlocked(p,core,ResearchProject.REQUESTS))status="Research Requesting inventories first";
            else{
                boolean mode=!draft.request();
                draft=draft.settings(draft.filter(),draft.batch(),mode?Math.max(1,draft.target()):draft.target(),draft.reserve(),false,draft.speed(),mode);
                status="Courier mode updated";
            }
            ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
        }else if(msg.action==32){
            var kinds=ConduitType.values();
            if(!edit)status="Only the core owner can configure routes";
            else if(draft.hasWork())status="Resume or clear the saved draft first";
            else if(msg.id<0||msg.id>=kinds.length)status="Unknown connection type";
            else if(!unlocked(p,core,kinds[msg.id].research()))status="Research and install "+kinds[msg.id].research().label+" first";
            else{var kind=kinds[msg.id];draft=RouteDraft.EMPTY.settings(kind==ConduitType.ITEMS?"*":kind.token,16,0,0,true,40,false).inFolder(unlocked(p,core,ResearchProject.FILE_MANAGEMENT)&&l.folders.exists(msg.target)?msg.target:0);ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Draft ready";}
        }else if(msg.action>=16&&msg.action<=21){
            boolean unlocked=unlocked(p,core,ResearchProject.FILE_MANAGEMENT);
            if(!edit)status="Only the core owner can configure routes";
            else if(msg.action==16){
                var line=l.line(msg.id);
                if(line==null||line.deleting||line.switching||line.pendingEdit!=null)status="Route is unavailable or already updating";
                else if(draft.hasWork()&&draft.editingId()!=line.id)status="Resume or clear the saved draft first";
                else{if(draft.editingId()!=line.id)draft=l.editDraft(line);status="Edit opened";}
            }else if(msg.action==21){
                if(!draft.hasWork())draft=RouteDraft.EMPTY.inFolder(unlocked&&l.folders.exists(msg.id)?msg.id:0);
                status="Draft ready";
            }else if(!unlocked)status="Research and install File management first";
            else if(msg.action==17){int id=l.folders.create(msg.name);if(id<0)status="Invalid or duplicate folder name, or folder limit";else{if(l.owner==null)l.owner=p.getUUID();core.setChanged();status="Folder created";}}
            else if(msg.action==18){status=l.folders.rename(msg.id,msg.name)?"Folder renamed":"Invalid or duplicate folder name";core.setChanged();}
            else if(msg.action==19){
                if(l.lines.stream().anyMatch(line->line.folder==msg.id||line.pendingEdit!=null&&line.pendingEdit.folder()==msg.id))status="Move routes out of this folder first";
                else if(l.folders.remove(msg.id)){if(draft.folder()==msg.id)draft=draft.inFolder(0);core.setChanged();status="Folder deleted";}
                else status="Folder not found";
            }else if(msg.action==20){if(!l.folders.exists(msg.id))status="Folder unavailable";else{draft=draft.inFolder(msg.id);status="Folder selected";}}
            ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
        }else if(msg.action>=26&&msg.action<=28){
            if(!edit)status="Only the core owner can edit paths";
            else if(msg.action==26){
                if(draft.waypoints().size()>=RouteDraft.MAX_WAYPOINTS)status="Waypoint limit reached";
                else if(draft.waypoints().contains(msg.from))status="Waypoint already selected";
                else if(!CoreLogistics.range(core,msg.from)||!p.level().hasChunkAt(msg.from)||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(msg.from))>25*25||!p.mayUseItemAt(msg.from,Direction.UP,tablet)||!ConstructionSpace.open(p.level().getBlockState(msg.from)))status="Choose an empty or liquid cell in core range";
                else{draft=draft.addWaypoint(msg.from);status="Waypoint "+draft.waypoints().size()+" added";}
            }else if(msg.action==27){draft=draft.removeWaypoint(msg.id);status="Waypoint removed";}
            else{draft=draft.withWaypoints(List.of());status="Automatic routing restored";}
            ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
        }else if(msg.action==23||msg.action==24){
            // Address by saved coordinate, not row number or a live capability. Missing blocks are removable.
            boolean input=msg.id==1;
            if(!edit)status="Only the core owner can configure routes";
            else if(msg.id<1||msg.id>2||msg.target!=draft.editingId())status="Draft changed; reopen endpoint manager";
            else if(!draft.contains(input,msg.from,msg.fromFace))status="Endpoint is no longer selected";
            else{
                draft=msg.action==23?(draft.connectionNetwork()?draft.removeConnection(msg.from,msg.fromFace):draft.remove(input,msg.from,msg.fromFace)):draft.focusPosition(input,msg.from,msg.fromFace);
                ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
                status=msg.action==23?(input?"Input removed":"Output removed"):"Endpoint focused";
            }
        }else if(msg.action==22){
            boolean input=msg.id==1;
            if(!edit||draft.ports(input).isEmpty())status="Select an endpoint first";
            else{draft=draft.focus(input,msg.target<0?-1:1);ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Endpoint focused";}
        }else if(msg.action==11||msg.action==12){
            boolean input=msg.id==1;
            BlockPos pos=input?draft.source():draft.output();
            if(!edit||pos==null||msg.fromFace!=(input?draft.sourceFace():draft.outputFace())){send(p,core,edit,"Select an inventory first",draft);return;}
            var e=new CoreLogistics.Endpoint(pos,msg.fromFace);
            var h=!CourierMaterial.isBulk(draft.filter())&&endpoint(p,core,e,tablet,false)?CoreLogistics.rawHandler(core,e):null;
            if(msg.action==11){
                int total=h==null?0:Math.min(4096,h.getSlots()),page=Math.clamp(msg.target,0,Math.max(0,(total-1)/LogisticsSnapshot.PAGE_SIZE));
                var stacks=new ArrayList<net.minecraft.world.item.ItemStack>();
                for(int i=page*LogisticsSnapshot.PAGE_SIZE;i<Math.min(total,(page+1)*LogisticsSnapshot.PAGE_SIZE);i++)stacks.add(h.getStackInSlot(i).copy());
                String label=h==null?"Inventory":core.machineLevel().getBlockState(pos).getBlock().getName().getString();
                if(h!=null&&core.machineLevel().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)label+=" | "+(msg.fromFace==Direction.UP?"Smelting input":msg.fromFace==Direction.DOWN?"Result / fuel":"Fuel");
                if(label.length()>80)label=label.substring(0,80);
                send(p,core,edit,h==null?"No item interface on this face":"",draft,new LogisticsSnapshot.Inspect(input,msg.fromFace,total,page,stacks,label));return;
            }
            int slot=msg.reserve-1;
            if(h==null||slot< -1||slot>=Math.min(4096,h.getSlots()))status="Invalid slot or inaccessible face";
            else{draft=draft.slot(input,msg.fromFace,slot);ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Slot selected";}
        }else if(msg.action==13||msg.action==14){
            if(!edit)status="Only the core owner can configure routes";
            else if(draft.tube()&&draft.editingId()==0)status="Filters are available for couriers";
            else if(CourierMaterial.nanites(draft.filter()))status="Nanite couriers already select nanites";
            else if(ConduitType.of(draft.filter())!=ConduitType.ITEMS)status="This route does not use item filters";
            else if(msg.action==13&&(msg.id<0||msg.id>=p.getInventory().getContainerSize()||p.getInventory().getItem(msg.id).isEmpty()))status="Carry an item to set a filter";
            else{
                String filter=CourierMaterial.isBulk(draft.filter())?(msg.action==14?CourierMaterial.ANY:CourierMaterial.sample(p.getInventory().getItem(msg.id))):msg.action==14?"*":net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(p.getInventory().getItem(msg.id).getItem()).toString();
                if(filter.isEmpty()||!CourierMaterial.valid(filter))status="Sample is not a usable material";
                else{draft=draft.filter(filter);ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Filter selected";}
            }
        }else if(msg.action==4||msg.action==5){
            boolean input=msg.action==4;var type=ConduitType.of(draft.filter());
            var e=new CoreLogistics.Endpoint(msg.from,msg.fromFace);
            if(edit&&!draft.tube()&&!CourierMaterial.isBulk(draft.filter())&&draft.filter().equals("*")&&draft.editingId()==0){
                var machine=CoreLogistics.bulkMachine(core,e);
                if(machine!=null&&(machine.tank()||machine.kind()==Industry.Kind.PORT)&&endpoint(p,core,e,tablet,true,type,input,CourierMaterial.ANY))
                    draft=draft.settings(CourierMaterial.ANY,400,draft.target(),draft.reserve(),false,draft.speed(),draft.request());
            }
            boolean neutral=draft.connectionNetwork();boolean selected=neutral?draft.connectionPoints().stream().anyMatch(v->v.pos().equals(e.pos())&&v.face()==e.face()):draft.contains(input,e.pos(),e.face());
            if(!edit)status="Only the core owner can configure routes";
            else if(input&&draft.request())status="Request mode searches for inputs automatically";
            else if(input&&type==ConduitType.LIQUID&&p.level().hasChunkAt(msg.from)&&p.level().getBlockState(msg.from).is(net.minecraft.world.level.block.Blocks.WATER)){
                var result=PumpPlacement.selectWater(p,hand,core,draft,msg.from,msg.fromFace);
                draft=result.draft();status=result.status();ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
            }
            else if(!selected&&!endpoint(p,core,e,tablet,true,type,input,draft.filter()))status=type==ConduitType.LIQUID&&input?"Select a tank, fabricator, water source or pump outlet face in range":"Select a compatible endpoint in the core's 32-block cube";
            else if(!neutral&&draft.contains(!input,e.pos(),e.face()))status="Input and output must be different faces";
            else if(!selected&&(neutral?draft.connectionPoints().size()>=RouteDraft.MAX_PORTS:draft.ports(input).size()>=draft.endpointLimit(input)))status=neutral?"Network safety limit reached":!draft.tube()&&!input?"Couriers use one destination":draft.tube()&&input&&type==ConduitType.ITEMS?"Item tube limit: 8 inputs":"Endpoint safety limit reached";
            else{draft=neutral?draft.toggleConnection(e.pos(),e.face()):selected?draft.remove(input,e.pos(),e.face()):draft.toggle(input,e.pos(),e.face(),e.pump());ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status=(neutral?"Connection points: "+draft.connectionPoints().size():(input?"Inputs: ":"Outputs: ")+draft.ports(input).size())+(selected?" | removed":" | added");}
        }else if(msg.action==6){
            draft=RouteDraft.EMPTY;ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Draft cleared";
        }else if(msg.action==7||msg.action==1||msg.action==15){
            var existing=l.line(draft.editingId());var type=ConduitType.of(msg.filter);String name=ProgramFolders.clean(msg.name,40);
            if(!edit)status="Only the core owner can configure routes";
            else if(name==null||!settingsValid(msg)||type==ConduitType.ITEMS&&msg.batch>CourierMaterial.maxBatch(draft.filter()))status="Invalid name or quantities";
            else if(type!=ConduitType.ITEMS&&(!msg.tube||msg.request||!unlocked(p,core,type.research())&&(existing==null||ConduitType.of(existing.filter)!=type)))status="Research and install "+type.research().label+" first";
            else if(type==ConduitType.ITEMS&&msg.tube&&!unlocked(p,core,ResearchProject.NANOTUBES)&&(existing==null||!existing.tube||ConduitType.of(existing.filter)!=ConduitType.ITEMS))status="Research and install Item transport first";
            else if(msg.request&&!unlocked(p,core,ResearchProject.REQUESTS)&&(existing==null||!existing.request))status="Research Requesting inventories first";
            else if(CourierMaterial.isBulk(draft.filter())&&msg.tube)status="Bulk materials use couriers or liquid pipes";
            else{
                String chosen=type!=ConduitType.ITEMS?type.token:ConduitType.of(draft.filter())==ConduitType.ITEMS?draft.filter():"*";
                draft=draft.settings(chosen,msg.batch,msg.target,msg.reserve,msg.tube,existing==null?40:existing.speed,msg.request).named(name).isolation(msg.tube&&unlocked(p,core,ResearchProject.BUNDLED_CONDUITS)&&msg.isolated||existing!=null&&existing.isolated&&!unlocked(p,core,ResearchProject.BUNDLED_CONDUITS));
                if(!l.folders.exists(draft.folder()))draft=draft.inFolder(0);
                if(msg.action==7)status="Draft saved";
                else if(draft.output()==null||(!draft.request()&&draft.source()==null))status=draft.connectionNetwork()?"Select at least two connection points":"Select the required inventories first";
                else if(!draft.validEndpointCounts()&&!(existing!=null&&!existing.tube&&existing.outputs.size()>1&&draft.outputs().size()<=existing.outputs.size()))status="Invalid endpoint count for this transport";
                else if(draft.inputs().stream().anyMatch(RouteDraft.Port::pump)&&type!=ConduitType.LIQUID)status="Remove pump inputs before changing transport type";
                else if(draft.inputs().stream().anyMatch(RouteDraft.Port::pump)&&!unlocked(p,core,ResearchProject.FLUID_PUMP))status="Research and install Fluid pump first";
                else if(draft.request()&&(draft.target()<=0||!CourierMaterial.specific(draft.filter())))status="Request needs a material/item sample and positive target";
                else{
                    boolean accessible=true;
                    for(var port:draft.inputs())if(!endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,true,draft.filter()))accessible=false;
                    for(var port:draft.outputs())if(!endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,false,draft.filter()))accessible=false;
                    if(draft.waypoints().stream().anyMatch(node->!CoreLogistics.range(core,node)||!p.level().hasChunkAt(node)||p.level().isOutsideBuildHeight(node)))status="All waypoints must be loaded and in core range";
                    else if(!accessible)status="All endpoints must be compatible, loaded and in range";
                    else if(draft.editingId()>0){
                        if(l.queueEdit(core,p.getUUID(),draft)){existing.bundling|=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);draft=RouteDraft.EMPTY;status="Route edit saved";}
                        else status=existing.status.startsWith("Error:")?existing.status:"Route cannot be edited right now";
                    }else{
                        boolean added=l.addDraft(p.getUUID(),draft);
                        if(added){var route=l.lines.getLast();route.bundling=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);route.name=draft.name();route.folder=draft.folder();core.setChanged();draft=msg.action==15?draft.metadata(0,"",draft.folder()).filter(type==ConduitType.ITEMS?(CourierMaterial.isBulk(draft.filter())?CourierMaterial.nanites(draft.filter())?CourierMaterial.NANITES:CourierMaterial.ANY:"*"):type.token):RouteDraft.EMPTY;status=msg.action==15?"Route added; configure another":"Route created";}
                        else status="Invalid route or route limit";
                    }
                }
                ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
            }
        }else if(msg.action==2||msg.action==3||msg.action==9||msg.action==10){
            if(!edit)status="Only the core owner can edit routes";
            else{for(var line:List.copyOf(l.lines))if(line.id==msg.id){if(msg.action==2)line.enabled=!line.enabled;else if(msg.action==3){l.remove(core,line);if(line.status.startsWith("Error:"))status=line.status;}else if(msg.action==9){if(line.request||CourierMaterial.isBulk(line.filter)||ConduitType.of(line.filter)!=ConduitType.ITEMS)status="Use Edit route to change this transport";else if(!line.tube&&!unlocked(p,core,ResearchProject.NANOTUBES))status="Research and install Item transport first";else {line.bundling|=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);l.switchMode(core,line);}}else line.speed=Math.clamp(msg.speed,0,100);core.setChanged();break;}}
        }else if(msg.action!=0)return;
        if(status.startsWith("Error:"))TabletAlert.send(p,status);
        send(p,core,edit,status,draft);
    });}
}



