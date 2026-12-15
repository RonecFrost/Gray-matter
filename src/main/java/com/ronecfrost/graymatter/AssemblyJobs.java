package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

public final class AssemblyJobs {
    public static final int RANGE=32;
    private static final int DURATION=20, ACTIVE_PER_PLAYER=8, MAX_BATCHES=16;
    private static final Map<UUID,Batch> BATCHES=new LinkedHashMap<>();
    private static final class Task {
        final BlockPos pos; int age;
        Task(BlockPos pos){this.pos=pos;}
    }
    private static final class Batch {
        final ServerLevel level; final InteractionHand hand; final boolean remove;
        final ArrayDeque<BlockPos> pending; final List<Task> active=new ArrayList<>();
        int done, skipped;
        Batch(ServerPlayer p,InteractionHand hand,boolean remove,List<BlockPos> blocks){
            level=p.serverLevel();this.hand=hand;this.remove=remove;pending=new ArrayDeque<>(blocks);
        }
    }
    private static void message(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    private static boolean allowed(ServerPlayer p,BlockPos pos){
        ServerLevel l=p.serverLevel();
        return !p.isSpectator()&&p.isAlive()&&l.hasChunkAt(pos)&&!l.isOutsideBuildHeight(pos)&&
            l.getWorldBorder().isWithinBounds(pos)&&l.mayInteract(p,pos)&&p.getAbilities().mayBuild&&
            p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))<=RANGE*RANGE;
    }
    private static boolean empty(ServerLevel l,BlockPos pos){
        return l.getBlockState(pos).isAir()&&l.getEntities(null,new AABB(pos)).isEmpty();
    }
    private static boolean canPlace(ServerPlayer p,BlockPos pos,InteractionHand h){
        return allowed(p,pos)&&p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(h))&&empty(p.serverLevel(),pos);
    }
    public static void area(ServerPlayer p,BuildShape shape,BlockPos a,BlockPos b,InteractionHand hand){
        if(!allowed(p,a)||!allowed(p,b)||!BuildShape.validBounds(a,b)){
            message(p,"Area outside construction range");return;
        }
        if(BATCHES.containsKey(p.getUUID())||BATCHES.size()>=MAX_BATCHES){message(p,"Nanite operation already running");return;}
        List<BlockPos> blocks=shape.blocks(a,b);
        if(blocks.isEmpty()||blocks.size()>BuildShape.MAX_BLOCKS){message(p,"Selection too large (4,096 blocks maximum)");return;}
        boolean remove=shape.removing();
        List<BlockPos> eligible=new ArrayList<>();
        for(BlockPos pos:blocks){
            if(!allowed(p,pos))continue;
            if(remove?p.serverLevel().getBlockState(pos).is(GrayMatter.MATERIAL.get()):canPlace(p,pos,hand))
                eligible.add(pos);
        }
        if(eligible.isEmpty()){message(p,remove?"No nanomaterial in selection":"No empty build positions");return;}
        if(!remove&&Supplies.total(p)<eligible.size()){message(p,"Not enough nanites: "+eligible.size()+" required");return;}
        if(remove&&Supplies.find(p,true).isEmpty()&&Supplies.find(p,false).isEmpty()){message(p,"No compatible reservoir");return;}
        BATCHES.put(p.getUUID(),new Batch(p,hand,remove,eligible));
        message(p,(remove?"Reclaiming ":"Assembling ")+eligible.size()+" blocks");
    }
    public static void tick(ServerTickEvent.Post event){
        Iterator<Map.Entry<UUID,Batch>> it=BATCHES.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();Batch b=entry.getValue();
            ServerPlayer p=event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(p==null||p.serverLevel()!=b.level||!p.isAlive()||p.isSpectator()){
                it.remove();continue;
            }
            // Switching tools cancels outstanding work safely; completed blocks remain.
            if(!(p.getItemInHand(b.hand).getItem() instanceof ControllerItem)){
                message(p,"Nanite operation cancelled");it.remove();continue;
            }
            if(b.remove){
                for(int n=0;n<2&&!b.pending.isEmpty();n++){
                    if(reclaim(p,b.pending.remove(),b.hand))b.done++;else b.skipped++;
                }
            }else{
                // Bound both job count and work when obstructed.
                for(int n=0;n<16&&b.active.size()<ACTIVE_PER_PLAYER&&!b.pending.isEmpty();n++){
                    BlockPos pos=b.pending.remove();
                    if(canPlace(p,pos,b.hand))b.active.add(new Task(pos));else b.skipped++;
                }
                Iterator<Task> tasks=b.active.iterator();
                while(tasks.hasNext()){
                    Task t=tasks.next();
                    if(!canPlace(p,t.pos,b.hand)){tasks.remove();b.skipped++;continue;}
                    if(t.age<=10&&t.age%2==0)emitWave(b.level,t.pos,t.age,p,b.hand);
                    if(++t.age>=DURATION){
                        if(finish(b.level,t.pos,p,b.hand))b.done++;else b.skipped++;
                        tasks.remove();
                    }
                }
            }
            if(b.pending.isEmpty()&&b.active.isEmpty()){
                message(p,(b.remove?"Reclaimed ":"Built ")+b.done+" blocks"+(b.skipped>0?" ("+b.skipped+" skipped)":""));it.remove();
            }
        }
    }
    private static boolean finish(ServerLevel l,BlockPos pos,ServerPlayer p,InteractionHand hand){
        ItemStack supply=Supplies.find(p,false);
        if(supply.isEmpty()||!canPlace(p,pos,hand))return false;
        boolean paid=ReservoirItem.amount(supply)!=Long.MAX_VALUE;
        BlockSnapshot snapshot=BlockSnapshot.create(l.dimension(),l,pos,Block.UPDATE_ALL);
        BlockState state=GrayMatter.MATERIAL.get().defaultBlockState().setValue(NaniteBlock.PAID,paid);
        if(!l.setBlock(pos,state,Block.UPDATE_ALL))return false;
        if(EventHooks.onBlockPlace(p,snapshot,Direction.UP)){
            l.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);return false;
        }
        if(paid)ReservoirItem.set(supply,ReservoirItem.amount(supply)-1);
        p.getInventory().setChanged();return true;
    }
    private static Vec3 handPosition(ServerPlayer p,InteractionHand hand){
        Vec3 look=p.getLookAngle();
        double sign=(hand==InteractionHand.MAIN_HAND)==(p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT)?1:-1;
        Vec3 right=new Vec3(-look.z,0,look.x).normalize().scale(sign*.28);
        return p.getEyePosition().add(look.scale(.5)).add(right).add(0,-.28,0);
    }
    private static Vec3 lattice(BlockPos pos,int n){
        return new Vec3(pos.getX()+.12+(n%4)*.25,pos.getY()+.12+((n/4)%4)*.25,pos.getZ()+.12+(n/16)*.25);
    }
    private static void emitWave(ServerLevel level,BlockPos pos,int age,ServerPlayer p,InteractionHand hand){
        Vec3 from=handPosition(p,hand);
        for(int i=0;i<12;i++)send(level,from,lattice(pos,(age/2*12+i)%64));
    }
    private static void send(ServerLevel l,Vec3 from,Vec3 to){
        Vec3 v=to.subtract(from).scale(1./8.);
        l.sendParticles(GrayMatter.SWARM.get(),from.x,from.y,from.z,0,v.x,v.y,v.z,1.);
    }
    private static boolean reclaim(ServerPlayer p,BlockPos pos,InteractionHand hand){
        if(!allowed(p,pos)||!p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(hand)))return false;
        ServerLevel l=p.serverLevel();BlockState state=l.getBlockState(pos);
        if(!state.is(GrayMatter.MATERIAL.get()))return false;
        boolean paid=state.getValue(NaniteBlock.PAID);
        ItemStack supply=paid?Supplies.find(p,true):Supplies.find(p,false);
        if(supply.isEmpty())return false;
        if(!p.gameMode.destroyBlock(pos))return false;
        if(paid&&ReservoirItem.amount(supply)!=Long.MAX_VALUE)ReservoirItem.set(supply,ReservoirItem.amount(supply)+1);
        p.getInventory().setChanged();Vec3 to=handPosition(p,hand);
        for(int n=0;n<64;n++)send(l,lattice(pos,n),to);
        return true;
    }
    public static void stop(ServerStoppedEvent e){BATCHES.clear();}
}
