package com.ronecfrost.graymatter;
import net.minecraft.core.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.*;
public record LogisticsSnapshot(String core,int energy,boolean editable,List<Entry> entries,String status,RouteDraft draft,boolean tubeUnlocked,boolean requestUnlocked,Inspect inspect,boolean filesUnlocked,List<ProgramFolders.Folder> folders,int utilityMask,List<EndpointInfo> endpoints,int selectedRoute,List<BlockPos> selectedCells) implements CustomPacketPayload{
    public static final int PAGE_SIZE=36;
    public record Entry(int id,BlockPos from,BlockPos to,String filter,int batch,int target,int reserve,boolean enabled,String status,boolean tube,int speed,boolean request,Direction fromFace,int fromSlot,Direction toFace,int toSlot,String name,int folder,boolean busy,int inputs,int outputs,boolean isolated){}
    public record EndpointInfo(boolean input,BlockPos pos,Direction face,String label,String status,boolean accessible){}
    public record Inspect(boolean input,Direction face,int total,int page,List<ItemStack> stacks,String label){}
    public static final Type<LogisticsSnapshot> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath(GrayMatter.ID,"logistics_snapshot"));
    public static final StreamCodec<RegistryFriendlyByteBuf,LogisticsSnapshot> CODEC=new StreamCodec<>(){
        public LogisticsSnapshot decode(RegistryFriendlyByteBuf b){
            String core=b.readUtf(24);int energy=b.readVarInt();boolean edit=b.readBoolean();String status=b.readUtf(180);int n=b.readVarInt();if(n<0||n>128)throw new IllegalArgumentException("Invalid routes");
            List<Entry> entries=new ArrayList<>();for(int i=0;i<n;i++)entries.add(new Entry(b.readVarInt(),b.readBlockPos(),b.readBlockPos(),b.readUtf(128),b.readVarInt(),b.readVarInt(),b.readVarInt(),b.readBoolean(),b.readUtf(80),b.readBoolean(),b.readVarInt(),b.readBoolean(),Direction.from3DDataValue(b.readUnsignedByte()),b.readVarInt(),Direction.from3DDataValue(b.readUnsignedByte()),b.readVarInt(),b.readUtf(40),b.readVarInt(),b.readBoolean(),b.readVarInt(),b.readVarInt(),b.readBoolean()));
            RouteDraft draft=RouteDraft.load(b.readNbt());boolean tubes=b.readBoolean(),requests=b.readBoolean();
            Inspect inspect=null;if(b.readBoolean()){
                boolean input=b.readBoolean();Direction face=Direction.from3DDataValue(b.readUnsignedByte());int total=b.readVarInt(),page=b.readVarInt();String label=b.readUtf(80);int count=b.readVarInt();
                if(count<0||count>PAGE_SIZE)throw new IllegalArgumentException("Invalid inventory page");
                List<ItemStack> stacks=new ArrayList<>();for(int i=0;i<count;i++)stacks.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(b));inspect=new Inspect(input,face,total,page,List.copyOf(stacks),label);
            }
            boolean files=b.readBoolean();int fn=b.readVarInt();if(fn<0||fn>ProgramFolders.LIMIT)throw new IllegalArgumentException("Invalid folders");
            List<ProgramFolders.Folder> folders=new ArrayList<>();for(int i=0;i<fn;i++)folders.add(new ProgramFolders.Folder(b.readVarInt(),b.readUtf(ProgramFolders.NAME_LIMIT)));
            int utilityMask=b.readVarInt(),pn=b.readVarInt();if(pn<0||pn>RouteDraft.MAX_PORTS*2)throw new IllegalArgumentException("Invalid endpoint list");
            var ports=new ArrayList<EndpointInfo>();for(int i=0;i<pn;i++)ports.add(new EndpointInfo(b.readBoolean(),b.readBlockPos(),Direction.from3DDataValue(b.readUnsignedByte()),b.readUtf(80),b.readUtf(48),b.readBoolean()));
            int selected=b.readVarInt(),cells=b.readVarInt();if(cells<0||cells>TubeNetwork.MAX_CELLS)throw new IllegalArgumentException("Invalid selection");
            var positions=new ArrayList<BlockPos>();for(int i=0;i<cells;i++)positions.add(b.readBlockPos());
            return new LogisticsSnapshot(core,energy,edit,entries,status,draft,tubes,requests,inspect,files,List.copyOf(folders),utilityMask,List.copyOf(ports),selected,List.copyOf(positions));
        }
        public void encode(RegistryFriendlyByteBuf b,LogisticsSnapshot p){
            b.writeUtf(p.core,24);b.writeVarInt(p.energy);b.writeBoolean(p.editable);b.writeUtf(p.status,180);b.writeVarInt(p.entries.size());
            for(var e:p.entries){b.writeVarInt(e.id);b.writeBlockPos(e.from);b.writeBlockPos(e.to);b.writeUtf(e.filter,128);b.writeVarInt(e.batch);b.writeVarInt(e.target);b.writeVarInt(e.reserve);b.writeBoolean(e.enabled);b.writeUtf(e.status,80);b.writeBoolean(e.tube);b.writeVarInt(e.speed);b.writeBoolean(e.request);b.writeByte(e.fromFace.get3DDataValue());b.writeVarInt(e.fromSlot);b.writeByte(e.toFace.get3DDataValue());b.writeVarInt(e.toSlot);b.writeUtf(e.name,40);b.writeVarInt(e.folder);b.writeBoolean(e.busy);b.writeVarInt(e.inputs);b.writeVarInt(e.outputs);b.writeBoolean(e.isolated);}
            b.writeNbt(p.draft.save());b.writeBoolean(p.tubeUnlocked);b.writeBoolean(p.requestUnlocked);b.writeBoolean(p.inspect!=null);
            if(p.inspect!=null){var v=p.inspect;b.writeBoolean(v.input);b.writeByte(v.face.get3DDataValue());b.writeVarInt(v.total);b.writeVarInt(v.page);b.writeUtf(v.label,80);b.writeVarInt(v.stacks.size());for(var stack:v.stacks)ItemStack.OPTIONAL_STREAM_CODEC.encode(b,stack);}
            b.writeBoolean(p.filesUnlocked);b.writeVarInt(p.folders.size());for(var f:p.folders){b.writeVarInt(f.id());b.writeUtf(f.name(),ProgramFolders.NAME_LIMIT);}b.writeVarInt(p.utilityMask);
            b.writeVarInt(p.endpoints.size());for(var port:p.endpoints){b.writeBoolean(port.input());b.writeBlockPos(port.pos());b.writeByte(port.face().get3DDataValue());b.writeUtf(port.label(),80);b.writeUtf(port.status(),48);b.writeBoolean(port.accessible());}
            b.writeVarInt(p.selectedRoute);b.writeVarInt(p.selectedCells.size());for(var pos:p.selectedCells)b.writeBlockPos(pos);
        }
    };
    public Type<LogisticsSnapshot> type(){return TYPE;}
    public static void handle(LogisticsSnapshot msg,IPayloadContext c){c.enqueueWork(()->com.ronecfrost.graymatter.client.LogisticsScreen.receive(msg));}
}


