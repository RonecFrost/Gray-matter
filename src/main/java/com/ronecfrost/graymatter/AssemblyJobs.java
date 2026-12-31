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
    private static final int MAX_BATCHES=16, GLOBAL_ACTIVE=128;
    private static int particleBudget;
    private record Location(ServerLevel level,BlockPos pos){}
    record Placement(Location location,BlockState state,long id){}
    private static long nextId;
    private static final Map<Location,Long> LIVE=new HashMap<>();
    private static final Map<UUID,ArrayDeque<List<Placement>>> HISTORY=new HashMap<>();
    private static final Map<UUID,Batch> BATCHES=new LinkedHashMap<>();
    private static final class Task {
        final BlockPos pos; final BlockState blueprintState; int age;
        Task(BlockPos pos){this(pos,null);}
        Task(BlockPos pos,BlockState state){this.pos=pos;blueprintState=state;}
    }
    private static final class Batch {
        final ServerLevel level; final InteractionHand hand; final boolean remove;
        final ArrayDeque<BlockPos> pending; final List<Task> active=new ArrayList<>();
        int done, skipped, cleared,clearSkipped;
        final int parallel,duration;
        final List<Placement> placed=new ArrayList<>();
        Map<BlockPos,Placement> undo;
        boolean mining,mimicking,autoGather,destructive;
        BlueprintWork blueprint;
        ClearanceWork clearance;
        int nextReport;long requiredPrograms;
        net.minecraft.resources.ResourceLocation inventoryItem;
        Direction placementFace=Direction.UP;
        int mimicAction;
        String property="";
        BlockState appearance;
        Batch(ServerPlayer p,InteractionHand hand,boolean remove,List<BlockPos> blocks,int speed){
            level=p.serverLevel();this.hand=hand;this.remove=remove;pending=new ArrayDeque<>(blocks);
            parallel=8+(48*speed/100);duration=32-(17*speed/100);
        }
    }
    /** Sparse world-space work queues per chunk. Unloaded chunks wait instead of discarding their blocks. */
    private record Cell(BlockPos pos,BlockState state){}
    private static final class BlueprintWork{
        final Map<Long,ArrayDeque<Cell>> chunks=new HashMap<>();
        final ArrayDeque<Long> order=new ArrayDeque<>();
        final int total;int remaining;
        BlueprintWork(BlockPos origin,BlueprintData.Plan plan){
            Map<Long,List<Cell>> groups=new LinkedHashMap<>();
            for(var entry:plan.blocks().entrySet()){
                BlockPos pos=origin.offset(entry.getKey());
                groups.computeIfAbsent(key(pos),ignored->new ArrayList<>()).add(new Cell(pos,entry.getValue()));
            }
            for(var entry:groups.entrySet()){
                entry.getValue().sort(Comparator.comparingInt(c->c.pos.getY()));
                chunks.put(entry.getKey(),new ArrayDeque<>(entry.getValue()));order.addLast(entry.getKey());
            }
            total=remaining=plan.blocks().size();
        }
        private static long key(BlockPos pos){return ((long)(pos.getX()>>4)<<32)|((pos.getZ()>>4)&0xffffffffL);}
        Cell take(ServerLevel level){
            int attempts=Math.min(64,order.size());
            while(attempts-->0){
                long key=order.removeFirst();var queue=chunks.get(key);
                if(!level.hasChunkAt(queue.getFirst().pos)){order.addLast(key);continue;}
                Cell c=queue.removeFirst();remaining--;
                if(queue.isEmpty())chunks.remove(key);else order.addLast(key);
                return c;
            }
            return null;
        }
        void retry(Task task){
            long key=key(task.pos);var queue=chunks.get(key);
            if(queue==null){queue=new ArrayDeque<>();chunks.put(key,queue);order.addLast(key);}
            queue.addFirst(new Cell(task.pos,task.blueprintState));remaining++;
        }
    }
    /** Streaming scan of air/void space in a schematic. Only one cursor per chunk column;
        no allocation of millions of air positions. Scan top-down to reduce falling debris. */
    private static final class ClearanceWork{
        private static final class Slice{
            final int minX,maxX,minZ,maxZ,minY;int x,z,y;
            Slice(int minX,int maxX,int minZ,int maxZ,int minY,int maxY){
                this.minX=minX;this.maxX=maxX;this.minZ=minZ;this.maxZ=maxZ;this.minY=minY;
                x=minX;z=minZ;y=maxY;
            }
            BlockPos peek(){return new BlockPos(x,y,z);}
            boolean advance(){if(++x>maxX){x=minX;if(++z>maxZ){z=minZ;y--;}}return y>=minY;}
        }
        final BlockPos origin;final BlueprintData.Plan plan;final ArrayDeque<Slice> slices=new ArrayDeque<>();
        final int total;int remaining;
        ClearanceWork(BlockPos origin,BlueprintData.Plan plan){
            this.origin=origin;this.plan=plan;BlockPos size=plan.size();
            int x0=origin.getX(),z0=origin.getZ(),y0=origin.getY(),x1=x0+size.getX()-1,z1=z0+size.getZ()-1,y1=y0+size.getY()-1;
            total=remaining=size.getX()*size.getY()*size.getZ();
            for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++)
                slices.addLast(new Slice(Math.max(x0,cx<<4),Math.min(x1,(cx<<4)+15),Math.max(z0,cz<<4),Math.min(z1,(cz<<4)+15),y0,y1));
        }
        BlockPos take(ServerLevel level){
            int attempts=Math.min(64,slices.size());
            while(attempts-->0){
                Slice slice=slices.removeFirst();BlockPos pos=slice.peek();
                if(!level.hasChunkAt(pos)){slices.addLast(slice);continue;}
                if(slice.advance())slices.addLast(slice);remaining--;return pos;
            }
            return null;
        }
        boolean isAirCell(BlockPos pos){
            BlockPos rel=pos.subtract(origin);return !plan.blocks().containsKey(rel)&&!plan.preserve(rel);
        }
    }
    private static void message(ServerPlayer p,String text){p.displayClientMessage(Component.literal(text),true);}
    private static boolean allowed(ServerPlayer p,BlockPos pos){
        ServerLevel l=p.serverLevel();
        return !p.isSpectator()&&p.isAlive()&&l.hasChunkAt(pos)&&!l.isOutsideBuildHeight(pos)&&
            l.getWorldBorder().isWithinBounds(pos)&&l.mayInteract(p,pos)&&p.getAbilities().mayBuild&&
            p.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))<=RANGE*RANGE;
    }
    private static boolean noBlockingEntities(ServerLevel l,BlockPos pos){
        return l.getEntities((net.minecraft.world.entity.Entity)null,new AABB(pos),e->!(e instanceof net.minecraft.world.entity.item.ItemEntity)&&!(e instanceof net.minecraft.world.entity.ExperienceOrb)).isEmpty();
    }
    private static boolean empty(ServerLevel l,BlockPos pos){
        return ConstructionSpace.open(l.getBlockState(pos))&&noBlockingEntities(l,pos);
    }
    private static boolean permitted(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean remote){
        ServerLevel l=p.serverLevel();
        return (remote?!p.isSpectator()&&p.isAlive()&&p.getAbilities().mayBuild&&l.hasChunkAt(pos)&&!l.isOutsideBuildHeight(pos)&&
            l.getWorldBorder().isWithinBounds(pos)&&l.mayInteract(p,pos):allowed(p,pos))&&p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(hand));
    }
    private static boolean mayClear(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean remote){
        if(!permitted(p,pos,hand,remote))return false;
        ServerLevel l=p.serverLevel();BlockState state=l.getBlockState(pos);
        if(state.isAir())return true;
        if(!noBlockingEntities(l,pos))return false;
        if(NaniteBlock.isMaterial(state))return !Supplies.find(p,state.getValue(NaniteBlock.PAID)).isEmpty();
        // Containers, machines, protected/admin blocks, fluids and unbreakable blocks are never excavated.
        return !state.hasBlockEntity()&&state.getFluidState().isEmpty()&&state.getDestroySpeed(l,pos)>=0
            &&!state.is(Blocks.STRUCTURE_VOID)&&!state.is(Blocks.LIGHT)&&!state.is(Blocks.BARRIER)&&!state.is(Blocks.END_PORTAL_FRAME);
    }
    static boolean canBuildAt(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean destructive,boolean remote,BlockState desired){
        if(!permitted(p,pos,hand,remote))return false;
        BlockState state=p.serverLevel().getBlockState(pos);
        if(desired!=null&&state.equals(desired))return false;
        if(desired==null&&state.is(GrayMatter.MATERIAL.get()))return false;
        return ConstructionSpace.open(state)?noBlockingEntities(p.serverLevel(),pos):destructive&&mayClear(p,pos,hand,remote);
    }
    private static boolean clearForBuild(ServerPlayer p,Batch batch,BlockPos pos,boolean remote){
        ServerLevel l=p.serverLevel();BlockState state=l.getBlockState(pos);
        if(ConstructionSpace.open(state))return true;
        if(!batch.destructive||!ControllerItem.canAct(p,batch.hand,1)||Supplies.total(p)<=0||!mayClear(p,pos,batch.hand,remote))return false;
        boolean ok;
        if(NaniteBlock.isMaterial(state))ok=reclaim(p,pos,batch.hand,batch.parallel>16,remote);
        else{
            ItemStack tool=bestTool(state),previous=p.getMainHandItem();
            List<ItemStack> creativeLoot=p.isCreative()&&l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOBLOCKDROPS)
                ?Block.getDrops(state,l,pos,null,p,tool):List.of();
            ok=ItemTransport.mineReturned(p,pos,creativeLoot,()->{
                p.setItemInHand(InteractionHand.MAIN_HAND,tool);
                try{return p.gameMode.destroyBlock(pos);}finally{p.setItemInHand(InteractionHand.MAIN_HAND,previous);}
            });
            if(ok){ControllerItem.spendAction(p,batch.hand);Supplies.consume(p,1);for(int n=0;n<16;n+=4)send(l,lattice(pos,n),handPosition(p,batch.hand),6);}
        }
        if(ok&&ConstructionSpace.open(l.getBlockState(pos))){batch.cleared++;return true;}
        return false;
    }
    private static boolean canPlace(ServerPlayer p,BlockPos pos,InteractionHand h){
        return allowed(p,pos)&&p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(h))&&empty(p.serverLevel(),pos);
    }
    public static void area(ServerPlayer p,BuildShape shape,BlockPos a,BlockPos b,InteractionHand hand,int speed,boolean hollow,boolean autoGather,boolean destructive){
        destructive=destructive&&shape.placement();
        if(!ResearchProject.canUse(ControllerItem.accessiblePrograms(p,p.getItemInHand(hand)),shape,false,hollow)){message(p,"Research and install the required construction programs first");return;}
        if(!allowed(p,a)||!allowed(p,b)||!BuildShape.validBounds(a,b)){
            message(p,"Area outside construction range");return;
        }
        if(BATCHES.containsKey(p.getUUID())||BATCHES.size()>=MAX_BATCHES){if(shape!=BuildShape.MINE_SINGLE)message(p,"Nanite operation already running");return;}
        List<BlockPos> blocks=shape.blocks(a,b,hollow&&shape.hollowable());
        if(blocks.isEmpty()||blocks.size()>BuildShape.MAX_BLOCKS){message(p,"Selection too large (4,096 blocks maximum)");return;}
        boolean remove=shape.removing();
        List<BlockPos> eligible=new ArrayList<>();
        for(BlockPos pos:blocks){
            if(!allowed(p,pos))continue;
            if(shape.mining()?mineable(p,pos):remove?NaniteBlock.isMaterial(p.serverLevel().getBlockState(pos)):canBuildAt(p,pos,hand,destructive,false,null))
                eligible.add(pos);
        }
        if(eligible.isEmpty()){if(shape==BuildShape.MINE_SINGLE)return;message(p,shape.mining()?"No mineable blocks in selection":remove?"No nanomaterial in selection":"No empty build positions");return;}
        if(shape.mining()&&Supplies.total(p)<=0){message(p,"Need available nanites");return;}
        if(!remove&&Supplies.total(p)<eligible.size()){TabletAlert.send(p,"Error: Not enough nanites: "+eligible.size()+" required");return;}
        if(remove&&!shape.mining()){
            long paid=eligible.stream().filter(pos->p.serverLevel().getBlockState(pos).getValue(NaniteBlock.PAID)).count();
            if(Supplies.refundRoom(p)<paid){TabletAlert.send(p,"Error: Need space for "+paid+" recovered nanites");return;}
        }
        Batch batch=new Batch(p,hand,remove,eligible,speed);batch.requiredPrograms=ResearchProject.toolMask(shape,false,hollow)|(destructive?ResearchProject.DESTRUCTIVE.bit():0);batch.mining=shape.mining();batch.autoGather=autoGather;batch.destructive=destructive;BATCHES.put(p.getUUID(),batch);
        message(p,(batch.mining?"Mining ":remove?"Reclaiming ":destructive?"Replacing / assembling ":"Assembling ")+eligible.size()+" blocks");
    }
    public static void tick(ServerTickEvent.Post event){
        BlueprintCommand.tick(event.getServer());
        particleBudget=SwarmRoutes.MAX_ROUTES;SwarmRoutes.begin();
        int globalActive=BATCHES.values().stream().mapToInt(x->x.active.size()).sum();
        Iterator<Map.Entry<UUID,Batch>> it=BATCHES.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();Batch b=entry.getValue();
            ServerPlayer p=event.getServer().getPlayerList().getPlayer(entry.getKey());
            if(p==null||p.serverLevel()!=b.level||!p.isAlive()||p.isSpectator()){
                remember(entry.getKey(),b);globalActive-=b.active.size();it.remove();continue;
            }
            // Switching tools cancels outstanding work safely; completed blocks remain.
            if(!ControllerItem.ready(p.getItemInHand(b.hand))||(ControllerItem.accessiblePrograms(p,p.getItemInHand(b.hand))&b.requiredPrograms)!=b.requiredPrograms){
                message(p,"Nanite operation cancelled | tablet or program unavailable");remember(entry.getKey(),b);globalActive-=b.active.size();it.remove();continue;
            }
            if(b.autoGather&&!ControllerItem.allows(p,p.getItemInHand(b.hand),ResearchProject.GATHER))b.autoGather=false;
            if(b.blueprint!=null){
                boolean ready=ResourceTankItem.available(p)&&Supplies.total(p)>0;
                if(b.clearance!=null&&b.clearance.remaining>0){
                    boolean waiting=false;
                    if(ready){
                        int mined=0;
                        for(int n=0;n<512&&mined<Math.max(2,b.parallel/4)&&b.clearance.remaining>0;n++){
                            BlockPos pos=b.clearance.take(b.level);if(pos==null){waiting=true;break;}
                            if(!b.clearance.isAirCell(pos)||ConstructionSpace.open(b.level.getBlockState(pos)))continue;
                            mined++;
                            if(!clearForBuild(p,b,pos,true))b.clearSkipped++;
                        }
                    }
                    int tick=event.getServer().getTickCount();
                    if(tick>=b.nextReport||b.clearance.remaining==0){
                        b.nextReport=tick+100;
                        message(p,"Excavating blueprint: "+(b.clearance.total-b.clearance.remaining)+"/"+b.clearance.total+" checked | "+b.cleared+" mined"+
                            (b.clearSkipped>0?" | "+b.clearSkipped+" protected/blocked":"")+(!ready?" | Waiting for supplies":waiting?" | Move to load remaining chunks":""));
                    }
                    if(b.clearance.remaining==0)b.clearance=null;
                    continue;
                }
                if(!ready){
                    for(Task task:b.active)b.blueprint.retry(task);
                    globalActive-=b.active.size();b.active.clear();
                }else{
                    for(int n=0;n<128&&globalActive<GLOBAL_ACTIVE&&b.active.size()<b.parallel&&b.blueprint.remaining>0;n++){
                        Cell cell=b.blueprint.take(b.level);if(cell==null)break;
                        if(canBuildAt(p,cell.pos,b.hand,b.destructive,true,cell.state)){b.active.add(new Task(cell.pos,cell.state));globalActive++;}
                        else b.skipped++;
                    }
                    Iterator<Task> tasks=b.active.iterator();
                    while(tasks.hasNext()){
                        Task t=tasks.next();
                        if(!b.level.hasChunkAt(t.pos)){b.blueprint.retry(t);tasks.remove();globalActive--;continue;}
                        if(!canBuildAt(p,t.pos,b.hand,b.destructive,true,t.blueprintState)){b.skipped++;tasks.remove();globalActive--;continue;}
                        if(t.age<=Math.max(0,b.duration-5)&&t.age%Math.max(1,b.duration/5)==0)emitWave(b.level,t.pos,t.age,p,b.hand,b.parallel,b.duration);
                        if(++t.age>=b.duration){
                            if(ControllerItem.canAct(p,b.hand,ConstructionSpace.open(b.level.getBlockState(t.pos))?1:2)&&ResourceTankItem.has(p,t.blueprintState)&&Supplies.total(p)>(ConstructionSpace.open(b.level.getBlockState(t.pos))?0:1)&&clearForBuild(p,b,t.pos,true)&&finishBlueprint(b.level,t.pos,p,b.hand,t.blueprintState))b.done++;else b.skipped++;
                            tasks.remove();globalActive--;
                        }
                    }
                }
                int tick=event.getServer().getTickCount();
                if(tick>=b.nextReport){
                    b.nextReport=tick+100;
                    String status=!ready?" | Waiting for supplies":b.active.isEmpty()&&b.blueprint.remaining>0?" | Move to load remaining chunks":"";
                    message(p,"Blueprint: "+(b.done+b.skipped)+"/"+b.blueprint.total+" processed | "+b.done+" built"+(b.skipped>0?" | "+b.skipped+" skipped":"")+status);
                }
            }else if(b.mining){
                for(int n=0;n<64&&globalActive<GLOBAL_ACTIVE&&b.active.size()<b.parallel&&!b.pending.isEmpty();n++){
                    BlockPos pos=b.pending.remove();if(mineable(p,pos)){b.active.add(new Task(pos));globalActive++;}else b.skipped++;
                }
                Iterator<Task> mining=b.active.iterator();while(mining.hasNext()){
                    Task t=mining.next();if(!mineable(p,t.pos)||Supplies.total(p)<=0){mining.remove();globalActive--;b.skipped++;continue;}
                    if(t.age==0||t.age==4)emitWave(b.level,t.pos,t.age,p,b.hand,b.parallel,b.duration);
                    if(++t.age>=Math.max(6,b.duration)){if(mine(p,t.pos,b.hand,b.autoGather))b.done++;else b.skipped++;mining.remove();globalActive--;}
                }
            }else if(b.remove){
                for(int n=0;n<Math.max(2,b.parallel/4)&&!b.pending.isEmpty();n++){
                    BlockPos pos=b.pending.remove();
                    Placement expected=b.undo==null?null:b.undo.get(pos);
                    if(b.undo!=null&&(expected==null||!Objects.equals(LIVE.get(expected.location),expected.id)||!allowed(p,pos)||!b.level.getBlockState(pos).equals(expected.state))){b.skipped++;forget(expected);continue;}
                    if(b.mining?mine(p,pos,b.hand,b.autoGather):b.mimicking?applyMimic(p,pos,b.hand,b.appearance,b.mimicAction,b.property):reclaim(p,pos,b.hand,b.parallel>16)){b.done++;}else b.skipped++;
                    if(b.undo!=null)forget(expected);
                }
            }else{
                if(b.inventoryItem!=null&&(Supplies.total(p)<=0||InventoryPlacement.count(p,b.inventoryItem)==0)){
                    b.skipped+=b.pending.size()+b.active.size();globalActive-=b.active.size();b.pending.clear();b.active.clear();
                }
                // Bound both job count and work when obstructed.
                for(int n=0;n<128&&globalActive<GLOBAL_ACTIVE&&b.active.size()<b.parallel&&!b.pending.isEmpty();n++){
                    BlockPos pos=b.pending.remove();
                    if(b.inventoryItem!=null?canPlace(p,pos,b.hand):canBuildAt(p,pos,b.hand,b.destructive,false,null)){b.active.add(new Task(pos));globalActive++;}else b.skipped++;
                }
                Iterator<Task> tasks=b.active.iterator();
                while(tasks.hasNext()){
                    Task t=tasks.next();
                    if(!(b.inventoryItem!=null?canPlace(p,t.pos,b.hand):canBuildAt(p,t.pos,b.hand,b.destructive,false,null))){tasks.remove();globalActive--;b.skipped++;continue;}
                    if(t.age<=Math.max(0,b.duration-5)&&t.age%Math.max(1,b.duration/5)==0)emitWave(b.level,t.pos,t.age,p,b.hand,b.parallel,b.duration);
                    if(++t.age>=b.duration){
                        if(b.inventoryItem!=null){if(finishInventory(p,b,t.pos))b.done++;else b.skipped++;}
                        else{Placement placed=ControllerItem.canAct(p,b.hand,ConstructionSpace.open(b.level.getBlockState(t.pos))?1:2)&&Supplies.total(p)>(ConstructionSpace.open(b.level.getBlockState(t.pos))?0:1)&&clearForBuild(p,b,t.pos,false)?finish(b.level,t.pos,p,b.hand):null;if(placed!=null){b.done++;b.placed.add(placed);}else b.skipped++;}
                        tasks.remove();globalActive--;
                    }
                }
            }
            if(b.pending.isEmpty()&&b.active.isEmpty()&&(b.blueprint==null||b.blueprint.remaining==0)){
                message(p,(b.undo!=null?"Undid ":b.mining?"Mined ":b.mimicking?"Reskinned ":b.inventoryItem!=null?"Placed ":b.blueprint!=null?"Fabricated ":b.remove?"Reclaimed ":"Built ")+b.done+" blocks"+(b.skipped>0?" ("+b.skipped+" skipped)":"")+(b.cleared>0?" | "+b.cleared+" cleared":"")+(b.clearSkipped>0?" | "+b.clearSkipped+" excavation cells skipped":""));remember(entry.getKey(),b);it.remove();
            }
        }
        ItemTransport.tick(event.getServer());
        SwarmRoutes.flush();
    }
    public static void inventoryPlacement(ServerPlayer p,net.minecraft.resources.ResourceLocation item,BuildShape shape,BlockPos a,BlockPos b,InteractionHand hand,int speed,boolean hollow,Direction face){
        if(!ResearchProject.canUse(ControllerItem.accessiblePrograms(p,p.getItemInHand(hand)),shape,true,hollow)){message(p,"Research and install the required placement programs first");return;}
        if(!shape.placement()||!BuildShape.validBounds(a,b)||!allowed(p,a)||!allowed(p,b)){message(p,"Selection outside placement range");return;}
        if(BATCHES.containsKey(p.getUUID())||BATCHES.size()>=MAX_BATCHES){message(p,"Nanite operation already running");return;}
        if(!InventoryPlacement.supported(InventoryPlacement.item(item))||Supplies.total(p)<=0){message(p,"Need a placeable block and available nanites");return;}
        int stock=InventoryPlacement.count(p,item);
        if(stock<=0){message(p,"Selected block is no longer in inventory");return;}
        List<BlockPos> positions=shape.blocks(a,b,hollow&&shape.hollowable());
        if(positions.isEmpty()||positions.size()>BuildShape.MAX_BLOCKS){message(p,"Selection too large (4,096 blocks maximum)");return;}
        List<BlockPos> eligible=new ArrayList<>();
        for(BlockPos pos:positions)if(canPlace(p,pos,hand))eligible.add(pos);
        if(eligible.isEmpty()){message(p,"No empty placement positions");return;}
        // Base-up order for gravity blocks and supported structures.
        eligible.sort(Comparator.comparingInt(BlockPos::getY));
        Batch batch=new Batch(p,hand,false,eligible,speed);batch.requiredPrograms=ResearchProject.toolMask(shape,true,hollow);batch.inventoryItem=item;batch.placementFace=face;
        BATCHES.put(p.getUUID(),batch);
        message(p,"Placing "+eligible.size()+" positions | "+stock+" items available");
    }
    private static boolean finishInventory(ServerPlayer p,Batch b,BlockPos pos){
        if(!ControllerItem.canAct(p,b.hand,1)||Supplies.total(p)<=0||!canPlace(p,pos,b.hand))return false;
        ItemStack stack=InventoryPlacement.find(p,b.inventoryItem);
        if(stack.isEmpty()||!p.mayUseItemAt(pos,b.placementFace,stack))return false;
        // The actual inventory stack is passed to the normal item placement pipeline.
        // BlockItem handles orientation, support, collision, multi-block placement and data components.
        Vec3 hit=Vec3.atCenterOf(pos).subtract(Vec3.atLowerCornerOf(b.placementFace.getNormal()).scale(.499));
        var ctx=new net.minecraft.world.item.context.BlockPlaceContext(b.level,p,b.hand,stack,
            new net.minecraft.world.phys.BlockHitResult(hit,b.placementFace,pos,false));
        if(!ctx.getClickedPos().equals(pos)||!ctx.canPlace())return false;
        var result=stack.useOn(ctx);
        p.getInventory().setChanged();
        boolean placed=result.consumesAction()&&!ConstructionSpace.open(b.level.getBlockState(pos));if(placed){ControllerItem.spendAction(p,b.hand);Supplies.consume(p,1);}return placed;
    }
    public static void cancelInventoryPlacement(ServerPlayer p){
        Batch b=BATCHES.get(p.getUUID());if(b!=null&&b.inventoryItem!=null){BATCHES.remove(p.getUUID());message(p,"Placement cancelled; completed blocks retained");}
    }
    public static void cancelBlueprint(ServerPlayer p){Batch b=BATCHES.get(p.getUUID());if(b!=null&&b.blueprint!=null){BATCHES.remove(p.getUUID());message(p,"Blueprint fabrication cancelled; completed blocks retained");}}
    public static void cancelMining(ServerPlayer p){
        Batch b=BATCHES.get(p.getUUID());if(b!=null&&b.mining){BATCHES.remove(p.getUUID());message(p,"Mining cancelled");}
    }
    static boolean canStartBlueprint(ServerPlayer p,BlockPos origin){
        return allowed(p,origin)&&ResourceTankItem.available(p)&&Supplies.total(p)>0&&!BATCHES.containsKey(p.getUUID())&&BATCHES.size()<MAX_BATCHES;
    }
    /** The origin must be close when authorized; each target must still be loaded, empty and permitted.
        Ordinary personal tools retain their 32-block range. No chunks are force-loaded. */
    private static boolean canPlaceBlueprint(ServerPlayer p,BlockPos pos,InteractionHand hand){
        ServerLevel l=p.serverLevel();
        return !p.isSpectator()&&p.isAlive()&&p.getAbilities().mayBuild&&l.hasChunkAt(pos)&&!l.isOutsideBuildHeight(pos)&&
            l.getWorldBorder().isWithinBounds(pos)&&l.mayInteract(p,pos)&&p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(hand))&&
            empty(l,pos);
    }
    public static boolean blueprint(ServerPlayer p,BlockPos origin,BlueprintData.Plan plan,int speed,InteractionHand hand,int mode){
        if(!canStartBlueprint(p,origin)){message(p,"Blueprint requires nearby origin, resource tank, nanites and no active operation");return false;}
        ServerLevel l=p.serverLevel();
        BlockPos size=plan.size(),far=origin.offset(size.getX()-1,size.getY()-1,size.getZ()-1);
        if(l.isOutsideBuildHeight(far)||!l.getWorldBorder().isWithinBounds(far)){message(p,"Blueprint extends outside world/build limits");return false;}
        if(plan.blocks().isEmpty()){message(p,"No printable blocks");return false;}
        long queued=BATCHES.values().stream().filter(b->b.blueprint!=null).mapToLong(b->b.blueprint.total).sum();
        if(queued+plan.blocks().size()>2L*BlueprintData.MAX_BLOCKS){message(p,"Server's large blueprint queue is full; try again later");return false;}
        Batch b=new Batch(p,hand,false,List.of(),speed);
        b.requiredPrograms=ResearchProject.BLUEPRINTS.bit()|(mode>0?ResearchProject.DESTRUCTIVE.bit():0);b.blueprint=new BlueprintWork(origin,plan);b.destructive=mode>0;
        if(mode==2)b.clearance=new ClearanceWork(origin,plan);
        BATCHES.put(p.getUUID(),b);
        message(p,(mode==2?"Excavating footprint, then fabricating ":mode==1?"Replacing conflicts and fabricating ":"Fabricating ")+b.blueprint.total+" blocks; protected blocks stay");return true;
    }
    private static boolean finishBlueprint(ServerLevel l,BlockPos pos,ServerPlayer p,InteractionHand hand,BlockState state){
        if(!ControllerItem.canAct(p,hand,1)||state==null||!ResourceTankItem.has(p,state)||Supplies.total(p)<=0||!canPlaceBlueprint(p,pos,hand)||!BlueprintData.printable(state))return false;
        BlockSnapshot snap=BlockSnapshot.create(l.dimension(),l,pos,Block.UPDATE_ALL);
        if(!l.setBlock(pos,state,Block.UPDATE_ALL))return false;
        if(EventHooks.onBlockPlace(p,snap,Direction.UP)){snap.restore();return false;}
        ControllerItem.spendAction(p,hand);ResourceTankItem.consume(p,state);Supplies.consume(p,1);return true;
    }
    static Placement finish(ServerLevel l,BlockPos pos,ServerPlayer p,InteractionHand hand){
        var state=placePaidMaterial(l,pos,p,hand,GrayMatter.MATERIAL.get().defaultBlockState(),Direction.UP);
        if(state==null)return null;
        Location loc=new Location(l,pos.immutable());long id=++nextId;LIVE.put(loc,id);return new Placement(loc,state,id);
    }
    /** Use exactly the same paid-block accounting as ordinary Build, without an intermediate cube. */
    static boolean placeMachine(ServerLevel l,BlockPos pos,ServerPlayer p,InteractionHand hand,BlockState blueprint,Direction face){
        return NaniteBlock.isMaterial(blueprint)&&placePaidMaterial(l,pos,p,hand,blueprint,face)!=null;
    }
    private static BlockState placePaidMaterial(ServerLevel l,BlockPos pos,ServerPlayer p,InteractionHand hand,BlockState blueprint,Direction face){
        ItemStack supply=Supplies.find(p,false);
        if(!ControllerItem.canAct(p,hand,1)||supply.isEmpty()||!canPlace(p,pos,hand)||!p.mayUseItemAt(pos,face,p.getItemInHand(hand)))return null;
        boolean paid=ReservoirItem.amount(supply)!=Long.MAX_VALUE;
        BlockSnapshot snapshot=BlockSnapshot.create(l.dimension(),l,pos,Block.UPDATE_ALL);
        BlockState state=blueprint.setValue(NaniteBlock.PAID,paid);
        if(!l.setBlock(pos,state,Block.UPDATE_ALL))return null;
        if(EventHooks.onBlockPlace(p,snapshot,face)){
            snapshot.restore();return null;
        }
        ControllerItem.spendAction(p,hand);
        if(paid)ReservoirItem.set(supply,ReservoirItem.amount(supply)-1);
        p.getInventory().setChanged();return state;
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
    private static void emitWave(ServerLevel level,BlockPos pos,int age,ServerPlayer p,InteractionHand hand,int parallel,int duration){
        Vec3 from=handPosition(p,hand);
        int count=parallel>32?5:parallel>16?8:12;
        for(int i=0;i<count;i++)send(level,from,lattice(pos,(age*13+i*7)%64),duration<=10?4:8);
    }
    private static void send(ServerLevel l,Vec3 from,Vec3 to,int travel){
        if(particleBudget<=0)return;
        particleBudget--;SwarmRoutes.add(l,from,to,travel);
    }
    private static boolean reclaim(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean fast){return reclaim(p,pos,hand,fast,false);}
    private static boolean reclaim(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean fast,boolean remote){
        if(!ControllerItem.canAct(p,hand,1)||!permitted(p,pos,hand,remote))return false;
        ServerLevel l=p.serverLevel();BlockState state=l.getBlockState(pos);
        if(!NaniteBlock.isMaterial(state))return false;
        boolean paid=state.getValue(NaniteBlock.PAID);
        ItemStack supply=paid?Supplies.find(p,true):Supplies.find(p,false);
        if(supply.isEmpty()){TabletAlert.send(p,"Error: No nanite recovery space");return false;}
        if(!p.gameMode.destroyBlock(pos))return false;
        ControllerItem.spendAction(p,hand);
        if(paid&&ReservoirItem.amount(supply)!=Long.MAX_VALUE)ReservoirItem.set(supply,ReservoirItem.amount(supply)+1);
        p.getInventory().setChanged();Vec3 to=handPosition(p,hand);
        LIVE.remove(new Location(l,pos));
        for(int n=0;n<64;n+=fast?4:1)send(l,lattice(pos,n),to,fast?4:8);
        return true;
    }
    private static boolean mineable(ServerPlayer p,BlockPos pos){
        if(!allowed(p,pos))return false;
        ServerLevel l=p.serverLevel();BlockState s=l.getBlockState(pos);
        return !s.isAir()&&!NaniteBlock.isMaterial(s)&&!s.hasBlockEntity()&&s.getDestroySpeed(l,pos)>=0;
    }
    private static boolean mine(ServerPlayer p,BlockPos pos,InteractionHand hand,boolean autoGather){
        if(!ControllerItem.canAct(p,hand,1)||!mineable(p,pos)||Supplies.total(p)<=0||!p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(hand)))return false;
        // Use the vanilla server break path and its permission/loot hooks with an ephemeral appropriate tool.
        ItemStack tool=bestTool(p.serverLevel().getBlockState(pos)),previous=p.getMainHandItem();
        boolean ok=ItemTransport.mine(p,pos,autoGather,()->{
            p.setItemInHand(InteractionHand.MAIN_HAND,tool);
            try{return p.gameMode.destroyBlock(pos);}finally{p.setItemInHand(InteractionHand.MAIN_HAND,previous);}
        });
        if(ok){ControllerItem.spendAction(p,hand);Supplies.consume(p,1);}
        if(ok&&!autoGather){Vec3 to=handPosition(p,hand);for(int n=0;n<32;n+=4)send(p.serverLevel(),lattice(pos,n),to,4);}
        return ok;
    }
    private static ItemStack bestTool(BlockState state){
        ItemStack best=new ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        for(var item:List.of(net.minecraft.world.item.Items.DIAMOND_AXE,net.minecraft.world.item.Items.DIAMOND_SHOVEL,net.minecraft.world.item.Items.DIAMOND_HOE,net.minecraft.world.item.Items.SHEARS)){
            ItemStack test=new ItemStack(item);
            if(test.getDestroySpeed(state)>best.getDestroySpeed(state))best=test;
        }
        return best;
    }
    private static net.minecraft.world.level.block.Rotation rotation(int turns){
        return switch(turns){case 1->net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
            case 2->net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
            case 3->net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
            default->net.minecraft.world.level.block.Rotation.NONE;};
    }
    public static void regions(ServerPlayer p,RegionCommand cmd,InteractionHand hand){
        Set<BlockPos> union=new LinkedHashSet<>();
        for(var region:cmd.regions()){
            if(!allowed(p,region.a())||!allowed(p,region.b())||!BuildShape.validBounds(region.a(),region.b())){message(p,"Selection outside range");return;}
            var part=BuildShape.SOLID.blocks(region.a(),region.b());
            if(part.size()>BuildShape.MAX_BLOCKS){message(p,"Area too large");return;}
            union.addAll(part);
            if(union.size()>BuildShape.MAX_BLOCKS){message(p,"Combined selection exceeds 4,096 blocks");return;}
        }
        List<BlockPos> list=new ArrayList<>(union);
        if(cmd.action()<6||cmd.action()==8){mimicPositions(p,list,cmd.material(),cmd.action(),cmd.rotation(),cmd.property(),hand);return;}
        if(BATCHES.containsKey(p.getUUID())||BATCHES.size()>=MAX_BATCHES){message(p,"Nanite operation already running");return;}
        boolean mining=cmd.action()==7;
        List<BlockPos> eligible=new ArrayList<>();
        for(BlockPos pos:list)if(allowed(p,pos)&&(mining?mineable(p,pos):NaniteBlock.isMaterial(p.serverLevel().getBlockState(pos))))eligible.add(pos);
        if(eligible.isEmpty()){message(p,"No eligible blocks in selection");return;}
        if(mining&&Supplies.total(p)<=0){message(p,"Need available nanites");return;}
        Batch batch=new Batch(p,hand,true,eligible,Math.clamp(cmd.speed(),0,100));batch.requiredPrograms=(mining?ResearchProject.MINING:ResearchProject.BUILD).bit();batch.mining=mining;batch.autoGather=cmd.autoGather()&&ControllerItem.allows(p,p.getItemInHand(hand),ResearchProject.GATHER);
        BATCHES.put(p.getUUID(),batch);message(p,(mining?"Mining ":"Reclaiming ")+eligible.size()+" blocks");
    }
    public static void mimic(ServerPlayer p,BlockPos a,BlockPos b,net.minecraft.resources.ResourceLocation material,int action,int turns,InteractionHand hand){
        if(!allowed(p,a)||!allowed(p,b)||!BuildShape.validBounds(a,b)){message(p,"Area unavailable");return;}
        var list=BuildShape.SOLID.blocks(a,b);if(list.isEmpty()||list.size()>BuildShape.MAX_BLOCKS)return;
        mimicPositions(p,list,material,action,turns,"",hand);
    }
    private static void mimicPositions(ServerPlayer p,List<BlockPos> list,net.minecraft.resources.ResourceLocation material,int action,int turns,String property,InteractionHand hand){
        BlockState appearance=null;ServerLevel l=p.serverLevel();
        if(action==0){
            var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(material);
            appearance=block.defaultBlockState();
            if(!MimicBlock.supported(appearance)){message(p,"Unsupported mimic appearance");return;}
            appearance=appearance.rotate(rotation(turns));
            if(!MimicBlock.supported(appearance))return;
        }
        List<BlockPos> eligible=new ArrayList<>();
        for(BlockPos pos:list)if(allowed(p,pos)&&(action==0?NaniteBlock.isMaterial(l.getBlockState(pos)):l.getBlockState(pos).is(GrayMatter.MIMIC.get())))eligible.add(pos);
        if(action==8)eligible.removeIf(pos->!(l.getBlockEntity(pos) instanceof MimicEntity e)||StateBrush.apply(e.appearance(),property).equals(e.appearance()));
        if(action==8&&eligible.isEmpty())return;
        if(eligible.isEmpty()){message(p,action==0?"No nanomaterial in selection":"No mimicked blocks in selection");return;}
        // A brush click is immediate; the independent client-side reveal animation continues afterwards.
        // Do not interfere with another queued operation on the same player.
        if(BATCHES.containsKey(p.getUUID())){message(p,"Nanite operation already running");return;}
        if(list.size()==1){
            if(applyMimic(p,list.getFirst(),hand,appearance,action,property)){
                if((action==4||action==5)&&l.getBlockEntity(list.getFirst()) instanceof MimicEntity e){
                    for(var prop:e.appearance().getProperties())if(prop.getName().equals(property)){
                        message(p,property+" = "+propertyValue(e.appearance(),prop));break;
                    }
                }else message(p,action==1?"Restored nanomaterial":action==8?"State brush applied":action>=2?"Edited appearance":"Mimic applied");
            }
            return;
        }
        if(BATCHES.size()>=MAX_BATCHES){message(p,"Nanite operation already running");return;}
        Batch batch=new Batch(p,hand,true,eligible,65);batch.requiredPrograms=action>=2?ResearchProject.STATE.bit():ResearchProject.toolMask(BuildShape.MIMIC,false,false);batch.mimicking=true;batch.appearance=appearance;batch.mimicAction=action;batch.property=property;BATCHES.put(p.getUUID(),batch);
        message(p,"Updating "+eligible.size()+" nanomaterial appearances");
    }
    private static boolean applyMimic(ServerPlayer p,BlockPos pos,InteractionHand hand,BlockState appearance,int action,String property){
        if(!ControllerItem.canAct(p,hand,1)||!allowed(p,pos)||!p.mayUseItemAt(pos,Direction.UP,p.getItemInHand(hand)))return false;
        ServerLevel l=p.serverLevel();BlockState old=l.getBlockState(pos);
        if(!NaniteBlock.isMaterial(old))return false;
        var entity=l.getBlockEntity(pos);
        if(action>=2){
            if(!(entity instanceof MimicEntity e))return false;
            BlockState rotated=action==8?StateBrush.apply(e.appearance(),property):action>=4?cycleProperty(e.appearance(),property,action==4?1:-1):e.appearance().rotate(rotation(action==2?1:3));
            if(rotated.equals(e.appearance())||!MimicBlock.supported(rotated))return false;
            BlockSnapshot snap=BlockSnapshot.create(l.dimension(),l,pos,Block.UPDATE_ALL);
            if(EventHooks.onBlockPlace(p,snap,Direction.UP))return false;
            e.setAppearance(rotated,false);ControllerItem.spendAction(p,hand);return true;
        }
        if(action==1&&!old.is(GrayMatter.MIMIC.get()))return false;
        if(action==0&&entity instanceof MimicEntity e&&e.appearance().equals(appearance))return false;
        boolean paid=old.getValue(NaniteBlock.PAID);
        BlockSnapshot snap=BlockSnapshot.create(l.dimension(),l,pos,Block.UPDATE_ALL);
        BlockState next=(action==1?GrayMatter.MATERIAL.get():GrayMatter.MIMIC.get()).defaultBlockState().setValue(NaniteBlock.PAID,paid);
        if(!old.equals(next)&&!l.setBlock(pos,next,Block.UPDATE_ALL))return false;
        if(EventHooks.onBlockPlace(p,snap,Direction.UP)){if(!old.equals(next))snap.restore();return false;}
        if(action==0&&l.getBlockEntity(pos) instanceof MimicEntity e)e.setAppearance(appearance);
        ControllerItem.spendAction(p,hand);LIVE.remove(new Location(l,pos));return true;
    }
    private static <T extends Comparable<T>> String propertyValue(BlockState s,net.minecraft.world.level.block.state.properties.Property<T> p){return p.getName(s.getValue(p));}
    private static BlockState cycleProperty(BlockState state,String name,int delta){
        for(var property:state.getProperties())if(property.getName().equals(name))return cycleValue(state,property,delta);
        return state;
    }
    private static <T extends Comparable<T>> BlockState cycleValue(BlockState state,net.minecraft.world.level.block.state.properties.Property<T> property,int delta){
        List<T> values=new ArrayList<>(property.getPossibleValues());
        int i=values.indexOf(state.getValue(property));
        return i<0||values.isEmpty()?state:state.setValue(property,values.get(Math.floorMod(i+delta,values.size())));
    }
    private static void forget(Placement p){if(p!=null)LIVE.remove(p.location,p.id);}
    private static void remember(UUID owner,Batch b){
        if(b.placed.isEmpty())return;
        var h=HISTORY.computeIfAbsent(owner,k->new ArrayDeque<>());
        h.addLast(List.copyOf(b.placed));
        while(h.size()>10)for(Placement p:h.removeFirst())forget(p);
    }
    public static void undo(ServerPlayer p,InteractionHand hand){
        if(!p.isAlive()||p.isSpectator())return;
        Batch current=BATCHES.get(p.getUUID());
        if(current!=null&&current.remove){message(p,"Wait for reclamation to finish");return;}
        if(current!=null){
            BATCHES.remove(p.getUUID());
            if(current.placed.isEmpty()){message(p,"Unfinished construction cancelled");return;}
            remember(p.getUUID(),current);
        }
        var h=HISTORY.get(p.getUUID());
        if(h==null||h.isEmpty()){message(p,"Nothing to undo");return;}
        List<Placement> last=h.peekLast();
        if(last.getFirst().location.level!=p.serverLevel()){message(p,"Return to the original dimension to undo");return;}
        if(last.stream().anyMatch(x->Objects.equals(LIVE.get(x.location),x.id)&&!allowed(p,x.location.pos))){
            message(p,"Move within range of the previous build to undo");return;
        }
        long paid=last.stream().filter(x->Objects.equals(LIVE.get(x.location),x.id)&&x.state.getValue(NaniteBlock.PAID)).count();
        if(paid>0&&Supplies.find(p,true).isEmpty()){message(p,"Need reservoir space to undo");return;}
        h.removeLast();
        Map<BlockPos,Placement> expected=new LinkedHashMap<>();
        for(Placement x:last)expected.put(x.location.pos,x);
        Batch b=new Batch(p,hand,true,new ArrayList<>(expected.keySet()),100);
        b.requiredPrograms=ResearchProject.BUILD.bit();b.undo=expected;BATCHES.put(p.getUUID(),b);message(p,"Undoing previous construction");
    }
    public static void broken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e){
        if(e.getLevel() instanceof ServerLevel l)LIVE.remove(new Location(l,e.getPos()));
    }
    public static void stop(ServerStoppedEvent e){BATCHES.clear();HISTORY.clear();LIVE.clear();BlueprintCommand.stop();}
}


