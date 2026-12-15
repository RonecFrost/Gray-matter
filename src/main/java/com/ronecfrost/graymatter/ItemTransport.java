package com.ronecfrost.graymatter;

import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Real item transport: no copied stacks, no teleporting through terrain, no extra item entities. */
public final class ItemTransport {
    public static final int RANGE=24;
    private static final int PER_PLAYER=24,GLOBAL_ACTIVE=128,MAX_PENDING=512,MAX_GLOBAL_PENDING=2048,MAX_AGE=400;
    private static final String MARK="graymatter_cargo_gravity";
    private record Capture(ServerPlayer player,BlockPos pos,List<ItemEntity> drops){}
    private static final ThreadLocal<Capture> CAPTURE=new ThreadLocal<>();
    private static final Map<UUID,Long> LAST_GATHER=new HashMap<>();
    private static final Map<UUID,ArrayDeque<Task>> QUEUES=new LinkedHashMap<>();
    private static final Map<UUID,Task> CLAIMED=new HashMap<>();
    private static final List<Task> ACTIVE=new ArrayList<>();
    private static final class Task {
        final UUID owner;final ItemEntity item;final ServerLevel level;
        boolean originalGravity;int age,stalled,escape;
        double bestDistance=Double.POSITIVE_INFINITY;
        Task(ServerPlayer p,ItemEntity item){owner=p.getUUID();this.item=item;level=p.serverLevel();}
    }
    private static void msg(ServerPlayer p,String s){p.displayClientMessage(Component.literal(s),true);}
    private static boolean ready(ServerPlayer p){return p!=null&&p.isAlive()&&!p.isSpectator()&&Supplies.hasController(p)&&Supplies.total(p)>0;}
    private static boolean exists(Task t){return !t.item.isRemoved()&&t.item.level()==t.level&&t.level.getEntity(t.item.getUUID())==t.item&&!t.item.getItem().isEmpty();}
    private static boolean owned(ItemEntity item,ServerPlayer p){
        // Respect vanilla pickup ownership (not the thrower UUID).
        CompoundTag tag=item.saveWithoutId(new CompoundTag());
        return !tag.hasUUID("Owner")||tag.getUUID("Owner").equals(p.getUUID());
    }
    private static boolean eligible(ServerPlayer p,ItemEntity item,boolean mined){
        if(item.isRemoved()||item.getItem().isEmpty()||item.level()!=p.serverLevel()||CLAIMED.containsKey(item.getUUID()))return false;
        if(!mined&&item.hasPickUpDelay())return false;
        BlockPos pos=item.blockPosition();
        return p.distanceToSqr(item)<=(mined?AssemblyJobs.RANGE:RANGE)*(mined?AssemblyJobs.RANGE:RANGE)
            &&p.serverLevel().hasChunkAt(pos)&&p.serverLevel().getWorldBorder().isWithinBounds(pos)&&p.serverLevel().mayInteract(p,pos)&&owned(item,p);
    }
    private static boolean enqueue(ServerPlayer p,ItemEntity item,boolean mined){
        if(!ready(p)||!eligible(p,item,mined)||CLAIMED.size()>=MAX_GLOBAL_PENDING+GLOBAL_ACTIVE)return false;
        ArrayDeque<Task> q=QUEUES.computeIfAbsent(p.getUUID(),id->new ArrayDeque<>());
        if(q.size()>=MAX_PENDING)return false;
        Task t=new Task(p,item);q.addLast(t);CLAIMED.put(item.getUUID(),t);return true;
    }
    public static void gather(ServerPlayer p){
        if(!ready(p)){msg(p,"Need a tablet and available nanites");return;}
        long now=p.serverLevel().getGameTime(),last=LAST_GATHER.getOrDefault(p.getUUID(),Long.MIN_VALUE/2);
        if(now>=last&&now-last<10)return;LAST_GATHER.put(p.getUUID(),now);
        List<ItemEntity> items=p.serverLevel().getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(RANGE),
            i->!i.hasPickUpDelay()&&!CLAIMED.containsKey(i.getUUID())&&p.distanceToSqr(i)<=RANGE*RANGE);
        items.sort(Comparator.comparingDouble(p::distanceToSqr));
        int count=0;for(ItemEntity i:items){if(count>=256)break;if(enqueue(p,i,false))count++;}
        msg(p,count==0?"No available loose items within 24 blocks":"Gathering "+count+" item stacks");
    }
    /** Observe the real NeoForge block drops, scoped to precisely one nanite mining operation. */
    public static boolean mine(ServerPlayer p,BlockPos pos,boolean gather,BooleanSupplier operation){
        if(!gather)return operation.getAsBoolean();
        Capture previous=CAPTURE.get(),capture=new Capture(p,pos.immutable(),new ArrayList<>());
        CAPTURE.set(capture);
        boolean ok;
        try{ok=operation.getAsBoolean();}finally{if(previous==null)CAPTURE.remove();else CAPTURE.set(previous);}
        if(ok)for(ItemEntity i:capture.drops)if(p.serverLevel().getEntity(i.getUUID())==i)enqueue(p,i,true);
        return ok;
    }
    public static void drops(BlockDropsEvent event){
        Capture c=CAPTURE.get();if(c!=null&&!event.isCanceled()&&event.getBreaker()==c.player&&event.getPos().equals(c.pos))c.drops.addAll(event.getDrops());
    }
    /** If a save/crash occurred during carriage, loaded items resume ordinary gravity and pickup. */
    public static void joined(EntityJoinLevelEvent e){
        if(e.getLevel() instanceof ServerLevel&&e.getEntity() instanceof ItemEntity item&&item.getPersistentData().contains(MARK)&&!CLAIMED.containsKey(item.getUUID())){
            item.setNoGravity(item.getPersistentData().getBoolean(MARK));item.getPersistentData().remove(MARK);item.setDefaultPickUpDelay();
        }
    }
    private static void release(Task t){
        if(!t.item.isRemoved()){
            t.item.setNoGravity(t.originalGravity);t.item.getPersistentData().remove(MARK);
            t.item.setDefaultPickUpDelay();t.item.setDeltaMovement(Vec3.ZERO);t.item.hasImpulse=true;
        }
        CLAIMED.remove(t.item.getUUID(),t);
    }
    private static void abandon(Task t){CLAIMED.remove(t.item.getUUID(),t);}
    private static void start(Task t,ServerPlayer p){
        ItemEntity item=t.item;t.originalGravity=item.isNoGravity();
        item.getPersistentData().putBoolean(MARK,t.originalGravity);
        item.setNoGravity(true);item.setNeverPickUp();item.setDeltaMovement(Vec3.ZERO);item.hasImpulse=true;
        Vec3 from=p.getEyePosition().add(0,-.35,0),to=item.position().add(0,.15,0);
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4;
            SwarmRoutes.add(t.level,from,to.add(Math.cos(a)*.22,(i%3-1)*.12,Math.sin(a)*.22),8);
        }
        ACTIVE.add(t);
    }
    private static boolean clear(Task t,Vec3 step){
        AABB box=t.item.getBoundingBox().move(step);
        BlockPos a=BlockPos.containing(box.minX,box.minY,box.minZ),b=BlockPos.containing(box.maxX,box.maxY,box.maxZ);
        return t.level.hasChunkAt(a)&&t.level.hasChunkAt(b)&&t.level.getWorldBorder().isWithinBounds(a)&&t.level.getWorldBorder().isWithinBounds(b)
            &&t.level.noCollision(t.item,box);
    }
    private static boolean carry(Task t,ServerPlayer p){
        ItemEntity item=t.item;
        if(!ready(p)||!exists(t)||p.serverLevel()!=t.level||p.distanceToSqr(item)>48*48||++t.age>MAX_AGE)return false;
        item.setNeverPickUp();
        if(t.age<=12){item.setDeltaMovement(Vec3.ZERO);item.hasImpulse=true;return true;}
        Vec3 goal=p.position().add(0,.45,0),delta=goal.subtract(item.position());
        double dist=delta.length();
        if(dist<.8&&t.level.noCollision(item,item.getBoundingBox().move(delta))){
            release(t);item.setNoPickUpDelay();
            // Use vanilla pickup, including NeoForge pickup events and stack/ownership checks.
            item.playerTouch(p);
            if(!item.isRemoved()&&!item.getItem().isEmpty()){
                item.setDefaultPickUpDelay();item.setDeltaMovement(Vec3.ZERO);
                // Remaining stack stays at the player's feet, with ordinary gravity.
            }
            return false;
        }
        if(dist<t.bestDistance-.15){t.bestDistance=dist;t.stalled=0;}else t.stalled++;
        if(t.stalled>90)return false;
        Vec3 direct=delta.normalize().scale(Math.min(.27,dist)),chosen=Vec3.ZERO;
        // Prefer a direct route, then short vertical/lateral detours. Never pass through a solid block.
        Vec3 horizontal=new Vec3(delta.x,0,delta.z).normalize();
        Vec3 side=new Vec3(-horizontal.z,0,horizontal.x).scale(.22);
        if(t.escape>0)t.escape--;
        if(t.escape==0&&clear(t,direct))chosen=direct;
        else{
            Vec3 up=new Vec3(0,.23,0);
            Vec3 forward=horizontal.scale(.18);
            Vec3[] options={up.add(forward),up,side.add(forward),side.scale(-1).add(forward),side,side.scale(-1),new Vec3(0,-.18,0)};
            for(Vec3 step:options)if(step.lengthSqr()>.001&&clear(t,step)){chosen=step;t.escape=5;break;}
        }
        item.setDeltaMovement(chosen);item.hasImpulse=true;
        return true;
    }
    public static void tick(MinecraftServer server){
        Map<UUID,Integer> counts=new HashMap<>();
        for(Iterator<Task> it=ACTIVE.iterator();it.hasNext();){
            Task t=it.next();ServerPlayer p=server.getPlayerList().getPlayer(t.owner);
            if(!carry(t,p)){
                if(CLAIMED.get(t.item.getUUID())==t)release(t);
                it.remove();
            }else counts.merge(t.owner,1,Integer::sum);
        }
        for(var iterator=QUEUES.entrySet().iterator();iterator.hasNext();){
            var entry=iterator.next();ServerPlayer p=server.getPlayerList().getPlayer(entry.getKey());ArrayDeque<Task> q=entry.getValue();
            if(!ready(p)){q.forEach(ItemTransport::abandon);iterator.remove();continue;}
            int n=counts.getOrDefault(entry.getKey(),0),attempts=0;
            while(!q.isEmpty()&&n<PER_PLAYER&&ACTIVE.size()<GLOBAL_ACTIVE&&attempts++<64){
                Task t=q.removeFirst();
                if(!exists(t)||p.serverLevel()!=t.level||p.distanceToSqr(t.item)>AssemblyJobs.RANGE*AssemblyJobs.RANGE||!owned(t.item,p)){abandon(t);continue;}
                start(t,p);n++;
            }
            if(q.isEmpty())iterator.remove();
        }
        if(server.getTickCount()%4==0){
            Map<ServerLevel,List<Task>> levels=new HashMap<>();
            for(Task t:ACTIVE)levels.computeIfAbsent(t.level,k->new ArrayList<>()).add(t);
            for(var entry:levels.entrySet())for(ServerPlayer p:entry.getKey().players()){
                List<CargoPose.Entry> visible=new ArrayList<>();
                for(Task t:entry.getValue())if(p.distanceToSqr(t.item)<=144*144)visible.add(new CargoPose.Entry(t.item.getId(),Math.min(12,t.age)));
                if(!visible.isEmpty())PacketDistributor.sendToPlayer(p,new CargoPose(visible));
            }
        }
    }
    public static void cancel(ServerPlayer p){
        UUID id=p.getUUID();ArrayDeque<Task> q=QUEUES.remove(id);if(q!=null)q.forEach(ItemTransport::abandon);
        ACTIVE.removeIf(t->{if(!t.owner.equals(id))return false;release(t);return true;});msg(p,"Gathering cancelled; items released");
    }
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        if(e.getEntity() instanceof ServerPlayer p){cancel(p);LAST_GATHER.remove(p.getUUID());}
    }
    public static void stopping(ServerStoppingEvent e){
        ACTIVE.forEach(ItemTransport::release);ACTIVE.clear();QUEUES.clear();CLAIMED.clear();LAST_GATHER.clear();CAPTURE.remove();
    }
    private ItemTransport(){}
}
