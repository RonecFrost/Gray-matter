package com.ronecfrost.graymatter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record BlueprintCommand(BlockPos origin,CompoundTag data,int speed) implements CustomPacketPayload{
    public static final Type<BlueprintCommand> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"blueprint"));
    public static final StreamCodec<RegistryFriendlyByteBuf,BlueprintCommand> CODEC=new StreamCodec<>(){
        public BlueprintCommand decode(RegistryFriendlyByteBuf b){return new BlueprintCommand(b.readBlockPos(),b.readNbt(),b.readVarInt());}
        public void encode(RegistryFriendlyByteBuf b,BlueprintCommand p){b.writeBlockPos(p.origin);b.writeNbt(p.data);b.writeVarInt(p.speed);}
    };
    public Type<BlueprintCommand> type(){return TYPE;}
    public static void handle(BlueprintCommand p,IPayloadContext ctx){ctx.enqueueWork(()->{
        if(!(ctx.player() instanceof ServerPlayer player)||p.data==null)return;
        InteractionHand hand=player.getMainHandItem().getItem() instanceof ControllerItem?InteractionHand.MAIN_HAND:
            player.getOffhandItem().getItem() instanceof ControllerItem?InteractionHand.OFF_HAND:null;
        if(hand!=null)AssemblyJobs.blueprint(player,p.origin,p.data,Math.clamp(p.speed,0,100),hand);
    });}
}
