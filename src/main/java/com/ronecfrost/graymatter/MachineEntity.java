package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public final class MachineEntity extends BlockEntity implements IEnergyStorage {
    static final int ENERGY_CAP=64000, FAB_COST=40, FAB_TICKS=100, BATCH=128, TIN_CAP=32768, NANITE_CAP=1000000, MAT_CAP=4096, BUFFER=8192;
    private int energy,burn,progress,tin,stock;
    static final String NANITE_RESOURCE="!nanites", MIXED_RESOURCE="!mixed";
    private String material="";
    final SimpleContainer inventory=new SimpleContainer(9){
        @Override public void setChanged(){super.setChanged();MachineEntity.this.setChanged();}
        @Override public boolean stillValid(Player p){return level!=null&&level.getBlockEntity(worldPosition)==MachineEntity.this&&p.distanceToSqr(worldPosition.getX()+.5,worldPosition.getY()+.5,worldPosition.getZ()+.5)<=64;}
    };
    private final IItemHandler inventoryHandler=new InvWrapper(inventory);
    public MachineEntity(BlockPos pos,BlockState state){super(Industry.ENTITY.get(),pos,state);}
    Industry.Kind kind(){return ((MachineBlock)getBlockState().getBlock()).kind;}
    private boolean gen(){return kind()==Industry.Kind.BURNER||kind()==Industry.Kind.CREATIVE_BURNER;}
    private boolean fab(){return kind()==Industry.Kind.FABRICATOR||kind()==Industry.Kind.CREATIVE_FABRICATOR;}
    private boolean tank(){return kind()==Industry.Kind.NANITE_TANK||kind()==Industry.Kind.MATERIAL_TANK;}
    private boolean creative(){return kind()==Industry.Kind.CREATIVE_BURNER||kind()==Industry.Kind.CREATIVE_CORE||kind()==Industry.Kind.CREATIVE_FABRICATOR;}
    IEnergyStorage energyCapability(){return gen()||fab()||kind()==Industry.Kind.RACK||kind()==Industry.Kind.CORE?this:null;}
    IItemHandler itemCapability(){return kind()==Industry.Kind.PORT?portItems:kind()==Industry.Kind.BURNER||kind()==Industry.Kind.FABRICATOR||kind()==Industry.Kind.RACK?inventoryHandler:null;}
    @Override public boolean canReceive(){return !gen()&&!creative()&&(fab()||kind()==Industry.Kind.RACK||kind()==Industry.Kind.CORE);}
    @Override public boolean canExtract(){return gen();}
    @Override public int getEnergyStored(){return kind()==Industry.Kind.CREATIVE_BURNER?ENERGY_CAP:energy;}
    @Override public int getMaxEnergyStored(){return ENERGY_CAP;}
    @Override public int receiveEnergy(int amount,boolean simulate){int n=canReceive()?Math.max(0,Math.min(amount,ENERGY_CAP-energy)):0;if(!simulate&&n>0){energy+=n;setChanged();}return n;}
    @Override public int extractEnergy(int amount,boolean simulate){int n=canExtract()?Math.max(0,Math.min(amount,getEnergyStored())):0;if(!simulate&&n>0&&!creative()){energy-=n;setChanged();}return n;}
    private int find(java.util.function.Predicate<ItemStack> predicate){for(int i=0;i<inventory.getContainerSize();i++)if(!inventory.getItem(i).isEmpty()&&predicate.test(inventory.getItem(i)))return i;return -1;}
    private void take(int i){inventory.removeItem(i,1);}
    void tick(){
        if(gen()){
            if(!creative()&&energy<=ENERGY_CAP-20){
                if(burn==0){int i=find(s->s.is(Items.COAL)||s.is(Items.CHARCOAL));if(i>=0){take(i);burn=1600;}}
                if(burn>0){burn--;energy+=20;setChanged();}
            }
            int budget=creative()?Integer.MAX_VALUE:Math.min(80,energy);
            for(Direction d:Direction.values()){
                if(budget<=0)break;var dest=worldPosition.relative(d);
                if(!level.hasChunkAt(dest))continue;
                IEnergyStorage e=level.getCapability(Capabilities.EnergyStorage.BLOCK,dest,d.getOpposite());
                if(e!=null&&e.canReceive()){int sent=e.receiveEnergy(Math.min(budget,creative()?ENERGY_CAP:80),false);extractEnergy(sent,false);budget-=sent;}
            }
        }
        if(fab()){
            if(creative())stock=BUFFER;
            else {
                if(tin<TIN_CAP-BATCH){int i=find(s->Industry.inTag(s,"ingots/tin"));if(i>=0&&tin==0){take(i);tin=TIN_CAP;setChanged();}}
                if(progress==0&&tin>=BATCH&&stock<=BUFFER-BATCH&&energy>=FAB_COST){
                    int i=find(s->s.is(Items.COAL)||s.is(Items.CHARCOAL));
                    if(i>=0){take(i);progress=1;setChanged();}
                }
                if(progress>0&&energy>=FAB_COST){
                    energy-=FAB_COST;
                    if(progress++>=FAB_TICKS){progress=0;tin-=BATCH;stock+=BATCH;}
                    setChanged();
                }
            }
            if(stock>0)for(Direction d:Direction.values()){
                var pos=worldPosition.relative(d);if(!level.hasChunkAt(pos))continue;
                if(level.getBlockEntity(pos) instanceof MachineEntity port&&port.kind()==Industry.Kind.PORT){
                    int n=port.insertNanites(Math.min(stock,128));if(!creative()&&n>0){stock-=n;setChanged();}
                }
            }
        }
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
                if(cell.level.getBlockEntity(pos) instanceof MachineEntity next&&next.tank())pending.add(next);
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
    boolean hasStock(){return stock>0;}
    private String resource(){return stock>0?(material.isEmpty()?NANITE_RESOURCE:material):"";}
    private static String type(List<MachineEntity> cells){
        String id="";
        for(var c:cells)if(c.stock>0){
            String r=c.resource();
            if(!id.isEmpty()&&!id.equals(r))return MIXED_RESOURCE;
            id=r;
        }
        return id;
    }
    private static int units(List<MachineEntity> cells,String id){
        return cells.stream().filter(c->c.resource().equals(id)).mapToInt(c->c.stock).sum();
    }
    private static int capacity(String id){return NANITE_RESOURCE.equals(id)?NANITE_CAP:MAT_CAP;}
    private TankNetwork selectInsert(String id){
        TankNetwork empty=null;
        for(var n:networks()){
            if(n.truncated())continue; // fail closed rather than mix unseen contents of oversized networks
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
        for(var c:n.cells()){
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
        for(var c:n.cells()){
            if(!c.resource().equals(id))continue;
            int take=Math.min(remaining,c.stock);
            if(take>0&&!simulate){c.stock-=take;if(c.stock==0)c.material="";c.setChanged();}
            remaining-=take;if(remaining==0)break;
        }
        return amount-remaining;
    }
    int insertNanites(int amount){return insertStock(NANITE_RESOURCE,amount,false);}
    int withdrawNanites(int amount){return withdrawStock(NANITE_RESOURCE,amount,false);}
    private int insertMaterial(String id,int amount,boolean simulate){
        return id.isEmpty()||id.startsWith("!")?0:insertStock(id,amount,simulate);
    }
    private int withdrawMaterial(String id,int amount,boolean simulate){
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
        if(id.equals(MIXED_RESOURCE))return "Mixed contents; withdraw or separate tanks";
        if(id.isEmpty())return "Empty | "+cells.size()+" tank(s) | 1,000,000 N or 4,096 items per cell"+(n.truncated()?" | network too large":"");
        return (id.equals(NANITE_RESOURCE)?"Nanites":id)+": "+units(cells,id)+" / "+(long)cells.size()*capacity(id)+" | "+cells.size()+" tank(s)"+(n.truncated()?" | network too large":"");
    }
    private static ItemStack item(String id,int count){
        ResourceLocation key=ResourceLocation.tryParse(id);
        if(key==null||count<=0)return ItemStack.EMPTY;
        Item i=BuiltInRegistries.ITEM.get(key);return i==Items.AIR?ItemStack.EMPTY:new ItemStack(i,Math.min(count,i.getDefaultMaxStackSize()));
    }
    private final IItemHandler portItems=new IItemHandler(){
        public int getSlots(){return 1;}
        public ItemStack getStackInSlot(int slot){if(slot!=0)return ItemStack.EMPTY;String id=availableMaterial();var n=selectWithdraw(id);return n==null?ItemStack.EMPTY:item(id,units(n.cells(),id));}
        public int getSlotLimit(int slot){return slot==0?64:0;}
        public boolean isItemValid(int slot,ItemStack stack){return slot==0&&ResourceTankItem.validMaterial(stack);}
        public ItemStack insertItem(int slot,ItemStack stack,boolean sim){
            if(!isItemValid(slot,stack))return stack;
            int n=insertMaterial(ResourceTankItem.key(stack),stack.getCount(),sim);return n==stack.getCount()?ItemStack.EMPTY:stack.copyWithCount(stack.getCount()-n);
        }
        public ItemStack extractItem(int slot,int amount,boolean sim){
            ItemStack s=getStackInSlot(slot);if(s.isEmpty()||amount<=0)return ItemStack.EMPTY;
            int n=withdrawMaterial(ResourceTankItem.key(s),Math.min(amount,s.getCount()),sim);return s.copyWithCount(n);
        }
    };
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
            int n=insertMaterial(ResourceTankItem.key(stack),stack.getCount(),false);if(n>0)stack.shrink(n);
        }else if(stack.isEmpty()&&deposit){
            ItemStack out=portItems.extractItem(0,64,false);if(!out.isEmpty()&&!p.getInventory().add(out))p.drop(out,false);
        }
        p.displayClientMessage(Component.literal(status()),true);
    }
    String status(){
        return switch(kind()){
            case BURNER -> "Coal burner | "+energy+" FE | "+burn+" burn ticks";
            case CREATIVE_BURNER -> "Creative power | unlimited FE";
            case FABRICATOR -> "Fabricator | "+stock+" N | "+tin+" tin capacity | "+energy+" FE";
            case CREATIVE_FABRICATOR -> "Creative fabricator | unlimited nanites";
            case CORE -> "Tier 1 Core | "+energy+" FE | "+worldPosition.toShortString();
            case CREATIVE_CORE -> "Creative Core | all programs available";
            case RACK -> {int cpu=0,mem=0;for(int i=0;i<9;i++){ItemStack s=inventory.getItem(i);if(s.is(Industry.PARTS.get("tier1_processor").get()))cpu+=s.getCount();if(s.is(Industry.PARTS.get("tier1_memory").get()))mem+=s.getCount();}yield "Rack | "+Math.min(4,cpu)+"/4 CPU | "+Math.min(4,mem)+"/4 RAM | "+Math.min(4,Math.min(cpu,mem))+" paired";}
            case NANITE_TANK, MATERIAL_TANK -> "Universal Tank | "+describeNetwork(connected(this));
            case PORT -> {var ns=networks();yield ns.isEmpty()?"Port | No adjacent tank":"Port | "+String.join(" ; ",ns.stream().map(MachineEntity::describeNetwork).toList());}
        };
    }
    @Override protected void saveAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.saveAdditional(t,reg);t.putInt("Energy",energy);t.putInt("Burn",burn);t.putInt("Progress",progress);t.putInt("Tin",tin);t.putInt("Stock",stock);t.putString("Material",material);
        for(int i=0;i<9;i++)t.put("Slot"+i,inventory.getItem(i).saveOptional(reg));
    }
    @Override protected void loadAdditional(CompoundTag t,HolderLookup.Provider reg){
        super.loadAdditional(t,reg);energy=Math.clamp(t.getInt("Energy"),0,ENERGY_CAP);burn=Math.clamp(t.getInt("Burn"),0,1600);progress=Math.clamp(t.getInt("Progress"),0,FAB_TICKS);tin=Math.clamp(t.getInt("Tin"),0,TIN_CAP);
        material=t.getString("Material");
        if(tank()){
            // v0.6.6 nanite tanks stored stock with an empty Material field.
            if(t.getInt("Stock")>0&&material.isEmpty())material=NANITE_RESOURCE;
            stock=Math.clamp(t.getInt("Stock"),0,capacity(material));
            if(stock==0)material="";
        }else stock=Math.clamp(t.getInt("Stock"),0,BUFFER);
        for(int i=0;i<9;i++)inventory.setItem(i,ItemStack.parseOptional(reg,t.getCompound("Slot"+i)));
    }
}
