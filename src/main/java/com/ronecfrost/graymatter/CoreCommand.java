package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;

public record CoreCommand(int action,BlockPos pos,String name) implements CustomPacketPayload {
    public static final Type<CoreCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"core_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CoreCommand> CODEC=new StreamCodec<>(){
        public CoreCommand decode(RegistryFriendlyByteBuf b){return new CoreCommand(b.readVarInt(),b.readBlockPos(),b.readUtf(24));}
        public void encode(RegistryFriendlyByteBuf b,CoreCommand m){b.writeVarInt(m.action);b.writeBlockPos(m.pos);b.writeUtf(m.name,24);}
    };
    public Type<CoreCommand> type(){return TYPE;}
    private static ItemStack held(ServerPlayer p){return p.getMainHandItem().getItem() instanceof ControllerItem?p.getMainHandItem():p.getOffhandItem();}
    private static boolean inRange(ServerPlayer p,BlockPos pos){return MachineEntity.inSignalRange(p.blockPosition(),pos);}
    public static void handle(CoreCommand m,IPayloadContext context){context.enqueueWork(()->{
        if(!(context.player() instanceof ServerPlayer p)||p.isSpectator()||!p.isAlive())return;
        if(m.action==0){
            if(p.containerMenu instanceof MachineMenu menu&&menu.machine!=null&&menu.machine.isCore()&&menu.stillValid(p)&&m.name.chars().allMatch(c->c>=32&&c<127))menu.machine.nameCore(m.name);
            return;
        }
        ItemStack tablet=held(p);
        if(m.action==7||m.action==8){
            boolean ok=m.action==7?ControllerItem.insertExternal(p,tablet,m.pos.getX()):ControllerItem.ejectExternal(p,tablet);
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(ok?(m.action==7?"Memory inserted":"Memory ejected"):"Memory action unavailable (check free inventory space)"),true);return;
        }
        if(!ControllerItem.ready(tablet))return;
        var level=p.serverLevel();
        if(m.action==2&&inRange(p,m.pos)&&level.hasChunkAt(m.pos)&&level.getBlockEntity(m.pos) instanceof MachineEntity core&&core.isCore()){
            ControllerItem.bind(tablet,level,m.pos);ControllerItem.syncNetwork(p,tablet);p.getInventory().setChanged();
        }else if(m.action==3){ControllerItem.unbind(tablet);if(ControllerItem.autoConnect(tablet))ControllerItem.toggleAuto(tablet);p.getInventory().setChanged();}
        else if(m.action==4&&inRange(p,m.pos)&&level.hasChunkAt(m.pos)&&level.getBlockEntity(m.pos) instanceof MachineEntity core&&core.isCore()){ControllerItem.setHome(tablet,level,m.pos);p.getInventory().setChanged();}
        else if(m.action==5){ControllerItem.toggleAuto(tablet);p.getInventory().setChanged();}
        if(m.action==6){
            var project=ControllerItem.nextUpgrade(tablet);
            String status=project!=null&&(ControllerItem.networkPrograms(p,tablet)&project.bit())!=0?TabletUpgrade.start(p,tablet,project):"Research the next tablet upgrade on this network";
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(status),true);return;
        }
        if(m.action<1||m.action>5)return;
        // Loaded chunks only; no scanning individual blocks or forcing chunks to load.
        int x=p.getBlockX()>>4,z=p.getBlockZ()>>4,r=MachineEntity.SIGNAL_RANGE/16+1;
        List<CoreList.Entry> entries=new ArrayList<>();
        for(int cx=x-r;cx<=x+r;cx++)for(int cz=z-r;cz<=z+r;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity c&&c.isCore()&&inRange(p,c.getBlockPos())){
                entries.add(new CoreList.Entry(c.getBlockPos(),c.coreName(),c.kind()==Industry.Kind.CREATIVE_CORE,c.getEnergyStored()));
            }
        }
        entries.sort(Comparator.comparingDouble(e->p.blockPosition().distSqr(e.pos())));
        PacketDistributor.sendToPlayer(p,new CoreList(entries.stream().limit(128).toList(),ControllerItem.linked(tablet)));
    });}
}


