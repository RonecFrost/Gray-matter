package com.ronecfrost.graymatter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;
public record CoreList(List<Entry> entries,String linked) implements CustomPacketPayload {
    public record Entry(BlockPos pos,String name,boolean creative,int energy){}
    public static final Type<CoreList> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"core_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CoreList> CODEC=new StreamCodec<>(){
        public CoreList decode(RegistryFriendlyByteBuf b){
            String linked=b.readUtf(256);int n=b.readVarInt();if(n<0||n>128)throw new IllegalArgumentException("Invalid core list");
            List<Entry> result=new ArrayList<>(n);for(int i=0;i<n;i++)result.add(new Entry(b.readBlockPos(),b.readUtf(24),b.readBoolean(),b.readVarInt()));
            return new CoreList(result,linked);
        }
        public void encode(RegistryFriendlyByteBuf b,CoreList m){
            b.writeUtf(m.linked,256);b.writeVarInt(m.entries.size());for(var e:m.entries){b.writeBlockPos(e.pos);b.writeUtf(e.name,24);b.writeBoolean(e.creative);b.writeVarInt(e.energy);}
        }
    };
    public Type<CoreList> type(){return TYPE;}
    public static void handle(CoreList m,IPayloadContext ctx){ctx.enqueueWork(()->{com.ronecfrost.graymatter.client.PhoneScreen.receive(m);com.ronecfrost.graymatter.client.NetworkScreen.receive(m);});}
}

