package com.ronecfrost.graymatter;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** One compact snapshot replaces hundreds of movement particles per tick. */
public record LegPose(int entityId, boolean active, Vec3[] feet) implements CustomPacketPayload {
    public static final Type<LegPose> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"leg_pose"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LegPose> CODEC=new StreamCodec<>(){
        @Override public LegPose decode(RegistryFriendlyByteBuf b){
            int id=b.readVarInt();boolean active=b.readBoolean();Vec3[] feet=new Vec3[active?4:0];
            for(int i=0;i<feet.length;i++)feet[i]=new Vec3(b.readDouble(),b.readDouble(),b.readDouble());
            return new LegPose(id,active,feet);
        }
        @Override public void encode(RegistryFriendlyByteBuf b,LegPose p){
            b.writeVarInt(p.entityId);b.writeBoolean(p.active);
            if(p.active)for(Vec3 v:p.feet){b.writeDouble(v.x);b.writeDouble(v.y);b.writeDouble(v.z);}
        }
    };
    @Override public Type<LegPose> type(){return TYPE;}
    public static void handle(LegPose p,IPayloadContext ctx){
        ctx.enqueueWork(()->com.ronecfrost.graymatter.client.LegRenderer.accept(p));
    }
}
