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

public record LogisticsCommand(int action,int id,BlockPos from,Direction fromFace,BlockPos to,Direction toFace,String filter,int batch,int target,int reserve) implements CustomPacketPayload {
    public static final Type<LogisticsCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"logistics_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LogisticsCommand> CODEC=new StreamCodec<>(){
        public LogisticsCommand decode(RegistryFriendlyByteBuf b){return new LogisticsCommand(b.readVarInt(),b.readVarInt(),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,LogisticsCommand p){b.writeVarInt(p.action);b.writeVarInt(p.id);b.writeBlockPos(p.from);b.writeByte(p.fromFace.get3DDataValue());b.writeBlockPos(p.to);b.writeByte(p.toFace.get3DDataValue());b.writeUtf(p.filter,128);b.writeVarInt(p.batch);b.writeVarInt(p.target);b.writeVarInt(p.reserve);}
    };
    public Type<LogisticsCommand> type(){return TYPE;}
    public static LogisticsCommand simple(int action,int id){return new LogisticsCommand(action,id,BlockPos.ZERO,Direction.UP,BlockPos.ZERO,Direction.UP,"*",1,0,0);}
    public static void handle(LogisticsCommand msg,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer p)||p.isSpectator()||!p.isAlive())return;
        var tablet=p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();
        if(!ControllerItem.ready(tablet)){PacketDistributor.sendToPlayer(p,new LogisticsSnapshot("",0,false,List.of(),"Hold a charged tablet"));return;}
        MachineEntity core=ControllerItem.linkedCore(p,tablet);
        if(core==null){PacketDistributor.sendToPlayer(p,new LogisticsSnapshot("",0,false,List.of(),"Connect to an in-range core"));return;}
        var l=core.logistics;boolean edit=l.canEdit(p.getUUID());String status="";
        if(msg.action==1){
            var a=new CoreLogistics.Endpoint(msg.from,msg.fromFace);var b=new CoreLogistics.Endpoint(msg.to,msg.toFace);
            if(!edit)status="Only the core's logistics owner can edit routes";
            else if(CoreLogistics.handler(core,a)==null||CoreLogistics.handler(core,b)==null||!p.mayUseItemAt(msg.from,msg.fromFace,tablet)||!p.mayUseItemAt(msg.to,msg.toFace,tablet))status="Choose loaded inventories within core range";
            else if(l.add(p.getUUID(),a,b,msg.filter.trim(),msg.batch,msg.target,msg.reserve)){core.setChanged();status="Route created";}
            else status="Invalid filter, amount, endpoints, or route limit";
        }else if(msg.action==2||msg.action==3){
            if(!edit)status="Only the core's logistics owner can edit routes";
            else{for(var line:List.copyOf(l.lines))if(line.id==msg.id){if(msg.action==2)line.enabled=!line.enabled;else l.lines.remove(line);core.setChanged();break;}}
        }else if(msg.action!=0)return;
        List<LogisticsSnapshot.Entry> entries=new ArrayList<>();for(var line:l.lines)entries.add(new LogisticsSnapshot.Entry(line.id,line.from.pos(),line.to.pos(),line.filter,line.batch,line.target,line.reserve,line.enabled,line.status));
        PacketDistributor.sendToPlayer(p,new LogisticsSnapshot(core.coreName(),core.getEnergyStored(),l.canEdit(p.getUUID()),entries,status));
    });}
}
