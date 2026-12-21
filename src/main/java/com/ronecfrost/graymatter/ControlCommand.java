package com.ronecfrost.graymatter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ControlCommand(int action) implements CustomPacketPayload {
    public static final Type<ControlCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"control"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ControlCommand> CODEC=new StreamCodec<>(){
        public ControlCommand decode(RegistryFriendlyByteBuf b){return new ControlCommand(b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,ControlCommand m){b.writeVarInt(m.action);}
    };
    public Type<ControlCommand> type(){return TYPE;}
    public static void handle(ControlCommand m,IPayloadContext ctx){
        ctx.enqueueWork(()->{
            if(!(ctx.player() instanceof ServerPlayer p))return;
            if(m.action==0){Movement.stop(p);return;}
            if(m.action==1){Movement.start(p);return;}
            if(m.action>=16&&m.action<80){Movement.input(p,m.action-16);return;}
            if(m.action==4){if(ControllerItem.hasProgram(p,ResearchProject.GATHER))ItemTransport.gather(p);return;}
            if(m.action==5){ItemTransport.cancel(p);return;}
            InteractionHand h=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
                p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
            if(h==null||p.isSpectator())return;
            if(m.action==2&&ControllerItem.ready(p.getItemInHand(h))&&ControllerItem.allows(p,p.getItemInHand(h),ResearchProject.BUILD))AssemblyJobs.undo(p,h);
            if(m.action==3)AssemblyJobs.cancelMining(p);
            if(m.action==6)AssemblyJobs.cancelInventoryPlacement(p);
            if(m.action==7){BlueprintCommand.cancel(p);AssemblyJobs.cancelBlueprint(p);}
        });
    }
}



