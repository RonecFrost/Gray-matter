package com.ronecfrost.graymatter;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;

/** The pump blueprint is a paid nanomaterial block; no intermediate cube is needed. */
final class PumpPlacement {
    private PumpPlacement(){}
    static boolean mayModify(ServerPlayer player,InteractionHand hand,BlockPos pos,Direction face){
        var level=player.serverLevel();
        return player.isAlive()&&!player.isSpectator()&&player.getAbilities().mayBuild&&
            level.hasChunkAt(pos)&&!level.isOutsideBuildHeight(pos)&&level.getWorldBorder().isWithinBounds(pos)&&
            level.mayInteract(player,pos)&&player.mayUseItemAt(pos,face,player.getItemInHand(hand))&&
            player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))<=25*25;
    }
    static boolean researched(ServerPlayer p,MachineEntity core,ItemStack tablet){
        return ControllerItem.ready(tablet)&&(core!=null&&core.creativeCore()||
            ControllerItem.allows(p,tablet,ResearchProject.BUILD)&&ControllerItem.allows(p,tablet,ResearchProject.FLUID_PUMP));
    }
    record Result(boolean success,String status){}
    static Result form(ServerPlayer player,InteractionHand hand,MachineEntity core,BlockPos pos,Direction intake,boolean revert){
        if(!researched(player,core,player.getItemInHand(hand)))return new Result(false,"Research Nano construction and Fluid pump first");
        if(!mayModify(player,hand,pos,intake))return new Result(false,"Choose an accessible location in range");
        var level=player.serverLevel();var old=level.getBlockState(pos);
        boolean existing=old.is(GrayMatter.PUMP.get()),cube=old.is(GrayMatter.MATERIAL.get());
        if(revert&&!existing)return new Result(false,"Select a formed pump to revert");
        if(!existing&&!cube&&!ConstructionSpace.open(old))return new Result(false,"Machine placement blocked");
        if(existing&&!revert&&old.getValue(NanoPumpBlock.INTAKE)==intake)return new Result(true,"Pump already oriented");
        boolean fresh=!existing&&!cube;
        if(fresh){
            if(Supplies.total(player)<1)return new Result(false,"Need 1 nanite in a portable tank");
            if(!AssemblyJobs.placeMachine(level,pos,player,hand,GrayMatter.PUMP.get().defaultBlockState().setValue(NanoPumpBlock.INTAKE,intake),intake))
                return new Result(false,"Cannot place pump here");
        }else{
            // Existing paid/unpaid material retains its provenance on conversion.
            var next=revert?GrayMatter.MATERIAL.get().defaultBlockState().setValue(NaniteBlock.PAID,old.getValue(NaniteBlock.PAID)):NanoPumpBlock.form(old,intake);
            var snap=BlockSnapshot.create(level.dimension(),level,pos,Block.UPDATE_ALL);
            if(!level.setBlock(pos,next,Block.UPDATE_ALL))return new Result(false,"Pump conversion failed");
            if(EventHooks.onBlockPlace(player,snap,intake)){snap.restore();return new Result(false,"Pump conversion denied");}
        }
        level.sendParticles(GrayMatter.SWARM.get(),pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,35,.3,.3,.3,.025);
        return new Result(true,revert?"Pump restored to nanomaterial":(fresh?"Pump constructed":"Pump formed")+" | Intake: "+intake.getName());
    }
    /** A water selection resolves to the real adjacent pump, not a virtual legacy intake. */
    static CoreLogistics.Endpoint waterEndpoint(BlockPos water,Direction clickedFace){
        return new CoreLogistics.Endpoint(water.relative(clickedFace),clickedFace);
    }
    record WaterResult(RouteDraft draft,String status){}
    static WaterResult selectWater(ServerPlayer player,InteractionHand hand,MachineEntity core,RouteDraft draft,BlockPos water,Direction face){
        var tablet=player.getItemInHand(hand);var level=player.serverLevel();
        if(core==null||!core.logistics.canEdit(player.getUUID())||ConduitType.of(draft.filter())!=ConduitType.LIQUID||draft.request())
            return new WaterResult(draft,"Select water in an editable liquid route");
        if(!researched(player,core,tablet)||!(core.creativeCore()||ControllerItem.allows(player,tablet,ResearchProject.LIQUID_PIPES)))
            return new WaterResult(draft,"Research Fluid pump and Liquid pipes first");
        var endpoint=waterEndpoint(water,face);var pos=endpoint.pos();var outlet=endpoint.face();var intake=outlet.getOpposite();
        if(!CoreLogistics.range(core,water)||!CoreLogistics.range(core,pos)||!CoreLogistics.range(core,endpoint.approach())||
            !mayModify(player,hand,water,face)||!mayModify(player,hand,pos,intake)||
            !level.hasChunkAt(endpoint.approach()))
            return new WaterResult(draft,"Water and pump must be accessible within core range");
        if(!level.getBlockState(water).is(Blocks.WATER)||UtilityTransport.sourceFluid(core,water).isEmpty())
            return new WaterResult(draft,"Choose a water source block");
        if(draft.contains(true,pos,outlet))return new WaterResult(draft.remove(true,pos,outlet),"Input removed | pump retained");
        if(draft.inputs().size()>=RouteDraft.MAX_PORTS||draft.contains(false,pos,outlet))
            return new WaterResult(draft,"Input limit or conflicting output");
        var old=level.getBlockState(pos);
        if(old.is(GrayMatter.PUMP.get())&&old.getValue(NanoPumpBlock.INTAKE)!=intake)
            return new WaterResult(draft,"Existing pump faces another direction");
        if(!level.getBlockState(endpoint.approach()).isAir()&&!ConstructionSpace.open(level.getBlockState(endpoint.approach()))&&!(level.getBlockEntity(endpoint.approach()) instanceof TubeSegmentEntity))
            return new WaterResult(draft,"Pump outlet is obstructed");
        var result=form(player,hand,core,pos,intake,false);
        if(!result.success())return new WaterResult(draft,result.status());
        return new WaterResult(draft.toggle(true,pos,outlet),(old.is(GrayMatter.PUMP.get())?"Existing pump selected":"Pump installed")+" | Inputs: "+(draft.inputs().size()+1));
    }
}
