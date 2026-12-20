package com.ronecfrost.graymatter;
import java.math.BigDecimal;
/** Decimal megabytes are exact internal storage units; larger units are presentation only. */
public final class MemorySize {
    public static final int GB=1000, TIER1=8*GB;
    private MemorySize(){}
    public static String format(long mb){
        if(mb==Long.MAX_VALUE)return "Unlimited";
        if(mb<GB)return mb+" MB";
        if(mb<1_000_000L)return BigDecimal.valueOf(mb,3).stripTrailingZeros().toPlainString()+" GB";
        return BigDecimal.valueOf(mb,6).stripTrailingZeros().toPlainString()+" TB";
    }
}
