package com.ronecfrost.graymatter;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ResearchCommand(int action,int project) implements CustomPacketPayload {
    public static final Type<ResearchCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"research_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ResearchCommand> CODEC=new StreamCodec<>(){
        public ResearchCommand decode(RegistryFriendlyByteBuf b){return new ResearchCommand(b.readVarInt(),b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,ResearchCommand p){b.writeVarInt(p.action);b.writeVarInt(p.project);}
    };
    public Type<ResearchCommand> type(){return TYPE;}
    public static void handle(ResearchCommand msg,IPayloadContext context){context.enqueueWork(()->{
        if(!(context.player() instanceof ServerPlayer p)||p.isSpectator()||!(p.containerMenu instanceof MachineMenu menu)||menu.machine==null||menu.kind!=Industry.Kind.RESEARCH||!menu.stillValid(p))return;
        var machine=menu.machine;machine.refreshResearch();var r=machine.research;
        String status="";var tablet=ControllerItem.findTablet(p);
        if(msg.action==1||msg.action==2){
            if(msg.project<0||msg.project>=ResearchProject.values().length)return;
            var project=ResearchProject.values()[msg.project];
            if(msg.action==1)status=r.start(project)?"Research scheduled":"Need prerequisites, available memory or a free project slot";
            else{r.pause(project);status="Research paused";}
            machine.setChanged();
        }else if(msg.action==3){
            if(tablet.isEmpty())status="Carry a normal tablet to install software";
            else if(((ControllerItem)tablet.getItem()).unlocksAllPrograms())status="Creative tablet already has all programs";
            else if(!r.unlimited&&ResearchProject.memory(r.completed)>r.capacity)status="Restore memory capacity to access the library";
            else{ControllerItem.install(tablet,r.completed);p.getInventory().setChanged();status="Programs installed on carried tablet";}
        }else if(msg.action==4){
            if(tablet.isEmpty()||((ControllerItem)tablet.getItem()).unlocksAllPrograms())status="Carry a researched noncreative tablet";
            else if(r.importPrograms(ControllerItem.programs(tablet))){machine.setChanged();status="Program library imported";}
            else status="Insufficient memory to store imported programs";
        }else if(msg.action!=0)return;
        PacketDistributor.sendToPlayer(p,new ResearchSnapshot(menu.containerId,r.completed,r.active,r.progress.clone(),r.cpu,r.capacity,r.used(),r.racks,r.instant,r.unlimited,ControllerItem.programs(tablet),!tablet.isEmpty(),status));
    });}
}
