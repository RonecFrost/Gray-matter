package com.ronecfrost.graymatter;

import net.minecraft.util.StringRepresentable;

/** Saved route kinds. Reserved filter tokens distinguish utility routes from item filters. */
public enum ConduitType implements StringRepresentable {
    ITEMS("items","Item tube","",.1875), POWER("power","Power cable","!power",.09375),
    DATA("data","Data cable","!data",.078125), LIQUID("liquid","Liquid pipe","!liquid",.21875);
    public final String key,label,token;
    public final double radius;
    ConduitType(String key,String label,String token,double radius){this.key=key;this.label=label;this.token=token;this.radius=radius;}
    public String getSerializedName(){return key;}
    public static ConduitType of(String filter){for(var t:values())if(t!=ITEMS&&t.token.equals(filter))return t;return ITEMS;}
    public ResearchProject research(){return switch(this){case ITEMS->ResearchProject.NANOTUBES;case POWER->ResearchProject.POWER_CABLES;case DATA->ResearchProject.DATA_CABLES;case LIQUID->ResearchProject.LIQUID_PIPES;};}
}
