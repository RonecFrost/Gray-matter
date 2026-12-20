package com.ronecfrost.graymatter;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Owner token prevents one route from dismantling another route's segments. */
public final class TubeSegmentEntity extends BlockEntity {
    private BlockPos core;
    private UUID token;
    public TubeSegmentEntity(BlockPos pos,BlockState state){super(Industry.TUBE_ENTITY.get(),pos,state);}
    void assign(BlockPos core,UUID token){this.core=core;this.token=token;setChanged();}
    boolean owns(BlockPos core,UUID token){return core.equals(this.core)&&token.equals(this.token);}
    boolean activeData(){
        if(core==null||token==null||level==null||!level.hasChunkAt(core)||getBlockState().getValue(TubeSegmentBlock.TYPE)!=ConduitType.DATA)return false;
        if(!(level.getBlockEntity(core) instanceof MachineEntity m)||!m.isCore())return false;
        for(var line:m.logistics.lines)if(line.tubeToken.equals(token)&&line.working()&&line.tubeStage==TubeNetwork.READY&&ConduitType.of(line.filter)==ConduitType.DATA&&line.tubeCells.contains(worldPosition))return true;
        return false;
    }
    boolean orphaned(ServerLevel level){
        if(core==null||token==null)return true;
        if(!level.hasChunkAt(core))return false;
        return !(level.getBlockEntity(core) instanceof MachineEntity m)||!m.isCore()||!m.logistics.ownsTube(token,worldPosition);
    }
    @Override public void onLoad(){super.onLoad();if(level instanceof ServerLevel server)server.scheduleTick(worldPosition,getBlockState().getBlock(),100);}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider reg){super.saveAdditional(t,reg);if(core!=null)t.putLong("Core",core.asLong());if(token!=null)t.putUUID("Owner",token);}
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider reg){super.loadAdditional(t,reg);core=t.contains("Core")?BlockPos.of(t.getLong("Core")):null;token=t.hasUUID("Owner")?t.getUUID("Owner"):null;}
}

