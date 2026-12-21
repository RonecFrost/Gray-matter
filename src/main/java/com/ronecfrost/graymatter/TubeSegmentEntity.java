package com.ronecfrost.graymatter;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A physical cell can hold separate channels. Its visible arms are the union, never a routing rule. */
public final class TubeSegmentEntity extends BlockEntity {
    private record Claim(BlockPos core,UUID token,int mask,ConduitType type,boolean isolated,int intake){}
    private int intakeMask;
    public int intakeMask(){return intakeMask;}
    private final Map<UUID,Claim> claims=new LinkedHashMap<>();
    public TubeSegmentEntity(BlockPos pos,BlockState state){super(Industry.TUBE_ENTITY.get(),pos,state);}
    boolean owns(BlockPos core,UUID token){var c=claims.get(token);return c!=null&&core.equals(c.core);}
    boolean compatible(BlockPos core,UUID token,boolean isolated){return compatible(core,token,isolated,ConduitType.ITEMS,true);}
    boolean compatible(BlockPos core,UUID token,boolean isolated,ConduitType type,boolean bundling){
        if(owns(core,token))return true;
        return !isolated&&!claims.isEmpty()&&claims.size()<CoreLogistics.LIMIT&&claims.values().stream().allMatch(c->c.core.equals(core)&&!c.isolated&&(bundling||c.type==type));
    }
    boolean assign(BlockPos core,UUID token,int mask,ConduitType type,boolean isolated){return assign(core,token,mask,type,isolated,0);}
    boolean assign(BlockPos core,UUID token,int mask,ConduitType type,boolean isolated,int intake){return assign(core,token,mask,type,isolated,intake,true);}
    boolean assign(BlockPos core,UUID token,int mask,ConduitType type,boolean isolated,int intake,boolean bundling){
        if(!claims.isEmpty()&&!compatible(core,token,isolated,type,bundling))return false;
        claims.put(token,new Claim(core,token,mask,type,isolated,intake));updateState();return true;
    }
    void release(BlockPos core,UUID token){
        if(!owns(core,token))return;
        claims.remove(token);
        if(claims.isEmpty()&&level!=null)level.removeBlock(worldPosition,false);else updateState();
    }
    int claimCount(){return claims.size();}
    private void updateState(){
        setChanged();if(level==null||level.isClientSide||claims.isEmpty())return;
        int mask=0,types=0,intake=0;ConduitType primary=ConduitType.DATA;
        for(var c:claims.values()){mask|=c.mask;intake|=c.intake;types|=1<<c.type.ordinal();if(c.type.radius>primary.radius)primary=c.type;}
        var next=Industry.TUBE.get().connectedMask(mask,primary,Integer.bitCount(types)>1).setValue(TubeSegmentBlock.WATERLOGGED,getBlockState().getValue(TubeSegmentBlock.WATERLOGGED));
        boolean visualChange=intakeMask!=intake;intakeMask=intake;
        if(next!=getBlockState())level.setBlock(worldPosition,next,Block.UPDATE_ALL);
        if(visualChange)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
    }
    /** Follow logical data-program membership, not the visible union of unrelated arms. */
    List<BlockPos> dataNeighbors(BlockPos endpoint){
        List<BlockPos> result=new ArrayList<>();if(level==null)return result;
        for(var c:claims.values()){
            if(c.type!=ConduitType.DATA||!level.hasChunkAt(c.core)||!(level.getBlockEntity(c.core) instanceof MachineEntity m)||!m.isCore())continue;
            for(var line:m.logistics.lines){
                if(!line.tubeToken.equals(c.token)||!line.working()||line.tubeStage!=TubeNetwork.READY||ConduitType.of(line.filter)!=ConduitType.DATA)continue;
                var ports=new ArrayList<CoreLogistics.Endpoint>(line.inputs);ports.addAll(line.outputs);
                if(ports.stream().noneMatch(p->p.pos().equals(endpoint)&&p.approach().equals(worldPosition))||!TubeNetwork.valid(m,line))continue;
                for(var p:ports)if(!p.pos().equals(endpoint))result.add(p.pos());
            }
        }
        return result;
    }
    boolean orphaned(ServerLevel level){
        boolean changed=claims.values().removeIf(c->level.hasChunkAt(c.core)&&(!(level.getBlockEntity(c.core) instanceof MachineEntity m)||!m.isCore()||!m.logistics.ownsTube(c.token,worldPosition)));
        if(changed&&!claims.isEmpty())updateState();
        return claims.isEmpty();
    }
    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel server)server.scheduleTick(worldPosition,getBlockState().getBlock(),100);}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.saveAdditional(t,reg);ListTag list=new ListTag();
        for(var c:claims.values()){var n=new CompoundTag();n.putLong("Core",c.core.asLong());n.putUUID("Owner",c.token);n.putInt("Mask",c.mask);n.putString("Type",c.type.key);n.putBoolean("Isolated",c.isolated);n.putInt("Intake",c.intake);list.add(n);}
        t.put("Claims",list);
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.loadAdditional(t,reg);
        if(t.contains("IntakeVisual")&&!t.contains("Claims")){intakeMask=t.getInt("IntakeVisual")&63;return;}
        claims.clear();intakeMask=0;
        var list=t.getList("Claims",Tag.TAG_COMPOUND);for(int i=0;i<Math.min(CoreLogistics.LIMIT,list.size());i++){var n=list.getCompound(i);if(!n.hasUUID("Owner")||!n.contains("Core"))continue;
            UUID token=n.getUUID("Owner");ConduitType type=ConduitType.ITEMS;for(var v:ConduitType.values())if(v.key.equals(n.getString("Type")))type=v;
            claims.put(token,new Claim(BlockPos.of(n.getLong("Core")),token,Math.clamp(n.getInt("Mask"),1,63),type,n.getBoolean("Isolated"),n.getInt("Intake")&63));
        }
        if(!t.contains("Claims")&&t.contains("Core")&&t.hasUUID("Owner")){UUID token=t.getUUID("Owner");claims.put(token,new Claim(BlockPos.of(t.getLong("Core")),token,TubeSegmentBlock.mask(getBlockState()),getBlockState().getValue(TubeSegmentBlock.TYPE),false,0));}
        for(var c:claims.values())intakeMask|=c.intake;
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg){var t=new CompoundTag();t.putInt("IntakeVisual",intakeMask);return t;}
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);}
}
