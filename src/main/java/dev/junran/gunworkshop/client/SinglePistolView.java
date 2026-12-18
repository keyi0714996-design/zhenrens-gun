package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.animation.gun.GeoGunAnimationInstance;
import com.atsuishio.superbwarfare.client.animation.gun.GunAnimationState;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.*;
import dev.junran.projectiles.client.ParkourBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Blend the reference idle framing onto the native animated gun and hand sockets. */
public final class SinglePistolView {
    private SinglePistolView() {}
    private static LocalPlayer owner;
    private static Item item;
    private static int slot;
    private static float prev,stance,prevFree,free;
    private static float previousRun,run;
    private static boolean mirrored;
    public static boolean cowboy(LocalPlayer p,ItemStack gun){
        var mc=Minecraft.getInstance();
        return p!=null && p==mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson() && !ClientEventHandler.isEditing
                && p.getOffhandItem().isEmpty() && ItemStack.isSameItem(gun,p.getMainHandItem())
                && GunHandling.singleReady(p) && CowboyHolster.accepts(gun) && CowboyHolster.wornBy(p);
    }
    public static boolean needsMirror(LocalPlayer p,ItemStack gun,ItemDisplayContext view,PoseStack pose){
        // SBM chooses context by equipped slot, including on left-dominant players.
        // An outer mod that already reflected the render stack keeps ownership of that reflection.
        return !mirrored && view==ItemDisplayContext.FIRST_PERSON_RIGHT_HAND && p.getMainArm()==HumanoidArm.LEFT
                && pose.last().pose().determinant3x3()>0 && (cowboy(p,gun)
                    ||ParkourBridge.climbHand(p)==InteractionHand.MAIN_HAND
                    ||(ItemStack.isSameItem(gun,p.getMainHandItem())&&ownsRun(p)&&GunHandling.singleReady(p)));
    }
    public static boolean mirrored(){return mirrored;}
    public static void mirrored(boolean active){mirrored=active;}

