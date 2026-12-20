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
    static boolean endpoints(MachineEntity core,CoreLogistics.Line line){var type=ConduitType.of(line.filter);return endpoint(core,line.from,type,true)&&endpoint(core,line.to,type,false);}
    static void transfer(MachineEntity core,CoreLogistics.Line line){
        if(!TubeNetwork.ensure(core,line))return;
        switch(ConduitType.of(line.filter)){
            case POWER->{
                var from=energy(core,line.from);var to=energy(core,line.to);
                if(from==null||to==null||from==to){line.status="Power endpoint unavailable";return;}
                int n=to.receiveEnergy(from.extractEnergy(POWER_RATE*PERIOD,true),true);
                if(n<=0){line.status="Power cable idle";return;}
                int pulled=from.extractEnergy(n,false),sent=to.receiveEnergy(pulled,false);
                // Compliant capabilities honor simulation; recover a short insertion when possible.
                if(sent<pulled)from.receiveEnergy(pulled-sent,false);
                line.status="Power: "+(sent/PERIOD)+" FE/t";
            }
            case LIQUID->{
                var from=liquid(core,line.from);var to=liquid(core,line.to);
                if(from==null||to==null||from==to){line.status="Fluid endpoint unavailable";return;}
                FluidStack sample=from.drain(FLUID_RATE*PERIOD,FluidAction.SIMULATE);
                if(sample.isEmpty()){line.status="Liquid pipe idle";return;}
                int n=to.fill(sample,FluidAction.SIMULATE);
                if(n<=0){line.status="Liquid destination full";return;}
                FluidStack drained=from.drain(sample.copyWithAmount(n),FluidAction.EXECUTE);
                int sent=to.fill(drained,FluidAction.EXECUTE);
                if(sent<drained.getAmount())from.fill(drained.copyWithAmount(drained.getAmount()-sent),FluidAction.EXECUTE);
                line.status="Liquid: "+(sent/PERIOD)+" mB/t";
            }
            case DATA->line.status="Data link online";
            default->{}
        }
    }
}
