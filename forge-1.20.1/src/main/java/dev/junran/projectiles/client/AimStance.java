package dev.junran.projectiles.client;

/** Split view yaw between the body and the joints without changing the world aim direction. */
public final class AimStance {
    private AimStance() {}
    public static float turn(float relativeYaw, float headRoom){
        if(headRoom<=0)return relativeYaw;
        // As the look heads behind the player, finish the turn instead of retaining
        // an opposite 2 * headRoom snap when the view crosses the ±180° seam.
        float rear=net.minecraft.util.Mth.clamp((Math.abs(relativeYaw)-65f)/55f,0f,1f);
        return relativeYaw-local(relativeYaw,headRoom,headRoom*.45f)*(1-rear*rear*(3-2*rear));
    }
    public static final float SHIELD_YAW=16f;
    private static float local(float angle,float limit,float knee){
        float a=Math.abs(angle);
        if(a<=limit-knee)return angle;
        if(a>=limit+knee)return Math.copySign(limit,angle);
        float left=limit+knee-a;
        return Math.copySign(limit-left*left/(4*knee),angle);
    }
    static float localPitch(float pitch) { return local(pitch,58f,10f); }
    static float bend(float pitch, float weight){
        return net.minecraft.util.Mth.clamp(pitch*.34f,-.29f,.29f)*weight;
    }
}
