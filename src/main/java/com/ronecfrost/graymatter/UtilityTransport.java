package com.ronecfrost.graymatter;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraft.core.BlockPos;

/** Directed point-to-point utility links. No transport entities or item escrow. */
final class UtilityTransport {
    static final int PERIOD=5,POWER_RATE=80,FLUID_RATE=100;
    private static IEnergyStorage energy(MachineEntity core,CoreLogistics.Endpoint e){return core.machineLevel().getCapability(Capabilities.EnergyStorage.BLOCK,e.pos(),e.face());}
    private static IFluidHandler liquid(MachineEntity core,CoreLogistics.Endpoint e){return core.machineLevel().getCapability(Capabilities.FluidHandler.BLOCK,e.pos(),e.face());}
    static boolean endpoint(MachineEntity core,CoreLogistics.Endpoint e,ConduitType kind,boolean source){
        if(!CoreLogistics.range(core,e.pos())||!core.machineLevel().hasChunkAt(e.pos()))return false;
        return switch(kind){
            case ITEMS->CoreLogistics.handler(core,e)!=null;
            case POWER->{var h=energy(core,e);yield h!=null&&(source?h.canExtract():h.canReceive());}
            case DATA->{var be=core.machineLevel().getBlockEntity(e.pos());yield be instanceof MachineEntity m&&(m.isCore()||m.kind()==Industry.Kind.RACK||m.kind()==Industry.Kind.RESEARCH);}
            case LIQUID->liquid(core,e)!=null;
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
        // One throughput budget for the entire program, round-robin across all source/destination pairs.
        int pairs=line.pairs();
        for(int i=0;i<pairs;i++){line.choosePair(Math.floorMod(line.pairCursor++,pairs));if(transferPair(core,line,kind)){core.setChanged();return;}}
    }
    private static boolean transferPair(MachineEntity core,CoreLogistics.Line line,ConduitType type){
        switch(type){
            case POWER->{
                var from=energy(core,line.from);var to=energy(core,line.to);
                if(from==null||to==null||from==to){line.status="Power endpoint unavailable";return false;}
                int n=to.receiveEnergy(from.extractEnergy(POWER_RATE*PERIOD,true),true);
                if(n<=0){line.status="Power cable idle";return false;}
                int pulled=from.extractEnergy(n,false),sent=to.receiveEnergy(pulled,false);
                if(sent<pulled)from.receiveEnergy(pulled-sent,false);
                line.status="Power: "+(sent/PERIOD)+" FE/t";return sent>0;
            }
            case LIQUID->{
                var from=liquid(core,line.from);var to=liquid(core,line.to);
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
