package dev.junran.gunworkshop.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.projectiles.client.WorkshopPoses;
import dev.junran.projectiles.client.PlayerArmRig;
import dev.junran.projectiles.client.GripContact;
import dev.junran.projectiles.client.CommonGunPose;
import dev.junran.projectiles.client.ShieldCarry;
import dev.junran.projectiles.client.TacticalBody;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerModel.class,remap=false)
abstract class WorkshopPlayerModelMixin implements PlayerArmRig.Holder {
    @Shadow @Final private boolean slim;
    @Shadow protected abstract Iterable<ModelPart> bodyParts();
    @Unique private PlayerArmRig workshop$segments;
    @Unique private boolean workshop$useSegments;
    @Unique private boolean workshop$plainTactical,workshop$crawlItem;
    @Unique private PartPose workshop$body,workshop$head,workshop$leftLeg,workshop$rightLeg;
    @Unique private PartPose workshop$plainLeft,workshop$plainRight;
    @Override public PlayerArmRig workshop$arms() { return workshop$useSegments?workshop$segments:null; }
    @Inject(method="bodyParts",at=@At("RETURN"),cancellable=true)
    private void workshop$skinParts(CallbackInfoReturnable<Iterable<ModelPart>> ci) {
        if(workshop$useSegments)ci.setReturnValue(workshop$segments.parts());
    }

