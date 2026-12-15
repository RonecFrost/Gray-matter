package com.ronecfrost.graymatter;

import java.util.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Apply an explicit registered state value. Never edit the real nanomaterial's own properties. */
public final class StateBrush {
    private StateBrush(){}
    public static BlockState apply(BlockState state,String expression){
        int split=expression.indexOf('=');
        if(split<=0||split==expression.length()-1)return state;
        String name=expression.substring(0,split),value=expression.substring(split+1);
        for(Property<?> property:state.getProperties()){
            if(property.getName().equals(name))return set(state,property,value);
        }
        return state;
    }
    private static <T extends Comparable<T>> BlockState set(BlockState state,Property<T> p,String value){
        Optional<T> parsed=p.getValue(value);
        if(parsed.isEmpty())return state;
        BlockState result=state.setValue(p,parsed.get());
        return MimicBlock.supported(result)?result:state;
    }
    public static <T extends Comparable<T>> List<String> values(Property<T> property){
        return property.getPossibleValues().stream().map(property::getName).toList();
    }
}
