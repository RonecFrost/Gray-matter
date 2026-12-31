package com.ronecfrost.graymatter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ResearchCommand(int action,int project,String drive,String name) implements CustomPacketPayload {
    public ResearchCommand(int action,int project){this(action,project,"","");}
    public static final Type<ResearchCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"research_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ResearchCommand> CODEC=new StreamCodec<>(){
        public ResearchCommand decode(RegistryFriendlyByteBuf b){return new ResearchCommand(b.readVarInt(),b.readVarInt(),b.readUtf(36),b.readUtf(36));}
        public void encode(RegistryFriendlyByteBuf b,ResearchCommand p){b.writeVarInt(p.action);b.writeVarInt(p.project);b.writeUtf(p.drive,36);b.writeUtf(p.name,36);}
    };
    public Type<ResearchCommand> type(){return TYPE;}
    public static void handle(ResearchCommand msg,IPayloadContext context){context.enqueueWork(()->{
        if(!(context.player() instanceof ServerPlayer p)||p.isSpectator()||!(p.containerMenu instanceof MachineMenu menu)||menu.machine==null||menu.recovery||!menu.stillValid(p))return;
        var machine=menu.machine;boolean table=menu.kind==Industry.Kind.RESEARCH;if(!table&&!machine.isCore())return;
        machine.refreshResearch();var r=machine.research;String status="";var tablet=ControllerItem.findTablet(p);
        if(msg.action==5){status=r.rename(msg.drive,msg.name)?"Drive renamed":"Invalid or duplicate drive name";}
        else if(msg.action==10){if(!table)return;status="Uploaded "+r.uploadMaterials(tablet,msg.drive)+" new discoveries";}
        else if(msg.action!=0){
            if(msg.project<0||msg.project>=ResearchProject.values().length)return;
            var project=ResearchProject.values()[msg.project];if(!project.available())return;
            switch(msg.action){
                case 1->{if(!table)return;status=r.startFailure(project,msg.drive);
                    if(status.isEmpty()&&r.start(project,msg.drive))status=r.instant?"Research complete":r.cpu==0?"Queued - no available processors":"Research scheduled";}
                case 2->{if(!table)return;r.pause(project);status="Research paused";}
                case 3->{if(!r.completedOn(project,msg.drive))status="Select a completed file on a drive";else if(project.tabletTier()>0)status=TabletUpgrade.start(p,tablet,project);else if(ControllerItem.install(tablet,project.bit(),p.registryAccess())){p.getInventory().setChanged();status="Program installed";}else status="Need a normal tablet with free storage";}
                case 4->{if(tablet.isEmpty()||((ControllerItem)tablet.getItem()).unlocksAllPrograms()||!ControllerItem.allows(tablet,project))status="Carry a normal tablet with this program";else status=r.importProgram(project,msg.drive)?"Program copied to drive":"Select a drive with enough space";}
                case 8,9->status=r.copyFile(project,msg.drive,msg.name,msg.action==9)?(msg.action==9?"File moved":"File copied"):"Select a completed file and a different drive with space";
                case 6->status=r.delete(project,msg.drive)?"File deleted":"File not found";
                case 7->{if(ControllerItem.uninstall(tablet,project)){p.getInventory().setChanged();status="Program removed from tablet";}else status="No removable tablet program";}
                default->{return;}
            }
        }
        if(msg.action!=0)machine.setChanged();
        PacketDistributor.sendToPlayer(p,new ResearchSnapshot(menu.containerId,r.completed,r.active,r.progress.clone(),r.cpu,r.capacity,r.used(),r.racks,r.instant,r.unlimited,ControllerItem.programs(tablet),!tablet.isEmpty(),status,r.snapshot(),ControllerItem.storageCapacity(tablet),r.materials(),r.installedCpu,r.pausedCpu,r.unpoweredCpu,r.brokenCpu,r.lastWork,r.computeRemainder,r.blocked,r.corrupted,r.owner,r.scheduler));
    });}
}

