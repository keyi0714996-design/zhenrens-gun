package dev.junran.projectiles.client;

import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.ShieldReloadPose;
import dev.junran.gunworkshop.WorkshopProne;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One palm constraint for the SH-32, shared by the empty-hand and pistol presentations. */
public final class ShieldCarry {
    private ShieldCarry(){}
    // The intact shield is 20.6898 source px high. The authored master is 1.25x that.
    // Map it to the 32px MC body in the same ratio as the 1.909 m Helldiver.
    private static final float BODY_PX_PER_M=32f/1.909f;
    public static final float SCALE=ShieldReloadPose.MODEL_SCALE;
    public static Vector3f grip(){return ShieldReloadPose.grip();}
    // A mirrored guide for the sideways first-person carry arc, not the physical handle.
    public static Vector3f carryAnchor(HumanoidArm arm){var g=grip();if(arm==HumanoidArm.LEFT)g.x=-g.x;return g;}
    public static Vector3f port(){return ShieldReloadPose.port();}
    // Original cha_avatar articulated left arm, in metres in the actor's torso frame
    // (left, down, back). The palm is halfway between the wrist and the first middle knuckle.
    private record Sample(Vector3f elbow,Vector3f palm){}
    private static Sample sample(float ex,float ey,float ez,float x,float y,float z){return new Sample(new Vector3f(ex,ey,ez),new Vector3f(x,y,z));}
    private static final Sample IDLE=sample(.1018f,.2770f,.0639f,.0836f,.2379f,-.2664f),
            CROUCH=sample(.1695f,.2425f,-.0603f,.1178f,.0746f,-.3428f),
            SPRINT=sample(.1586f,.2199f,-.1330f,.0427f,.2347f,-.4396f),
            GUARD=sample(.0975f,.2226f,-.1792f,-.1447f,.0674f,-.3442f);
    private record Blend(float age,float value){}
    private static final WeakHashMap<LivingEntity,Blend> blends=new WeakHashMap<>();
    public static float guard(LivingEntity p,InteractionHand hand,float partial){
        if(!BallisticShields.canRaise(p,hand)){blends.remove(p);return 0;}
        if(pairedShieldHand(p)==hand)return ShieldReloadPose.guard(p,hand,partial);
        float age=p.tickCount+partial;float goal=p.isUsingItem() && p.getUsedItemHand()==hand?1:0;
        var prev=blends.get(p);float v=prev==null || age<prev.age-1 || age-prev.age>6?goal:Mth.approach(prev.value,goal,Math.max(0,age-prev.age)*.26f);
        blends.put(p,new Blend(age,v));return (float)Mth.smoothstep(v);
    }
    public static InteractionHand standalone(LivingEntity p){
        if(WorkshopProne.lowered(p)){blends.remove(p);return null;}
        if(BallisticShields.usable(p,InteractionHand.MAIN_HAND) && !BallisticShields.reversePair(p))return InteractionHand.MAIN_HAND;
        if(BallisticShields.usable(p,InteractionHand.OFF_HAND) && !BallisticShields.paired(p))return InteractionHand.OFF_HAND;
        return null;
    }
    public static InteractionHand pairedShieldHand(LivingEntity p){
        if(WorkshopProne.lowered(p))return null;
        if(BallisticShields.paired(p))return InteractionHand.OFF_HAND;
        return BallisticShields.reversePair(p)?InteractionHand.MAIN_HAND:null;
    }
    public static HumanoidArm arm(LivingEntity p,InteractionHand hand){return hand==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();}
    public record Held(InteractionHand hand,ItemStack item,HumanoidArm arm,Vector3f palm,Quaternionf turn){}
    private static final WeakHashMap<LivingEntity,Held> held=new WeakHashMap<>();
    public static Held frame(LivingEntity p){return held.get(p);}
    public static void clear(LivingEntity p){held.remove(p);}
    /** The pin pull owns both wrists. Bind the lowered shield without posing the arm twice. */
    public static void followThrow(LivingEntity p,PlayerArmRig rig,InteractionHand hand){
        var item=p.getItemInHand(hand);
        if(!BallisticShields.isShield(item))return;
        var side=arm(p,hand);
        var joint=rig.joint(side==HumanoidArm.LEFT);
        if(joint==null)return;
        float s=side==HumanoidArm.LEFT?1:-1;
        var forearm=new Vector3f(joint.elbow()).sub(joint.palm());
        float flank=(float)Math.atan2(Math.max(.5f,forearm.z),s*forearm.x);
        var turn=new Quaternionf().rotateY(-s*Mth.clamp(flank,.78f,1.75f)).rotateZ(Mth.PI-s*.10f);
        held.put(p,new Held(hand,item,side,new Vector3f(joint.palm()),turn));
    }
    public static void pose(LivingEntity p,PlayerModel<?> model,PlayerArmRig rig,InteractionHand hand,Vector3f root,float partial){
        pose(p,model,rig,hand,root,partial,null);
    }
    public static void pose(LivingEntity p,PlayerModel<?> model,PlayerArmRig rig,InteractionHand hand,Vector3f root,float partial,ShieldReloadPose.Frame reload){
        var a=arm(p,hand);boolean left=a==HumanoidArm.LEFT;float s=left?1:-1,b=guard(p,hand,partial);
        if(reload==null)reload=ShieldReloadPose.sample(p,partial);
        if(reload==null && pairedShieldHand(p)==hand)reload=ShieldReloadPose.poseAtRest(p,hand,b,partial);
        if(reload!=null){
            var bash=dev.junran.gunworkshop.ShieldBash.motion(p,partial);
            if(bash!=null&&bash.guarded()&&pairedShieldHand(p)==null){
                model.body.yRot+=bash.shoulderTurn();model.jacket.copyFrom(model.body);
                root.rotateY(bash.shoulderTurn());
            }
            var turn=reload.turn();
            var palm=reload.palm();
            rig.faceGrip(left,new Vector3f(0,0,-1).rotate(turn),PlayerArmRig.Wrist.CLOSED_PALM);
            // With a free opposite hand the torso does not turn into the sweep.
            // Allow the last fraction of a pixel of reach only during the sweep.
            float limit=1.18f;
            if(reload.weight()>0 && bash!=null)
                limit=Mth.clamp((root.distance(palm)-.45f)/(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP),limit,1.24f);
            var pole=rig.behindShield(root,palm,reload.pole(),new Vector3f(0,0,1).rotate(turn),limit);
            rig.pose(left,root,palm,pole,left?model.leftArm:model.rightArm,left?model.leftSleeve:model.rightSleeve,limit);
            held.put(p,new Held(hand,p.getItemInHand(hand),a,new Vector3f(palm),new Quaternionf(turn)));
            return;
        }
        var rest=p.isSprinting()?SPRINT:p.isCrouching()?CROUCH:IDLE;
        // Radius of the MC head and the real shoulder centre differ from the diver's. Keep the
        // source elbow bend; slide the raised palm just enough to put the port at the near eye.
        float yaw=Mth.clamp(model.head.yRot,-1.1f,1.1f),pitch=Mth.clamp(model.head.xRot,-.92f,.92f);
        var tracking=new Quaternionf().rotateY(yaw*b).rotateX(pitch*b);
        var low=new Vector3f(rest.palm).mul(s*BODY_PX_PER_M,BODY_PX_PER_M,BODY_PX_PER_M).add(root);
        float flank=(float)Math.atan2(rest.elbow.z-rest.palm.z,rest.elbow.x-rest.palm.x);
        var carry=new Quaternionf().rotateY(-s*flank).rotateZ(Mth.PI-s*.10f);
        var high=new Quaternionf().rotateY(yaw).rotateX(pitch).rotateZ(Mth.PI);
        var eye=new Vector3f(0,-3.5f,-7.4f).rotate(highBody(yaw,pitch)).add(model.head.x,model.head.y,model.head.z);
        var highPalm=eye.add(grip().sub(port()).rotate(high));
        var target=low.lerp(highPalm,b);var rotation=carry.slerp(high,b);
        var pole=new Vector3f(rest.elbow).lerp(GUARD.elbow,b).mul(s,1,1).normalize().rotate(tracking);
        rig.faceGrip(left,new Vector3f(0,0,-1).rotate(rotation),PlayerArmRig.Wrist.CLOSED_PALM);
        pole=rig.behindShield(root,target,pole,new Vector3f(0,0,1).rotate(rotation),1.06f);
        rig.pose(left,root,target,pole,left?model.leftArm:model.rightArm,left?model.leftSleeve:model.rightSleeve,1.06f);
        // Bind the actual solved palm, including any reach clamp for an extreme head pitch.
        held.put(p,new Held(hand,p.getItemInHand(hand),a,new Vector3f(rig.joint(left).palm()),rotation));
    }
    private static Quaternionf highBody(float yaw,float pitch){return new Quaternionf().rotateY(yaw).rotateX(pitch);}
}
