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

public record LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed,boolean request) implements CustomPacketPayload {
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,false,40,false);}
    public LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve,boolean tube,int speed){this(action,id,from,fromFace,to,toFace,filter,batch,target,reserve,tube,speed,false);}
    public static final Type<LogisticsCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"logistics_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LogisticsCommand> CODEC=new StreamCodec<>(){
        public LogisticsCommand decode(RegistryFriendlyByteBuf b){return new LogisticsCommand(b.readVarInt(),b.readVarInt(),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readVarInt(),b.readBoolean());}
        public void encode(RegistryFriendlyByteBuf b,LogisticsCommand p){b.writeVarInt(p.action);b.writeVarInt(p.id);b.writeBlockPos(p.from);b.writeByte(p.fromFace.get3DDataValue());b.writeBlockPos(p.to);b.writeByte(p.toFace.get3DDataValue());b.writeUtf(p.filter,128);b.writeVarInt(p.batch);b.writeVarInt(p.target);b.writeVarInt(p.reserve);b.writeBoolean(p.tube);b.writeVarInt(p.speed);b.writeBoolean(p.request);}
    };
    public Type<LogisticsCommand> type(){return TYPE;}
    public static LogisticsCommand simple(int action,int id){return new LogisticsCommand(action,id,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,"*",1,0,0);}
    private static void send(ServerPlayer p,MachineEntity core,boolean edit,String status,RouteDraft draft){
        List<LogisticsSnapshot.Entry> entries=new ArrayList<>();
        if(core!=null)for(var line:core.logistics.lines)entries.add(new LogisticsSnapshot.Entry(line.id,line.from.pos(),line.to.pos(),line.filter,line.batch,line.target,line.reserve,line.enabled,line.status,line.tube,line.speed,line.request));
        PacketDistributor.sendToPlayer(p,new LogisticsSnapshot(core==null?"":core.coreName(),core==null?0:core.getEnergyStored(),edit,entries,status,draft,unlocked(p,core,ResearchProject.NANOTUBES),unlocked(p,core,ResearchProject.REQUESTS)));
    }
    private static boolean unlocked(ServerPlayer p,MachineEntity core,ResearchProject project){
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        return core!=null&&(core.creativeCore()||ControllerItem.allows(tablet,project)||(core.storagePrograms()&project.bit())!=0);
    }
    private static boolean settingsValid(LogisticsCommand m){return !m.filter.isBlank()&&m.batch>=1&&m.batch<=64&&m.target>=0&&m.target<=1000000&&m.reserve>=0&&m.reserve<=1000000;}
    private static boolean endpoint(ServerPlayer p,MachineEntity core,CoreLogistics.Endpoint e,net.minecraft.world.item.ItemStack tablet,boolean near){
        return CoreLogistics.handler(core,e)!=null&&p.mayUseItemAt(e.pos(),e.face(),tablet)&&(!near||p.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(e.pos()))<=25*25);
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
        if(msg.action==4||msg.action==5){
            boolean input=msg.action==4;var e=new CoreLogistics.Endpoint(msg.from,msg.fromFace);
            if(!edit)status="Only the core owner can configure routes";
            else if(!e.pos().equals(input?draft.source():draft.output())&&!endpoint(p,core,e,tablet,true))status="Select a nearby inventory within the core's 32-block cube";
            else if(e.pos().equals(input?draft.output():draft.source()))status="Input and output must be different inventories";
            else{draft=draft.toggle(input,e.pos(),e.face());ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status=(input?"Input":"Output")+" "+((input?draft.source():draft.output())==null?"cleared":"selected");}
        }else if(msg.action==6){
            draft=RouteDraft.EMPTY;ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();status="Draft cleared";
        }else if(msg.action==7||msg.action==1){
            if(!edit)status="Only the core owner can configure routes";
            else if(!settingsValid(msg))status="Invalid filter or quantities";
            else if(msg.tube&&!unlocked(p,core,ResearchProject.NANOTUBES))status="Research and install Nanotubes first";
            else if(msg.request&&!unlocked(p,core,ResearchProject.REQUESTS))status="Research and install Requesting inventories first";
            else{
                draft=draft.settings(msg.filter.trim(),msg.batch,msg.target,msg.reserve,msg.tube,Math.clamp(msg.speed,0,100),msg.request);
                if(msg.action==7)status="Draft saved";
                else if(draft.request()){
                    if(draft.output()==null)status="Select a requesting output inventory";
                    else if(draft.target()<=0||draft.filter().equals("*"))status="Request needs exact item ID and positive target amount";
                    else {var b=new CoreLogistics.Endpoint(draft.output(),draft.outputFace());
                        if(!endpoint(p,core,b,tablet,false))status="Output inventory must be loaded and in range";
                        else if(l.addRequest(p.getUUID(),b,draft.filter(),draft.batch(),draft.target(),draft.reserve(),draft.speed())){core.setChanged();draft=RouteDraft.EMPTY;status="Route created";}
                        else status="Invalid request or route limit";}
                }
                else if(draft.source()==null||draft.output()==null)status="Select input and output first";
                else{
                    var a=new CoreLogistics.Endpoint(draft.source(),draft.sourceFace());var b=new CoreLogistics.Endpoint(draft.output(),draft.outputFace());
                    if(!endpoint(p,core,a,tablet,false)||!endpoint(p,core,b,tablet,false))status="Both inventories must be loaded and in range";
                    else if(l.add(p.getUUID(),a,b,draft.filter(),draft.batch(),draft.target(),draft.reserve(),draft.tube(),draft.speed())){core.setChanged();draft=RouteDraft.EMPTY;status="Route created";}
                    else status="Invalid filter, amounts or route limit";
                }
                ControllerItem.storeDraft(tablet,p.level(),draft);p.getInventory().setChanged();
            }
        }else if(msg.action==2||msg.action==3||msg.action==9||msg.action==10){
            if(!edit)status="Only the core owner can edit routes";
            else{for(var line:List.copyOf(l.lines))if(line.id==msg.id){if(msg.action==2)line.enabled=!line.enabled;else if(msg.action==3)l.remove(core,line);else if(msg.action==9){if(line.request)status="Requests use couriers";else if(!line.tube&&!unlocked(p,core,ResearchProject.NANOTUBES))status="Research and install Nanotubes first";else l.switchMode(core,line);}else line.speed=Math.clamp(msg.speed,0,100);core.setChanged();break;}}
        }else if(msg.action!=0)return;
        send(p,core,edit,status,draft);
    });}
}