    @Unique private HumanoidArm workshop$anchorArm;
    @Unique private PartPose workshop$anchor, workshop$moving;
    @Unique private ModelPart workshop$arm(HumanoidArm arm){
        var model=(PlayerModel<?>)(Object)this;
        return arm==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
    }
    @Unique private ModelPart workshop$main;
    @Unique private PartPose workshop$priorMain;
    @Unique private float workshop$priorMainScale;
    @Unique private ModelPart workshop$support;
    @Unique private PartPose workshop$prior;
    @Unique private float workshop$priorScale;
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void workshop$reset(LivingEntity actor,float walk,float stride,float age,float yaw,float pitch,CallbackInfo ci) {
        TacticalBody.reset((PlayerModel<?>)(Object)this);
        if(workshop$useSegments||workshop$plainTactical) {
            var model=(PlayerModel<?>)(Object)this;
            workshop$restore(model.body,workshop$body);workshop$restore(model.head,workshop$head);
            workshop$restore(model.leftLeg,workshop$leftLeg);workshop$restore(model.rightLeg,workshop$rightLeg);
            if(workshop$plainTactical){
                workshop$restore(model.leftArm,workshop$plainLeft);workshop$restore(model.rightArm,workshop$plainRight);
            }
        }
        workshop$plainTactical=false;workshop$crawlItem=false;
        workshop$useSegments=false;
        if(workshop$segments!=null)workshop$segments.useCurvedArms(false);
        if(workshop$main!=null) {
            workshop$main.loadPose(workshop$priorMain);
            workshop$main.yScale=workshop$priorMainScale;workshop$main=null;
        }
        if(workshop$support!=null) {
            workshop$support.loadPose(workshop$prior);
            workshop$support.yScale=workshop$priorScale;workshop$support=null;
        }
    }
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("TAIL"))
    private void workshop$pose(LivingEntity actor,float walk,float stride,float age,float yaw,float pitch,CallbackInfo ci) {
        workshop$anchorArm=null;workshop$anchor=null;ShieldCarry.clear(actor);
        boolean slide=dev.junran.projectiles.client.ParkourBridge.slideRig(actor);
        if(!slide&&dev.junran.projectiles.client.ParkourBridge.active(actor)&&!dev.junran.projectiles.client.ParkourBridge.foldGun(actor)){
            CommonGunPose.clear(actor);
            var model=(PlayerModel<?>)(Object)this;
            if(dev.junran.projectiles.client.ParkourBridge.climbHand(actor)!=null){
                workshop$body=model.body.storePose();workshop$head=model.head.storePose();
                workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
                workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
                workshop$plainTactical=true;
            }
            dev.junran.projectiles.client.ParkourBridge.carryArm(actor,model,age-actor.tickCount);
            return;
        }
        var mc=Minecraft.getInstance();
        if(!slide&&dev.junran.gunworkshop.client.MagazineHands.active(actor)){CommonGunPose.clear(actor);dev.junran.gunworkshop.client.MagazineHands.pose(actor,(PlayerModel<?>)(Object)this,age-actor.tickCount);return;}
        if(actor.isSleeping() || (!slide && actor.isSwimming()) || actor.isFallFlying() ||
                (actor==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson())) {CommonGunPose.clear(actor);return;}
        if(actor.getVehicle() instanceof dev.junran.projectiles.CableRider ride){
            CommonGunPose.clear(actor);
            var model=(PlayerModel<?>)(Object)this;
            workshop$body=model.body.storePose();workshop$head=model.head.storePose();
            workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
            if(workshop$segments==null)workshop$segments=new PlayerArmRig(model,slim,bodyParts());
            workshop$useSegments=true;
            dev.junran.projectiles.client.CablePose.apply(model,workshop$segments,actor,ride,age);
            return;
        }
        if(!slide&&dev.junran.gunworkshop.client.ThrowView.active(actor)){
            CommonGunPose.clear(actor);
            var model=(PlayerModel<?>)(Object)this;
            workshop$body=model.body.storePose();workshop$head=model.head.storePose();
            workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
            workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
            workshop$plainTactical=true;
            float partial=Mth.clamp(age-actor.tickCount,0,1);
            if(workshop$segments==null)workshop$segments=new PlayerArmRig(model,slim,bodyParts());
            workshop$segments.useCurvedArms(true);workshop$useSegments=true;
            dev.junran.gunworkshop.client.ThrowView.pose(actor,model,workshop$segments,partial);
            TacticalBody.heldPeek(actor,model,workshop$segments,partial);
            return;
        }
        var shieldHand=slide?null:ShieldCarry.standalone(actor);
        if(shieldHand!=null){
            CommonGunPose.clear(actor);var model=(PlayerModel<?>)(Object)this;
            if(workshop$segments==null)workshop$segments=new PlayerArmRig(model,slim,bodyParts());
            workshop$body=model.body.storePose();workshop$head=model.head.storePose();
            workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
            var side=ShieldCarry.arm(actor,shieldHand);var skin=side==HumanoidArm.LEFT?model.leftArm:model.rightArm;
            workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
            workshop$plainTactical=true;
            workshop$segments.useCurvedArms(true);workshop$segments.showOnly(side);workshop$useSegments=true;
            float partial=Mth.clamp(age-actor.tickCount,0,1);
            ShieldCarry.pose(actor,model,workshop$segments,shieldHand,new Vector3f(skin.x,skin.y,skin.z),partial);
            TacticalBody.heldPeek(actor,model,workshop$segments,partial);
            return;
        }
        if(CommonGunPose.applies(actor)) {
            var model=(PlayerModel<?>)(Object)this;
            if(workshop$segments==null)workshop$segments=new PlayerArmRig(model,slim,bodyParts());
            workshop$body=model.body.storePose();workshop$head=model.head.storePose();
            workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
            // A side-on pose may move the vanilla free-arm pivot as well as the
            // segmented arm. Don't let it leak into the next player or render pass.
            workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
            workshop$plainTactical=true;
            workshop$segments.useCurvedArms(true);
            float part=Mth.clamp(age-actor.tickCount,0,1);
            workshop$useSegments=CommonGunPose.pose(actor,model,workshop$segments,part,age);
            if(!slide)CommonGunPose.faceFrontCamera(actor,model,part);
            if(slide&&!workshop$useSegments)dev.junran.projectiles.client.ParkourBridge.carryArm(actor,model,age-actor.tickCount);
            return;
        }
        var pose=WorkshopPoses.sample(actor,actor.getMainHandItem(),Mth.clamp(age-actor.tickCount,0,1));
        if(pose==null){
            CommonGunPose.clear(actor);
            float partial=Mth.clamp(age-actor.tickCount,0,1);
            if(dev.junran.projectiles.client.TacticalBody.active(actor,partial)){
                var model=(PlayerModel<?>)(Object)this;
                workshop$body=model.body.storePose();workshop$head=model.head.storePose();
                workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
                workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
                workshop$plainTactical=true;
                if(TacticalBody.crawlArms(actor,partial)){
                    workshop$crawlItem=true;
                    if(workshop$segments==null)workshop$segments=new PlayerArmRig(model,slim,bodyParts());
                    workshop$segments.useCurvedArms(true);
                    workshop$useSegments=true;
                }
                TacticalBody.plain(actor,model,partial,workshop$arms());
            }
            return;
        }
        // Authored rigs keep their own carry interpolation while the same item is posed.
        CommonGunPose.clearFrame(actor);
        var model=(PlayerModel<?>)(Object)this;
        workshop$anchorArm=actor.getMainArm();
        float mirror=workshop$anchorArm==HumanoidArm.RIGHT?1:-1;
        boolean prone=actor.getPose()==net.minecraft.world.entity.Pose.SWIMMING && !actor.isSwimming();
        var idle=prone ? pose.profile().prone() : pose.profile().idle();
        float headPitch=prone ? Mth.clamp(pitch,-60,60)*Mth.DEG_TO_RAD : model.head.xRot;
        workshop$body=model.body.storePose();workshop$head=model.head.storePose();
        workshop$leftLeg=model.leftLeg.storePose();workshop$rightLeg=model.rightLeg.storePose();
        if(prone) {
            model.head.xRot=headPitch-Mth.HALF_PI;model.hat.copyFrom(model.head);
            if(pose.profile().proneLegs()!=null) {
                var left=pose.profile().proneLegs().get("l");var right=pose.profile().proneLegs().get("r");
                // Blend the rest pose out while crawling to preserve the vanilla stride.
                float weight=1-Mth.clamp(stride*3,0,1);
                workshop$leg(model.leftLeg,left,weight);
                workshop$leg(model.rightLeg,right,weight);
                model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
            }
        }
        if(pose.profile().heldRig()!=null && !actor.isPassenger()) {
            float part=Mth.clamp(age-actor.tickCount,0,1);
            model.head.yRot=Mth.wrapDegrees(Mth.rotLerp(part,actor.yHeadRotO,actor.yHeadRot)-
                    dev.junran.projectiles.client.HeldWeaponRig.bodyYaw(actor,part))*Mth.DEG_TO_RAD;
            model.hat.copyFrom(model.head);
        } else {
            float part=Mth.clamp(age-actor.tickCount,0,1);
            model.head.yRot-=CommonGunPose.aimTurn(actor,part)*Mth.DEG_TO_RAD;
            model.hat.copyFrom(model.head);
        }
        var rig=pose.profile().heldRig();
        var stanceRig=rig==null?null:(prone?rig.prone():rig.standing());
        boolean split=stanceRig!=null && stanceRig.mainElbow()!=null && stanceRig.supportElbow()!=null;
        workshop$plainLeft=model.leftArm.storePose();workshop$plainRight=model.rightArm.storePose();
        workshop$plainTactical=true;
        if(split && workshop$segments==null) workshop$segments=new PlayerArmRig(model,slim,bodyParts());
        workshop$useSegments=split;
        float subTick=Mth.clamp(age-actor.tickCount,0,1);
        var bodyMotion=split?TacticalBody.begin(actor,model,subTick):null;
        if(bodyMotion!=null&&bodyMotion.low()>0){
            model.head.xRot=Mth.clamp(pitch,-60,60)*Mth.DEG_TO_RAD-bodyMotion.low()*Mth.HALF_PI;
            model.hat.copyFrom(model.head);
        }
        if(split && bodyMotion==null && !actor.isPassenger() && !actor.isCrouching()) {
            float still=1-Mth.clamp(stride*3,0,1);
            if(prone) {
                model.body.z+=1.3f*still;model.body.xRot-=.14f*still;
                model.head.z+=1.55f*still;model.head.y-=.35f*still;
            } else {
                model.body.xRot+=.09f*still;model.head.z-=.4f*still;
                float stagger=mirror*still;
                model.leftLeg.z-=.85f*stagger;model.rightLeg.z+=.85f*stagger;
                model.leftLeg.xRot-=.10f*stagger;model.rightLeg.xRot+=.10f*stagger;
            }
            model.hat.copyFrom(model.head);model.jacket.copyFrom(model.body);
            model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
        }
        boolean reload=com.atsuishio.superbwarfare.data.gun.GunData.from(actor.getMainHandItem()).reloading();
        for(boolean main:new boolean[]{true,false}) {
            var arm=workshop$arm(main?workshop$anchorArm:workshop$anchorArm.getOpposite());
            if(main && pose.profile().heldRig()==null) {
                var hold=idle.main();
                arm.setRotation(headPitch+hold[0]*Mth.DEG_TO_RAD, model.head.yRot+mirror*hold[1]*Mth.DEG_TO_RAD,mirror*hold[2]*Mth.DEG_TO_RAD);
                if(reload) {
                    var base=pose.start().support();
                    arm.xRot+=(pose.angle(false,0)-base[0])*.32f*Mth.DEG_TO_RAD;
                    arm.yRot+=mirror*(pose.angle(false,1)-base[1])*.32f*Mth.DEG_TO_RAD;
                    arm.zRot+=mirror*(pose.angle(false,2)-base[2])*.32f*Mth.DEG_TO_RAD;
                }
                workshop$anchor=arm.storePose();
            }
            var rest=main?pose.start().main():pose.start().support();
            var stance=main?idle.main():idle.support();
            arm.setRotation(headPitch+(stance[0]+pose.angle(main,0)-rest[0])*Mth.DEG_TO_RAD,
                model.head.yRot+mirror*(stance[1]+pose.angle(main,1)-rest[1])*Mth.DEG_TO_RAD,
                mirror*(stance[2]+pose.angle(main,2)-rest[2])*Mth.DEG_TO_RAD);
            if(!main || pose.profile().heldRig()!=null){
                var prior=arm.storePose();
                float priorScale=arm.yScale;
                if(main){ workshop$main=arm;workshop$priorMain=prior;workshop$priorMainScale=priorScale; }
                else { workshop$support=arm;workshop$prior=prior;workshop$priorScale=priorScale; }

                float contact=reload && (main || !pose.profile().holdSupportOnReload()) ? 1-Math.min(edge(pose.phase()/.14f),edge((1-pose.phase())/.14f)) : 1;
                if(!main && rig!=null) {
                    float lead=stanceRig.shoulderLead()*contact;
                    float part=Mth.clamp(age-actor.tickCount,0,1);
                    float angle=actor.getSwimAmount(part)*Mth.HALF_PI;
                    var shift=new org.joml.Vector3f(0,0,-lead).rotateX(-angle);
                    arm.x+=shift.x;arm.y+=shift.y;arm.z+=shift.z;
                }
                if(split) {
                    boolean leftSide=arm==model.leftArm;
                    var shoulder=new Vector3f(arm.x,arm.y,arm.z);
                    var axes=new org.joml.Quaternionf().rotationZYX(arm.zRot,arm.yRot,arm.xRot);
                    var palm=new Vector3f(leftSide?1:-1,9,0).rotate(axes).add(shoulder);
                    var socket=GripContact.target(actor,main);
                    if(socket!=null)palm.lerp(socket,contact);
                    var pole=new Vector3f(main?stanceRig.mainElbow():stanceRig.supportElbow());
                    if(reload)pole.fma(1-contact,pose.elbowMotion(main));
                    pole.x*=mirror;
                    if(prone)pole.rotateX(-actor.getSwimAmount(Mth.clamp(age-actor.tickCount,0,1))*Mth.HALF_PI);
                    workshop$segments.pose(leftSide,shoulder,palm,pole,arm,leftSide?model.leftSleeve:model.rightSleeve);
                }
                if(contact>0 && dev.junran.projectiles.client.GripContact.aim(actor,arm,main) && contact<1) {
                    // Release the mounted grip into the source clip and blend back on the return.
                    var desired=new org.joml.Quaternionf().rotationZYX(arm.zRot,arm.yRot,arm.xRot);
                    var original=prior;
                    var blended=dev.junran.projectiles.client.GripContact.eulerZYX(new org.joml.Quaternionf().rotationZYX(original.zRot,original.yRot,original.xRot)
                        .slerp(desired,contact));
                    arm.setRotation(blended.x,blended.y,blended.z);
                    arm.setPos(Mth.lerp(contact,original.x,arm.x),Mth.lerp(contact,original.y,arm.y),Mth.lerp(contact,original.z,arm.z));
                    arm.yScale=Mth.lerp(contact,priorScale,arm.yScale);
                }
            }
        }
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        TacticalBody.authored(actor,model,workshop$arms(),bodyMotion,subTick);
        CommonGunPose.faceFrontCamera(actor,model,subTick);
    }
    @Unique private static void workshop$restore(ModelPart part,PartPose saved) {
        part.setPos(saved.x,saved.y,saved.z);part.setRotation(saved.xRot,saved.yRot,saved.zRot);
    }
    @Unique private static float edge(float t) {
        t=Mth.clamp(t,0,1);return t*t*(3-2*t);
    }
    @Unique private static void workshop$leg(ModelPart leg,float[] angles,float weight) {
        if(angles==null || angles.length!=3)return;
        leg.xRot=Mth.lerp(weight,leg.xRot,angles[0]*Mth.DEG_TO_RAD);
        leg.yRot=Mth.lerp(weight,leg.yRot,angles[1]*Mth.DEG_TO_RAD);
        leg.zRot=Mth.lerp(weight,leg.zRot,angles[2]*Mth.DEG_TO_RAD);
    }
    // A loading hand can leave the grip while the support hand steadies the gun.
    @Inject(method="translateToHand",at=@At("HEAD"),cancellable=true)
    private void workshop$anchorItem(HumanoidArm side,PoseStack pose,CallbackInfo ci) {
        if(workshop$crawlItem && workshop$useSegments){
            // ItemInHandLayer normally uses the rigid arm, which still has the swim rotation.
            var joint=workshop$segments.joint(side==HumanoidArm.LEFT);
            if(joint!=null){
                var palm=joint.palm();var axis=new Vector3f(palm).sub(joint.elbow()).normalize();
                pose.translate(palm.x/16f,palm.y/16f,palm.z/16f);
                pose.mulPose(new org.joml.Quaternionf().rotationTo(0,1,0,axis.x,axis.y,axis.z));
                // Invert the vanilla item layer's translation after its X/Y rotations.
                pose.translate((side==HumanoidArm.LEFT?-1:1)/16f,-10/16f,2/16f);
                ci.cancel();return;
            }
        }
        if(side!=workshop$anchorArm || workshop$anchor==null)return;
        var arm=workshop$arm(side);
        workshop$moving=arm.storePose(); arm.loadPose(workshop$anchor);
    }
    @Inject(method="translateToHand",at=@At("RETURN"))
    private void workshop$restoreHand(HumanoidArm side,PoseStack pose,CallbackInfo ci) {
        if(side==workshop$anchorArm && workshop$moving!=null){
            workshop$arm(side).loadPose(workshop$moving);workshop$moving=null;
        }
    }
}
