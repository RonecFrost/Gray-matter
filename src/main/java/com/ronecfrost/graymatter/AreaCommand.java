package com.ronecfrost.graymatter;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record AreaCommand(int tool, BlockPos first, BlockPos second, int speed,boolean hollow,boolean autoGather,boolean destructive) implements CustomPacketPayload {
    public static final Type<AreaCommand> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"area_command"));
    public static final StreamCodec<RegistryFriendlyByteBuf,AreaCommand> CODEC = new StreamCodec<>() {
        @Override public AreaCommand decode(RegistryFriendlyByteBuf buf) {
            return new AreaCommand(buf.readVarInt(),buf.readBlockPos(),buf.readBlockPos(),buf.readVarInt(),buf.readBoolean(),buf.readBoolean(),buf.readBoolean());
        }
        @Override public void encode(RegistryFriendlyByteBuf buf, AreaCommand msg) {
            buf.writeVarInt(msg.tool); buf.writeBlockPos(msg.first); buf.writeBlockPos(msg.second); buf.writeVarInt(msg.speed);buf.writeBoolean(msg.hollow);buf.writeBoolean(msg.autoGather);buf.writeBoolean(msg.destructive);
        }
    };
    @Override public Type<AreaCommand> type() { return TYPE; }
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("45").playToServer(TYPE,CODEC,AreaCommand::handle)
            .playToServer(ControlCommand.TYPE,ControlCommand.CODEC,ControlCommand::handle)
            .playToClient(LegPose.TYPE,LegPose.CODEC,LegPose::handle)
            .playToServer(MimicCommand.TYPE,MimicCommand.CODEC,MimicCommand::handle)
            .playToServer(RegionCommand.TYPE,RegionCommand.CODEC,RegionCommand::handle)
            .playToServer(BlueprintCommand.TYPE,BlueprintCommand.CODEC,BlueprintCommand::handle)
            .playToClient(BlueprintResult.TYPE,BlueprintResult.CODEC,BlueprintResult::handle)
            .playToClient(SwarmRoutes.TYPE,SwarmRoutes.CODEC,SwarmRoutes::handle)
            .playToClient(TransportVisuals.TYPE,TransportVisuals.CODEC,TransportVisuals::handle)
            .playToClient(CargoPose.TYPE,CargoPose.CODEC,CargoPose::handle)
            .playToServer(InventoryPlaceCommand.TYPE,InventoryPlaceCommand.CODEC,InventoryPlaceCommand::handle)
            .playToServer(CoreCommand.TYPE,CoreCommand.CODEC,CoreCommand::handle)
            .playToClient(CoreList.TYPE,CoreList.CODEC,CoreList::handle)
            .playToServer(ResearchCommand.TYPE,ResearchCommand.CODEC,ResearchCommand::handle)
            .playToServer(MaterialScanCommand.TYPE,MaterialScanCommand.CODEC,MaterialScanCommand::handle)
            .playToClient(ResearchSnapshot.TYPE,ResearchSnapshot.CODEC,ResearchSnapshot::handle)
            .playToServer(LogisticsCommand.TYPE,LogisticsCommand.CODEC,LogisticsCommand::handle)
            .playToClient(LogisticsSnapshot.TYPE,LogisticsSnapshot.CODEC,LogisticsSnapshot::handle)
            .playToClient(TabletAlert.TYPE,TabletAlert.CODEC,TabletAlert::handle);
    }
    private static void handle(AreaCommand msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer p)) return;
            if (msg.tool<0||msg.tool>=BuildShape.values().length) return;
            BuildShape shape=BuildShape.values()[msg.tool];
            if(shape==BuildShape.SELECT||shape==BuildShape.MOVEMENT||shape==BuildShape.AREA||shape.appearanceTool()||shape.blueprint()) return;
            InteractionHand hand=p.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
                p.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
            if(hand!=null&&ControllerItem.ready(p.getItemInHand(hand))&&ResearchProject.canUse(ControllerItem.accessiblePrograms(p,p.getItemInHand(hand)),shape,false,msg.hollow)) AssemblyJobs.area(p,shape,msg.first,msg.second,hand,Math.clamp(msg.speed,0,100),msg.hollow,msg.autoGather&&ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.GATHER),msg.destructive&&ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.DESTRUCTIVE));
        });
    }
}





