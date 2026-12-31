package com.ronecfrost.graymatter;

/** Rates are HU/s; temperature is an abstract, persistent thermal stress (0–100). */
final class ThermalModel {
    static final double CPU_HEAT=10, FAN_COOLING=25, PASSIVE=5, MASS=20;
    static final int WARMUP=30;
    static final double[] RISING={.16,.10,.05,.025};
    private ThermalModel(){}
    static int airflow(boolean top,boolean left,boolean right,boolean front,boolean rear){
        return Math.max(0,100-(top?5:0)-(left&&right?15:left||right?5:0)-(front?25:0)-(rear?75:0));
    }
    static double cooling(int fans,int air){return (fans==0?PASSIVE:Math.clamp(fans,0,2)*FAN_COOLING)*air/100.0;}
    static double step(double temperature,double generated,double rising,double cooling){
        return Math.clamp(temperature+(generated+rising-cooling)/MASS,0,100);
    }
    static int state(double heat){return heat>=90?4:heat>=75?3:heat>=50?2:heat>=30?1:0;}
    static double cutoff(int mode){return mode==0?30:mode==1?75:101;}
    static double restart(int mode){return mode==0?15:55;}
}