    public static void tick(){
        var mc=Minecraft.getInstance();
        var p=mc.player;
        // F5 changes the camera between ticks. Keep an already grounded solo grip
        // warm so the first frame back does not start with both hands on the gun.
        boolean grounded=p!=null&&WorkshopProne.owned(p)&&GunHandling.soloPistol(p);
        if(p==null || mc.getCameraEntity()!=p || (!mc.options.getCameraType().isFirstPerson()&&!grounded)){
            owner=null;return;
        }
        var held=p.getMainHandItem();
        boolean equipped=owner!=p || item!=held.getItem() || slot!=p.getInventory().selected;
        if(equipped){
            owner=p;item=held.getItem();slot=p.getInventory().selected;prev=stance=prevFree=free=previousRun=run=0;
        }
        boolean chain=p.getOffhandItem().getItem() instanceof AmmoStrip && CowboyHolster.wornBy(p) && CowboyHolster.accepts(held);
        boolean single=(!dev.junran.gunworkshop.bridge.PackBridge.originalMotion(held)||GunHandling.hasGripChoice(held))
                && (GunHandling.singleReady(p) || chain) && !ClientEventHandler.isEditing;
        previousRun=run;
        if((!ownsRun(p)&&!sharedCarry(p,held))||ParkourBridge.slideRig(p)||ParkourBridge.climbHand(p)!=null)previousRun=run=0;
        else if(ClientEventHandler.zoom||GunData.from(held).reloading()||p.isUsingItem())
            run=Mth.approach(run,0,.5f);
        else run=dev.junran.projectiles.client.FastRunView.pistolCarry(p,run,!single);
        boolean cowboy=single && cowboy(p,held);
        float freeGoal=single?1:0;
        if(single){
            var instance=FirstPersonRenderHandler.getActiveAnimationInstance(InteractionHand.MAIN_HAND);
            var state=instance instanceof GeoGunAnimationInstance gun?gun.getCurrentGunState():null;
            var data=GunData.from(held);
            freeGoal=cowboy?CowboyPistolHands.release(p,held,data,state):
                    (freeDuring(p,data,state)?1:0);
        }
        if(equipped && single){stance=1;if(cowboy||grounded)free=freeGoal;}
        prev=stance;stance=Mth.approach(stance,single?1:0,.25f);
        prevFree=free;free=Mth.approach(free,freeGoal,cowboy?.32f:.25f);
    }
    public static boolean ownsRun(LocalPlayer p){
        return !ClientEventHandler.isEditing && GunHandling.soloPistol(p)
                && (!dev.junran.gunworkshop.bridge.PackBridge.originalMotion(p.getMainHandItem())
                    ||GunHandling.hasGripChoice(p.getMainHandItem()));
    }
    /** Only replace SBW's generic sprint. A pack-authored animation owns its entire transition. */
    public static boolean sharedCarry(LocalPlayer p,ItemStack held){
        if(p==null||p.isPassenger()||ClientEventHandler.isEditing||ShieldFirstPerson.inPair()
                ||!(held.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem)
                ||!ItemStack.isSameItem(held,p.getMainHandItem())||DualPistols.paired(p)
                ||BallisticShields.paired(p)||GunHandling.classify(held)==GunHandling.SIDEARM
                ||GunHandling.nativeBow(held)||CrematorPack.isGun(held))return false;
        var res=com.atsuishio.superbwarfare.resource.gun.GunResource.compute(held);
        return !res.useCustomSprintAnimation&&(res.animation==null||res.animation.run==null);
    }
    private static boolean freeDuring(LocalPlayer p,GunData data,GunAnimationState state){
        return !AmmoStrip.moving(p)&&!data.reloading()&&(state==null||state==GunAnimationState.IDLE
                ||state==GunAnimationState.FIRE||state==GunAnimationState.CHARGE);
    }
    public static boolean hideRunningFreeHand(LocalPlayer p){
        var held=p.getMainHandItem();
        boolean fading=p==owner&&held.is(item)&&slot==p.getInventory().selected&&(previousRun>0||run>0);
        if(!ownsRun(p)||!GunHandling.singleReady(p)||p.isUsingItem()||ParkourBridge.active(p)
                ||(!p.isSprinting()&&!fading&&!FastRun.active(p)))return false;
        var instance=FirstPersonRenderHandler.getActiveAnimationInstance(InteractionHand.MAIN_HAND);
        return freeDuring(p,GunData.from(held),instance instanceof GeoGunAnimationInstance gun?gun.getCurrentGunState():null)
                &&CowboyDraw.sweepPhase(p,held,Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))<0;
    }
    public static void runningFrame(PoseStack pose,ItemStack stack,float partial,float single){
        if(owner==null || owner!=Minecraft.getInstance().player || !stack.is(item)
                || previousRun==0&&run==0)return;
        boolean common=sharedCarry(owner,stack);
        if(!common&&!ownsRun(owner))return;
        float t=Mth.clamp(partial,0,1),k=Mth.lerp(t,previousRun,run);
        k=k*k*(3-2*k)*(1-Mth.clamp(ClientEventHandler.aimingProgress(ClientEventHandler.zoomTime),0,1));
        if(k<=0)return;
        float sign=owner.getMainArm()==HumanoidArm.RIGHT?1:-1;
        float step=Mth.cos(owner.walkAnimation.position(t)*.6662f)*owner.walkAnimation.speed(t)*sign;
        // Rotate the whole hand/model group about the palm in camera space. Retain
        // the authored hand contacts and never rotate around the camera origin.
        var camera=com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();
        var view=new Matrix4f(camera).mul(pose.last().pose());
        if(common){
            // One transform for both hand sockets and the model. Keep the rear
            // of the rig on its own side even when the sprint speed changes.
            var family=GunHandling.poseFamily(stack);
            boolean heavy=family==GunHandling.SPECIAL_HEAVY||family==GunHandling.SUPPORT;
            float turn=heavy?.22f:family==GunHandling.COMPACT?.46f:.36f;
            float drop=heavy?.018f:.041f;
            float swing=step*(heavy?.55f:1);
            var rotation=new org.joml.Quaternionf().rotationYXZ(sign*k*(turn+.023f*swing),
                    k*(-.055f+.03f*swing),sign*k*(.155f-.025f*swing));
            var inverse=new Matrix4f(camera).invert();
            pose.last().pose().set(inverse).translate(sign*(.18f+k*(.032f+.011f*swing)),
                    -.225f+k*(-drop+.013f*swing),-.49f+.045f*k)
                    .rotate(rotation).translate(-.18f*sign,.225f,.49f).mul(view);
            var basis=camera.getUnnormalizedRotation(new org.joml.Quaternionf()).normalize();
            pose.last().normal().rotateLocal(new org.joml.Quaternionf(basis).conjugate().mul(rotation).mul(basis));
            return;
        }
        float x=sign*Mth.lerp(single,-.035f,.045f+.018f*step);
        float y=Mth.lerp(single,-.063f+.012f*step,-.134f+.064f*step);
        float z=Mth.lerp(single,-.02f,-.025f-.078f*step);
        pose.last().pose().set(camera).invert().translate(.18f*sign+k*x,-.225f+k*y,-.49f+k*z)
                .rotateYXZ(sign*k*Mth.lerp(single,.61f,.08f),k*Mth.lerp(single,-.075f,.57f+.24f*step),
                        sign*k*Mth.lerp(single,.22f,.13f-.06f*step))
                .translate(-.18f*sign,.225f,.49f).mul(view);
    }
    public static float weight(ItemDisplayContext view,ItemStack stack,float partial){
        if(!view.firstPerson() || owner==null || item!=stack.getItem() || slot!=owner.getInventory().selected
                || !owner.getMainHandItem().is(item))return 0;
        return (float)Mth.smoothstep(Mth.lerp(partial,prev,stance));
    }
    /** Applied only to view-driven yaw and roll. Recoil and arm animations keep their own transforms. */
    public static boolean steadyTurn(){
        var mc=Minecraft.getInstance();
        var player=mc.player;
        return player!=null && mc.getCameraEntity()==player && mc.options.getCameraType().isFirstPerson()
                && !ClientEventHandler.isEditing && (GunHandling.singleReady(player) || pairedSidearm(player));
    }
    private static boolean pairedSidearm(LocalPlayer player){
        return (BallisticShields.paired(player) || BallisticShields.reversePair(player))
                && GunHandling.classify(ShieldReloadPose.gun(player))==GunHandling.SIDEARM;
    }
    public static double lateralMotionScale(){
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.player!=owner || mc.getCameraEntity()!=owner || !mc.options.getCameraType().isFirstPerson())return 1;
        if(!ClientEventHandler.isEditing && pairedSidearm(owner))
            return ShieldReloadPose.gun(owner).is(RoundLoading.REVOLVERS)?0:.20;
        float partial=mc.getTimer().getGameTimeDeltaPartialTick(false);
        float single=weight(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,owner.getMainHandItem(),partial);
        return Mth.lerp(single,1f,owner.getMainHandItem().is(RoundLoading.REVOLVERS)?0f:.20f);
    }
    public static void frame(PoseStack pose,ItemStack stack,float weight){
        float idle=weight*(1-ClientEventHandler.aimingProgress(ClientEventHandler.zoomTime));
        // Minecraft supplies an inverse camera transform on this stack and reapplies the
        // camera in ModelViewMat. Frame and palm offsets must use the composed view.
        var camera=com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix();
        var screen=new Matrix4f(camera).mul(pose.last().pose());
        float reach=dev.junran.projectiles.client.CommonGunPose.viewReach(stack,stack.is(RoundLoading.REVOLVERS)?.20f:.068f);
        var offset=screen.transformDirection(new Vector3f(0,.095f,-reach));
        offset.set(0,offset.y*idle,offset.z*idle);
        new Matrix4f(camera).invert().transformDirection(offset);
        pose.last().pose().translateLocal(offset.x,offset.y,offset.z);
    }
    public static Matrix4f gunHand(GeoGunModel model,ItemStack stack,Matrix4f nativeArm,float weight){
        var mounted=dev.junran.projectiles.client.CommonGunPose.pistolPalm(model,stack);
        // Do not blend the shooting/reload clip's independently animated wrist back into
        // a one-handed main grip. The entire hand follows the receiver's animated transform.
        if(owner!=null && cowboy(owner,stack) && mounted!=null)return mounted;
        if(mounted==null || weight>=1)return mounted;
        if(nativeArm==null)nativeArm=model.getGlobalTransform("righthand_pos");
        if(nativeArm==null)return mounted;
        var xyz=nativeArm.getTranslation(new Vector3f()).lerp(mounted.getTranslation(new Vector3f()),weight);
        var scale=nativeArm.getScale(new Vector3f()).lerp(mounted.getScale(new Vector3f()),weight);
        var rot=nativeArm.getUnnormalizedRotation(new org.joml.Quaternionf()).normalize()
                .slerp(mounted.getUnnormalizedRotation(new org.joml.Quaternionf()).normalize(),weight);
        return new Matrix4f().translationRotateScale(xyz,rot,scale);
    }
    public static float freeWeight(float partial){return (float)Mth.smoothstep(Mth.lerp(partial,prevFree,free));}
    public static Matrix4f drawSweep(GeoGunModel model,ItemStack stack,Matrix4f arm,float partial){
        var actor=Minecraft.getInstance().player;
        float phase=CowboyDraw.sweepPhase(actor,stack,partial);
        if(phase<0)return arm;
        var marker=model.getGlobalTransform("jichui");
        var source=model.getGlobalTransform("lefthand_pos");
        if(marker==null || source==null)return arm;
        if(arm==null)arm=source;
        float blend=(float)Mth.smoothstep(Mth.clamp(Math.min(phase/.27f,(1-phase)/.27f),0,1));
        var target=marker.transformPosition(new Vector3f(-.06f,.09f-.20f*phase,.12f-.22f*phase));
        var contact=source.transformDirection(new Vector3f(4.25f/16,11.65f/16,-1.6f/16));
        var pos=arm.getTranslation(new Vector3f()).lerp(target.sub(contact),blend);
        return new Matrix4f(arm).setTranslation(pos);
    }
    public static Matrix4f freeHand(GeoGunModel model,Matrix4f nativeArm,float weight){
        if(nativeArm==null)nativeArm=model.getGlobalTransform("lefthand_pos");
        if(nativeArm==null)return null;
        if(owner!=null && cowboy(owner,owner.getMainHandItem())){
            var rest=CowboyPistolHands.rest(model,owner.getMainHandItem());
            if(rest!=null)return CowboyPistolHands.blend(nativeArm,rest,weight);
        }
        return new Matrix4f(nativeArm).translateLocal(-.53f*weight,-1.05f*weight,.10f*weight);
    }
}
