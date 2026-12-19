package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Anatomical measurements are in player-model pixels. Source locators use the baked gun's own coordinates. */
public record HeldWeaponRig(float length,float standingYaw,String stock,String tip,String top,String trigger,String forearm,
                            Stance standing,Stance prone) {
    public record Stance(float[] axis,float[] up,float[] offset,float shoulderLead,float[] mainElbow,float[] supportElbow,float groundDrop) {}
    public record Placement(Matrix4f gun,Vector3f main,Vector3f support) {}
    private static Vector3f locator(GeoGunModel model,String name) {
        var bone=model.getGlobalTransform(name);
        return bone==null ? null : bone.getTranslation(new Vector3f());
    }
    /** Models do not share stock names. Try the authored bone, then the source-standard
     *  locators, so a misnamed entry degrades to a usable rig instead of no rig at all. */
    private static Vector3f locator(GeoGunModel model,String name,String... fallbacks) {
        var found=locator(model,name);
        if(found!=null)return found;
        for(String next:fallbacks){
            if(next.equals(name))continue;
            found=locator(model,next);
            if(found!=null)return found;
        }
        return null;
    }
    static Matrix3f basis(Vector3f direction,Vector3f up) {
        var side=new Vector3f(up).cross(direction).normalize();
        return new Matrix3f().setColumn(0,side)
                .setColumn(1,new Vector3f(direction).cross(side)).setColumn(2,direction);
    }
    public static float bodyYaw(LivingEntity actor,float partial) {
        var profile=WorkshopPoses.profile(actor.getMainHandItem());
        float base=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
        if(profile==null || profile.heldRig()==null || actor.isSleeping() || actor.isSwimming() ||
                actor.isPassenger() || actor.isFallFlying())return base;
        float head=Mth.rotLerp(partial,actor.yHeadRotO,actor.yHeadRot);
        float side=actor.getMainArm()==HumanoidArm.RIGHT?1:-1;
        // In the source stance the support shoulder leads the trigger shoulder.
        float weight=(1-actor.getSwimAmount(partial))*(1-Mth.clamp(actor.walkAnimation.speed(partial),0,1));
        float authored=profile.heldRig().standingYaw*side;
        float composed=Mth.rotLerp(weight,base,head+authored);
        // Retain the authored shoulder lead; walk no longer restores the full head/arm twist.
        return composed+AimStance.turn(Mth.wrapDegrees(head+authored-composed),18f);
    }
    public Placement place(LivingEntity wearer,GeoGunModel model,Vector3f grip,float partial) {
        var butt=locator(model,stock,"root","thirdperson_hand");
        var muzzle=locator(model,tip,"muzzle_pos","flare","root");
        var upper=locator(model,top,"iron_view","sight","root");
        var rear=locator(model,trigger,"righthand_pos","thirdperson_hand");
        var rest=locator(model,forearm,"lefthand_pos","righthand_pos","thirdperson_hand");
        if(butt==null || muzzle==null || upper==null || rear==null || rest==null)return null;
        var from=new Vector3f(muzzle).sub(butt);
        float span=from.length();
        if(span<1e-5f || new Vector3f(upper).sub(butt).cross(from).lengthSquared()<1e-12f)return null;
        var local=basis(from.div(span),new Vector3f(upper).sub(butt));
        boolean low=wearer.getPose()==Pose.SWIMMING && !wearer.isSwimming();
        var stance=low?prone:standing;
        boolean left=wearer.getMainArm()==HumanoidArm.LEFT;
        float mirror=left?-1:1;
        var aim=new Vector3f(stance.axis);var up=new Vector3f(stance.up);var offset=new Vector3f(stance.offset);
        aim.x*=mirror;up.x*=mirror;offset.x*=mirror;
        float bodyYaw=bodyYaw(wearer,partial);
        float yaw=Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial,wearer.yHeadRotO,wearer.yHeadRot)-bodyYaw),-85,85)*Mth.DEG_TO_RAD;
        float pitch=Mth.lerp(partial,wearer.xRotO,wearer.getXRot())*Mth.DEG_TO_RAD;
        float crawl=wearer.getSwimAmount(partial);
        // Invert the vanilla model-space crawl rotation after aiming in standing coordinates.
        var turn=new Quaternionf().rotateX(-crawl*(Mth.HALF_PI+pitch)).rotateY(yaw).rotateX(pitch);
        var to=basis(aim.rotate(turn).normalize(),up.rotate(turn));
        var anchor=offset.rotate(turn).add(-5*mirror,2,0).div(16);
        var matrix=new Matrix4f().translation(anchor).mul(new Matrix4f(to.mul(local.transpose())))
                .scale(WeaponSizes.scale(wearer.getMainHandItem(),span,length/(16*span))).translate(-butt.x,-butt.y,-butt.z);
        SprintCarry.apply(wearer,wearer.getMainHandItem(),matrix,rear,partial);
        return new Placement(matrix,matrix.transformPosition(rear).mul(16),
                matrix.transformPosition(grip==null?rest:new Vector3f(grip)).mul(16));
    }
    public static void setTransform(PoseStack stack,Matrix4f matrix) {
        stack.last().pose().set(matrix);
        stack.last().normal().set(matrix).invert().transpose();
    }
}
