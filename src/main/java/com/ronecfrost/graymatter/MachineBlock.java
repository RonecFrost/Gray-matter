package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public class MachineBlock extends Block implements EntityBlock {
    static final EnumMap<Direction,BooleanProperty> SIDES=new EnumMap<>(Direction.class);
    static {for(Direction d:Direction.values())SIDES.put(d,BooleanProperty.create(d.getName()));}
    final Industry.Kind kind;
    MachineBlock(Industry.Kind kind,Properties props){
        super(props);this.kind=kind;
        BlockState s=stateDefinition.any();for(var p:SIDES.values())s=s.setValue(p,false);registerDefaultState(s);
    }
    public static boolean joinedSide(BlockState state,Direction face){return state.hasProperty(SIDES.get(face))&&state.getValue(SIDES.get(face));}
    boolean tank(){return Industry.isTank(kind);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){for(var p:SIDES.values())b.add(p);}
    private boolean connects(BlockState s){return tank()&&s.getBlock() instanceof MachineBlock other&&other.tank()&&((kind==Industry.Kind.NANITE_TANK||kind==Industry.Kind.MATERIAL_TANK)&&(other.kind==Industry.Kind.NANITE_TANK||other.kind==Industry.Kind.MATERIAL_TANK));}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){
        BlockState s=defaultBlockState();for(Direction d:Direction.values())s=s.setValue(SIDES.get(d),connects(c.getLevel().getBlockState(c.getClickedPos().relative(d))));return s;
    }
    @Override public BlockState updateShape(BlockState s,Direction d,BlockState neighbor,LevelAccessor l,BlockPos pos,BlockPos other){
        return tank()?s.setValue(SIDES.get(d),connects(neighbor)):s;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState s){return new MachineEntity(pos,s);}
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t){
        if(l.isClientSide||t!=Industry.ENTITY.get())return null;
        if(tank())return (level,pos,state,be)->((MachineEntity)be).tickTankVisual();
        return (level,pos,state,be)->((MachineEntity)be).tick();
    }
    @Override protected ItemInteractionResult useItemOn(ItemStack stack,BlockState s,Level level,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit){
        if(!(level.getBlockEntity(pos) instanceof MachineEntity be))return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if(kind==Industry.Kind.CREATIVE_MATERIAL_TANK&&ResourceTankItem.validMaterial(stack)){
            if(!level.isClientSide){be.selectCreativeMaterial(stack);p.displayClientMessage(Component.literal(be.status()),true);}
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if(kind==Industry.Kind.PORT){
            // Ordinary clicks go to the actual menu. Sneak-use is a deliberate deposit shortcut.
            if(p.isShiftKeyDown()&&!stack.isEmpty()&&(stack.getItem() instanceof ReservoirItem||stack.getItem() instanceof ResourceTankItem||ResourceTankItem.validMaterial(stack))){
                if(!level.isClientSide)be.portUse(p,stack);return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if((kind==Industry.Kind.CORE||kind==Industry.Kind.CREATIVE_CORE)&&stack.getItem() instanceof ControllerItem){
            if(!level.isClientSide){if(ControllerItem.ready(stack)){ControllerItem.bind(stack,level,pos);p.displayClientMessage(Component.literal("Tablet linked to "+be.status()),true);}else p.displayClientMessage(Component.literal("Charge the tablet first"),true);}
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if(kind==Industry.Kind.FABRICATOR||kind==Industry.Kind.CREATIVE_FABRICATOR){
            if(stack.getItem() instanceof ReservoirItem r&&!r.unlimited){
                if(!level.isClientSide)be.fillReservoir(p,stack);return ItemInteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos pos,Player p,BlockHitResult h){
        if(level.isClientSide)return InteractionResult.SUCCESS;
        if(!(level.getBlockEntity(pos) instanceof MachineEntity be))return InteractionResult.PASS;
        
        if(tank()){
            p.displayClientMessage(Component.literal(be.status()),false);return InteractionResult.CONSUME;
        }
        be.migrateInventory();
        boolean recover=p.isShiftKeyDown()&&!be.recovery.isEmpty();
        p.openMenu(new SimpleMenuProvider((id,inv,player)->new MachineMenu(id,inv,kind,be,recover),recover?Component.literal("Recover old inventory"):getName()));
        return InteractionResult.CONSUME;
    }
    @Override protected java.util.List<ItemStack> getDrops(BlockState state,net.minecraft.world.level.storage.loot.LootParams.Builder builder){
        var drops=new ArrayList<>(super.getDrops(state,builder));
        if(tank()){
            var be=builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY);
            for(int i=0;i<drops.size();i++){
                ItemStack drop=drops.get(i);
                if(!drop.is(asItem()))continue;
                // Upgrade legacy material tanks to the standard universal tank when mined.
                if(kind==Industry.Kind.MATERIAL_TANK){
                    drop=new ItemStack(Industry.MACHINE_ITEMS.get(Industry.Kind.NANITE_TANK).get(),drop.getCount());
                    drops.set(i,drop);
                }
                if(be instanceof MachineEntity m&&m.hasStock())
                    BlockItem.setBlockEntityData(drop,Industry.ENTITY.get(),m.saveWithoutMetadata(builder.getLevel().registryAccess()));
            }
        }
        if(kind==Industry.Kind.DISASSEMBLER&&builder.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof MachineEntity m){
            var tag=m.saveWithoutMetadata(builder.getLevel().registryAccess());
            for(int i=0;i<9;i++){tag.remove("Slot"+i);tag.remove("Recovery"+i);}
            tag.putInt("Progress",0);
            for(var drop:drops)if(drop.is(asItem()))BlockItem.setBlockEntityData(drop,Industry.ENTITY.get(),tag);
        }
        return drops;
    }
    @Override protected void onRemove(BlockState s,Level level,BlockPos pos,BlockState next,boolean moving){
        if(!s.is(next.getBlock())&&!level.isClientSide&&level.getBlockEntity(pos) instanceof MachineEntity be){
            if(be.isCore())be.logistics.dropCargo(be);
            Containers.dropContents(level,pos,be.inventory);
            Containers.dropContents(level,pos,be.recovery);
        }
        super.onRemove(s,level,pos,next,moving);
    }
}


