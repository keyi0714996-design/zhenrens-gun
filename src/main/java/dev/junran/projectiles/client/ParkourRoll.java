package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** ParCool owns the root spin, timing and limbs touching the ground. Carry
 * the rendered prop and its existing contacts as one rigid transform. */
final class ParkourRoll {
    private final PartPose torso,head,left,right;
    ParkourRoll(PlayerModel<?> m){
        torso=m.body.storePose();head=m.head.storePose();
        left=m.leftArm.storePose();right=m.rightArm.storePose();
    }
    private static float angle(float from,float to,float t){
        return from+t*Mth.wrapDegrees((to-from)*Mth.RAD_TO_DEG)*Mth.DEG_TO_RAD;
    }
    private static void blend(ModelPart part,PartPose base,float t){
        if(t>=1){part.loadPose(base);return;}
        part.setPos(Mth.lerp(t,part.x,base.x),Mth.lerp(t,part.y,base.y),Mth.lerp(t,part.z,base.z));
        part.setRotation(angle(part.xRot,base.xRot,t),angle(part.yRot,base.yRot,t),angle(part.zRot,base.zRot,t));
    }
    void restore(PlayerModel<?> m,float t){
        blend(m.body,torso,t);blend(m.head,head,t);
        blend(m.leftArm,left,t);blend(m.rightArm,right,t);
        m.hat.copyFrom(m.head);m.jacket.copyFrom(m.body);
        m.leftSleeve.copyFrom(m.leftArm);m.rightSleeve.copyFrom(m.rightArm);
    }
    private Vector3f shoulder(int side, Quaternionf pivot,PlayerArmRig.Joint original,float t){
        var joint=new Vector3f(side*5,2,0).rotate(pivot).add(torso.x,torso.y,torso.z);
        if(original!=null)joint.lerp(original.shoulder(),1-t);
        return joint;
    }
    private static void arm(PlayerModel<?> m,PlayerArmRig arms,boolean isLeft,Vector3f shoulder,Vector3f hand,Vector3f pole){
        arms.faceGrip(isLeft,new Vector3f(isLeft?-1:1,0,0),PlayerArmRig.Wrist.GRIP);
        arms.pose(isLeft,shoulder,hand,pole,isLeft?m.leftArm:m.rightArm,isLeft?m.leftSleeve:m.rightSleeve,1.1f);
    }
    // Keep the optional API out of the ordinary player renderer's linkage.
    static final class SkinRoot {
        static Quaternionf inverse(LivingEntity actor){
            if(!(actor instanceof com.alrex.parcool.client.animation.system.IPlayerAnimatorHolder holder))return new Quaternionf();
            var animator=holder.getParCoolPlayerAnimator();
            if(animator.cancelPlayerModelRotation())return new Quaternionf();
            var blend=animator.getCurrentTransformation();
            if(blend==null)return new Quaternionf();
            var root=blend.transformation().transforms().get(com.alrex.parcool.client.animation.system.AnimatableModelPart.BODY);
            if(root==null)return new Quaternionf();
            if(!blend.isOverwriting())root=com.alrex.parcool.client.animation.system.data.Transform.NO_TRANSFORMATION.morph(root,blend.blendFactor(),true);
            var q=root.rotation();
            // PlayerRenderer applies scale(-1,-1,1) between BODY and the skin.
            return new Quaternionf(q.x(),q.y(),-q.z(),q.w()).normalize();
        }
    }
    private static void relocate(CommonGunPose.Frame frame,Vector3f target,Quaternionf rotation){
        frame.gun().set(new Matrix4f().translation(new Vector3f(target).div(16)).rotate(rotation)
                .translate(new Vector3f(frame.grip()).div(-16)).mul(frame.gun()));
        frame.support().sub(frame.grip()).rotate(rotation).add(target);
        frame.grip().set(target);
    }
    boolean slide(PlayerModel<?> m,PlayerArmRig arms,LivingEntity actor,CommonGunPose.Frame f){
        if(f==null||f.gunHand()!=ParkourBridge.slideHand(actor)||!f.gun().isFinite())return false;
        var main=ShieldCarry.arm(actor,f.gunHand());
        boolean l=main==HumanoidArm.LEFT;
        var inverse=SkinRoot.inverse(actor);
        if(!inverse.isFinite())return false;
        var base=l?left:right;
        var other=l?right:left;
        var origin=new Vector3f(base.x,base.y,base.z);
        var solved=arms.joint(l);
        var target=new Vector3f(f.grip()).sub(solved!=null?solved.shoulder():origin).rotate(inverse).add(origin);
        relocate(f,target,inverse);
        restore(m,1);
        arms.useCurvedArms(true);
        arm(m,arms,l,origin,target,new Vector3f(l?.5f:-.5f,1,.28f).rotate(inverse));
        arms.showOnly(main);
        var balance=PairGunPose.frame(actor,main.getOpposite(),actor.getOffhandItem());
        if(balance!=null&&balance!=f){
            var wrist=new Vector3f(0,10,0).rotate(new Quaternionf().rotationZYX(other.zRot,other.yRot,other.xRot))
                    .add(other.x,other.y,other.z);
            relocate(balance,wrist,new Quaternionf(inverse).rotateY(l?.7f:-.7f));
        }
        return true;
    }
    boolean fold(PlayerModel<?> m,PlayerArmRig arms,LivingEntity actor,CommonGunPose.Frame f,float t){
        if(f==null)return false;
        var geo=GeoGunModel.create(GunResource.compute(f.stack()).getModel());
        if(geo==null)return false;
        var scale=f.gun().getScale(new Vector3f()).mul(16);
        var box=WeaponSizes.hull(geo);
        float length=WeaponSizes.heldSpan(f.stack(),geo)*scale.z;
        float width=box==null?0:(box.max().x-box.min().x)*scale.x;
        if(!scale.isFinite()||!Float.isFinite(length)||!Float.isFinite(width))return false;
        var main=ShieldCarry.arm(actor,f.gunHand());
        boolean l=main==HumanoidArm.LEFT;
        int s=l?1:-1;
        var family=CommonGunPose.family(f.stack());
        boolean bulky=family==GunHandling.SUPPORT||family==GunHandling.SPECIAL_HEAVY
                ||family==GunHandling.HANDHELD_LAUNCHER||CrematorCarry.supports(f.stack())||length>=27||width>=5;
        boolean bow=GunHandling.nativeBow(f.stack());
        boolean shortItem=bow||!bulky&&(family==GunHandling.SIDEARM||length>0&&length<=13);
        var span=new Vector3f(f.support()).sub(f.grip());
        if(!shortItem&&(!span.isFinite()||span.lengthSquared()<.001f))return false;
        var pivot=new Quaternionf().rotationZYX(torso.zRot,torso.yRot,torso.xRot);
        // Long and wide models occupy the outer flank, with the leading end
        // lower. A short prop keeps the other arm free for the native animation.
        float half=shortItem?0:Math.clamp(span.length()*.46f,2f,5.3f);
        int side=ParkourBridge.rollSide(actor);
        float clearance=bulky?Math.clamp(width*.23f,.85f,1.8f):0;
        var destination=shortItem?new Vector3f(s*3.2f,5.6f,-4.6f)
                :bulky?new Vector3f(s*(half+1.6f),4.9f,-5.1f-clearance)
                :new Vector3f(s*half,7.3f,-5.2f);
        var target=new Vector3f(-s,bulky?.32f:-.39f,-.09f);
        if(side!=0&&!shortItem){
            // When rolling over the support side, a wide prop carried across
            // the chest sweeps through the floor. Fold it down the outside of
            // the torso instead, letting both hands follow the same rotation.
            target.set(-s*(bulky?.76f:.6f),bulky?.1f:-.18f,-.72f);
            destination.set(s*(half+1.1f)-side*.55f,bulky?5:6.4f,-3.2f-clearance*.45f);
            if(bulky&&side!=s){
                target.set(-s*.04f,1,.06f);
                destination.set(s*5.6f,-5.3f,-5.6f-clearance);
            }
        }
        if(bow)destination.set(s*4.5f,6.1f,-5.1f);
        destination.rotate(pivot).add(torso.x,torso.y,torso.z);
        target.normalize().rotate(pivot);
        var rotation=bow?new Quaternionf(pivot).rotateY(s*.38f).rotateZ(s*.16f):shortItem?new Quaternionf(pivot).rotateY(s*1.04f).rotateZ(s*.32f)
                :new Quaternionf().rotationTo(new Vector3f(span).normalize(),target);
        var a=shoulder(s,pivot,arms.joint(l),t);
        var b=shoulder(-s,pivot,arms.joint(!l),t);
        var turn=new Quaternionf().slerp(rotation,t);
        var palm=new Vector3f(f.grip()).lerp(destination,t);
        var end=new Vector3f(span).rotate(turn).add(palm);
        // Project the whole prop into both arms' reach, including in-between
        // frames. Correcting the two hands separately would break contact.
        var move=new Vector3f();
        for(int i=0;i<6;i++){
            PlayerArmRig.bringWithinReach(move,palm,a);
            if(!shortItem)PlayerArmRig.bringWithinReach(move,end,b);
        }
        palm.add(move);end.add(move);
        if(!palm.isFinite()||!end.isFinite()||palm.distance(a)>11.39f||!shortItem&&end.distance(b)>11.39f)return false;
        var matrix=new Matrix4f().translation(new Vector3f(palm).div(16)).rotate(turn)
                .translate(new Vector3f(f.grip()).div(-16)).mul(f.gun());
        if(!matrix.isFinite())return false;
        f.gun().set(matrix);f.grip().set(palm);f.support().set(end);
        restore(m,t);
        arms.useCurvedArms(true);
        arm(m,arms,l,a,palm,new Vector3f(s*.5f,1,.32f).rotate(pivot));
        if(shortItem)arms.showOnly(main);
        else arm(m,arms,!l,b,f.support(),new Vector3f(-s*.52f,1,.32f).rotate(pivot));
        return true;
    }
}
