package dev.junran.projectiles;

import net.minecraft.world.phys.Vec3;

/** Shared launch/flight calculations; power is applied once by the native shot before this scale. */
public final class BowBallistics {
    private BowBallistics(){}
    public static double progress(double raw,int stop){return Math.min(net.minecraft.util.Mth.clamp(raw,0,1),net.minecraft.util.Mth.clamp(stop,5,10)/10.0);}
    public static Vec3 launch(Vec3 nativeVelocity,double scale){return nativeVelocity.scale(scale);}
    public static Vec3 advance(Vec3 velocity,double gravity,double drag,boolean water){
        return velocity.scale(water?.60:drag).add(0,-gravity*(water?.60:1),0);
    }
}
