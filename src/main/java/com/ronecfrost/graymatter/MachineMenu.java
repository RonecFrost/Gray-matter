package com.ronecfrost.graymatter;

import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.*;

import java.util.EnumMap;

/** Server-owned inventory, with 32-bit telemetry split into two vanilla menu data slots. */
public final class MachineMenu extends AbstractContainerMenu {
    public static final int ENERGY=0,BURN=1,PROGRESS=2,TIN=3,NANITES=4,MATERIAL=5,CPU=6,MEMORY=7,ACTIVE=8,
        PORT_N=9,PORT_N_CAP=10,PORT_M=11,PORT_M_CAP=12,PORT_TYPE=13,CONNECTED=14,
        MATERIALS=15,NAME=31,CREATIVE_CPU=55,CREATIVE_MEMORY=56,COOLANT=57,COMPUTE=58,PORT_FLUID=59,PORT_FLUID_CAP=60,PORT_FLUID_TYPE=61,HEAT=62,HEATING=63,COOLING=64,AIRFLOW=65,RISING=66,THERMAL_MODE=67,THROTTLED=68,BROKEN_CPU=69,VALUES=70;
    public static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(net.minecraft.core.registries.Registries.MENU,GrayMatter.ID);
    public static final EnumMap<Industry.Kind,DeferredHolder<MenuType<?>,MenuType<MachineMenu>>> MENUS=new EnumMap<>(Industry.Kind.class);
    public static final DeferredHolder<MenuType<?>,MenuType<MachineMenu>> RECOVERY=TYPES.register("machine_recovery",()->new MenuType<>((id,p)->new MachineMenu(id,p,null,null,true),FeatureFlags.DEFAULT_FLAGS));
    static {
        for(var kind:Industry.Kind.values()){
            if(Industry.isTank(kind))continue;
            MENUS.put(kind,TYPES.register("machine_"+kind.name().toLowerCase(java.util.Locale.ROOT),()->new MenuType<>((id,p)->new MachineMenu(id,p,kind,null,false),FeatureFlags.DEFAULT_FLAGS)));
        }
    }
    public final Industry.Kind kind;
    public final boolean recovery;
    public final int rowsTop;
    final MachineEntity machine;
    private final Container contents;
    private final ContainerData data;
    private final int count;
    public MachineMenu(int id,Inventory player,Industry.Kind kind,MachineEntity machine,boolean recovery){
        super(recovery?RECOVERY.get():MENUS.get(kind).get(),id);
        this.kind=kind;this.machine=machine;this.recovery=recovery;
        contents=machine==null?new SimpleContainer(9):recovery?machine.recovery:machine.inventory;
        data=machine==null?new SimpleContainerData(VALUES*2):new ContainerData(){
            public int get(int i){int n=machine.menuValue(i/2);return i%2==0?n&65535:(n>>>16)&65535;}
            public void set(int i,int value){}
            public int getCount(){return VALUES*2;}
        };
        if(recovery){for(int i=0;i<9;i++)slot(i,8+i*18,25);}
        else switch(kind){
            case BURNER,CREATIVE_BURNER -> {slot(0,17,37);slot(1,78,37);}
            case RACK -> {for(int i=0;i<4;i++)slot(i,12,25+i*19);slot(4,9,112);slot(5,29,112);}
            case FABRICATOR,CREATIVE_FABRICATOR -> {slot(0,14,33);slot(1,51,33);slot(2,91,33);slot(3,132,33);slot(4,14,112);}
            case PORT -> {slot(0,46,80);slot(1,112,80);}
            case DISASSEMBLER -> {slot(0,12,36);slot(1,50,36);slot(2,88,36);slot(3,126,36);}
            default -> {}
        }
        count=slots.size();
        rowsTop=recovery?56:switch(kind){case FABRICATOR,CREATIVE_FABRICATOR->151;case DISASSEMBLER->132;case RACK->167;case PORT->120;case CORE,CREATIVE_CORE->96;default->93;};
        if(kind==Industry.Kind.RESEARCH&&!recovery){if(machine!=null)machine.pcOpened();return;}
        for(int row=0;row<3;row++)for(int col=0;col<9;col++)addSlot(new Slot(player,col+row*9+9,8+18*col,rowsTop+18*row));
        for(int col=0;col<9;col++)addSlot(new Slot(player,col,8+18*col,rowsTop+58));
        if(!recovery)addDataSlots(data);
    }
    private void slot(int index,int x,int y){
        addSlot(new Slot(contents,index,x,y){
            @Override public boolean mayPlace(ItemStack s){return !recovery&&MachineEntity.accepts(kind,index,s);}
            @Override public int getMaxStackSize(){return recovery?64:MachineEntity.slotLimit(kind,index);}
        });
    }
    public int value(int index){if(recovery)return 0;return (data.get(index*2)&65535)|((data.get(index*2+1)&65535)<<16);}
    public String coreName(){StringBuilder b=new StringBuilder();for(int i=0;i<24;i++){int c=value(NAME+i);if(c==0)break;b.append((char)c);}return b.toString();}
    @Override public void removed(Player player){super.removed(player);if(machine!=null&&kind==Industry.Kind.RESEARCH&&!recovery)machine.pcClosed();}
    @Override public boolean clickMenuButton(Player player,int id){
        if(machine!=null&&kind==Industry.Kind.RACK&&!recovery&&stillValid(player)&&id>=0&&id<=2){machine.setThermalMode(id);return true;}
        return false;
    }
    @Override public boolean stillValid(Player player){return machine==null||contents.stillValid(player);}
    @Override public ItemStack quickMoveStack(Player p,int index){
        if(index<0||index>=slots.size())return ItemStack.EMPTY;
        Slot slot=slots.get(index);if(!slot.hasItem())return ItemStack.EMPTY;
        ItemStack stack=slot.getItem(),original=stack.copy();
        if(index<count){if(!moveItemStackTo(stack,count,slots.size(),true))return ItemStack.EMPTY;}
        else {if(recovery||count==0||!moveItemStackTo(stack,0,count,false))return ItemStack.EMPTY;}
        if(stack.isEmpty())slot.setByPlayer(ItemStack.EMPTY);else slot.setChanged();
        if(stack.getCount()==original.getCount())return ItemStack.EMPTY;
        slot.onTake(p,stack);return original;
    }
}



