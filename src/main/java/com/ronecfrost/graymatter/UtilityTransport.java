package com.ronecfrost.graymatter;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import java.util.*;

/** Directed point-to-point utility links. No transport entities or item escrow. */
final class UtilityTransport {
    static final int PERIOD=5,FLUID_RATE=100;
    private static IEnergyStorage energy(MachineEntity core,CoreLogistics.Endpoint e){return core.machineLevel().getCapability(Capabilities.EnergyStorage.BLOCK,e.pos(),e.face());}
    private static IFluidHandler liquid(MachineEntity core,CoreLogistics.Endpoint e){return !core.machineLevel().hasChunkAt(e.pos())?null:core.machineLevel().getCapability(Capabilities.FluidHandler.BLOCK,e.pos(),e.face());}
    /** Only extract whole, bucketable world sources; never drain waterlogged blocks or flowing liquid. */
    static FluidStack sourceFluid(MachineEntity core,BlockPos pos){
        var level=core.machineLevel();
        if(!level.hasChunkAt(pos))return FluidStack.EMPTY;
        var state=level.getBlockState(pos);var fluid=state.getFluidState();
        return state.getBlock() instanceof LiquidBlock&&fluid.isSource()&&fluid.getType().getBucket()!=Items.AIR
            ?new FluidStack(fluid.getType(),1000):FluidStack.EMPTY;
    }
    static BlockPos pumpSource(MachineEntity core,CoreLogistics.Endpoint e){
        if(e.pump())return e.pos(); // legacy direct intakes remain readable
        if(!core.machineLevel().hasChunkAt(e.pos()))return null;
        var state=core.machineLevel().getBlockState(e.pos());
        if(!state.is(GrayMatter.PUMP.get())||e.face()==state.getValue(NanoPumpBlock.INTAKE))return null;
        var source=e.pos().relative(state.getValue(NanoPumpBlock.INTAKE));return CoreLogistics.range(core,source)?source:null;
    }
    static boolean endpoint(MachineEntity core,CoreLogistics.Endpoint e,ConduitType kind,boolean source){
        if(!CoreLogistics.range(core,e.pos())||!core.machineLevel().hasChunkAt(e.pos()))return false;
        if(e.pump())return source&&kind==ConduitType.LIQUID;
        return switch(kind){
            case ITEMS->CoreLogistics.handler(core,e)!=null;
            case POWER->{var h=energy(core,e);yield h!=null&&(h.canExtract()||h.canReceive());}
            case DATA->{var be=core.machineLevel().getBlockEntity(e.pos());yield be instanceof MachineEntity m&&(m.isCore()||m.kind()==Industry.Kind.RACK||m.kind()==Industry.Kind.RESEARCH);}
            case LIQUID->core.machineLevel().getBlockState(e.pos()).is(GrayMatter.PUMP.get())?source&&pumpSource(core,e)!=null:liquid(core,e)!=null||core.machineLevel().getBlockEntity(e.pos()) instanceof MachineEntity m&&m.bulkEndpoint();
        };
    }
    static boolean endpoints(MachineEntity core,CoreLogistics.Line line){
        var type=ConduitType.of(line.filter);if(line.inputs.isEmpty()||line.outputs.isEmpty())return false;
        for(var p:line.inputs)if(!endpoint(core,p,type,true))return false;
        for(var p:line.outputs)if(!endpoint(core,p,type,false))return false;
        return true;
    }
    static void transfer(MachineEntity core,CoreLogistics.Line line){
        if(!TubeNetwork.ensure(core,line))return;
        ConduitType kind=ConduitType.of(line.filter);
        if(kind==ConduitType.DATA){line.status="Data link online";return;}
        if(kind==ConduitType.POWER){transferPower(core,line);return;}
        if(kind==ConduitType.LIQUID&&!line.pumpBuffer.isEmpty()){
            for(int i=0;i<line.outputs.size();i++){
                var to=liquid(core,line.outputs.get(Math.floorMod(line.pumpOutputCursor++,line.outputs.size())));
                if(sendBuffered(core,line,to))return;
            }
            line.status="Pump buffer waiting for destination";return;
        }
        // One throughput budget for the entire program, round-robin across all source/destination pairs.
        int pairs=line.pairs();
        for(int i=0;i<Math.min(pairs,128);i++){line.choosePair(Math.floorMod(line.pairCursor++,pairs));if(transferPair(core,line,kind)){core.setChanged();return;}}
    }
    private static void transferPower(MachineEntity core,CoreLogistics.Line line){
        var ports=new ArrayList<IEnergyStorage>();
        for(var p:line.inputs){var h=energy(core,p);if(h!=null)ports.add(h);}
        for(var p:line.outputs){var h=energy(core,p);if(h!=null)ports.add(h);}
        long sent=distributePower(ports,line.pairCursor++);
        line.status=sent>0?"Power: "+(sent/PERIOD)+" FE/t":"Power cable idle";
        if(sent>0)core.setChanged();
    }
    private record PowerPort(IEnergyStorage handler,int capacity){}
    private record PowerShare(IEnergyStorage handler,int amount){}
    // Max-min fair allocation: small requests are satisfied first, then the
    // remaining budget is spread evenly. Rotation shares rounding remainders.
    private static List<PowerShare> allocatePower(List<PowerPort> ports,long total,int rotation){
        if(total<=0||ports.isEmpty())return List.of();
        var sorted=new ArrayList<>(ports);
        Collections.rotate(sorted,Math.floorMod(rotation,sorted.size()));
        sorted.sort(Comparator.comparingInt(PowerPort::capacity));
        var result=new ArrayList<PowerShare>();
        for(int i=0;i<sorted.size()&&total>0;i++){
            var port=sorted.get(i);int left=sorted.size()-i;
            int amount=(int)Math.min(port.capacity(),(total+left-1)/left);
            if(amount>0){result.add(new PowerShare(port.handler(),amount));total-=amount;}
        }
        return result;
    }
    /** Every endpoint contributes its own simulated supply/demand. No cable-level FE
     * quota, pair probing limit, or dependence on which endpoint was selected first. */
    static long distributePower(List<IEnergyStorage> ports,int rotation){
        var sources=new ArrayList<PowerPort>();var sinks=new ArrayList<PowerPort>();
        Set<IEnergyStorage> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        for(var h:ports){
            if(h==null||!seen.add(h))continue;
            int offer=h.canExtract()?h.extractEnergy(Integer.MAX_VALUE,true):0;
            int request=h.canReceive()?h.receiveEnergy(Integer.MAX_VALUE,true):0;
            if(offer>0)sources.add(new PowerPort(h,offer));
            if(request>0)sinks.add(new PowerPort(h,request));
        }
        // Preserve storage semantics: producers charge storage, otherwise storage
        // powers consumers. A battery never continually shuffles FE to a peer.
        boolean producer=sources.stream().anyMatch(p->!p.handler().canReceive());
        if(producer)sources.removeIf(p->p.handler().canReceive());
        else sinks.removeIf(p->p.handler().canExtract());
        long supply=sources.stream().mapToLong(PowerPort::capacity).sum();
        long demand=sinks.stream().mapToLong(PowerPort::capacity).sum();
        long budget=Math.min(supply,demand);
        var from=allocatePower(sources,budget,rotation);var to=allocatePower(sinks,budget,rotation);
        // Walk the two allocation lists rather than scanning all source/sink
        // combinations. Every source and consumer gets a turn in the same cycle.
        int a=0,b=0,available=from.isEmpty()?0:from.getFirst().amount(),wanted=to.isEmpty()?0:to.getFirst().amount();
        long sent=0;
        while(a<from.size()&&b<to.size()){
            var source=from.get(a).handler();var sink=to.get(b).handler();
            int limit=Math.min(available,wanted);
            int offer=Math.max(0,source.extractEnergy(limit,true));
            int request=Math.max(0,sink.receiveEnergy(Math.min(limit,offer),true));
            if(offer<=0)available=0;
            else if(request<=0)wanted=0;
            else{
                int pulled=source.extractEnergy(Math.min(limit,Math.min(offer,request)),false);
                int accepted=sink.receiveEnergy(pulled,false);
                if(accepted<pulled)source.receiveEnergy(pulled-accepted,false);
                sent+=accepted;available-=pulled;wanted-=accepted;
                if(pulled<=0)available=0;
                if(accepted<pulled)wanted=0;
            }
            if(available<=0&&++a<from.size())available=from.get(a).amount();
            if(wanted<=0&&++b<to.size())wanted=to.get(b).amount();
        }
        return sent;
    }
    private static boolean sendBuffered(MachineEntity core,CoreLogistics.Line line,IFluidHandler to){
        if(to==null||line.pumpBuffer.isEmpty())return false;
        var sample=line.pumpBuffer.drain(FLUID_RATE*PERIOD,FluidAction.SIMULATE);
        int sent=to.fill(sample,FluidAction.EXECUTE);
        if(sent<=0)return false;
        line.pumpBuffer.drain(sent,FluidAction.EXECUTE);
        line.status="Pump: "+(sent/PERIOD)+" mB/t";core.setChanged();return true;
    }
    /** On dismantling, salvage liquid into existing destinations/ports; do not mint a free tank. */
    static void recoverPumpBuffer(MachineEntity core,CoreLogistics.Line line){
        if(line.pumpBuffer.isEmpty()||!(core.machineLevel() instanceof ServerLevel))return;
        for(var output:line.outputs){
            var h=liquid(core,output);
            if(h!=null&&!line.pumpBuffer.isEmpty())line.pumpBuffer.drain(h.fill(line.pumpBuffer.getFluid().copy(),FluidAction.EXECUTE),FluidAction.EXECUTE);
        }
        for(var port:CoreLogistics.ports(core,false)){
            if(line.pumpBuffer.isEmpty())break;
            var h=port.fluidCapability();if(h!=null)line.pumpBuffer.drain(h.fill(line.pumpBuffer.getFluid().copy(),FluidAction.EXECUTE),FluidAction.EXECUTE);
        }
        // Tiny unaccepted remainder is vented when its pipe is deliberately dismantled.
        line.pumpBuffer.drain(1000,FluidAction.EXECUTE);core.setChanged();
    }
    private static boolean transferPair(MachineEntity core,CoreLogistics.Line line,ConduitType type){
        switch(type){
            case LIQUID->{
                // First transfer exact Gray Matter bulk units over the same physical pipes.
                var world=core.machineLevel();
                if(world.hasChunkAt(line.from.pos())&&world.hasChunkAt(line.to.pos())&&world.getBlockEntity(line.from.pos()) instanceof MachineEntity fromMachine&&world.getBlockEntity(line.to.pos()) instanceof MachineEntity toMachine&&fromMachine.bulkEndpoint()&&toMachine.bulkEndpoint()){
                    String id=fromMachine.bulkResource();
                    if(!id.isEmpty()){
                        int sent=fromMachine.moveBulkTo(toMachine,FLUID_RATE*PERIOD);
                        line.status=sent>0?(id.equals(MachineEntity.NANITE_RESOURCE)?"Nanites: ":"Material: ")+sent+" units / cycle":"Bulk destination full or incompatible";
                        return sent>0;
                    }
                }
                var to=liquid(core,line.to);
                var pumpSource=pumpSource(core,line.from);
                if(pumpSource!=null){
                    var sample=sourceFluid(core,pumpSource);
                    if(sample.isEmpty()){line.status="Pump waiting for liquid source";return false;}
                    if(to==null||to.fill(sample.copyWithAmount(FLUID_RATE*PERIOD),FluidAction.SIMULATE)<=0){line.status="Liquid destination full or incompatible";return false;}
                    if(!core.machineLevel().setBlock(pumpSource,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL))return false;
                    line.pumpBuffer.fill(sample,FluidAction.EXECUTE);core.setChanged();
                    line.pumpOutputCursor=line.outputs.indexOf(line.to)+1;
                    sendBuffered(core,line,to);return true;
                }
                var from=liquid(core,line.from);
                if(from==null||to==null||from==to){line.status="Fluid endpoint unavailable";return false;}
                FluidStack sample=from.drain(FLUID_RATE*PERIOD,FluidAction.SIMULATE);
                if(sample.isEmpty()){line.status="Liquid pipe idle";return false;}
                int n=to.fill(sample,FluidAction.SIMULATE);
                if(n<=0){line.status="Liquid destination full";return false;}
                FluidStack drained=from.drain(sample.copyWithAmount(n),FluidAction.EXECUTE);
                int sent=to.fill(drained,FluidAction.EXECUTE);
                if(sent<drained.getAmount())from.fill(drained.copyWithAmount(drained.getAmount()-sent),FluidAction.EXECUTE);
                line.status="Liquid: "+(sent/PERIOD)+" mB/t";return sent>0;
            }
            default->{return false;}
        }
    }
}
