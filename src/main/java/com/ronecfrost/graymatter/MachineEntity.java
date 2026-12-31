package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class MachineEntity extends BlockEntity implements IEnergyStorage {
    static final int ENERGY_CAP=64000, FAB_COST=40, FAB_TICKS=100, BATCH=128, TIN_CAP=32768, NANITE_CAP=1000000, MAT_CAP=409600, BUFFER=8192;
    private int energy,burn,progress,tin,stock,disassemblyNanites;
    static final int FAB_MATERIAL_CAP=4096, FAB_TYPES=8, SIGNAL_RANGE=32;
    private final Map<String,Integer> feedstock=new LinkedHashMap<>();
    private boolean active;
    private int burnerVisualTicks,pcUsers;
    private int thermalMode,airflow=100,warmup;
    private double heat,heating,cooling,rising,exhaust;
    private boolean thermalPaused;
    private long busyUntil=Long.MIN_VALUE;
    private BlockPos workOwner;
    private int workTicks;
    private long lastWorkTick=Long.MIN_VALUE;
    private void requestWork(BlockPos owner){
        if(!owner.equals(workOwner)||level.getGameTime()>busyUntil+1){workTicks=0;workOwner=owner;}
        busyUntil=level.getGameTime()+20;
    }
    private int collectWork(BlockPos owner){
        if(!owner.equals(workOwner))return 0;
        int result=lastWorkTick>=level.getGameTime()-21?workTicks:0;workTicks=0;return result;
    }
    private int rackLoad(){
        boolean requested=level.getGameTime()<=busyUntil&&!thermalPaused;
        return 2*(requested?componentCount("tier1_processor"):0)+2*componentCount("tier1_memory")+fans();
    }
    /** A physically adjacent rack cluster has a shared power backplane. No wireless transport. */
    void shareRackEnergy(){
        for(Direction d:Direction.values()){
            var pos=worldPosition.relative(d);if(!level.hasChunkAt(pos))continue;
            if(!(level.getBlockEntity(pos) instanceof MachineEntity other)||other.kind()!=Industry.Kind.RACK)continue;
            int room=ENERGY_CAP-energy;int spare=Math.max(0,other.energy-other.rackLoad());
            int n=Math.min(80,Math.min(room,Math.min(spare,Math.max(0,(other.energy-energy)/2))));
            if(energy<rackLoad())n=Math.min(80,Math.min(room,Math.min(spare,Math.max(n,rackLoad()-energy))));
            if(n>0){other.energy-=n;energy+=n;other.setChanged();setChanged();}
        }
    }
    void pcOpened(){pcUsers++;}
    void pcClosed(){pcUsers=Math.max(0,pcUsers-1);}
    void setThermalMode(int mode){mode=Math.clamp(mode,0,2);if(mode==thermalMode)return;thermalMode=mode;thermalPaused=mode!=2&&heat>=ThermalModel.cutoff(mode);setChanged();}
    private int fans(){int n=0;for(int i=4;i<6;i++)if(inventory.getItem(i).is(Industry.PARTS.get("tier1_cooling_fan").get()))n++;return n;}
    private boolean obstructed(Direction d){
        BlockPos pos=worldPosition.relative(d);
        if(!level.hasChunkAt(pos))return true;
        var state=level.getBlockState(pos);
        return !state.isAir()&&!state.is(Industry.TUBE.get())&&!(state.getBlock() instanceof NanoPortBlock)&&!state.getCollisionShape(level,pos).isEmpty();
    }
    private void thermalSecond(boolean computing){
        var front=getBlockState().getValue(ServerRackBlock.FACING);
        airflow=ThermalModel.airflow(obstructed(Direction.UP),obstructed(front.getClockWise()),obstructed(front.getCounterClockWise()),obstructed(front),obstructed(front.getOpposite()));
        warmup=Math.clamp(warmup+(computing?1:-2),0,ThermalModel.WARMUP);
        heating=componentCount("tier1_processor")*ThermalModel.CPU_HEAT*warmup/ThermalModel.WARMUP;
        // Only heat actually discharged into the air below contributes; never force-load neighbors.
        rising=0;
        for(int i=1;i<=ThermalModel.RISING.length;i++){
            var p=worldPosition.below(i);
            if(!level.hasChunkAt(p)||!(level.getBlockEntity(p) instanceof MachineEntity rack)||rack.kind()!=Industry.Kind.RACK)break;
            rising+=rack.exhaust*ThermalModel.RISING[i-1];
        }
        cooling=ThermalModel.cooling(active?fans():0,airflow);
        // Export only locally produced heat to the plume; avoid recursive counting of the same exhaust.
        exhaust=Math.min(heating,cooling);
        heat=ThermalModel.step(heat,heating,rising,cooling);
        if(thermalMode==2)thermalPaused=false;
        else if(thermalPaused){if(heat<=ThermalModel.restart(thermalMode))thermalPaused=false;}
        else if(heat>=ThermalModel.cutoff(thermalMode))thermalPaused=true;
        if(level.getGameTime()%200==0&&heat>=30)thermalDamage();
        var state=getBlockState();var next=state.setValue(ServerRackBlock.THERMAL,ThermalModel.state(heat));
        if(next!=state)level.setBlock(worldPosition,next,3);
        setChanged();
    }
    private void thermalDamage(){
        double chance=switch(ThermalModel.state(heat)){case 1->.002;case 2->.01;case 3->.05;case 4->.20;default->0;};
        if(level.getRandom().nextDouble()>=chance)return;
        damageModule(level.getRandom().nextInt(4));
    }
    void damageModule(int i){
        if(i<0||i>=4)return;
        var stack=inventory.getItem(i);
        if(stack.is(Industry.PARTS.get("tier1_processor").get())){
            inventory.setItem(i,new ItemStack(Industry.PARTS.get("broken_tier1_processor").get()));
        }else if(ResearchDriveItem.isDrive(stack)&&!ResearchDriveItem.unlimited(stack)){
            var files=ResearchDriveItem.files(stack);var candidates=new ArrayList<ResearchProject>();
            for(var p:ResearchProject.values())if(p.available()&&files.contains(p.name())&&!files.getCompound(p.name()).getBoolean("Corrupted"))candidates.add(p);
            if(!candidates.isEmpty()&&ResearchDriveItem.corrupt(stack,candidates.get(level.getRandom().nextInt(candidates.size())),level.getGameTime()))inventory.setChanged();
        }
    }
    static final int COOLANT_CAP=4000,LIQUID_CAP=16000;
    private final FluidTank liquid;
    final ResearchState research=new ResearchState();
    final CoreLogistics logistics=new CoreLogistics();
    private String coreName="Nanite Core";
    private boolean needsMigration;
    private int[] portData=new int[6];
    private int syncedTankFill=-1;private String syncedTankKey="";
    private long portDataTick=Long.MIN_VALUE, networkProgramTick=Long.MIN_VALUE;
    private long networkProgramMask;
    final SimpleContainer recovery=new SimpleContainer(9){
        @Override public void setChanged(){super.setChanged();MachineEntity.this.setChanged();}
        @Override public boolean stillValid(Player p){return inventory.stillValid(p);}
    };
    static final String NANITE_RESOURCE="!nanites", MIXED_RESOURCE="!mixed";
    private String material="";
    final SimpleContainer inventory=new SimpleContainer(9){
        @Override public void setChanged(){super.setChanged();MachineEntity.this.setChanged();}
        @Override public boolean stillValid(Player p){return level!=null&&level.getBlockEntity(worldPosition)==MachineEntity.this&&p.distanceToSqr(worldPosition.getX()+.5,worldPosition.getY()+.5,worldPosition.getZ()+.5)<=64;}
    };
    private final IItemHandler inventoryHandler=new InvWrapper(inventory){
        @Override public int getSlots(){return slotCount(kind());}
        @Override public boolean isItemValid(int slot,ItemStack stack){return accepts(kind(),slot,stack);}
        @Override public int getSlotLimit(int slot){return slotLimit(kind(),slot);}
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate){
            if(slot<0||slot>=getSlots()||!isItemValid(slot,stack))return stack;
            // InvWrapper ordinarily uses the container-wide limit; enforce one module per slot.
            int room=Math.max(0,getSlotLimit(slot)-inventory.getItem(slot).getCount());
            if(room==0)return stack;
            ItemStack part=stack.copyWithCount(Math.min(room,stack.getCount()));
            ItemStack rest=super.insertItem(slot,part,simulate);
            int moved=part.getCount()-rest.getCount();
            return moved==stack.getCount()?ItemStack.EMPTY:stack.copyWithCount(stack.getCount()-moved);
        }
    };
    static int slotCount(Industry.Kind k){return switch(k){
        case BURNER,CREATIVE_BURNER,PORT->2;case RACK->6;case DISASSEMBLER->4;case FABRICATOR,CREATIVE_FABRICATOR->5;default->0;};}
    static int slotLimit(Industry.Kind k,int i){return switch(k){
        case RACK->1;case DISASSEMBLER->i==0?64:1;case BURNER,CREATIVE_BURNER->i==1?1:64;
        case FABRICATOR,CREATIVE_FABRICATOR->i>=2?1:64;case PORT->1;default->0;};}
    static boolean accepts(Industry.Kind k,int i,ItemStack s){
        if(s.isEmpty()||i<0||i>=slotCount(k))return false;
        boolean portable=s.getItem() instanceof ResourceTankItem r&&!r.unlimited;
        boolean reservoir=s.getItem() instanceof ReservoirItem r&&!r.unlimited;
        return switch(k){
            case BURNER,CREATIVE_BURNER->i==0?s.is(Items.COAL)||s.is(Items.CHARCOAL):s.getItem() instanceof ControllerItem c&&!c.unlocksAllPrograms();
            case RACK->i>=4?s.is(Industry.PARTS.get("tier1_cooling_fan").get()):s.is(Industry.PARTS.get("tier1_processor").get())||s.is(Industry.PARTS.get("tier1_memory").get())||s.is(Industry.PARTS.get("creative_processor").get())||s.is(Industry.PARTS.get("creative_memory").get())||s.is(Industry.PARTS.get("broken_tier1_processor").get());
            case FABRICATOR,CREATIVE_FABRICATOR->switch(i){
                case 0->s.is(Items.COAL)||s.is(Items.CHARCOAL)||s.is(Industry.PARTS.get("silicon").get());
                case 1->Industry.inTag(s,"ingots/tin");case 2,3->portable;case 4->reservoir;default->false;
            };
            case PORT->portable||reservoir;
            case DISASSEMBLER->switch(i){case 0->ResourceTankItem.validMaterial(s);case 1->reservoir;case 2->portable;case 3->ResearchDriveItem.isDrive(s);default->false;};
            default->false;
        };
    }
    void migrateInventory(){
        if(!needsMigration)return;
        needsMigration=false;
        for(int i=0;i<9;i++){
            ItemStack stack=inventory.removeItemNoUpdate(i);
            if(!stack.isEmpty())recovery.setItem(i,stack);
        }
        for(int i=0;i<9;i++){
            ItemStack stack=recovery.getItem(i);
            for(int j=0;j<slotCount(kind())&&!stack.isEmpty();j++){
                if(!accepts(kind(),j,stack))continue;
                ItemStack current=inventory.getItem(j);
                if(!current.isEmpty()&&!ItemStack.isSameItemSameComponents(current,stack))continue;
                int n=Math.min(stack.getCount(),slotLimit(kind(),j)-current.getCount());
                if(n<=0)continue;
                inventory.setItem(j,stack.copyWithCount(current.getCount()+n));stack.shrink(n);
            }
            if(stack.isEmpty())recovery.setItem(i,ItemStack.EMPTY);
        }
        setChanged();
    }
    String coreName(){return coreName;}
    void nameCore(String name){name=name.trim();if(!name.isEmpty()){coreName=name;setChanged();}}
    boolean isCore(){return kind()==Industry.Kind.CORE||kind()==Industry.Kind.CREATIVE_CORE;}
    private int materialTotal(){return feedstock.values().stream().mapToInt(Integer::intValue).sum();}
    private int feed(String id,int amount){
        id=MaterialRecipes.normalize(id);
        if(amount<=0||id.isEmpty()||(!feedstock.containsKey(id)&&feedstock.size()>=FAB_TYPES))return 0;
        var key=ResourceLocation.tryParse(id);
        if(key==null||BuiltInRegistries.ITEM.get(key)==Items.AIR)return 0;
        int n=Math.max(0,Math.min(amount,FAB_MATERIAL_CAP-materialTotal()));
        if(n>0){feedstock.merge(id,n,Integer::sum);setChanged();}return n;
    }
    private int unfeed(String id,int amount){
        int n=Math.min(amount,feedstock.getOrDefault(id,0));
        if(n>0){int left=feedstock.get(id)-n;if(left==0)feedstock.remove(id);else feedstock.put(id,left);setChanged();}
        return n;
    }
    private void processFeed(){
        ItemStack direct=inventory.getItem(0);
        if(accepts(kind(),0,direct)){int n=Math.max(0,Math.min(Math.min(16,direct.getCount()),(FAB_MATERIAL_CAP-materialTotal())/MaterialRecipes.ITEM));String id=MaterialRecipes.normalize(ResourceTankItem.key(direct));if(n>0&&(feedstock.containsKey(id)||feedstock.size()<FAB_TYPES)&&feed(id,n*MaterialRecipes.ITEM)==n*MaterialRecipes.ITEM)inventory.removeItem(0,n);}
        ItemStack input=inventory.getItem(2),output=inventory.getItem(3);
        if(accepts(kind(),2,input)){
            int old=ResourceTankItem.amount(input);String id=ResourceTankItem.material(input);
            int n=feed(id,Math.min(old,64));if(n>0){ResourceTankItem.set(input,id,old-n);inventory.setChanged();}
        }
        if(accepts(kind(),3,output)){
            int old=ResourceTankItem.amount(output);String id=old==0?feedstock.keySet().stream().findFirst().orElse(""):ResourceTankItem.material(output);
            int n=unfeed(id,Math.min(64,ResourceTankItem.CAPACITY-old));if(n>0){ResourceTankItem.set(output,id,old+n);inventory.setChanged();}
        }
    }
    int componentCount(String part){int n=0;for(int i=0;i<4;i++)if(inventory.getItem(i).is(Industry.PARTS.get(part).get()))n++;return n;}
    private void visual(Direction[] directions,boolean[] flags){
        BlockState state=getBlockState(),next=state;
        for(int i=0;i<directions.length;i++)next=next.setValue(MachineBlock.SIDES.get(directions[i]),flags[i]);
        if(next!=state)level.setBlock(worldPosition,next,3);
    }
    int menuValue(int i){
        if(i>=MachineMenu.NAME&&i<MachineMenu.NAME+24){int c=i-MachineMenu.NAME;return c<coreName.length()?coreName.charAt(c):0;}
        if(i>=MachineMenu.MATERIALS&&i<MachineMenu.NAME){
            int index=(i-MachineMenu.MATERIALS)/2;
            var entry=feedstock.entrySet().stream().skip(index).findFirst().orElse(null);
            if(entry==null)return 0;
            return (i-MachineMenu.MATERIALS)%2==1?entry.getValue():BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(ResourceLocation.parse(entry.getKey())));
        }
        return switch(i){
            case MachineMenu.ENERGY->getEnergyStored();case MachineMenu.BURN->burn;case MachineMenu.PROGRESS->progress;
            case MachineMenu.TIN->tin;case MachineMenu.NANITES->disassembler()?disassemblyNanites:stock;case MachineMenu.MATERIAL->materialTotal();
            case MachineMenu.CPU->kind()==Industry.Kind.RACK?componentCount("tier1_processor"):0;
            case MachineMenu.CREATIVE_CPU->kind()==Industry.Kind.RACK?componentCount("creative_processor"):0;
            case MachineMenu.CREATIVE_MEMORY->kind()==Industry.Kind.RACK?componentCount("creative_memory"):0;
            case MachineMenu.MEMORY->kind()==Industry.Kind.RACK?componentCount("tier1_memory"):0;
            case MachineMenu.ACTIVE->active?1:0;
            case MachineMenu.COOLANT->liquid.getFluidAmount();case MachineMenu.COMPUTE->processingRate();
            case MachineMenu.HEAT->(int)Math.round(heat*10);case MachineMenu.HEATING->(int)Math.round(heating*10);
            case MachineMenu.COOLING->(int)Math.round(cooling*10);case MachineMenu.RISING->(int)Math.round(rising*10);
            case MachineMenu.AIRFLOW->airflow;case MachineMenu.THERMAL_MODE->thermalMode;case MachineMenu.THROTTLED->thermalPaused?1:0;case MachineMenu.BROKEN_CPU->kind()==Industry.Kind.RACK?componentCount("broken_tier1_processor"):0;
            case MachineMenu.PORT_FLUID->kind()==Industry.Kind.PORT?fluidCells().stream().mapToInt(c->c.liquid.getFluidAmount()).sum():0;
            case MachineMenu.PORT_FLUID_CAP->kind()==Industry.Kind.PORT?fluidCells().size()*LIQUID_CAP:0;
            case MachineMenu.PORT_FLUID_TYPE->kind()==Industry.Kind.PORT?fluidCells().stream().filter(c->!c.liquid.isEmpty()).findFirst().map(c->BuiltInRegistries.FLUID.getId(c.liquid.getFluid().getFluid())).orElse(0):0;
            case MachineMenu.PORT_N,MachineMenu.PORT_N_CAP,MachineMenu.PORT_M,MachineMenu.PORT_M_CAP,MachineMenu.PORT_TYPE,MachineMenu.CONNECTED->{if(kind()==Industry.Kind.PORT)refreshPortData();yield portData[i-MachineMenu.PORT_N];}
            default->0;
        };
    }
    public MachineEntity(BlockPos pos,BlockState state){
        super(Industry.ENTITY.get(),pos,state);
        liquid=new FluidTank(kind()==Industry.Kind.RACK?COOLANT_CAP:LIQUID_CAP,stack->kind()!=Industry.Kind.RACK||stack.getFluid()==Fluids.WATER){
            @Override protected void onContentsChanged(){MachineEntity.this.setChanged();}
        };
    }
    int processingRate(){return active&&!thermalPaused?componentCount("tier1_processor"):0;}
    IFluidHandler fluidCapability(){return kind()==Industry.Kind.RACK?liquid:kind()==Industry.Kind.PORT||tank()?portFluids:null;}

    Industry.Kind kind(){return ((MachineBlock)getBlockState().getBlock()).kind;}
    private boolean gen(){return kind()==Industry.Kind.BURNER||kind()==Industry.Kind.CREATIVE_BURNER;}
    private boolean disassembler(){return kind()==Industry.Kind.DISASSEMBLER;}
    private boolean fab(){return kind()==Industry.Kind.FABRICATOR||kind()==Industry.Kind.CREATIVE_FABRICATOR;}
    boolean tank(){return Industry.isTank(kind());}
    boolean infiniteTank(){return kind()==Industry.Kind.CREATIVE_NANITE_TANK||kind()==Industry.Kind.CREATIVE_MATERIAL_TANK;}
    public static boolean inSignalRange(BlockPos a,BlockPos b){return Math.abs(a.getX()-b.getX())<=SIGNAL_RANGE&&Math.abs(a.getY()-b.getY())<=SIGNAL_RANGE&&Math.abs(a.getZ()-b.getZ())<=SIGNAL_RANGE;}
    boolean naniteSource(){return tank()&&resource().equals(NANITE_RESOURCE);}
    int localNanites(int limit,boolean simulate){
        if(!naniteSource()||limit<=0)return 0;if(infiniteTank())return limit;
        int n=Math.min(stock,limit);if(!simulate&&n>0){stock-=n;if(stock==0)material="";setChanged();}return n;
    }
    void refundLocalNanites(int n){if(n>0&&!infiniteTank()&&tank()&&liquid.isEmpty()&&(resource().isEmpty()||resource().equals(NANITE_RESOURCE))){stock=Math.min(NANITE_CAP,stock+n);material=NANITE_RESOURCE;setChanged();}}
    void selectCreativeMaterial(ItemStack sample){if(kind()==Industry.Kind.CREATIVE_MATERIAL_TANK&&ResourceTankItem.validMaterial(sample)){material=ResourceTankItem.key(sample);stock=MAT_CAP;setChanged();}}
    private boolean creative(){return kind()==Industry.Kind.CREATIVE_BURNER||kind()==Industry.Kind.CREATIVE_CORE||kind()==Industry.Kind.CREATIVE_FABRICATOR;}
    IEnergyStorage energyCapability(){return gen()||fab()||disassembler()||kind()==Industry.Kind.RACK||kind()==Industry.Kind.CORE?this:null;}
    IItemHandler itemCapability(){return kind()==Industry.Kind.PORT?inventoryHandler:kind()==Industry.Kind.BURNER||kind()==Industry.Kind.FABRICATOR||disassembler()||kind()==Industry.Kind.RACK?inventoryHandler:null;}
    @Override public boolean canReceive(){return !gen()&&!creative()&&(fab()||disassembler()||kind()==Industry.Kind.RACK||kind()==Industry.Kind.CORE);}
    @Override public boolean canExtract(){return gen();}
    @Override public int getEnergyStored(){return creative()?ENERGY_CAP:energy;}
    @Override public int getMaxEnergyStored(){return ENERGY_CAP;}
    @Override public int receiveEnergy(int amount,boolean simulate){int n=canReceive()?Math.max(0,Math.min(amount,ENERGY_CAP-energy)):0;if(!simulate&&n>0){energy+=n;setChanged();}return n;}
    @Override public int extractEnergy(int amount,boolean simulate){int n=canExtract()?Math.max(0,Math.min(amount,getEnergyStored())):0;if(!simulate&&n>0&&!creative()){energy-=n;setChanged();}return n;}
    private int find(java.util.function.Predicate<ItemStack> predicate){for(int i=0;i<inventory.getContainerSize();i++)if(!inventory.getItem(i).isEmpty()&&predicate.test(inventory.getItem(i)))return i;return -1;}
    private void take(int i){inventory.removeItem(i,1);}
    void tick(){
        migrateInventory();
        if(kind()==Industry.Kind.PORT){processPort();return;}
        if(disassembler()){tickDisassembler();return;}
        if(kind()==Industry.Kind.RESEARCH){
            if(level.getGameTime()%20==0){
                refreshResearch();
                if(research.scheduler){
                    int work=0;for(var rack:research.connectedRacks)work+=rack.collectWork(worldPosition);
                    research.lastWork=work;
                    if(research.advanceWork(work)||research.active!=0)setChanged();
                    if(research.active!=0&&!research.instant)for(var rack:research.connectedRacks)rack.requestWork(worldPosition);
                    else for(var rack:research.connectedRacks)if(worldPosition.equals(rack.workOwner)){rack.busyUntil=level.getGameTime()-1;rack.workTicks=0;}
                }
                visual(new Direction[]{Direction.UP,Direction.DOWN},new boolean[]{pcUsers>0||research.active!=0,research.active!=0&&(research.cpu>0||research.instant)});
            }return;
        }
        if(isCore()){logistics.tick(this);return;}
        if(kind()==Industry.Kind.RACK){
            int cpu=componentCount("tier1_processor"),memory=componentCount("tier1_memory");
            boolean requested=level.getGameTime()<=busyUntil&&!thermalPaused;
            shareRackEnergy();
            int load=rackLoad();
            active=cpu+memory+fans()>0&&energy>=Math.max(load,2);
            if(active&&load>0){energy-=load;setChanged();}
            if(active&&requested&&cpu>0){workTicks=Math.min(80,workTicks+cpu);lastWorkTick=level.getGameTime();}
            if(level.getGameTime()%20==0)thermalSecond(active&&requested&&cpu>0);
            if(componentCount("creative_processor")>0&&cpu+memory+fans()==0)active=true;
            Direction[] slots={Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.UP,Direction.DOWN};
            boolean[] occupied=new boolean[6];for(int i=0;i<6;i++)occupied[i]=!inventory.getItem(i).isEmpty();
            visual(slots,occupied);return;
        }
        if(gen()){
            active=false;
            if(!creative()&&energy<=ENERGY_CAP-20){
                if(burn==0){if(accepts(kind(),0,inventory.getItem(0))){take(0);burn=1600;}}
                if(burn>0){burn--;energy+=20;active=true;setChanged();}
            }
            ItemStack charge=inventory.getItem(1);
            if(accepts(kind(),1,charge)){
                int n=ControllerItem.charge(charge,Math.min(80,getEnergyStored()));
                if(n>0){extractEnergy(n,false);inventory.setChanged();}
            }
            if(!creative()){if(active)burnerVisualTicks=20;else if(burnerVisualTicks>0)burnerVisualTicks--;visual(new Direction[]{Direction.UP},new boolean[]{burnerVisualTicks>0});}
            int budget=creative()?Integer.MAX_VALUE:Math.min(80,energy);
            for(Direction d:Direction.values()){
                if(budget<=0)break;var dest=worldPosition.relative(d);
                if(!level.hasChunkAt(dest))continue;
                IEnergyStorage e=level.getCapability(Capabilities.EnergyStorage.BLOCK,dest,d.getOpposite());
                if(e!=null&&e.canReceive()){int sent=e.receiveEnergy(Math.min(budget,creative()?ENERGY_CAP:80),false);extractEnergy(sent,false);budget-=sent;}
            }
        }
        if(fab()){
            processFeed();
            if(creative())stock=BUFFER;
            else {
                if(tin<TIN_CAP-BATCH){if(accepts(kind(),1,inventory.getItem(1))&&tin==0){take(1);tin=TIN_CAP;setChanged();}}
                if(progress==0&&tin>=BATCH&&stock<=BUFFER-BATCH&&energy>=FAB_COST){
                    String carbon=feedstock.containsKey("minecraft:coal")?"minecraft:coal":"minecraft:charcoal";
                    if(feedstock.getOrDefault(carbon,0)>=50&&unfeed(carbon,50)==50){progress=1;setChanged();}
                }
                if(progress>0&&energy>=FAB_COST){
                    energy-=FAB_COST;
                    if(progress++>=FAB_TICKS){progress=0;tin-=BATCH;stock+=BATCH;}
                    setChanged();
                }
            }
            ItemStack out=inventory.getItem(4);
            if(accepts(kind(),4,out)){
                int n=(int)Math.min(128,Math.min(stock,ReservoirItem.CAPACITY-ReservoirItem.amount(out)));
                if(n>0){ReservoirItem.set(out,ReservoirItem.amount(out)+n);if(!creative())stock-=n;inventory.setChanged();}
            }
            // Direct machine-to-tank connections bootstrap survival before fluid pipes are researched.
            if(stock>0)for(Direction d:Direction.values()){
                var pos=worldPosition.relative(d);if(!level.hasChunkAt(pos))continue;
                if(level.getBlockEntity(pos) instanceof MachineEntity target&&(target.tank()||target.kind()==Industry.Kind.PORT)){
                    moveBulkTo(target,128);
                }
            }
        }
    }
    private boolean fits(List<MaterialRecipes.Output> products){
        var keys=new HashSet<>(feedstock.keySet());long total=materialTotal();
        for(var product:products){keys.add(product.key());total+=product.units();}
        return keys.size()<=FAB_TYPES&&total<=FAB_MATERIAL_CAP;
    }
    private void tickDisassembler(){
        ItemStack supply=inventory.getItem(1),out=inventory.getItem(2);
        if(accepts(kind(),1,supply)){
            long old=ReservoirItem.amount(supply);int n=(int)Math.min(old,Math.min(128,BUFFER-disassemblyNanites));
            if(n>0){disassemblyNanites+=n;ReservoirItem.set(supply,old-n);inventory.setChanged();}
        }
        if(accepts(kind(),2,out)){
            int old=ResourceTankItem.amount(out);String id=old==0?feedstock.keySet().stream().findFirst().orElse(""):ResourceTankItem.material(out);
            int n=unfeed(id,Math.min(64,ResourceTankItem.CAPACITY-old));
            if(n>0){ResourceTankItem.set(out,id,old+n);inventory.setChanged();}
        }
        if(level.getGameTime()%20==0)for(Direction d:Direction.values()){
            BlockPos p=worldPosition.relative(d);if(!level.hasChunkAt(p))continue;
            if(level.getBlockEntity(p) instanceof MachineEntity other&&(other.tank()||other.kind()==Industry.Kind.PORT)){
                if(NANITE_RESOURCE.equals(other.bulkResource()))other.moveBulkTo(this,128);
                if(!feedstock.isEmpty())moveBulkTo(other,1024);
            }
        }
        ItemStack in=inventory.getItem(0);active=false;
        var products=MaterialRecipes.outputs(in);
        if(accepts(kind(),0,in)&&disassemblyNanites>=10&&energy>=40&&!products.isEmpty()&&fits(products)){
            active=true;
            if(++progress>=20){
                for(var product:products)feed(product.key(),product.units());
                inventory.removeItem(0,1);disassemblyNanites--;energy-=40;progress=0;
            }
            setChanged();
        }
        if(!active&&progress!=0){progress=0;setChanged();}
        visual(new Direction[]{Direction.UP},new boolean[]{active});
    }
    void fillReservoir(Player p,ItemStack stack){
        long old=ReservoirItem.amount(stack);
        int n=(int)Math.min(ReservoirItem.CAPACITY-old,creative()?ReservoirItem.CAPACITY:stock);
        if(n>0){ReservoirItem.set(stack,old+n);if(!creative()){stock-=n;setChanged();}p.getInventory().setChanged();}
        p.displayClientMessage(Component.literal("Received "+n+" nanites | "+ReservoirItem.describe(stack)),true);
    }
    // Universal tanks: loaded, face-adjacent tank cells form a resource-locked network.
    // Old nanite and material tank IDs remain readable and join the same networks.
    private record TankNetwork(List<MachineEntity> cells,boolean truncated){}
    private static TankNetwork connected(MachineEntity start){
        List<MachineEntity> result=new ArrayList<>();Set<BlockPos> seen=new HashSet<>();
        ArrayDeque<MachineEntity> pending=new ArrayDeque<>();
        pending.add(start);seen.add(start.worldPosition);
        while(!pending.isEmpty()&&result.size()<512){
            MachineEntity cell=pending.remove();result.add(cell);
            for(Direction d:Direction.values()){
                BlockPos pos=cell.worldPosition.relative(d);
                if(!seen.add(pos)||!cell.level.hasChunkAt(pos))continue;
                if(cell.level.getBlockEntity(pos) instanceof MachineEntity next&&next.tank()&&(cell.infiniteTank()==next.infiniteTank())&&(!cell.infiniteTank()||cell.kind()==next.kind()&&cell.resource().equals(next.resource())))pending.add(next);
            }
        }
        return new TankNetwork(result,!pending.isEmpty());
    }
    private List<TankNetwork> networks(){
        if(level==null)return List.of();
        if(tank())return List.of(connected(this));
        if(kind()!=Industry.Kind.PORT)return List.of();
        List<TankNetwork> result=new ArrayList<>();Set<BlockPos> covered=new HashSet<>();
        for(Direction d:Direction.values()){
            BlockPos pos=worldPosition.relative(d);
            if(covered.contains(pos)||!level.hasChunkAt(pos))continue;
            if(level.getBlockEntity(pos) instanceof MachineEntity cell&&cell.tank()){
                TankNetwork n=connected(cell);
                for(var c:n.cells())covered.add(c.worldPosition);
                result.add(n);
            }
        }
        return result;
    }
    boolean hasStock(){return stock>0||!liquid.isEmpty();}
    private String resource(){if(kind()==Industry.Kind.CREATIVE_NANITE_TANK)return NANITE_RESOURCE;return stock>0?(material.isEmpty()?NANITE_RESOURCE:material):"";}
    private static String type(List<MachineEntity> cells){
        String id="";
        for(var c:cells)if(!c.resource().isEmpty()){
            String r=c.resource();
            if(!id.isEmpty()&&!id.equals(r))return MIXED_RESOURCE;
            id=r;
        }
        return id;
    }
    private static int units(List<MachineEntity> cells,String id){
        if(cells.stream().anyMatch(c->c.infiniteTank()&&c.resource().equals(id)&&!id.isEmpty()))return Integer.MAX_VALUE;
        return cells.stream().filter(c->c.resource().equals(id)).mapToInt(c->c.stock).sum();
    }
    private static int capacity(String id){return NANITE_RESOURCE.equals(id)?NANITE_CAP:MAT_CAP;}
    // A shared tank network may be exposed by several ports; count it only once.
    static boolean[] recoveryRoom(List<MachineEntity> ports,String id,int nanites,int material){
        Set<BlockPos> seen=new HashSet<>();long n=0,m=0;int empty=0;
        for(var port:ports)for(var network:port.networks()){
            if(network.truncated()||network.cells().stream().anyMatch(c->seen.contains(c.worldPosition)))continue;
            for(var c:network.cells())seen.add(c.worldPosition);
            var cells=network.cells();
            if(cells.stream().anyMatch(c->c.kind()==Industry.Kind.CREATIVE_NANITE_TANK)){n=Integer.MAX_VALUE;continue;}
            if(cells.stream().anyMatch(c->c.infiniteTank()||!c.liquid.isEmpty()))continue;
            String key=type(cells);
            if(key.isEmpty())empty++;
            else if(key.equals(NANITE_RESOURCE))n+=(long)cells.size()*NANITE_CAP-units(cells,key);
            else if(key.equals(id))m+=(long)cells.size()*MAT_CAP-units(cells,key);
        }
        // A single route's maximum investment is smaller than one tank cell.
        // An empty connected network must be assigned to only one resource.
        boolean needN=n<nanites,needM=m<material;
        return new boolean[]{!needN||empty>0,!needM||empty>0,empty>=(needN?1:0)+(needM?1:0)};
    }
    boolean hasTypedRecoveryRoom(String id){
        for(var network:networks())if(!network.truncated()&&type(network.cells()).equals(id)&&network.cells().stream().noneMatch(c->c.infiniteTank()||!c.liquid.isEmpty())&&units(network.cells(),id)<(long)network.cells().size()*capacity(id))return true;
        return false;
    }
    static int availableMaterial(List<MachineEntity> ports,String id,int limit){
        Set<BlockPos> seen=new HashSet<>();long amount=0;
        for(var port:ports)for(var network:port.networks()){
            if(network.cells().stream().anyMatch(c->seen.contains(c.worldPosition)))continue;
            for(var c:network.cells())seen.add(c.worldPosition);
            amount+=units(network.cells(),id);if(amount>=limit)return limit;
        }
        return (int)amount;
    }
    private TankNetwork selectInsert(String id){
        TankNetwork empty=null;
        for(var n:networks()){
            if(n.truncated()||n.cells().stream().anyMatch(c->c.infiniteTank()||!c.liquid.isEmpty()))continue; // fail closed rather than mix unseen contents of oversized networks
            String type=type(n.cells());
            if(type.equals(id)&&units(n.cells(),id)<(long)n.cells().size()*capacity(id))return n;
            if(type.isEmpty()&&empty==null)empty=n;
        }
        return empty;
    }
    private TankNetwork selectWithdraw(String id){
        for(var n:networks())if(units(n.cells(),id)>0)return n;
        return null;
    }
    private int insertStock(String id,int amount,boolean simulate){
        if(amount<=0||id.isEmpty()||id.equals(MIXED_RESOURCE))return 0;
        TankNetwork n=selectInsert(id);if(n==null)return 0;
        int remaining=amount;
        var ordered=new ArrayList<>(n.cells());ordered.sort(Comparator.comparingInt((MachineEntity c)->c.worldPosition.getY()).thenComparing(c->c.worldPosition));
        for(var c:ordered){
            int add=Math.min(remaining,capacity(id)-c.stock);
            if(add>0&&!simulate){c.material=id;c.stock+=add;c.setChanged();}
            remaining-=add;if(remaining==0)break;
        }
        return amount-remaining;
    }
    private int withdrawStock(String id,int amount,boolean simulate){
        if(amount<=0||id.isEmpty())return 0;
        TankNetwork n=selectWithdraw(id);if(n==null)return 0;
        int remaining=amount;
        var ordered=new ArrayList<>(n.cells());ordered.sort(Comparator.comparingInt((MachineEntity c)->c.worldPosition.getY()).reversed().thenComparing(c->c.worldPosition));
        for(var c:ordered){
            if(!c.resource().equals(id))continue;
            if(c.infiniteTank())return amount;
            int take=Math.min(remaining,c.stock);
            if(take>0&&!simulate){c.stock-=take;if(c.stock==0)c.material="";c.setChanged();}
            remaining-=take;if(remaining==0)break;
        }
        return amount-remaining;
    }
    int insertNanites(int amount){return insertStock(NANITE_RESOURCE,amount,false);}
    // Gray Matter bulk contents remain exact integer nanite/material units, rather than lossy mB conversions.
    public boolean bulkEndpoint(){return tank()||kind()==Industry.Kind.PORT||fab()||disassembler();}
    boolean bulkSupports(boolean source,String filter){
        if(!bulkEndpoint())return false;
        boolean nanos=CourierMaterial.nanites(filter);
        if(tank()||kind()==Industry.Kind.PORT)return true;
        if(disassembler())return source?!nanos:nanos;
        if(fab())return source?nanos:!nanos;
        return false;
    }
    List<String> bulkKeys(){
        if(disassembler())return List.copyOf(feedstock.keySet());
        if(fab())return stock>0||creative()?List.of(NANITE_RESOURCE):List.of();
        var keys=new LinkedHashSet<String>();
        for(var n:networks())for(var c:n.cells())if(!c.resource().isEmpty())keys.add(c.resource());
        return List.copyOf(keys);
    }
    int bulkStored(String id){
        if(disassembler())return id.equals(NANITE_RESOURCE)?disassemblyNanites:feedstock.getOrDefault(id,0);
        if(fab())return id.equals(NANITE_RESOURCE)?(creative()?Integer.MAX_VALUE:stock):feedstock.getOrDefault(MaterialRecipes.normalize(id),0);
        long total=0;for(var n:networks())total+=units(n.cells(),id);
        return (int)Math.min(Integer.MAX_VALUE,total);
    }
    boolean sharesBulkStorage(MachineEntity other){
        if(other==this)return true;
        Set<BlockPos> cells=new HashSet<>();for(var n:networks())for(var c:n.cells())cells.add(c.worldPosition);
        for(var n:other.networks())for(var c:n.cells())if(cells.contains(c.worldPosition))return true;
        return false;
    }
    int refundBulk(String id,int n){
        // A disassembler's output may receive its own rejected escrow even though it is not an ordinary input.
        if(disassembler()&&!id.equals(NANITE_RESOURCE))return feed(id,n);
        if(fab()&&id.equals(NANITE_RESOURCE)){if(creative())return n;int moved=Math.min(n,BUFFER-stock);if(moved>0){stock+=moved;setChanged();}return moved;}
        return acceptBulk(id,n,false);
    }
    String bulkResource(){
        if(fab())return stock>0||creative()?NANITE_RESOURCE:"";
        if(disassembler())return feedstock.keySet().stream().findFirst().orElse("");
        if(!bulkEndpoint())return "";
        for(var network:networks())for(var c:network.cells())if(!c.resource().isEmpty())return c.resource();
        return "";
    }
    int bulkAvailable(String id,int max){
        if(fab())return id.equals(NANITE_RESOURCE)?(creative()?max:Math.min(stock,max)):0;
        if(disassembler())return Math.min(max,feedstock.getOrDefault(id,0));
        return withdrawStock(id,max,true);
    }
    int acceptBulk(String id,int max,boolean simulate){
        if(disassembler()){
            if(!id.equals(NANITE_RESOURCE))return 0;
            int n=Math.max(0,Math.min(max,BUFFER-disassemblyNanites));if(!simulate&&n>0){disassemblyNanites+=n;setChanged();}return n;
        }
        if(fab()){
            if(!id.equals("minecraft:coal")&&!id.equals("minecraft:charcoal")&&!id.equals(GrayMatter.ID+":silicon"))return 0;
            id=MaterialRecipes.normalize(id);if(simulate)return feedstock.containsKey(id)||feedstock.size()<FAB_TYPES?Math.max(0,Math.min(max,FAB_MATERIAL_CAP-materialTotal())):0;
            return feed(id,max);
        }
        return insertStock(id,max,simulate);
    }
    int extractBulk(String id,int n){
        if(disassembler())return unfeed(id,n);
        if(fab()){
            if(!id.equals(NANITE_RESOURCE))return 0;
            if(creative())return n;int amount=Math.min(stock,n);stock-=amount;if(amount>0)setChanged();return amount;
        }
        return withdrawStock(id,n,false);
    }
    int moveBulkTo(MachineEntity target,int max){
        if(target==this||max<=0||!bulkEndpoint()||!target.bulkEndpoint())return 0;
        String id=bulkResource();if(id.isEmpty())return 0;
        if(disassembler()){for(String candidate:List.copyOf(feedstock.keySet()))if(target.acceptBulk(candidate,bulkAvailable(candidate,max),true)>0){id=candidate;break;}}
        if(!fab()&&!target.fab()){
            var sourceCells=new HashSet<BlockPos>();for(var n:networks())for(var c:n.cells())sourceCells.add(c.worldPosition);
            for(var n:target.networks())for(var c:n.cells())if(sourceCells.contains(c.worldPosition))return 0;
        }
        int n=target.acceptBulk(id,bulkAvailable(id,max),true);if(n<=0)return 0;
        // All state changes are on the server thread. Insertion and extraction share the same exact unit count.
        int moved=target.acceptBulk(id,n,false);
        if(moved>0)extractBulk(id,moved);
        return moved;
    }
    // Returning a live swarm can dock in either a finite tank with capacity or an infinite nanite tank.
    int returnNanites(int amount,boolean simulate){
        if(amount<=0)return 0;
        for(var n:networks())if(n.cells().stream().anyMatch(c->c.kind()==Industry.Kind.CREATIVE_NANITE_TANK))return amount;
        return insertStock(NANITE_RESOURCE,amount,simulate);
    }
    int withdrawNanites(int amount){return withdrawStock(NANITE_RESOURCE,amount,false);}
    int simulateNanites(int amount){return withdrawStock(NANITE_RESOURCE,amount,true);}
    boolean takeCoreEnergy(int amount){if(creative())return true;if(energy<amount)return false;energy-=amount;setChanged();return true;}
    boolean corePowered(int amount){return creative()||energy>=amount;}
    boolean creativeCore(){return kind()==Industry.Kind.CREATIVE_CORE;}
    net.minecraft.world.level.Level machineLevel(){return level;}

    /** Connect face-adjacent racks, including rack chains. A rack cluster belongs to the lowest-position table if shared. */
    void refreshResearch(){
        if(level==null||(kind()!=Industry.Kind.RESEARCH&&!isCore()))return;
        List<MachineEntity> racks=new ArrayList<>();Set<BlockPos> seen=new HashSet<>();ArrayDeque<BlockPos> queue=new ArrayDeque<>();
        seen.add(worldPosition);queue.addAll(dataNeighbors(this));
        BlockPos owner=worldPosition;
        boolean overflow=false;
        while(!queue.isEmpty()){
            BlockPos pos=queue.removeFirst();if(!seen.add(pos)||!level.hasChunkAt(pos))continue;
            if(!(level.getBlockEntity(pos) instanceof MachineEntity m))continue;
            if(m.kind()==Industry.Kind.RESEARCH){if(pos.compareTo(owner)<0)owner=pos;continue;}
            if(m.kind()!=Industry.Kind.RACK)continue;
            if(racks.size()>=512){overflow=true;break;}
            racks.add(m);queue.addAll(dataNeighbors(m));
        }
        research.cpu=0;research.instant=false;research.racks=0;
        research.installedCpu=research.pausedCpu=research.unpoweredCpu=research.brokenCpu=0;
        research.owner=owner;research.scheduler=owner.equals(worldPosition);research.connectedRacks=overflow?List.of():List.copyOf(racks);
        research.attach(overflow?List.of():racks);
        if(overflow)return;
        research.racks=racks.size();
        if(kind()!=Industry.Kind.RESEARCH)return;
        if(research.migrateLegacy())setChanged();
        research.instant=racks.stream().anyMatch(rack->rack.componentCount("creative_processor")>0);
        for(var rack:racks){
            int installed=rack.componentCount("tier1_processor");
            research.installedCpu+=installed;research.brokenCpu+=rack.componentCount("broken_tier1_processor");
            if(rack.thermalPaused)research.pausedCpu+=installed;
            else if(!rack.active)research.unpoweredCpu+=installed;
            research.cpu+=rack.processingRate();
        }
    }
    private static List<BlockPos> dataNeighbors(MachineEntity m){
        List<BlockPos> result=new ArrayList<>();
        for(Direction d:Direction.values()){
            BlockPos pos=m.worldPosition.relative(d);if(!m.level.hasChunkAt(pos))continue;
            if(m.level.getBlockEntity(pos) instanceof TubeSegmentEntity t){
                result.addAll(t.dataNeighbors(m.worldPosition));
            }else result.add(pos);
        }
        return result;
    }
    long storagePrograms(){refreshResearch();return research.completed;}
    /** Shared read-only catalog of completed files. Rescan once per half-second, not per tablet or action. */
    long networkPrograms(){
        if(!isCore()||!(level instanceof ServerLevel))return 0;
        if(creativeCore())return ResearchProject.creativeAll();
        long now=level.getGameTime();
        if(networkProgramTick==Long.MIN_VALUE||now-networkProgramTick>=10||now<networkProgramTick){
            networkProgramMask=scanNetworkPrograms();networkProgramTick=now;
        }
        return networkProgramMask;
    }
    long scanNetworkPrograms(){
        if(!(level instanceof ServerLevel server)||!isCore())return 0;
        long mask=storagePrograms();int x=worldPosition.getX()>>4,z=worldPosition.getZ()>>4,r=SIGNAL_RANGE/16+1;
        for(int cx=x-r;cx<=x+r;cx++)for(int cz=z-r;cz<=z+r;cz++){
            var chunk=server.getChunkSource().getChunkNow(cx,cz);if(chunk==null)continue;
            for(var be:chunk.getBlockEntities().values())if(be instanceof MachineEntity m&&m.kind()==Industry.Kind.RESEARCH&&inSignalRange(worldPosition,m.worldPosition))mask|=m.storagePrograms();
        }
        return mask;
    }
    int insertMaterial(String id,int amount,boolean simulate){
        return id.isEmpty()||id.startsWith("!")?0:insertStock(id,amount,simulate);
    }
    int withdrawMaterial(String id,int amount,boolean simulate){
        return id.isEmpty()||id.startsWith("!")?0:withdrawStock(id,amount,simulate);
    }
    private String availableMaterial(){
        for(var n:networks())for(var c:n.cells()){
            String id=c.resource();if(!id.isEmpty()&&!id.startsWith("!"))return id;
        }
        return "";
    }
    private static String describeNetwork(TankNetwork n){
        var cells=n.cells();String id=type(cells);
        int fluid=cells.stream().mapToInt(c->c.liquid.getFluidAmount()).sum();
        if(fluid>0){var f=cells.stream().filter(c->!c.liquid.isEmpty()).findFirst().orElseThrow().liquid.getFluid();return "Liquid: "+f.getHoverName().getString()+" | "+fluid+" / "+cells.size()*LIQUID_CAP+" mB";}
        if(cells.stream().anyMatch(MachineEntity::infiniteTank))return id.isEmpty()?"Creative material tank | select a sample item":"Unlimited "+(id.equals(NANITE_RESOURCE)?"nanites":id);
        if(id.equals(MIXED_RESOURCE))return "Mixed contents; withdraw or separate tanks";
        if(id.isEmpty())return "Empty | "+cells.size()+" tank(s) | 1,000,000 N or 409,600 NM per cell"+(n.truncated()?" | network too large":"");
        return (id.equals(NANITE_RESOURCE)?"Nanites":id)+": "+units(cells,id)+" / "+(long)cells.size()*capacity(id)+" | "+cells.size()+" tank(s)"+(n.truncated()?" | network too large":"");
    }
    private static ItemStack item(String id,int count){
        ResourceLocation key=ResourceLocation.tryParse(id);
        if(key==null||count<=0)return ItemStack.EMPTY;
        Item i=BuiltInRegistries.ITEM.get(key);return i==Items.AIR?ItemStack.EMPTY:new ItemStack(i,Math.min(count,i.getDefaultMaxStackSize()));
    }
    private List<MachineEntity> fluidCells(){
        List<MachineEntity> out=new ArrayList<>();
        for(var n:networks())if(!n.truncated()&&n.cells().stream().noneMatch(c->c.infiniteTank()||c.stock>0))out.addAll(n.cells());
        return out;
    }
    private final IFluidHandler portFluids=new IFluidHandler(){
        public int getTanks(){return fluidCells().size();}
        public FluidStack getFluidInTank(int tank){var c=fluidCells();return tank<0||tank>=c.size()?FluidStack.EMPTY:c.get(tank).liquid.getFluid().copy();}
        public int getTankCapacity(int tank){return tank>=0&&tank<getTanks()?LIQUID_CAP:0;}
        public boolean isFluidValid(int tank,FluidStack stack){return tank>=0&&tank<getTanks()&&!stack.isEmpty();}
        public int fill(FluidStack resource,FluidAction action){
            if(resource.isEmpty())return 0;
            for(var n:networks()){
                if(n.truncated()||n.cells().stream().anyMatch(c->c.infiniteTank()||c.stock>0||!c.liquid.isEmpty()&&!FluidStack.isSameFluidSameComponents(c.liquid.getFluid(),resource)))continue;
                int left=resource.getAmount();for(var c:n.cells()){if(left<=0)break;left-=c.liquid.fill(resource.copyWithAmount(left),action);}
                if(left!=resource.getAmount())return resource.getAmount()-left;
            }
            return 0;
        }
        public FluidStack drain(FluidStack resource,FluidAction action){
            if(resource.isEmpty())return FluidStack.EMPTY;
            int left=resource.getAmount();for(var c:fluidCells()){if(left<=0)break;left-=c.liquid.drain(resource.copyWithAmount(left),action).getAmount();}
            return left==resource.getAmount()?FluidStack.EMPTY:resource.copyWithAmount(resource.getAmount()-left);
        }
        public FluidStack drain(int max,FluidAction action){
            if(max<=0)return FluidStack.EMPTY;
            for(var c:fluidCells())if(!c.liquid.isEmpty())return drain(c.liquid.getFluid().copyWithAmount(max),action);
            return FluidStack.EMPTY;
        }
    };
    private void processPort(){
        ItemStack input=inventory.getItem(0),out=inventory.getItem(1);
        if(accepts(kind(),0,input)){
            if(input.getItem() instanceof ReservoirItem){
                long old=ReservoirItem.amount(input);int n=insertNanites((int)Math.min(old,512));
                if(n>0){ReservoirItem.set(input,old-n);inventory.setChanged();}
            }else if(input.getItem() instanceof ResourceTankItem){
                int old=ResourceTankItem.amount(input);String id=ResourceTankItem.material(input);
                int n=insertMaterial(id,Math.min(old,64),false);
                if(n>0){ResourceTankItem.set(input,id,old-n);inventory.setChanged();}
            }
        }
        if(accepts(kind(),1,out)){
            if(out.getItem() instanceof ReservoirItem){
                long old=ReservoirItem.amount(out);int n=withdrawNanites((int)Math.min(512,ReservoirItem.CAPACITY-old));
                if(n>0){ReservoirItem.set(out,old+n);inventory.setChanged();}
            }else if(out.getItem() instanceof ResourceTankItem){
                int old=ResourceTankItem.amount(out);String id=old==0?availableMaterial():ResourceTankItem.material(out);
                int n=withdrawMaterial(id,Math.min(64,ResourceTankItem.CAPACITY-old),false);
                if(n>0){ResourceTankItem.set(out,id,old+n);inventory.setChanged();}
            }
        }
    }
    private void refreshPortData(){
        if(level==null||portDataTick!=Long.MIN_VALUE&&level.getGameTime()-portDataTick<10)return;
        portDataTick=level.getGameTime();
        // Only refresh when a menu consumes telemetry.

        int[] stats=new int[6];String id="";boolean mixed=false;
        for(var network:networks()){
            var cells=network.cells();stats[5]+=cells.size();
            String type=type(cells);
            if(cells.stream().anyMatch(c->!c.liquid.isEmpty()))continue;
            if(type.isEmpty()){stats[1]=(int)Math.min(Integer.MAX_VALUE,(long)stats[1]+cells.size()*NANITE_CAP);stats[3]=(int)Math.min(Integer.MAX_VALUE,(long)stats[3]+cells.size()*MAT_CAP);continue;}
            if(type.equals(NANITE_RESOURCE))stats[1]=(int)Math.min(Integer.MAX_VALUE,(long)stats[1]+cells.size()*NANITE_CAP);
            else if(!type.equals(MIXED_RESOURCE))stats[3]=(int)Math.min(Integer.MAX_VALUE,(long)stats[3]+cells.size()*MAT_CAP);
            for(var cell:cells){String r=cell.resource();
                if(r.equals(NANITE_RESOURCE)){if(cell.infiniteTank()){stats[0]=Integer.MAX_VALUE;stats[1]=Integer.MAX_VALUE;}else stats[0]=(int)Math.min(Integer.MAX_VALUE,(long)stats[0]+cell.stock);}
                else if(!r.isEmpty()){if(cell.infiniteTank()){stats[2]=Integer.MAX_VALUE;stats[3]=Integer.MAX_VALUE;}else stats[2]=(int)Math.min(Integer.MAX_VALUE,(long)stats[2]+cell.stock);if(!id.isEmpty()&&!id.equals(r))mixed=true;id=r;}
            }
        }
        stats[4]=mixed?-1:id.isEmpty()?0:BuiltInRegistries.ITEM.getId(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
        portData=stats;
    }
    void portUse(Player p,ItemStack stack){
        boolean deposit=p.isShiftKeyDown();
        if(stack.getItem() instanceof ReservoirItem r){
            if(r.unlimited){p.displayClientMessage(Component.literal("Creative reservoirs do not transfer into survival tanks"),true);return;}
            long old=ReservoirItem.amount(stack);
            int n=deposit?insertNanites((int)old):withdrawNanites((int)(ReservoirItem.CAPACITY-old));
            ReservoirItem.set(stack,old+(deposit?-n:n));p.getInventory().setChanged();
        }else if(stack.getItem() instanceof ResourceTankItem r){
            if(r.unlimited)return;
            String id=ResourceTankItem.material(stack);int old=ResourceTankItem.amount(stack);
            if(deposit){int n=insertMaterial(id,old,false);ResourceTankItem.set(stack,id,old-n);}
            else{String available=old==0?availableMaterial():id;if(!available.isEmpty()&&!available.startsWith("!")){
                int n=withdrawMaterial(available,ResourceTankItem.CAPACITY-old,false);ResourceTankItem.set(stack,available,old+n);
            }}
            p.getInventory().setChanged();
        }else if(ResourceTankItem.validMaterial(stack)){
            p.displayClientMessage(Component.literal("Use the disassembler to convert solids into nanomaterial"),true);return;
        }
        p.displayClientMessage(Component.literal(status()),true);
    }
    String status(){
        return switch(kind()){
            case BURNER -> "Coal burner | "+energy+" FE | "+burn+" burn ticks";
            case CREATIVE_BURNER -> "Creative power | unlimited FE";
            case FABRICATOR -> "Fabricator | "+stock+" N | "+tin+" tin capacity | "+energy+" FE";
            case CREATIVE_FABRICATOR -> "Creative fabricator | unlimited nanites";
            case CORE -> coreName+" | "+energy+" FE | "+worldPosition.toShortString();
            case CREATIVE_CORE -> coreName+" | all programs available";
            case RESEARCH -> "PC";
            case DISASSEMBLER -> "Disassembler | "+materialTotal()+" materials | "+disassemblyNanites+" N";
            case RACK -> "Rack | "+componentCount("tier1_processor")+" CPU | "+componentCount("tier1_memory")+" RAM | "+(active?"Powered":"Idle");
            case NANITE_TANK, MATERIAL_TANK, CREATIVE_NANITE_TANK, CREATIVE_MATERIAL_TANK -> "Universal Tank | "+describeNetwork(connected(this));
            case PORT -> {var ns=networks();yield ns.isEmpty()?"Port | No adjacent tank":"Port | "+String.join(" ; ",ns.stream().map(MachineEntity::describeNetwork).toList());}
        };
    }
    public boolean displaysTank(){return tank();}
    private String actualVisualKey(){
        if(!liquid.isEmpty())return "!fluid:"+BuiltInRegistries.FLUID.getKey(liquid.getFluid().getFluid());
        return resource();
    }
    private int actualVisualFill(){
        if(!liquid.isEmpty())return Math.clamp((int)Math.ceil(64.0*liquid.getFluidAmount()/LIQUID_CAP),1,64);
        String id=resource();if(id.isEmpty())return 0;
        if(infiniteTank())return 64;
        return Math.clamp((int)Math.ceil(64.0*stock/capacity(id)),1,64);
    }
    public int tankVisualFill(){return level!=null&&level.isClientSide?Math.max(0,syncedTankFill):actualVisualFill();}
    public String tankVisualKey(){return level!=null&&level.isClientSide?syncedTankKey:actualVisualKey();}
    void tickTankVisual(){
        if(level==null||level.isClientSide||Math.floorMod(level.getGameTime()+worldPosition.asLong(),5)!=0)return;
        int fill=actualVisualFill();String key=actualVisualKey();
        if(fill!=syncedTankFill||!key.equals(syncedTankKey)){
            syncedTankFill=fill;syncedTankKey=key;level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider reg){
        var tag=new CompoundTag();if(tank()){tag.putBoolean("TankVisual",true);tag.putInt("Fill",actualVisualFill());tag.putString("Resource",actualVisualKey());}return tag;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){return tank()?net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this):null;}
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.saveAdditional(t,reg);if(kind()==Industry.Kind.RESEARCH){t.putBoolean("DriveStorageV1",true);t.put("ResearchMigration",research.saveLegacy());t.putInt("ResearchWorkRemainder",research.computeRemainder);}if(isCore())t.put("Logistics",logistics.save(reg));t.putBoolean("MachineSlotsV2",!needsMigration);t.putString("CoreName",coreName);
        t.putBoolean("MaterialUnitsV2",true);CompoundTag feed=new CompoundTag();feedstock.forEach(feed::putInt);t.put("Feedstock",feed);
        for(int i=0;i<9;i++)t.put("Recovery"+i,recovery.getItem(i).saveOptional(reg));t.putInt("Energy",energy);t.putInt("Burn",burn);t.putInt("Progress",progress);t.putInt("Tin",tin);t.putInt("Stock",stock);t.putInt("DisassemblyNanites",disassemblyNanites);if(kind()==Industry.Kind.RACK){t.putDouble("RackHeat",heat);t.putInt("RackWarmup",warmup);t.putInt("ThermalMode",thermalMode);t.putBoolean("ThermalPaused",thermalPaused);}t.putString("Material",material);t.put("Liquid",liquid.writeToNBT(reg,new CompoundTag()));
        for(int i=0;i<9;i++)t.put("Slot"+i,inventory.getItem(i).saveOptional(reg));
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.loadAdditional(t,reg);
        if(t.getBoolean("TankVisual")){syncedTankFill=Math.clamp(t.getInt("Fill"),0,64);syncedTankKey=t.getString("Resource");return;}
        if(kind()==Industry.Kind.RESEARCH){research.loadLegacy(t.getCompound(t.getBoolean("DriveStorageV1")?"ResearchMigration":"Research"));research.computeRemainder=t.contains("ResearchWorkRemainder")?Math.clamp(t.getInt("ResearchWorkRemainder"),0,119999):20*Math.clamp(t.getInt("ResearchRemainder"),0,5999);}if(isCore())logistics.load(t.getCompound("Logistics"),reg);
        needsMigration=!t.getBoolean("MachineSlotsV2")&&slotCount(kind())>0;
        String saved=t.getString("CoreName");if(!saved.isBlank())coreName=saved.substring(0,Math.min(24,saved.length()));
        feedstock.clear();CompoundTag feed=t.getCompound("Feedstock");for(String id:feed.getAllKeys()){int n=MaterialRecipes.migrated(feed.getInt(id),t.getBoolean("MaterialUnitsV2"),4096);if(n>0)feedstock.merge(MaterialRecipes.normalize(id),n,Integer::sum);}
        for(int i=0;i<9;i++)recovery.setItem(i,ItemStack.parseOptional(reg,t.getCompound("Recovery"+i)));energy=Math.clamp(t.getInt("Energy"),0,ENERGY_CAP);burn=Math.clamp(t.getInt("Burn"),0,1600);progress=Math.clamp(t.getInt("Progress"),0,FAB_TICKS);tin=Math.clamp(t.getInt("Tin"),0,TIN_CAP);
        disassemblyNanites=Math.clamp(t.getInt("DisassemblyNanites"),0,BUFFER);material=t.getString("Material");liquid.readFromNBT(reg,t.getCompound("Liquid"));heat=Math.clamp(t.getDouble("RackHeat"),0,100);warmup=Math.clamp(t.getInt("RackWarmup"),0,ThermalModel.WARMUP);thermalMode=Math.clamp(t.getInt("ThermalMode"),0,2);thermalPaused=t.getBoolean("ThermalPaused");
        if(tank()){
            // v0.6.6 nanite tanks stored stock with an empty Material field.
            if(t.getInt("Stock")>0&&material.isEmpty())material=NANITE_RESOURCE;
            stock=Math.clamp(material.startsWith("!")?t.getInt("Stock"):MaterialRecipes.migrated(t.getInt("Stock"),t.getBoolean("MaterialUnitsV2"),4096),0,capacity(material));
            if(stock==0)material="";
        }else stock=Math.clamp(t.getInt("Stock"),0,BUFFER);
        for(int i=0;i<9;i++)inventory.setItem(i,ItemStack.parseOptional(reg,t.getCompound("Slot"+i)));
    }
}



