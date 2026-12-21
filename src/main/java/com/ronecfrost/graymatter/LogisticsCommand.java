package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
        List<LogisticsSnapshot.Entry> entries=new ArrayList<>();
        if(core!=null)for(var line:core.logistics.lines)entries.add(new LogisticsSnapshot.Entry(line.id,line.from.pos(),line.to.pos(),line.filter,line.batch,line.target,line.reserve,line.enabled,line.pendingEdit!=null?"Edit pending":line.status,line.tube,line.speed,line.request,line.from.face(),line.from.slot(),line.to.face(),line.to.slot(),line.displayName(),line.folder,line.deleting||line.switching||line.pendingEdit!=null,line.inputs.size(),line.outputs.size(),line.isolated));
        PacketDistributor.sendToPlayer(p,new LogisticsSnapshot(core==null?"":core.coreName(),core==null?0:core.getEnergyStored(),edit,entries,status,draft,unlocked(p,core,ResearchProject.NANOTUBES),unlocked(p,core,ResearchProject.REQUESTS),inspect,unlocked(p,core,ResearchProject.FILE_MANAGEMENT),core==null?List.of():core.logistics.folders.list(),utilityMask(p,core),describeEndpoints(p,core,draft)));
    }
    private static List<LogisticsSnapshot.EndpointInfo> describeEndpoints(ServerPlayer p,MachineEntity core,RouteDraft draft){
        if(core==null)return List.of();
        List<LogisticsSnapshot.EndpointInfo> result=new ArrayList<>();
        var level=core.machineLevel();var type=ConduitType.of(draft.filter());
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        for(boolean input:new boolean[]{true,false})for(var port:draft.ports(input)){
            BlockPos pos=port.pos();boolean loaded=level.hasChunkAt(pos),range=CoreLogistics.range(core,pos);
            String label=port.pump()?"Fluid intake":loaded?level.getBlockState(pos).getBlock().getName().getString():"Saved endpoint";
            boolean valid=range&&loaded&&endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,input);
            String status=!range?"Outside core range":!loaded?"Chunk unloaded":!valid?(level.getBlockState(pos).isAir()?"Block missing":"Incompatible / inaccessible"):type==ConduitType.LIQUID&&UtilityTransport.pumpSource(core,new CoreLogistics.Endpoint(port))!=null&&UtilityTransport.sourceFluid(core,UtilityTransport.pumpSource(core,new CoreLogistics.Endpoint(port))).isEmpty()?"Waiting for liquid":"Ready";
            result.add(new LogisticsSnapshot.EndpointInfo(input,pos,port.face(),label.length()>80?label.substring(0,80):label,status,valid));
        }
        return List.copyOf(result);
    }
    private static int utilityMask(ServerPlayer p,MachineEntity core){int mask=0;for(var type:ConduitType.values())if(type!=ConduitType.ITEMS&&unlocked(p,core,type.research()))mask|=1<<type.ordinal();if(unlocked(p,core,ResearchProject.FLUID_PUMP)&&unlocked(p,core,ResearchProject.BUILD))mask|=16;if(unlocked(p,core,ResearchProject.BUNDLED_CONDUITS))mask|=32;return mask;}
    private static boolean unlocked(ServerPlayer p,MachineEntity core,ResearchProject project){
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        return core!=null&&(core.creativeCore()||ControllerItem.allows(p,tablet,project)||(core.networkPrograms()&project.bit())!=0);
    }
    private static boolean settingsValid(LogisticsCommand m){return m.batch>=1&&m.batch<=64&&m.target>=0&&m.target<=1000000&&m.reserve>=0&&m.reserve<=1000000;}
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near){return endpoint(p,core,e,tablet,near,ConduitType.ITEMS,true);}
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near,ConduitType type,boolean source){
        return UtilityTransport.endpoint(core,e,type,source)&&p.mayUseItemAt(e.pos(),e.face(),tablet)&&(!near||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(e.pos()))<=25*25);
    }
    public static void handle(LogisticsCommand msg,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||p.isSpectator()||!p.isAlive())return;
        // Viewing the block's program list needs no tablet; setup and editing do.
        if(msg.action==8){
            if(p.containerMenu instanceof MachineMenu menu&&menu.machine!=null&&menu.machine.isCore()&&menu.stillValid(p))send(p,menu.machine,false,"",RouteDraft.EMPTY);
            return;
        }
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        if(!ControllerItem.ready(tablet)){send(p,null,false,"Hold a charged tablet",RouteDraft.EMPTY);return;}
        MachineEntity core=ControllerItem.linkedCore(p,tablet);
        if(core==null){send(p,null,false,"Connect to an in-range core",RouteDraft.EMPTY);return;}
        var l=core.logistics;boolean edit=l.canEdit(p.getUUID());String status="";
        RouteDraft draft=ControllerItem.draft(tablet,p.level());
        if(msg.action>=16&&msg.action<=21){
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
        }else if(msg.action==25){
            var level=p.serverLevel();var pos=msg.from;
            if(!edit)status="Only the core owner can configure pumps";
            else if(!unlocked(p,core,ResearchProject.BUILD)||!unlocked(p,core,ResearchProject.FLUID_PUMP))status="Research Nano construction and Fluid pump first";
            else if(!CoreLogistics.range(core,pos)||!level.hasChunkAt(pos)||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos))>25*25||!p.getAbilities().mayBuild||!level.mayInteract(p,pos)||!p.mayUseItemAt(pos,msg.fromFace,tablet))status="Select a nanomaterial cube in range";
            else{
                var old=level.getBlockState(pos);
                if(!old.is(GrayMatter.MATERIAL.get())&&!old.is(GrayMatter.PUMP.get()))status="Place a nanomaterial cube with Build first";
                else{
                    boolean revert=msg.id==1;
                    if(revert&&!old.is(GrayMatter.PUMP.get())){send(p,core,edit,"Select a formed pump to revert",draft);return;}
                    var next=revert?GrayMatter.MATERIAL.get().defaultBlockState().setValue(NaniteBlock.PAID,old.getValue(NaniteBlock.PAID)):NanoPumpBlock.form(old,msg.fromFace);
                    var snap=net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(),level,pos,net.minecraft.world.level.block.Block.UPDATE_ALL);
                    if(old==next){status="Pump already oriented";}
                    else if(level.setBlock(pos,next,net.minecraft.world.level.block.Block.UPDATE_ALL)){
                        if(net.neoforged.neoforge.event.EventHooks.onBlockPlace(p,snap,msg.fromFace)){snap.restore();status="Pump conversion denied";}
                        else{level.sendParticles(GrayMatter.SWARM.get(),pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,35,.3,.3,.3,.025);status=revert?"Pump restored to nanomaterial":"Pump formed | Intake: "+msg.fromFace.getName();}
                    }else status="Pump conversion failed";
                }
            }
        }else if(msg.action==23||msg.action==24){
            // Address by saved coordinate, not row number or a live capability. Missing blocks are removable.
            boolean input=msg.id==1;
            if(!edit)status="Only the core owner can configure routes";
            else if(msg.id<1||msg.id>2||msg.target!=draft.editingId())status="Draft changed; reopen endpoint manager";
            else if(!draft.contains(input,msg.from,msg.fromFace))status="Endpoint is no longer selected";
            else{
                draft=msg.action==23?draft.remove(input,msg.from,msg.fromFace):draft.focusPosition(input,msg.from,msg.fromFace);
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
            var h=endpoint(p,core,e,tablet,false)?CoreLogistics.rawHandler(core,e):null;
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
            else if(msg.action==13&&(msg.id<0||msg.id>=p.getInventory().getContainerSize()||p.getInventory().getItem(msg.id).isEmpty()))status="Carry an item to set a filter";
            else{String filter=msg.action==14?"*":net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(p.getInventory().getItem(msg.id).getItem()).toString();
                draft=draft.filter(filter);ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Filter selected";}
        }else if(msg.action==4||msg.action==5){
            boolean input=msg.action==4;var type=ConduitType.of(draft.filter());
            var e=new CoreLogistics.Endpoint(msg.from,msg.fromFace);
            boolean selected=draft.contains(input,e.pos(),e.face());
            if(!edit)status="Only the core owner can configure routes";
            else if(input&&draft.request())status="Request mode searches for inputs automatically";
            else if(!selected&&!endpoint(p,core,e,tablet,true,type,input))status=type==ConduitType.LIQUID&&input?"Select a fluid tank or pump outlet face in range":"Select a compatible endpoint in the core's 32-block cube";
            else if(draft.contains(!input,e.pos(),e.face()))status="Input and output must be different faces";
            else if(!selected&&draft.ports(input).size()>=RouteDraft.MAX_PORTS)status="Endpoint limit: "+RouteDraft.MAX_PORTS+" per side";
            else{draft=selected?draft.remove(input,e.pos(),e.face()):draft.toggle(input,e.pos(),e.face(),e.pump());ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status=(input?"Inputs: ":"Outputs: ")+draft.ports(input).size()+"/"+RouteDraft.MAX_PORTS+(selected?" | removed":" | added");}
        }else if(msg.action==6){
            draft=RouteDraft.EMPTY;ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Draft cleared";
        }else if(msg.action==7||msg.action==1||msg.action==15){
            var existing=l.line(draft.editingId());var type=ConduitType.of(msg.filter);String name=ProgramFolders.clean(msg.name,40);
            if(!edit)status="Only the core owner can configure routes";
            else if(name==null||!settingsValid(msg))status="Invalid name or quantities";
            else if(type!=ConduitType.ITEMS&&(!msg.tube||msg.request||!unlocked(p,core,type.research())&&(existing==null||ConduitType.of(existing.filter)!=type)))status="Research and install "+type.research().label+" first";
            else if(type==ConduitType.ITEMS&&msg.tube&&!unlocked(p,core,ResearchProject.NANOTUBES)&&(existing==null||!existing.tube||ConduitType.of(existing.filter)!=ConduitType.ITEMS))status="Research and install Nanotubes first";
            else if(msg.request&&!unlocked(p,core,ResearchProject.REQUESTS)&&(existing==null||!existing.request))status="Research and install Requesting inventories first";
            else{
                String chosen=type!=ConduitType.ITEMS?type.token:ConduitType.of(draft.filter())!=ConduitType.ITEMS?"*":draft.filter();
                draft=draft.settings(chosen,msg.batch,msg.target,msg.reserve,msg.tube,Math.clamp(msg.speed,0,100),msg.request).named(name).isolation(msg.isolated);
                if(!l.folders.exists(draft.folder()))draft=draft.inFolder(0);
                if(msg.action==7)status="Draft saved";
                else if(draft.output()==null||(!draft.request()&&draft.source()==null))status="Select the required inventories first";
                else if(draft.inputs().stream().anyMatch(RouteDraft.Port::pump)&&type!=ConduitType.LIQUID)status="Remove pump inputs before changing transport type";
                else if(draft.inputs().stream().anyMatch(RouteDraft.Port::pump)&&!unlocked(p,core,ResearchProject.FLUID_PUMP))status="Research and install Fluid pump first";
                else if(draft.request()&&(draft.target()<=0||draft.filter().equals("*")))status="Request needs an item sample and positive target amount";
                else{
                    boolean accessible=true;
                    for(var port:draft.inputs())if(!endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,true))accessible=false;
                    for(var port:draft.outputs())if(!endpoint(p,core,new CoreLogistics.Endpoint(port),tablet,false,type,false))accessible=false;
                    if(draft.waypoints().stream().anyMatch(node->!CoreLogistics.range(core,node)||!p.level().hasChunkAt(node)||p.level().isOutsideBuildHeight(node)))status="All waypoints must be loaded and in core range";
                    else if(!accessible)status="All endpoints must be compatible, loaded and in range";
                    else if(draft.editingId()>0){
                        if(l.queueEdit(core,p.getUUID(),draft)){existing.bundling|=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);draft=RouteDraft.EMPTY;status="Route edit saved";}
                        else status="Route cannot be edited right now";
                    }else{
                        boolean added=l.addDraft(p.getUUID(),draft);
                        if(added){var route=l.lines.getLast();route.bundling=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);route.name=draft.name();route.folder=draft.folder();core.setChanged();draft=msg.action==15?draft.metadata(0,"",draft.folder()).filter(type==ConduitType.ITEMS?"*":type.token):RouteDraft.EMPTY;status=msg.action==15?"Route added; configure another":"Route created";}
                        else status="Invalid route or route limit";
                    }
                }
                ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
            }
        }else if(msg.action==2||msg.action==3||msg.action==9||msg.action==10){
            if(!edit)status="Only the core owner can edit routes";
            else{for(var line:List.copyOf(l.lines))if(line.id==msg.id){if(msg.action==2)line.enabled=!line.enabled;else if(msg.action==3)l.remove(core,line);else if(msg.action==9){if(line.request||ConduitType.of(line.filter)!=ConduitType.ITEMS)status="Use Edit route to change this transport";else if(!line.tube&&!unlocked(p,core,ResearchProject.NANOTUBES))status="Research and install Nanotubes first";else {line.bundling|=unlocked(p,core,ResearchProject.BUNDLED_CONDUITS);l.switchMode(core,line);}}else line.speed=Math.clamp(msg.speed,0,100);core.setChanged();break;}}
        }else if(msg.action!=0)return;
        send(p,core,edit,status,draft);
    });}
}



