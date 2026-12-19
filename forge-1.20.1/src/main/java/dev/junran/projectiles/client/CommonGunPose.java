package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.GunHandling;
import static dev.junran.gunworkshop.GripTuning.Style.*;
import dev.junran.gunworkshop.ShieldReloadPose;
import dev.junran.gunworkshop.WorkshopShot;
import dev.junran.gunworkshop.client.WorldMechanismPlayback;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Arms and the displayed item share the same palm socket in player-model pixels. */
public final class CommonGunPose {
    public interface MountTransform {
        Matrix4f workshop$stockMount(ItemStack stack,com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition definition);
        Matrix4f workshop$gripMount(ItemStack stack,com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition definition);
    }
    // Wrist positions in player-model pixels. Positive yaw carries the muzzle across the body.
    private record Hold(float side,float height,float reach,float pitch,float yaw,float cant) {}
    private record Posture(float turn,float lean,float mainElbow,float supportElbow) {}
    private record Style(Hold rest,Hold sighted,Posture body,float reloadRoll,float reloadDip) {}
    private static final Map<GunHandling,Style> STYLES = Map.of(
        GunHandling.SIDEARM, new Style(new Hold(1.25f,5.35f,7.5f,7,0,1),
                new Hold(1.75f,-.55f,10.0f,0,0,0),new Posture(15,3,.48f,.48f),34,2.0f),
        GunHandling.COMPACT, new Style(new Hold(2.7f,5.0f,5.2f,16,31,10),
                new Hold(2.1f,.5f,6.5f,0,0,2),new Posture(30,4,.28f,.24f),27,2.6f),
        GunHandling.RIFLE, new Style(new Hold(4.25f,3.9f,7.7f,17,19,4),
                new Hold(3.3f,-.35f,8.2f,0,0,0),new Posture(32,6,.80f,.39f),28,2.2f),
        GunHandling.SHOTGUN, new Style(new Hold(5.1f,7.2f,7.1f,-5,24,4),
                new Hold(3.7f,.7f,7.5f,0,0,2),new Posture(39,4,.90f,.52f),24,1.9f),
        GunHandling.PRECISION, new Style(new Hold(3.8f,2.5f,7.0f,6,14,1),
                new Hold(3.25f,-.8f,8.1f,0,0,0),new Posture(28,7,1.04f,.16f),18,1.9f),
        GunHandling.SUPPORT, new Style(new Hold(4.9f,8.5f,5.0f,2,30,13),
                new Hold(4.1f,1.4f,7.1f,0,0,3),new Posture(32,8,.37f,.22f),15,3.4f),
        GunHandling.BOW, new Style(new Hold(2.3f,5.7f,6.6f,4,16,7),new Hold(2.8f,-.5f,8.2f,0,0,1),new Posture(26,3,.5f,.48f),12,1.2f),
        GunHandling.CROSSBOW, new Style(new Hold(3.2f,5.3f,6.1f,10,18,4),new Hold(2.9f,.4f,7.6f,0,0,1),new Posture(25,4,.6f,.43f),16,1.4f),
        GunHandling.HANDHELD_LAUNCHER, new Style(new Hold(3.6f,7.7f,5.4f,-17,29,7),
                new Hold(3.0f,.7f,7.8f,0,0,1),new Posture(28,4,.57f,.73f),33,3.6f));
    // Shape changes the action and mesh length, not the character's basic hold.
    private static Style shotgunAction(float roll,float dip){
        var base=STYLES.get(GunHandling.SHOTGUN);
        return new Style(base.rest,base.sighted,base.body,roll,dip);
    }
    private static final Style LEVER_LONG=new Style(new Hold(4.75f,6.55f,7.1f,-4,25,4),
            new Hold(3.45f,.04f,8.05f,0,0,1),new Posture(30,5,.8f,.52f),36,2.5f);
    private static final Map<ShotgunStance.Shape,Style> SHOTGUNS=Map.of(
        ShotgunStance.Shape.PUMP, STYLES.get(GunHandling.SHOTGUN),
        ShotgunStance.Shape.SLENDER,shotgunAction(36,2.5f),
        ShotgunStance.Shape.SHORT,shotgunAction(31,2.1f),
        ShotgunStance.Shape.HEAVY,shotgunAction(30,2.5f));

    public record Frame(InteractionHand gunHand, ItemStack stack, Matrix4f gun, Vector3f grip, Vector3f support,
                        Vector3f magazineTravel, float aim, float draw, float reload, float age, float equipAge, StockFit stock, boolean hideMagazine,
                        CylinderReloadPose cylinder,Vector3f carriedRound,Quaternionf shieldRotation) {}
    private static final Map<LivingEntity,Frame> frames=new WeakHashMap<>();
    private static final float SHIELD_EXIT_TICKS=8;
    private record ShieldExit(float age,PlayerArmRig.ArmSample right,PlayerArmRig.ArmSample left,Matrix4f item){
        void place(Matrix4f at,Vector3f palm,Vector3f solved,float progress){
            // Keep the hand socket attached while changing between the two
            // item poses. Interpolating raw matrix cells would shear the model.
            var local=new Matrix4f(at).invert().transformPosition(new Vector3f(palm).div(16));
            var size=item.getScale(new Vector3f()).lerp(at.getScale(new Vector3f()),progress);
            var orientation=item.getUnnormalizedRotation(new Quaternionf())
                    .slerp(at.getUnnormalizedRotation(new Quaternionf()),progress);
            palm.set(solved);
            at.translation(new Vector3f(palm).div(16)).rotate(orientation).scale(size).translate(local.negate());
        }
    }
    private static final Map<LivingEntity,ShieldExit> shieldExits=new WeakHashMap<>();
    private static Frame drawing;
    private static ItemStack displayed=ItemStack.EMPTY;
    private static final Matrix4f bodyToCamera=new Matrix4f();

    public static void clear(LivingEntity actor){clearFrame(actor);SprintCarry.clear(actor);CompactStance.forget(actor);BocekPose.clear(actor);}
    public static void clearFrame(LivingEntity actor){frames.remove(actor);PairGunPose.clear(actor);}
    public static Frame frame(LivingEntity actor){return frames.get(actor);}

    /** Local view correction only: keep the native hand animation and sprint clock. */
    public static void carryView(PoseStack pose,ItemDisplayContext view,ItemStack stack){
        var profile=ModelGrip.profile(stack);
        if(profile==null)return;
        boolean rifleView=profile.rifle()||profile.marksman()&&GunHandling.poseFamily(stack)==GunHandling.RIFLE;
        if(!profile.cradle()&&!rifleView)return;
        var client=net.minecraft.client.Minecraft.getInstance();
        if(client.player==null||client.getCameraEntity()!=client.player
                ||!ItemStack.isSameItem(GunHandling.heldStack(client.player),stack)
                ||com.atsuishio.superbwarfare.event.ClientEventHandler.isEditing)return;
        float hip=1-Mth.clamp(com.atsuishio.superbwarfare.event.ClientEventHandler.aimingProgress(
                com.atsuishio.superbwarfare.event.ClientEventHandler.zoomTime),0,1);
        if(hip<.001f)return;
        float run=Mth.clamp((float)com.atsuishio.superbwarfare.event.ClientEventHandler.sprintRotWeight,0,1);
        if(!ParkourBridge.slideRig(client.player))run=Math.max(run,FastRunView.stow(client.player,client.getFrameTime()));
        if(dev.junran.gunworkshop.client.SinglePistolView.sharedCarry(client.player,stack))run=0;
        float side=view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND?-1:1;
        // Move the complete view rig, including both animated hands. The low
        // carry is lower in the frame without banking the camera; fade out
        // before the authored sight and sprint endpoints.
        float relaxed=hip*(1-run);
        boolean front=GunHandling.poseFamily(stack)==GunHandling.SHOTGUN||rifleView;
        var offset=new Quaternionf().rotationYXZ(-side*((front?.006f:.051f)*relaxed+.248f*run*hip),
                -((front?.145f:.056f)*relaxed+.084f*run*hip),-side*((front?.006f:.039f)*relaxed+.070f*run*hip));
        pose.last().pose().rotateLocal(offset);
        pose.last().normal().rotateLocal(offset);
        if(front)pose.last().pose().translateLocal(.014f*side*relaxed,-.019f*relaxed,-.035f*relaxed);
    }

    static GunHandling family(ItemStack stack){
        var d=DraftMannequin.forStack(stack);
        if(d!=null){
            if(d.family==dev.junran.gunworkshop.studio.StudioProjects.Family.Bow)return GunHandling.BOW;
            if(d.family==dev.junran.gunworkshop.studio.StudioProjects.Family.Crossbow)return GunHandling.CROSSBOW;
        }
        var kind=GripResolver.family(GripResolver.style(stack),GunHandling.poseFamily(stack));
        if(kind==GunHandling.SPECIAL_HEAVY){
            var profile=ModelGrip.profile(stack);
            if(profile!=null&&profile.sniper())return GunHandling.PRECISION;
        }
        return kind;
    }
    private static boolean oneHand(ItemStack stack){
        return family(stack)==GunHandling.SIDEARM || GunHandling.canHoldOneHanded(stack);
    }
    private static boolean modelHold(ItemStack stack){
        return STYLES.containsKey(family(stack)) && WorkshopPoses.profile(stack)==null;
    }
    private static InteractionHand ordinaryHand(LivingEntity actor){
        if(dev.junran.gunworkshop.WorkshopProne.lowered(actor) && dev.junran.gunworkshop.BallisticShields.reversePair(actor)
                && modelHold(actor.getOffhandItem()))return InteractionHand.OFF_HAND;
        var mixed=GunHandling.exclusiveHand(actor);
        if(mixed!=null)return modelHold(actor.getItemInHand(mixed))?mixed:null;
        var main=actor.getMainHandItem();
        var off=actor.getOffhandItem();
        if(modelHold(main) && (off.isEmpty() || dev.junran.gunworkshop.BallisticShields.isShield(off)
                || oneHand(main) || dev.junran.gunworkshop.AmmoStrip.moving(actor)))
            return InteractionHand.MAIN_HAND;
        if(!(main.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem) && modelHold(off) && oneHand(off))
            return InteractionHand.OFF_HAND;
        return null;
    }
    public static boolean applies(LivingEntity actor) {
        if(ParkourBridge.slideRig(actor))return true;
        if(CrematorCarry.supports(actor.getMainHandItem()))return true;
        if(dev.junran.gunworkshop.DualPistols.paired(actor))return true;
        var shield=ShieldCarry.pairedShieldHand(actor);
        if(shield!=null)return true;
        return ordinaryHand(actor)!=null;
    }
    public static boolean canTurn(LivingEntity actor){
        return !actor.isPassenger()&&!actor.isSleeping()&&!actor.isSwimming()&&!actor.isFallFlying()
                &&!actor.isAutoSpinAttack()&&actor.isAlive();
    }
    // Match the front camera only after the grip and shoulder solvers have consumed
    // the original head pose. Never rotate the simulation, weapon or other players.
    public static void faceFrontCamera(LivingEntity actor,PlayerModel<?> model,float partial) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(actor!=mc.player || actor!=mc.getCameraEntity() || mc.screen!=null ||
                mc.options.getCameraType()!=net.minecraft.client.CameraType.THIRD_PERSON_FRONT ||
                !canTurn(actor) || actor.getSwimAmount(partial)>0 || actor.isVisuallySwimming() ||
                ParkourBridge.active(actor))return;
        var profile=WorkshopPoses.profile(actor.getMainHandItem());
        float root=profile!=null && profile.heldRig()!=null && ShieldCarry.pairedShieldHand(actor)==null
                ?HeldWeaponRig.bodyYaw(actor,partial)
                :Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot)+aimTurn(actor,partial);
        float facing=mc.gameRenderer.getMainCamera().getYRot()-180f;
        float target=Mth.wrapDegrees(facing-root)*Mth.DEG_TO_RAD;
        var head=model.head;
        var rot=new Quaternionf().rotationZYX(head.zRot,head.yRot,head.xRot);
        var forward=new Vector3f(0,0,-1).rotate(rot);
        if(forward.x*forward.x+forward.z*forward.z<1e-5f)return;
        float current=(float)Math.atan2(-forward.x,-forward.z);
        var angles=GripContact.eulerZYX(new Quaternionf().rotationY(target-current).mul(rot));
        head.setRotation(angles.x,angles.y,angles.z);
        model.hat.copyFrom(head);
    }
    // The root and the shoulder solver must use the same wrapped angle. setupAnim may have
    // already wrapped or replaced its head angle, especially at the +/-180 degree seam.
    private static float lookYaw(LivingEntity actor,float partial){
        float head=actor==net.minecraft.client.Minecraft.getInstance().player && !ParkourBridge.active(actor)
                &&actor.getSwimAmount(partial)==0 ?actor.getViewYRot(partial):Mth.rotLerp(partial,actor.yHeadRotO,actor.yHeadRot);
        return Mth.wrapDegrees(head-Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot));
    }
    public static float shoulderYaw(LivingEntity actor,float partial,float original){
        if(!canTurn(actor))return original;
        return Mth.wrapDegrees(lookYaw(actor,partial)-aimTurn(actor,partial))*Mth.DEG_TO_RAD;
    }
    public static float aimTurn(LivingEntity actor,float partial){
        if(!canTurn(actor))return 0;
        float look=lookYaw(actor,partial);
        var shield=ShieldCarry.pairedShieldHand(actor);
        if(shield!=null)return AimStance.turn(look,AimStance.SHIELD_YAW);
        if(dev.junran.gunworkshop.DualPistols.paired(actor))return AimStance.turn(look,12f);
        if(CrematorCarry.supports(actor.getMainHandItem()))return AimStance.turn(look,12f);
        var hand=ordinaryHand(actor);
        if(hand==null){
            var profile=WorkshopPoses.profile(actor.getMainHandItem());
            return profile!=null&&profile.heldRig()==null?AimStance.turn(look,12f):0f;
        }
        var stack=actor.getItemInHand(hand);
        // Keep the same envelope throughout the action so aiming or reloading
        // does not change the body's heading in a single frame.
        return AimStance.turn(look,family(stack)==GunHandling.SIDEARM?14f:12f);
    }
    private static InteractionHand gunHand(InteractionHand shield){return shield==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;}

    public static Matrix4f pistolPalm(GeoGunModel model,ItemStack stack){
        return ModelGrip.pistolPalm(model,stack);
    }
    public static float viewReach(ItemStack stack,float fallback){
        var profile=ModelGrip.profile(stack);
        return profile!=null && profile.viewReach()>0 ? Mth.clamp(profile.viewReach(),.02f,.5f) : fallback;
    }
    /** Contact on the selected magazine mesh, transformed by its animated bone (including a drum or child mag). */
    public static Vector3f loadedMagazineContact(GeoGunModel model,ItemStack stack,boolean positiveSide){
        var mesh=ShoulderedPose.magazine(stack,model,positiveSide);
        if(mesh==null||!(net.minecraftforge.client.extensions.common.IClientItemExtensions.of(stack).getCustomRenderer()
                instanceof com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer r))return null;
        var name=r.resolveMagazineBone(stack);var bind=model.getBindGlobalTransform(name);var live=model.getGlobalTransform(name);
        if(bind==null||live==null)return null;
        return new Matrix4f(live).mul(new Matrix4f(bind).invert()).transformPosition(new Vector3f(mesh.surface()));
    }

    private static Vector3f locator(GeoGunModel model,String name) {
        var matrix=model.getBindGlobalTransform(name);
        return matrix==null?null:matrix.getTranslation(new Vector3f());
    }

    private static float window(float phase,float start,float end) {
        return (float)Mth.smoothstep(Mth.clamp((phase-start)/(end-start),0,1));
    }

    public static boolean pose(LivingEntity actor,PlayerModel<?> model,PlayerArmRig arms,float partial,float age) {
        float folding=ParkourBridge.rollWeight(actor,partial);
        var hand=ParkourBridge.slideHand(actor);
        boolean slide=hand!=null&&ParkourBridge.slideRig(actor);
        if(slide||folding>0){
            var nativePose=new ParkourRoll(model);
            if(slide){
                float facing=Mth.rotLerp(partial,actor.yBodyRotO,actor.yBodyRot);
                model.head.setRotation(actor.getViewXRot(partial)*Mth.DEG_TO_RAD,
                        Mth.wrapDegrees(actor.getViewYRot(partial)-facing)*Mth.DEG_TO_RAD,0);
            }
            boolean ready=poseLocal(actor,model,arms,partial,age,null);
            if(ready&&(slide?nativePose.slide(model,arms,actor,gunFrame(actor,ShieldCarry.arm(actor,hand),actor.getItemInHand(hand))):nativePose.fold(model,arms,actor,frames.get(actor),folding)))return true;
            nativePose.restore(model,1);
            clearFrame(actor);
            return false;
        }
        var motion=ShieldCarry.pairedShieldHand(actor)==null?TacticalBody.begin(actor,model,partial):null;
        model.head.yRot=shoulderYaw(actor,partial,model.head.yRot);
        if(canTurn(actor)&&!ParkourBridge.active(actor)&&actor.getSwimAmount(partial)==0&&model.attackTime<=0)
            model.body.yRot=0;
        model.hat.copyFrom(model.head);
        var held=GunHandling.heldStack(actor);
        var profile=ModelGrip.profile(held);
        var tilt=motion!=null&&motion.low()>0 || family(held)==GunHandling.SHOTGUN || profile!=null&&(profile.rifle()||profile.precision()||"lever_long".equals(profile.poseTemplate()))
                ?null:UpperAim.reduce(actor,model);
        if(!poseLocal(actor,model,arms,partial,age,motion))return false;
        if(tilt!=null){
            arms.rotateUpper(model,tilt);
            tilt.frame(frames.get(actor));
            PairGunPose.rotateUpper(actor,tilt);
        }
        if(motion!=null){
            var movement=motion.upper();
            arms.rotateUpper(model,movement);
            movement.frame(frames.get(actor));
            PairGunPose.rotateUpper(actor,movement);
            motion.lower(model);
        }
        TacticalBody.heldPeek(actor,model,arms,partial);
        return true;
    }

    private static boolean poseLocal(LivingEntity actor,PlayerModel<?> model,PlayerArmRig arms,float partial,float age,TacticalBody.Motion bodyMotion) {
        var slideHand=ParkourBridge.slideHand(actor);
        var loadingHand=slideHand==null?dev.junran.gunworkshop.PairReload.loadingHand(actor):null;
        if(loadingHand==null && dev.junran.gunworkshop.DualPistols.paired(actor)){frames.remove(actor);SprintCarry.clear(actor);CompactStance.forget(actor);return PairGunPose.pose((net.minecraft.world.entity.player.Player)actor,model,arms,partial,age);}
        PairGunPose.clear(actor);
        var shieldHand=slideHand==null?ShieldCarry.pairedShieldHand(actor):null;
        if(shieldHand==null && CrematorCarry.supports(actor.getMainHandItem())){
            var f=CrematorCarry.pose(actor,model,arms,partial,age);if(f==null){frames.remove(actor);return false;}frames.put(actor,f);return true;
        }
        var gunHand=slideHand!=null?slideHand:loadingHand!=null?loadingHand:shieldHand!=null?gunHand(shieldHand):ordinaryHand(actor);
        if(gunHand==null){clear(actor);return false;}
        var stack=actor.getItemInHand(gunHand);
        var arm=ShieldCarry.arm(actor,gunHand);
        int sign=arm==HumanoidArm.RIGHT?-1:1;
        // A paired shield owns the other arm for the entire transition. Select the
        // one-arm character rig before evaluating any two-handed stance overrides.
        // Mesh contacts, scale, item eligibility and action clips still belong to the item.
        var mode=shieldHand!=null||loadingHand!=null?AUTO:GripResolver.style(stack);
        var itemFamily=shieldHand!=null||loadingHand!=null?GunHandling.poseFamily(stack):family(stack);
        boolean shield=shieldHand!=null;
        boolean shieldProp=shield && itemFamily!=GunHandling.SIDEARM;
        var type=shieldProp?GunHandling.SIDEARM:itemFamily;
        var shape=ModelGrip.profile(stack);
        boolean launcher=mode==SHOULDER, grenade=mode==GRENADE, twin=mode==PAIRED_HANDLES;
        boolean machine=mode==MACHINE, supportGun=machine||mode==SUPPORT;
        boolean levered=mode==AUTO && !shield && shape!=null && "lever_long".equals(shape.poseTemplate());
        boolean precision=mode==MARKSMAN||mode==SNIPER||mode==AUTO&&shape!=null&&shape.precision()&&(type==GunHandling.PRECISION||type==GunHandling.RIFLE);
        boolean sniper=mode==SNIPER||mode==AUTO&&precision&&shape.sniper();
        boolean rifle=precision||supportGun||mode==RIFLE||type==GunHandling.RIFLE && shape!=null && shape.rifle();
        boolean boxed=rifle || shape!=null && "box_cradle".equals(shape.poseTemplate());
        var shotgun=mode==SPECIAL_SHOTGUN?ShotgunStance.Shape.HEAVY:type==GunHandling.SHOTGUN?ShotgunStance.of(stack):levered?ShotgunStance.Shape.SLENDER:null;
        // Share the carry and shoulder path. The item's actual action still owns its reload and cycling.
        var stance=rifle?ShotgunStance.Shape.HEAVY:shotgun;
        var style=precision?STYLES.get(sniper?GunHandling.PRECISION:GunHandling.RIFLE)
                :levered?LEVER_LONG:stance==null?STYLES.get(type):SHOTGUNS.get(stance);
        var resource=GunResource.compute(stack);
        var draft=DraftMannequin.forStack(stack);
        var geo=draft==null?GeoGunModel.create(resource.getModel()):draft.model;
        if(geo==null || style==null){clear(actor);return false;}
        Vector3f socket=locator(geo,"thirdperson_hand");
        if(socket==null){clear(actor);return false;}
        var sight=locator(geo,"iron_view");
        var flare=locator(geo,"muzzle_pos");
        if(flare==null)flare=locator(geo,"flare");
        // Taser has an iron_view and no flare. Its view locator lies behind the grip.
        Vector3f axis=flare==null?(sight==null?null:new Vector3f(socket).sub(sight)):new Vector3f(flare).sub(socket);
        if(axis==null){clear(actor);return false;}
        // The longitudinal axis belongs to the barrel, even on a model whose grip is offset.
        axis.set(0,0,Math.signum(axis.z));
        if(axis.lengthSquared()<1e-7f){clear(actor);return false;}
        axis.normalize();
        Vector3f up=sight==null?new Vector3f(0,-1,0):new Vector3f(sight).sub(socket);
        if(Math.abs(up.y)<.001f)up.set(0,-1,0);
        // A side-mounted camera locator does not define roll for these rigs.
        if(launcher||twin)up.set(0,Math.copySign(1f,up.y),0);
        var source=HeldWeaponRig.basis(axis,up);

        var data=GunData.from(stack);
        var trial=ThirdPerformance.trial(stack);var preview=trial==null?null:trial.state();
        if(preview!=null)age=64+trial.frame()/3;
        var old=frames.get(actor);
        boolean sameHand=old!=null && old.gunHand==gunHand && ItemStack.isSameItem(old.stack,stack);
        boolean continuous=sameHand && age>=old.age-1 && age-old.age<5;
        // Skipped render frames (e.g. a slow tick) do not mean the item was drawn again.
        float equipAge=sameHand && old.equipAge<=age?old.equipAge:age;
        float draw=loadingHand!=null?0:1-window(age-equipAge,0,7);
        float goal=!shieldProp && data.zooming.get()?1:0;
        float zoom=continuous?Mth.approach(old.aim,goal,Math.max(0,age-old.age)*.24f):goal;
        if(shieldProp)zoom=0;
        float clockPhase=dev.junran.gunworkshop.client.ReloadViewClock.progress(actor,data,partial);
        float phase=data.reloading()?Mth.clamp(clockPhase,0,1):0;
        boolean bow=type==GunHandling.BOW,cross=type==GunHandling.CROSSBOW;
        boolean pistol=type==GunHandling.SIDEARM;
        var otherItem=GunHandling.exclusiveHand(actor)==gunHand
                ?ItemStack.EMPTY:actor.getItemInHand(gunHand==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
        if(!shield && dev.junran.gunworkshop.BallisticShields.isShield(otherItem))otherItem=ItemStack.EMPTY;
        boolean occupied=!otherItem.isEmpty() && !shield && loadingHand==null && !dev.junran.gunworkshop.AmmoStrip.moving(actor);
        float flourish=dev.junran.gunworkshop.WorkshopAbilities.flourish(actor,stack,partial);
        boolean single=GunHandling.soloOffhand(actor) || pistol && (loadingHand!=null || flourish>0 || shield)
                || mode==SINGLE || pistol && occupied
                || mode==AUTO && oneHand(stack) && (occupied || (pistol&&draft==null&&GunHandling.hasGripChoice(stack)
                    ?GunHandling.singleReady(actor):WorldPoseSize.single(stack,pistol && GunHandling.singleReady(actor))));
        if(slideHand!=null&&!ParkourBridge.useLocked(actor))single=true;
        if(cross&&data.reloading()&&data.reload.stage()>0)phase=IterativeGunPose.spanProgress(data,partial);
        if(preview!=null){draw=preview==dev.junran.gunworkshop.studio.ThirdMotion.State.DRAW?1-trial.frame()/trial.book().end(preview):0;zoom=preview==dev.junran.gunworkshop.studio.ThirdMotion.State.AIM?1:0;phase=preview==dev.junran.gunworkshop.studio.ThirdMotion.State.RELOAD||preview==dev.junran.gunworkshop.studio.ThirdMotion.State.SPAN?trial.frame()/trial.book().end(preview):0;}
        var tactical=dev.junran.gunworkshop.ReloadMotion.read(stack);
        // Whole-clip network snapshots can arrive a tick late or twice in one tick.
        // Follow the native clock monotonically, without retiming staged clips or previews.
        if(continuous&&preview==null&&data.reloading()&&dev.junran.gunworkshop.MagazineReload.quick(stack)&&data.reload.stage()==0&&old.reload>0
                &&phase>=old.reload-.12f&&phase<=old.reload+.16f&&data.reload.totalTicks.get()>0){
            float dt=Math.max(0,age-old.age);
            phase=Mth.clamp(phase,old.reload,old.reload+1.18f*dt/data.reload.totalTicks.get());
        }
        float lift=window(phase,0,.19f)*(1-window(phase,.76f,1));
        var cylinder=CylinderReloadPose.sample(data,ModelGrip.profile(stack),partial);
        var iterative=cylinder==null?IterativeGunPose.sample(actor,gunHand,data,partial):null;
        if(cylinder!=null)lift=cylinder.weight();
        else if(iterative!=null)lift=iterative.weight();
        boolean prone=actor instanceof net.minecraft.world.entity.player.Player p&&dev.junran.gunworkshop.WorkshopProne.prone(p);
        float low=shield||slideHand!=null?0:TacticalBody.lowWeight(actor,partial);
        float dive=prone?dev.junran.gunworkshop.WorkshopProne.diveWeight((net.minecraft.world.entity.player.Player)actor,partial):0;
        float reachOut=window(phase,.08f,.28f)*(1-window(phase,.70f,.94f));
        float extract=window(phase,.28f,.49f)*(1-window(phase,.56f,.72f));
        long last=WorkshopShot.time(stack);
        float shotAge=last==Long.MIN_VALUE?10:actor.level().getGameTime()-last+partial;
        if(preview!=null)shotAge=preview==dev.junran.gunworkshop.studio.ThirdMotion.State.FIRE?trial.frame()/3:10000;
        float kick=shotAge<0 || !dev.junran.gunworkshop.WorkshopRecoilOption.enabled(actor.level()) || dev.junran.projectiles.WorkshopRecoil.disabled(stack)
                || (data.get(com.atsuishio.superbwarfare.data.gun.GunProp.RECOIL_X).doubleValue()==0
                && data.get(com.atsuishio.superbwarfare.data.gun.GunProp.RECOIL_Y).doubleValue()==0)?0:1-window(shotAge,0,4);
        float sway=(float)Math.sin(age*.10f)*.07f*(1-zoom);
        var rest=style.rest;
        var sighted=style.sighted;
        var posture=style.body;
        float raise=zoom,tension=-1;
        if(bow){tension=preview==null?dev.junran.gunworkshop.client.StudioBowInput.progress(actor,stack,data,partial):
              preview==dev.junran.gunworkshop.studio.ThirdMotion.State.FULL_DRAW?1:preview==dev.junran.gunworkshop.studio.ThirdMotion.State.STRING_PULL?trial.frame()/trial.book().end(preview):-1;
          if(tension>=0)raise=Math.max(raise,window(tension,0,.85f));}
        var bocek=bow && preview==null && draft==null && mode==AUTO && GunHandling.nativeBow(stack)
                && BocekPose.supports(geo)?BocekPose.update(actor,data,partial,tension):null;
        if(bocek!=null){raise=bocek.raised(zoom);lift=0;single=false;}
        else BocekPose.clear(actor);
        float x=Mth.lerp(raise,rest.side,sighted.side);
        float mcDrop=longGunOffset(type,zoom);
        float y=Mth.lerp(raise,rest.height,sighted.height)+draw*2.4f+mcDrop;
        float z=Mth.lerp(raise,rest.reach,sighted.reach)+mcDrop*.55f;
        boolean longGun=type!=GunHandling.SIDEARM;
        var fit=longGun && !single && !bow && !cross && !launcher && !twin && flare!=null?StockFit.resolve(stack,geo,flare,axis.z,zoom,type):null;
        var yoke=twin?LauncherShoulder.Yoke.of(stack):null;
        var artwork=yoke!=null?yoke.hands(geo,sign):ModelGrip.get(geo,resource,stack,arm==HumanoidArm.LEFT,shield || single && (occupied || !data.reloading()));
        if(artwork==null){clear(actor);return false;}
        if(twin&&yoke==null)artwork=LauncherShoulder.handles(geo,artwork,sign);
        boolean converted=(type==GunHandling.COMPACT||rifle)&&shape!=null&&"pistol".equals(shape.poseTemplate());
        boolean flower=GripResolver.trachelium(stack);
        boolean forwardHand=flower&&!single&&com.atsuishio.superbwarfare.data.gun.HandGuardInfoKt.showsHandGuard(data);
        if(converted&&!flower&&!data.attachment.has(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.GRIP))
            artwork=LauncherShoulder.extended(geo,artwork,axis.z);
        var mainContact=artwork.main();
        var foreContact=artwork.support();
        boolean compact=type==GunHandling.COMPACT;
        var shortPose=compact&&!single&&draft==null?CompactStance.fit(WeaponSizes.hull(geo),artwork,
                axis.z,shape==null||"pistol".equals(shape.poseTemplate())?0:shape.length(),false):null;
        if(shortPose==null)CompactStance.forget(actor);
        else if(continuous && preview==null)zoom=Mth.approach(old.aim,goal,Math.max(0,age-old.age)*.165f);
        var shieldReload=shield?ShieldReloadPose.sample(actor,partial):null;
        var bash=shieldReload==null?null:dev.junran.gunworkshop.ShieldBash.motion(actor,partial);
        float shieldAway=shieldReload==null||bash!=null?0:shieldReload.weight();
        float sidePose=flourish>0?dev.junran.gunworkshop.WorkshopAbilities.sideBlend(actor,stack,partial):0;
        var hold=stance==null && (compact || type==GunHandling.RIFLE)?ShoulderedPose.fit(compact,artwork,fit):null;
        float stanceWeight=(1-actor.getSwimAmount(partial))*(1-Mth.clamp(actor.walkAnimation.speed(partial)*.8f,0,.8f));
        float twist=-sign*(hold==null?posture.turn:hold.turn())*Mth.DEG_TO_RAD*stanceWeight;
        float twoHandAim=pistol && !single && !forwardHand && otherItem.isEmpty() && !data.reloading() && !actor.isSprinting()
                ?window(zoom,0,1)*(1-draw):0;
        if(twoHandAim>0)twist=Mth.lerp(twoHandAim,twist,model.head.yRot);
        if(hold!=null) {
            // Keep the grip triangle with the facing upper body while the head turns away from the hips.
            twist=Mth.clamp(twist+model.head.yRot,-1.65f,1.65f);
        }
        // Gunslinger Protocol's standing/walking silhouette leads with the main shoulder.
        // In player-model space the leading shoulder rotates in the opposite direction
        // to the two-handed stance. Keep the look direction independent of the body.
        float cowboy=dev.junran.gunworkshop.CowboyDraw.visualWeight(actor,stack,partial)*(1-lift)*(1-zoom);
        float blade=0;
        float hipTurn=0;
        if(slideHand==null && pistol && single && !shield && !occupied && !actor.isPassenger() && (actor.getPose()==net.minecraft.world.entity.Pose.STANDING || actor.isCrouching())) {
            blade=(1-draw)*(1-.62f*lift);
            float stride=Mth.clamp(actor.walkAnimation.speed(partial),0,1);
            float turn=Mth.lerp(window(zoom,0,1),9f,65f)-5f*stride;
            float target=Mth.wrapDegrees(model.head.yRot*Mth.RAD_TO_DEG+sign*turn)*Mth.DEG_TO_RAD;
            twist=Mth.lerp(blade,twist,target);
            // Turn both hip sockets about the pelvis so the visible front follows the
            // leading shoulder. Fade the leg adjustment into the vanilla walking stride.
            hipTurn=twist*.68f*(1-stride)*blade;
            float hipX=(model.leftLeg.x+model.rightLeg.x)*.5f;
            float hipZ=(model.leftLeg.z+model.rightLeg.z)*.5f;
            turnHip(model.leftLeg,hipX,hipZ,hipTurn);
            turnHip(model.rightLeg,hipX,hipZ,hipTurn);
            model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
        }
        float torsoPitch=canTurn(actor)&&!shield?AimStance.bend(model.head.xRot,zoom*(1-lift)):0;
        if(stance!=null)torsoPitch*=.48f*(1-low);
        boolean cradle=stance!=null && !single;
        float highPose=cradle?window(zoom,0,1)*(1-lift)*(1-low):0;
        boolean fastCarry=FastRunView.stow(actor,partial)>0;
        float soloRun=pistol&&single&&slideHand==null&&!shield&&!occupied&&loadingHand==null&&draft==null
                ?FastRunView.stow(actor,partial)*(1-low)*(1-lift)*(1-zoom)*(1-draw)*(1-cowboy)*(1-flourish):0;
        float soloStep=soloRun>0?-emptySwing(actor,arm,partial):0;
        float suppressCarry=(slideHand!=null || pistol && single && (!fastCarry||soloRun>0) || shield)?1:Math.max(draw,Math.max(lift,Math.max(raise,kick)));
        // Pose the whole upper body before solving the arms. A late rotation of a
        // single wrist used to swing the second hand out of reach during a stride.
        float running=cradle?SprintCarry.weight(actor,stack,partial,arm,suppressCarry)*(1-low):0;
        // Seat the prop only once the torso has brought it around from the side.
        float sightBlend=sniper&&fit!=null?window(highPose,.53f,1f)*(1-draw)*(1-running):0;
        float proneSight=sniper&&cradle?window(low,.55f,1f)*(1-lift)*(1-draw)*(1-dive):0;
        var mounted=sightBlend>0||proneSight>0?ThirdPersonSight.mountedView(stack,geo):null;
        if(mounted==null)sightBlend=0;
        // The native raise spans only a few ticks. Keep most of its travel
        // linear so torso, wrists and prop don't all accelerate on the middle tick.
        float compactAim=shortPose==null?0:Mth.lerp(.22f,zoom,window(zoom,0,1))*(1-lift)*(1-draw);
        float compactRun=shortPose==null?0:preview!=null?(preview==dev.junran.gunworkshop.studio.ThirdMotion.State.SPRINT?1:0):
                SprintCarry.weight(actor,stack,partial,arm,suppressCarry);
        float manual=shortPose==null || preview!=null?0:
                CompactStance.carry(actor,arm,continuous,age,goal>0,data.shootAnimationTimer.get()>0 ||
                        actor==net.minecraft.client.Minecraft.getInstance().player && com.atsuishio.superbwarfare.event.ClientEventHandler.holdingFireKey,
                        last==Long.MIN_VALUE?-1:shotAge);
        // Draw, manual carry and sprint share a single diagonal clip. No idle timeout.
        float compactRest=shortPose==null?0:Math.max(draw,Math.max(manual,compactRun))*(1-lift)*(1-compactAim);
        float micro=shortPose!=null && mode==AUTO && !shield && otherItem.isEmpty() && CompactStance.micro(stack)
                ?(preview==null?CompactStance.hip(actor):shotAge<10000?1:0)*(1-compactAim)*(1-lift)*(1-compactRest):0;
        // Keep the same torso, shoulders and grips in both forward poses.
        float compactUp=shortPose==null?0:(1-lift)*(1-compactRest)*(1-micro);
        float compactWalk=Mth.clamp(actor.walkAnimation.speed(partial),0,1)*compactRest;
        float relaxed=cradle?(1-window(zoom,0,1))*(1-lift)*(1-low):0;
        float atSide=relaxed*(1-running);
        float frontCarry=type==GunHandling.SHOTGUN||rifle?atSide:0;
        float stride=actor.walkAnimation.position(partial)*.6662f;
        float runSwing=running*actor.walkAnimation.speed(partial);
        if(stance!=null){
            // Let the support arm cross the chest, instead of turning the entire
            // chest sideways to bring the two shoulder sockets together.
            float turn=(cradle?Mth.lerp(highPose,61f,67f):Mth.lerp(zoom,.62f,.49f)*posture.turn)*(1-.70f*low);
            turn-=4f*atSide+32f*frontCarry+36f*running;
            if(supportGun)turn+=machine?6f:3f;
            if(precision)turn-=(sniper?3f:8f)*highPose*(1-low);
            float limit=cradle?1.52f:1.26f;
            twist=Mth.clamp(model.head.yRot-sign*turn*Mth.DEG_TO_RAD,-limit,limit);
        }
        if(shortPose!=null){
            // Bring the jacket up under the raised pose without swinging the arms out to the side.
            float turn=34f-48f*compactUp-10f*compactRest;
            turn=Mth.lerp(micro,turn,-9f+5f*Mth.clamp(actor.walkAnimation.speed(partial),0,1));
            twist=Mth.clamp(model.head.yRot-sign*turn*Mth.DEG_TO_RAD,-1.62f,1.62f);
            torsoPitch*=.52f;
        }
        if(launcher||twin){
            twist=Mth.clamp(model.head.yRot-sign*(twin?5f:42f+4f*zoom)*Mth.DEG_TO_RAD,-1.2f,1.2f);
            torsoPitch*=.45f;
        }
        if(bocek!=null){
            twist=Mth.clamp(model.head.yRot-sign*Mth.lerp(raise,8f,74f)*Mth.DEG_TO_RAD,-1.54f,1.54f);
            float engaged=1-BocekPose.relaxed(raise,low);
            twist*=engaged;
            torsoPitch*=.4f*engaged;
        }
        float bodyPitch=posture.lean*Mth.DEG_TO_RAD*(stance==null?stanceWeight:(1-low)*.5f)+torsoPitch;
        if(shortPose!=null)bodyPitch=torsoPitch+(3f+3.5f*compactUp+6f*compactRun)*Mth.DEG_TO_RAD;
        bodyPitch+=(highPose*4f+running*8f)*Mth.DEG_TO_RAD;
        if(stance==null&&low>0){
            twist*=1-.78f*low;
            torsoPitch*=1-low;
            bodyPitch*=1-low;
        }
        if(bash!=null)twist+=bash.shoulderTurn();
        var torsoTurn=stance==null?new Quaternionf().rotateY(twist).rotateX(torsoPitch)
                :new Quaternionf().rotationZYX(model.body.zRot,model.body.yRot+twist,model.body.xRot+bodyPitch);
        if(shortPose!=null)torsoTurn.rotateY(-sign*39f*compactUp*(1-low)*Mth.DEG_TO_RAD);
        float yaw=longGun?model.head.yRot:Mth.clamp(model.head.yRot,-1.28f,1.28f);
        float pitch=longGun?model.head.xRot:Mth.clamp(model.head.xRot,-1.4f,1.4f);
        if(shortPose!=null||launcher||twin)pitch=Mth.clamp(pitch,-.46f,.46f);
        if(stance!=null||low>0){
            // Vanilla rotates the whole dry swimming model by -90 degrees. Compensate
            // only that exact amount. Drive the grip by a separate bounded angle.
            float groundPitch=ProneTurn.view(actor,actor.getViewXRot(partial),partial,true)*Mth.DEG_TO_RAD;
            pitch=Mth.lerp(low,Mth.clamp(pitch,-.48f,.48f),Mth.clamp(groundPitch,-.24f,.095f))-low*Mth.HALF_PI;
            yaw=Mth.lerp(low,yaw,Mth.clamp(yaw,-.26f,.26f));
            z-=low*(.65f+dive*1.1f);
        }
        if(bocek!=null&&(low>0||prone)){
            // Vanilla changes the head on the first swimming tick. Use the same
            // interpolation as the dry prone body, including the rise transition.
            float viewPitch=ProneTurn.view(actor,actor.getViewXRot(partial),partial,true)*Mth.DEG_TO_RAD;
            pitch=Mth.lerp(low,Mth.clamp(viewPitch,-.48f,.48f),Mth.clamp(viewPitch,-.24f,.095f))-low*Mth.HALF_PI;
            model.head.setRotation(pitch,yaw,model.head.zRot);
            model.hat.copyFrom(model.head);
        }
        float eyeX=model.head.x,eyeY=model.head.y-4.4f,eyeZ=model.head.z;
        if(hold!=null || pistol || stance!=null || shortPose!=null) {
            float sightWeight=window(zoom,0,1)*(1-lift);
            // Keep the neck on the actor. One eased weight for nod, bank and neck
            // offset avoids a tiny counter-rotation at the start of the lift.
            float nod=window(compactAim,0,1);
            float bank=shortPose!=null?6f*nod:(pistol?7f:compact?10f:stance!=null?7f:13f)*sightWeight+highPose*4f;
            var headRotation=new Quaternionf().rotationZYX(model.head.zRot,yaw,pitch)
                    .rotateZ(sign*bank*Mth.DEG_TO_RAD)
                    .rotateX((9f*lift+highPose*3f+3f*nod)*Mth.DEG_TO_RAD);
            if(sightBlend>0)headRotation.rotateY(-sign*10f*sightBlend*Mth.DEG_TO_RAD)
                    .rotateX(16f*sightBlend*Mth.DEG_TO_RAD);
            var angles=GripContact.eulerZYX(headRotation);
            model.head.setRotation(angles.x,angles.y,angles.z);
            var lean=(stance==null?new Vector3f(sign*.55f,.23f,-.55f):new Vector3f(sign*.3f,.12f,0)).mul(sightWeight).rotateY(yaw);
            if(cradle)lean.add(new Vector3f(sign*.76f,.08f,-.65f).mul(highPose).rotateY(yaw));
            if(sightBlend>0)lean.add(new Vector3f(0,.18f,1.21f).mul(sightBlend).rotateY(yaw));
            if(shortPose!=null){
                var shift=new Vector3f(0,0,-1.32f*compactUp*(1-low)).rotateY(yaw);
                model.body.setPos(model.body.x+shift.x,model.body.y,model.body.z+shift.z);
                lean.set(sign*.20f,.24f,0).mul(nod).rotateY(yaw);
            }
            model.head.setPos(model.head.x+lean.x,model.head.y+lean.y,model.head.z+lean.z);
            model.hat.copyFrom(model.head);
        }
        // Keep each elbow on its own side as the upper body turns. The gun can move farther than the wrist.
        var wristTurn=new Quaternionf().rotateY(yaw*.55f).rotateX((pitch-torsoPitch)*.72f);
        var mainSkin=arm==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
        var root=shoulder(mainSkin,torsoTurn);
        Vector3f raisedUpper=null;
        if(flourish>0){
            // In front projection the upper arm slopes down and out; the forearm folds straight up.
            raisedUpper=new Vector3f(sign*.84f,.53f,-.14f).normalize(PlayerArmRig.UPPER).rotate(torsoTurn);
        }
        var side=arm.getOpposite();
        var other=side==HumanoidArm.LEFT?model.leftArm:model.rightArm;
        var supportRoot=shoulder(other,torsoTurn);
        if(shortPose!=null){
            root.add(new Vector3f(sign*.45f,.15f-.60f*compactUp,-1.5f-.85f*compactUp).rotateY(yaw).mul(1-low));
            supportRoot.add(new Vector3f(sign*(1.12f+.52f*compactUp),.12f-.46f*compactUp,-1.42f-.83f*compactUp).rotateY(yaw).mul((1-micro)*(1-low)));
            // Let the shoulders follow an upward look instead of straightening the elbows.
            float rise=window(-pitch,0,.30f)*compactUp*(1-low);
            root.add(new Vector3f(0,-.55f,-.50f).mul(rise).rotateY(yaw));
            supportRoot.add(new Vector3f(0,-.88f,-1.10f).mul(rise).rotateY(yaw));
        }
        if(cradle){
            // The collar moves with the upper body before solving the two elbows.
            supportRoot.add(new Vector3f(sign*1.05f,.33f-.2f*highPose,-1.15f).rotateY(yaw).mul(1-low));
            root.add(new Vector3f(sign*(1.24f+.55f*highPose-.95f*frontCarry),.1f,-.30f).rotateY(yaw).mul(1-low));
            // With both hands closer to centre, leave the upper arm on the jacket.
            supportRoot.add(new Vector3f(sign*(.5f*atSide+.98f*frontCarry-1.5f*running),.25f*relaxed,-.6f*relaxed-.8f*frontCarry).rotateY(yaw));
        }
        var palm=new Vector3f(sign*(x-5+lift*.65f),y-2+style.reloadDip*lift+sway,
                -z+lift*1.9f+kick*.37f).rotate(wristTurn).add(root);
        if(single && longGun)
            palm.set(root).add(new Vector3f(sign*Mth.lerp(zoom,.75f,-.50f),
                    Mth.lerp(zoom,5.0f,.55f)+draw*.75f,-Mth.lerp(zoom,5.9f,8.65f)).rotate(wristTurn));
        float fromBelt=cowboy>0?1-dev.junran.gunworkshop.CowboyDraw.liftProgress(actor,partial):0;
        if(pistol) {
            var wrist=new Vector3f(sign*(single?3.2f:x),y+sway,-z+(single?0:1.65f*zoom)+lift*1.6f).rotateX(pitch-torsoPitch*.65f).rotateY(yaw);
            // Carry the hand forward with the shoulder as the character turns side-on.
            float aimBlend=window(zoom,0,1);
            if(single)wrist.add(singleRestOffset(sign,pitch,yaw).mul(1-aimBlend));
            wrist.fma(blade*5.1f*aimBlend,new Vector3f(0,0,-1).rotateX(pitch).rotateY(yaw));
            wrist.lerp(new Vector3f(sign*1.4f,2.8f,-6.2f).rotateY(yaw),lift);
            wrist.lerp(new Vector3f(sign*(5.2f+.35f*fromBelt),11.3f+fromBelt*1.4f-Mth.sin(fromBelt*Mth.PI)*1.1f,
                    -5.2f+7.3f*fromBelt-kick*.45f).rotateX(pitch*.65f*(1-fromBelt)).rotateY(yaw),cowboy);
            if(shield){
                float guard=shieldReload==null?ShieldCarry.guard(actor,shieldHand,partial):shieldReload.viewGuard();
                // Keep the longer mesh clear of the jacket at rest and the outer rim
                // when raised. Relax the extra space during the shield exchange.
                if(shieldProp)wrist.add(new Vector3f(sign*1.95f,0,-.65f).rotateY(yaw).mul(1-shieldAway));
                wrist.fma(guard,new Vector3f(sign*4.6f,.3f,0).rotateY(yaw));
            }
            if(soloRun>0){
                var sideCarry=new Vector3f(sign*1.05f,7.45f-1.95f*soloStep,-3.65f-4.1f*soloStep)
                        .rotate(torsoTurn).add(root);
                wrist.lerp(sideCarry,soloRun);
            }
            palm.set(wrist);
        }
        var pole=new Vector3f(sign*posture.mainElbow,1,.46f);
        var aim=new Quaternionf().rotateY(yaw+(longGun?0:sign*Mth.lerp(zoom,rest.yaw,sighted.yaw)*Mth.DEG_TO_RAD))
                .rotateX(pitch+((hold==null?style.reloadDip*3:-15f)*lift-4*kick+draw*27+(longGun?0:Mth.lerp(zoom,rest.pitch,sighted.pitch)))*Mth.DEG_TO_RAD)
                .rotateZ(sign*(Mth.lerp(zoom,hold==null?rest.cant:hold.cant(),sighted.cant)+(hold==null?style.reloadRoll:26f)*lift)*Mth.DEG_TO_RAD);
        if(soloRun>0)aim.slerp(new Quaternionf(torsoTurn).rotateYXZ(-sign*.09f,-.56f-.25f*soloStep,sign*.13f),soloRun);
        if(yoke!=null){
            aim.set(torsoTurn).rotateX(5f*draw*Mth.DEG_TO_RAD);
        }else if(launcher||twin){
            aim.rotationYXZ(yaw,pitch+((twin?8f:5f)*(1-zoom)+14f*draw+10f*lift-2f*kick)*Mth.DEG_TO_RAD,
                    sign*lift*.105f);
        }
        if(shortPose!=null){
            // Turn the entire cradle with the stride, never the prop separately from the arms.
            float sweep=compactRest*51f+1.25f*Mth.cos(stride)*compactWalk;
            float dip=compactRest*28f+1.25f*Mth.sin(stride)*compactWalk;
            aim.rotationY(yaw+sign*sweep*Mth.DEG_TO_RAD)
                    .rotateX(pitch*(1-.74f*compactRest)+(dip-15f*lift-3f*kick)*Mth.DEG_TO_RAD)
                    .rotateZ(sign*(12f*compactRest+23f*lift)*Mth.DEG_TO_RAD);
        }
        if(stance!=null){
            float depression=Mth.lerp(zoom,rest.pitch,0f)*(1-low);
            float carryPitch=precision?(sniper?-7f:-4f):boxed?-11f:-16f;
            if(cradle)depression+=(carryPitch-rest.pitch)*atSide+(12.5f-rest.pitch)*running+1.2f*Mth.sin(stride)*runSwing;
            float loadAngle=Mth.lerp(low,stance==ShotgunStance.Shape.HEAVY?5f:-8f,-3f);
            aim.rotationY(yaw+sign*(3.5f*atSide+36f*running+1.4f*Mth.cos(stride)*runSwing)*Mth.DEG_TO_RAD)
                    .rotateX(pitch*(1-.65f*running)+(depression+loadAngle*lift-2.4f*kick+draw*9f*(1-low))*Mth.DEG_TO_RAD)
                    .rotateZ(sign*(Mth.lerp(zoom,rest.cant,1f)+style.reloadRoll*lift*(1-.66f*low)+9f*running)*Mth.DEG_TO_RAD);
        }
        Quaternionf gestureWrist=null;
        if(flourish>0){
            var raised=new Quaternionf().rotateY(yaw).rotateX(-1.50f);
            var profile=new Quaternionf().rotateY(yaw+sign*76f*Mth.DEG_TO_RAD).rotateX(-18f*Mth.DEG_TO_RAD);
            var turn=raised.slerp(profile,sidePose);
            if(sidePose>0 && sidePose<1){
                // Slerping the full frame also rolls the prop: its tip can briefly peek
                // through the hair. Keep the screen-plane sweep on the rear side throughout.
                var from=turn.transform(new Vector3f(0,0,-1));
                var silhouette=new Vector3f(from).rotateY(-yaw);
                float depth=Mth.lerp(sidePose,-Mth.cos(1.50f),-Mth.cos(76f*Mth.DEG_TO_RAD)*Mth.cos(18f*Mth.DEG_TO_RAD));
                depth+=.13f*4f*sidePose*(1-sidePose);
                silhouette.set(silhouette.x,silhouette.y,0).normalize(Mth.sqrt(1-depth*depth));
                silhouette.z=depth;
                turn.premul(new Quaternionf().rotationTo(from,silhouette.rotateY(yaw)));
            }
            aim.slerp(turn,flourish);
            // A square skin needs less roll than its prop; keep the crease out of the palm.
            gestureWrist=new Quaternionf().rotateY(yaw).rotateZ(-sign*26f*Mth.DEG_TO_RAD*sidePose*flourish).rotateY(-yaw);
        }
        aim.rotateZ(sign*.17f*cowboy).rotateX(-1.15f*fromBelt*cowboy);
        var target=new Matrix3f().set(aim).mul(HeldWeaponRig.basis(new Vector3f(0,0,-1),new Vector3f(0,-1,0)));
        var display=draft==null?resource.itemDisplay.get(arm==HumanoidArm.RIGHT?"thirdperson_righthand":"thirdperson_lefthand"):null;
        // Third-person artwork with an authored display scale (including pack weapons) keeps it.
        // Large uncalibrated viewmodels need a shoulder-sized world presentation.
        float defaultScale=switch(itemFamily) {
            case SIDEARM -> .72f;
            case COMPACT, HANDHELD_LAUNCHER -> .56f;
            default -> .46f;
        };
        // Retain the unpaired mesh's sizing and slider, but never apply its
        // shoulder or support-hand transforms to the paired pose.
        var meshFit=shieldProp && flare!=null?StockFit.resolve(stack,geo,flare,axis.z,0,itemFamily):fit;
        var size=meshFit!=null?new Vector3f(meshFit.scale()):display==null?new Vector3f(defaultScale):display.scale;
        if(meshFit==null)size=new Vector3f(WeaponSizes.scale(stack,WeaponSizes.heldSpan(stack,geo),size.z));
        // Authored bow limbs and crossbow stocks use model pixels at their original scale.
        // SBW's carrier item supplies its own display scale, which is unrelated to this draft.
        if(bow||cross)size=new Vector3f(1);
        if(stance!=null && !rifle && draft==null){
            float physicalSpan=WeaponSizes.wholeSpan(geo);
            var dimensions=ModelGrip.profile(stack);
            float pixels=dimensions!=null&&dimensions.length()>0?dimensions.length():ShotgunStance.length(stance);
            if(physicalSpan>.01f)size=new Vector3f(pixels/(16*physicalSpan));
        }
        var compactSize=shieldProp && itemFamily==GunHandling.COMPACT && draft==null
                ?CompactStance.fit(WeaponSizes.hull(geo),artwork,axis.z,shape==null?0:shape.length(),false):shortPose;
        if(compactSize!=null)size=new Vector3f(compactSize.scale());
        // Changing a clip or a built-in variant must not resize the receiver.
        if(flower&&converted)size=new Vector3f(WeaponSizes.scale(stack,WeaponSizes.heldSpan(stack,geo),.72f));
        if(launcher||twin)size=new Vector3f(yoke!=null?yoke.scale:LauncherShoulder.scale(geo,artwork,size.z,twin));
        size=new Vector3f(size).mul(WorldPoseSize.scale(stack));
        // The detailed mesh and its contact points use the same model-to-player matrix.
        var at=new Matrix4f().translation(new Vector3f(palm).div(16))
                .mul(new Matrix4f(target.mul(source.transpose()))).scale(size);
        boolean socketPistol=pistol && single && draft==null && shape!=null && shape.palmFromSocket()!=null
                && "body".equals(shape.main()) && artwork.handleCenter()!=null;
        var grip=socketPistol?artwork.handleCenter():mainContact.surface();
        at.translate(-grip.x,-grip.y,-grip.z);
        if(yoke!=null)yoke.place(geo,at,root,supportRoot,torsoTurn,sign);
        else if(launcher||twin)LauncherShoulder.place(geo,at,model.head,sign,artwork,flare,zoom,draw,lift,twin,yaw,sway);
        if(shortPose!=null){
            // Blend to the skin eye before evaluating the two palm targets.
            float height=5.25f-1.35f*compactRest+sway+1.2f*lift-.19f*Mth.cos(2*stride)*compactWalk;
            var pocket=new Vector3f(sign*(4.32f+.76f*compactRest),height,-3.34f+kick*.32f)
                    .rotateY(yaw).add(model.body.x,model.body.y,model.body.z);
            shortPose.place(at,grip,pocket);
            if(micro>0){
                var base=STYLES.get(GunHandling.SIDEARM).rest;
                var wrist=new Vector3f(sign*3.2f,base.height+sway,-base.reach).rotateX(pitch-torsoPitch*.65f)
                        .rotateY(yaw).add(singleRestOffset(sign,pitch,yaw));
                var handAnchor=artwork.handleCenter()!=null?artwork.handleCenter():grip;
                var delta=wrist.div(16).sub(at.transformPosition(new Vector3f(handAnchor))).mul(micro);
                at.translateLocal(delta.x,delta.y,delta.z);
            }
            if(compactUp>0){
                // Offset in view space, not by pitching the model down. Both hands follow the mesh.
                var lower=new Vector3f(0,2.25f*(1-compactAim),0).rotateX(pitch).rotateY(yaw);
                shortPose.raise(at,model,ThirdPersonSight.locator(stack,geo),sign,compactUp,lower);
            }
        }else if(stance!=null&&fit!=null){
            // The reference puts the stock in front of the shoulder, with the rear
            // hand under it and the fore-end cradled beneath the barrel.
            var pocket=new Vector3f(sign*Mth.lerp(zoom,4.15f,4.65f),Mth.lerp(zoom,6.85f,2.2f)+lift*1.4f,-3.1f)
                    .rotate(torsoTurn).add(model.body.x,model.body.y,model.body.z);
            if(cradle){
                var forward=new Vector3f(0,0,-1).rotateY(yaw);
                var outside=new Vector3f(sign,0,0).rotateY(yaw);
                pocket.set(root).fma(.18f,forward).fma(.40f,outside);
                // Stage the lift in the chest frame. The skin's chin is a broad face,
                // not an eye locator. Resolve its final clearance after the peek transform.
                var raised=new Vector3f(root).fma(1.05f,forward).fma(.53f,outside);
                raised.y=model.body.y+2.1f;
                pocket.y=model.body.y+8.1f+lift*.60f;
                pocket.lerp(raised,highPose);
                // The low silhouette follows the outside of the jacket, past the
                // waist. The arm folds back while the opposite hand stays higher.
                // Move the whole rig back before solving either arm. With a
                // frontal torso the far hand would otherwise straighten first.
                pocket.y+=1.95f*atSide-(boxed?.64f:1.14f)*frontCarry-2.75f*running-.19f*Mth.cos(2*stride)*runSwing;
                if(supportGun)pocket.y+=(machine?1.5f:.65f)*(1-highPose);
                if(precision)pocket.y-=(sniper?1.2f:2.1f)*frontCarry;
                // In the frontal variant the rear passes behind the shoulder line.
                // Move both contacts with the mesh; the posed jacket limits the inset.
                pocket.fma(1.72f*atSide-2.54f*frontCarry+1.9f*running,outside)
                        .fma(-2.95f*atSide-1.85f*frontCarry+2f*running,forward);
            }
            var shift=pocket.sub(at.transformPosition(new Vector3f(fit.pad())).mul(16)).mul((1-low)*(1-.42f*lift)/16);
            at.translateLocal(shift.x,shift.y,shift.z);
        } else if(fit!=null) {
            // Torso contact is on the front surface. Raise the pad from the chest to the
            // shoulder pocket as the sights come up, clear of the eight-pixel head.
            var pocket=new Vector3f(sign*Mth.lerp(zoom,hold==null?3.55f:hold.pocketSide(),hold==null?4.65f:5.3f),
                    root.y+Mth.lerp(zoom,hold==null?2.4f:1.65f,-.95f)+mcDrop
                            +lift*(hold==null?style.reloadDip:.55f)+draw*(hold==null?2.4f:.65f)+sway,
                    hold==null?-2.1f-mcDrop*.55f:-1.45f).rotate(torsoTurn);
            if(hold!=null) {
                var outer=new Vector3f(sign,0,0).rotateY(yaw);
                pocket.fma(Mth.lerp(zoom,compact?.65f:1.65f,compact?1.25f:2.05f),outer);
                pocket.y-=Mth.lerp(zoom,compact?-.4f:1.6f,compact?.9f:2.15f)*(1-.4f*lift);
            }
            var butt=at.transformPosition(new Vector3f(fit.pad())).mul(16);
            var shift=pocket.sub(butt);
            at.translateLocal(shift.x/16,shift.y/16,shift.z/16);
            if(hold!=null) {
                var adjust=ShoulderedPose.fitReach(at,artwork,root,supportRoot,new Vector3f(1,0,0).rotate(aim),
                        new Vector3f(0,1,0).rotate(aim),sign).mul((1-lift)/16);
                at.translateLocal(adjust.x,adjust.y,adjust.z);
            }
            var mc=net.minecraft.client.Minecraft.getInstance();
            Vector3f endpoint=null;
            if(mc.player==actor && mc.getCameraEntity()==actor && mc.hitResult!=null
                    && mc.hitResult.getType()!=net.minecraft.world.phys.HitResult.Type.MISS
                    && lift==0 && draw==0 && kick==0) {
                float depth=(float)actor.getEyePosition(partial).distanceTo(mc.hitResult.getLocation())*16;
                var view=new Vector3f(0,0,-1).rotateX(pitch).rotateY(yaw);
                endpoint=new Vector3f(eyeX,eyeY,eyeZ).fma(Math.max(64,depth),view);
            }
            for(int pass=0;pass<3;pass++) {
                if(endpoint!=null) {
                    var pivot=at.transformPosition(new Vector3f(fit.pad())).mul(16);
                    var radial=at.transformPosition(new Vector3f(flare)).mul(16).sub(pivot);
                    var forward=at.transformDirection(new Vector3f(axis)).normalize();
                    var desired=new Vector3f(endpoint).sub(pivot);
                    float along=radial.dot(forward);
                    float disc=along*along+desired.lengthSquared()-radial.lengthSquared();
                    if(disc>0) {
                        float ray=(float)Math.sqrt(disc)-along;
                        if(ray>0) {
                            var correction=new Quaternionf().rotationTo(radial.fma(ray,forward).normalize(),desired.normalize());
                            pivot.div(16);
                            at.set(new Matrix4f().translation(pivot).rotate(correction)
                                    .translate(-pivot.x,-pivot.y,-pivot.z).mul(at));
                            aim.premul(correction);
                        }
                    }
                }
                var clearance=fit.clearHead(at,model.head,sign);
                if(clearance.lengthSquared()<1e-8f)break;
                at.translateLocal(clearance.x/16,clearance.y/16,clearance.z/16);
            }
        }
        if(shortPose==null && stance==null && !bow && (pistol || fit!=null || cross)) {
            ThirdPersonSight.align(stack,geo,model,at,axis,sign,window(zoom,0,1)*(1-lift)*(1-draw)*(1-shieldAway),fit);
        }
        var carry=cradle||(launcher||twin)&&!fastCarry||shortPose!=null?null:SprintCarry.apply(actor,stack,at,mainContact.surface(),partial,arm,WorldHoldLayers.carry(type),suppressCarry);
        if(carry!=null)aim.premul(carry);
        if(raisedUpper!=null){
            // Keep both poses on the same side of the silhouette, independent of prop length.
            var mark=new Vector3f(root).add(raisedUpper).add(0,-PlayerArmRig.ELBOW_TO_GRIP,0);
            var anchor=artwork.handleCenter()!=null?artwork.handleCenter():mainContact.surface();
            var contact=arms.closedPalm(at.transformPosition(new Vector3f(anchor)).mul(16),
                    new Vector3f(sign,0,0).rotate(aim),new Vector3f(0,1,0).rotate(aim));
            var correction=mark.sub(contact).mul(flourish/16f);
            at.translateLocal(correction.x,correction.y,correction.z);
        }
        // The support hand stays on the shield. Carry the actual magazine well / open
        // cylinder to its inside edge with the gun hand and make room for the insertion.
        var mag=locator(geo,"magazine_pos");
        float fingerReach=pistol&&cylinder==null?1.52f:.95f;
        var shieldContact=shieldReload==null||shieldReload.work()<=0?null:new Vector3f(shieldReload.palm()).add(sign*fingerReach,.15f,.20f);
        Vector3f shieldStroke=null;
        if(shieldContact!=null && pistol){
            Vector3f port=cylinder==null?null:cylinder.portContact(geo,at);
            if(port==null && mag!=null){
                boolean positiveSide=new Matrix4f(at).invert().transformDirection(new Vector3f(-sign,0,0).rotate(aim)).x>0;
                var mesh=ShoulderedPose.magazine(stack,geo,positiveSide);
                port=at.transformPosition(new Vector3f(mesh==null?mag:mesh.surface())).mul(16);
            }
            if(port!=null){
                float separation=cylinder==null?2.9f*window(phase,.14f,.30f)*(1-window(phase,.62f,.84f)):0;
                var shift=new Vector3f(shieldContact).sub(port);
                var guide=cylinder==null&&data.reloading()&&data.reload.stage()==0?
                        dev.junran.gunworkshop.client.PistolMagazineExchange.clearance(geo,data):null;
                if(guide!=null){
                    // Move the grip onto the magazine along its own axis. Arm reach
                    // corrections may shift the pair together, never cross the well.
                    var bone=geo.getBone("magazine_pos");
                    var guideFrame=new Matrix4f(at);
                    if(bone.parentIndex()>=0)guideFrame.mul(geo.getGlobalTransform(bone.parentIndex()));
                    boolean fast=dev.junran.gunworkshop.MagazineReload.quick(stack);
                    float drop=dev.junran.gunworkshop.MagazineReload.RELEASE;
                    float pull=fast?.28f*window(phase,.025f,drop)+.72f*window(phase,drop,.35f):window(phase,.15f,.31f);
                    shieldStroke=guideFrame.transformDirection(guide).mul(pull*(1-window(phase,.62f,fast?.76f:.84f)));
                    shift.sub(shieldStroke);
                }else shift.y-=separation;
                var gripPos=at.transformPosition(new Vector3f(mainContact.surface())).mul(16);
                var reach=new Vector3f(gripPos).add(shift).sub(root);
                if(reach.lengthSquared()>11f*11f)shift.set(reach.normalize(11f)).add(root).sub(gripPos);
                float release=cylinder!=null||data.reload.stage()>0?1:data.reloading()?window(phase,0,.15f)*(1-window(phase,shieldStroke==null?.72f:.84f,.97f)):0;
                shift.mul(release*shieldReload.work()/16f);
                at.translateLocal(shift.x,shift.y,shift.z);
            }
        }
        palm.set(at.transformPosition(new Vector3f(mainContact.surface()))).mul(16);
        var support=at.transformPosition(new Vector3f(foreContact.surface())).mul(16);
        var supportPole=new Vector3f(-sign*(hold==null?posture.supportElbow:hold.supportElbow()),.95f,.43f);
        if(longGun) {
            // Upper-arm directions at the end of the standing HD2 reference clip, in the
            // source chest frame. Blend with the gun-specific elbow cue before solving.
            pole.lerp(new Vector3f(sign*.447f,.520f,-.728f).rotate(torsoTurn),.4f);
            supportPole.lerp(new Vector3f(-sign*.539f,.454f,-.709f).rotate(torsoTurn),.4f);
        }
        var nativeElbow=at.transformDirection(new Vector3f(mainContact.back())).normalize();
        pole.lerp(nativeElbow,longGun?.22f:.48f);
        supportPole.lerp(at.transformDirection(new Vector3f(foreContact.back())).normalize(),longGun?.22f:.53f);
        if(hold!=null) {
            // A dropped elbow leaves the stock and the side of the receiver visible.
            pole.set(sign*.40f,1.55f,.83f).rotateY(yaw);
            supportPole.set(-sign*.18f,1.35f,.48f).rotateY(yaw);
        }
        // The contact lies inside the palm pad. Keep the two fists on opposite sides of a common grip.
        var lateral=new Vector3f(1,0,0).rotate(aim);
        var rearSurface=new Vector3f(palm);
        var foreSurface=new Vector3f(support);
        Vector3f slideOffset=null;
        palm.fma(sign*.85f,lateral);
        support.fma(-sign*(stance!=null?.55f:.85f),lateral);
        if(cradle){
            // The sampled mesh contacts lie at the front of the block hands. Move
            // both centres along the prop, keeping the wrist normals on their faces.
            var along=new Vector3f(0,0,1).rotate(aim).mul(1-low);
            float rearInset=rifle?0:levered?1.18f:boxed?2.55f:1.95f;
            float foreInset=rifle?0:levered?.65f:2.36f;
            // The palm has width. On the longest meshes use the nearer part
            // of the same contact patch without shortening the upper arm.
            float span=new Vector3f(rearSurface).sub(foreSurface).dot(along)+rearInset-foreInset;
            if(!rifle)foreInset+=frontCarry*Mth.clamp(span-7.5f,0,.95f);
            palm.fma(rearInset,along);rearSurface.fma(rearInset,along);
            support.fma(foreInset,along);foreSurface.fma(foreInset,along);
            if(artwork.slidingSurface()!=null){
                // Keep the original reach proxy for body clearance. Only the free
                // wrist changes contact, and the clip already supplies its travel.
                slideOffset=at.transformPosition(new Vector3f(artwork.slidingSurface())).mul(16)
                        .sub(foreSurface).mul(1-lift);
            }
        }
        if(longGun) {
            // Keep the forearm below the fore-end. The top of the palm meets the gun.
            var down=new Vector3f(0,1,0).rotate(aim);
            // The boxed model already samples the lower face of a deep handle.
            if(shortPose!=null){
                palm.fma(2.05f,down);
                support.fma(1.68f,down);
            }else{
                palm.fma(boxed?-.40f:hold==null?.85f+.38f*atSide:1.55f,down);
                support.fma(hold==null?1.2f-.32f*atSide:1.75f,down);
            }
        }
        if(bocek==null && bow && tension>=0 && preview==null && GunHandling.nativeBow(stack)){
            // The support palm stays on the riser; the other follows the animated D-ring.
            var ring=WorldMechanismPlayback.contact(stack,geo,"Charge","D_ring",tension);
            if(ring!=null){
                var delta=at.transformPosition(ring).mul(16).sub(rearSurface).mul(window(tension,0,.23f));
                palm.add(delta);rearSurface.add(delta);
            }
        }
        float limbScale=stance!=null?(cradle?1.15f:1.04f):pistol?1.12f:launcher?1.18f:fit==null?1f:hold==null?1.42f:compact?1.12f:1.25f;
        if(launcher||twin){
            pole.set(sign*.54f,1.14f,.52f).rotateY(yaw);
            supportPole.set(-sign*.35f,1.38f,.28f).rotateY(yaw);
            limbScale=1.18f;
            if(twin){palm.set(rearSurface);support.set(foreSurface);}
            if(yoke==LauncherShoulder.Yoke.ARMOUR){
                pole.set(sign*.35f,1.1f,.9f).rotate(torsoTurn);
                supportPole.set(-sign*.40f,1.2f,.12f).rotate(torsoTurn);
                limbScale=1.34f;
            }
        }
        if(shortPose!=null){
            limbScale=1.14f;
            pole.set(sign*(.54f+.25f*compactUp),1.24f,.90f).rotateY(yaw);
            supportPole.set(-sign*.46f,1.35f,.12f).rotateY(yaw);
            var back=new Vector3f(0,0,1).rotate(aim);
            // Keep the back hand behind the other even on very short imported meshes.
            // Fold the elbows as a pair, preserving hand spacing and the mesh's scale.
            if(!flower){
                float inset=Mth.clamp(4.9f-new Vector3f(rearSurface).sub(foreSurface).dot(back),.75f,1.85f)+.76f;
                palm.fma(inset,back);rearSurface.fma(inset,back);
                float foreInset=Math.min(1.31f-.36f*compactUp,new Vector3f(rearSurface).sub(foreSurface).dot(back)-5.05f);
                support.fma(foreInset,back);foreSurface.fma(foreInset,back);
            }else if(!forwardHand){
                var outside=new Vector3f(lateral).mul(sign);
                arms.gripWithSide(palm,rearSurface,outside,root,pole,limbScale,0);
                arms.gripWithSide(support,foreSurface,new Vector3f(outside).negate(),supportRoot,supportPole,limbScale,0);
                support.set(palm).fma(-sign*2.85f,lateral).fma(-.7f,back)
                        .fma(.32f,new Vector3f(0,1,0).rotate(aim));
            }
            if(micro>0){
                var handle=artwork.handleCenter()!=null?artwork.handleCenter():grip;
                var centre=at.transformPosition(new Vector3f(handle)).mul(16);
                var outside=new Vector3f(lateral).mul(sign);
                var down=new Vector3f(0,1,0).rotate(aim);
                palm.lerp(arms.closedPalm(centre,outside,down),micro);
                pole.lerp(singlePole(outside,down,aim),micro);
            }
        }
        if(stance!=null){
            pole.set(sign*(.78f-(cradle?.06f:.36f)*highPose),1.32f,.36f+.32f*highPose).rotateY(yaw);
            supportPole.set(-sign*(.45f-.22f*highPose),1.29f,-.13f+.33f*highPose).rotateY(yaw);
            pole.lerp(new Vector3f(sign*1.4f,.73f,1.7f).rotateY(yaw),relaxed);
            supportPole.lerp(new Vector3f(-sign*.62f,1.40f,.68f).rotateY(yaw),relaxed);
            pole.lerp(new Vector3f(sign*.56f,1.30f,1.12f).rotateY(yaw),frontCarry);
            supportPole.lerp(new Vector3f(-sign*.62f,1.38f,.18f).rotateY(yaw),frontCarry);
            pole.lerp(new Vector3f(sign*.68f,1.32f,.48f).rotateY(yaw),running);
            if(precision){
                float raised=highPose*(1-low);
                pole.lerp(new Vector3f(sign*(sniper?.94f:.74f),1.22f,.69f).rotateY(yaw),raised);
                if(sightBlend>0)pole.lerp(new Vector3f(sign*.36f,1.65f,.35f).rotateY(yaw),sightBlend);
                supportPole.lerp(new Vector3f(-sign*(sniper?.22f:.46f),1.4f,.22f).rotateY(yaw),raised);
            }
        }
        if(pistol) {
            // Extend from elbow to wrist in the view plane. At ADS the elbow sits
            // behind the hand, rather than hanging immediately below the grip.
            var rearward=new Vector3f(sign*2.5f,.65f,4.0f).rotateX(pitch).rotateY(yaw);
            pole.set(rearSurface).sub(root).add(rearward);
            var offRear=new Vector3f(-sign*3.4f,.95f,3.5f).rotateX(pitch).rotateY(yaw);
            supportPole.set(foreSurface).sub(supportRoot).add(offRear);
            var outside=new Vector3f(lateral).mul(sign);
            var down=new Vector3f(0,1,0).rotate(aim);
            if(single) {
                var centre=artwork.handleCenter()!=null?at.transformPosition(new Vector3f(artwork.handleCenter())).mul(16):rearSurface;
                arms.encloseGrip(palm,centre,outside,down,root,limbScale);
                // Keep the elbow below and behind the fist in the same plane as the displayed arm.
                pole.set(singlePole(outside,down,aim));
                // Open the raised silhouette to the side; mirror the elbow along with the palm.
                if(raisedUpper!=null)pole.lerp(raisedUpper,flourish);
                // The pelvis unwinds during stride. Keep the old resting offsets
                // in the shoulder's yaw frame so the elbow stays behind the wrist.
                float restYaw=model.body.yRot+twist;
                supportPole.set(-sign*.15f,0,.65f).rotateY(restYaw);
                support.set(-sign*.22f,10.65f,.18f).rotateY(restYaw).add(supportRoot);
                if(soloRun>0){
                    support.lerp(new Vector3f(-sign*.85f,7.4f+1.9f*soloStep,-3.35f+4.85f*soloStep)
                            .rotate(torsoTurn).add(supportRoot),soloRun);
                    supportPole.lerp(new Vector3f(-sign*.25f,.32f,1).rotate(torsoTurn),soloRun);
                    pole.lerp(new Vector3f(sign*.3f,.35f,1).rotate(torsoTurn),soloRun);
                }
                float swipe=dev.junran.gunworkshop.CowboyDraw.sweepPhase(actor,stack,partial);
                if(swipe>=0){
                    float blend=(float)Mth.smoothstep(Mth.clamp(Math.min(swipe/.27f,(1-swipe)/.27f),0,1));
                    support.lerp(new Vector3f(-sign*1.6f,-3.3f+2.8f*swipe,1.4f-1.7f*swipe).rotate(aim).add(palm),blend);
                }
                foreSurface.set(support).fma(sign,lateral);
            } else {
                float thickness=Math.abs(new Vector3f(rearSurface).sub(foreSurface).dot(lateral));
                arms.gripWithSide(palm,rearSurface,outside,root,pole,limbScale,Math.min(.46f,.27f*thickness));
                float cradleWeight=Mth.lerp(window(zoom,0,1),.38f,1f)*(1-lift);
                arms.gripWithSide(support,foreSurface,new Vector3f(lateral).mul(-sign),supportRoot,supportPole,limbScale,0);
                if(!forwardHand)arms.cradle(support,foreSurface,palm,rearSurface,root,pole,supportRoot,
                        new Vector3f(0,0,-1).rotate(aim),down,limbScale,cradleWeight);
            }
        }
        if(single && longGun) {
            support.set(-sign*.22f,10.65f,.18f).rotateX(emptySwing(actor,side,partial)).add(supportRoot);
            foreSurface.set(support).fma(sign,lateral);
        }
        var travel=new Vector3f();
        boolean hideMagazine=false;
        boolean braced=stance!=null||shortPose!=null||launcher||twin||pistol&&!single;
        boolean mainLoads=tactical==null && !pistol && artwork.reloadWithMain();
        Vector3f carriedRound=null;
        // A sidearm presentation can still have a native shotgun action clip.
        boolean nativeClip=pistol && data.reloading() && data.get(com.atsuishio.superbwarfare.data.gun.GunProp.GUN_TYPE)
                ==com.atsuishio.superbwarfare.data.gun.GunType.SHOTGUN;
        var wholeShotgun=(grenade||shotgun!=null||nativeClip)&&shotgun!=ShotgunStance.Shape.HEAVY&&iterative==null&&data.reloading()
                ?IterativeGunPose.whole(data,phase):null;
        if(!occupied && cylinder!=null && lift>0){
            var targetRound=cylinder.portContact(geo,at);
            if(targetRound!=null){
                var outside=new Vector3f(lateral).mul(-sign);
                var belt=new Vector3f(-sign*5.35f,11.8f,-1.25f).rotateY(hipTurn).add(model.body.x,model.body.y,model.body.z);
                var contact=cylinder.hand(belt,targetRound);
                if(shieldContact!=null)contact.lerp(shieldContact,shieldReload.weight());
                support.lerp(new Vector3f(contact).fma(1.1f,outside),lift);
                foreSurface.lerp(contact,lift);
                supportPole.lerp(new Vector3f(-sign*.8f,1,.4f).rotate(torsoTurn),lift);
                carriedRound=cylinder.inHand() || cylinder.strip()!=null?contact:null;
            }
        } else if(!occupied && iterative!=null) {
            if(grenade||shotgun!=null||nativeClip)iterative.shotgunHands(data,geo,at,arm==HumanoidArm.LEFT,palm,support,root,supportRoot,false);
            else iterative.poseHands(data,geo,at,arm==HumanoidArm.LEFT,palm,support,root,supportRoot);
        } else if(!occupied&&wholeShotgun!=null){
            if(nativeClip && single){
                support.lerp(at.transformPosition(new Vector3f(foreContact.surface())).mul(16).fma(-sign*1.6f,lateral),lift);
            }
            wholeShotgun.shotgunHands(data,geo,at,arm==HumanoidArm.LEFT,palm,support,root,supportRoot,true);
        } else if(!occupied && lift>0 && dev.junran.gunworkshop.client.WorldMechanismPlayback.managed(stack,"animation.rpg.reload")) {
            var point=dev.junran.gunworkshop.client.WorldMechanismPlayback.contact(stack,geo,
                    data.reload.empty()?"ReloadEmpty":"ReloadNormal","rockets",phase);
            if(point!=null){
                var grab=at.transformPosition(point).mul(16);
                var hip=new Vector3f(-sign*5.25f,10.7f,-3.2f).rotateY(hipTurn).add(model.body.x,model.body.y,model.body.z);
                // A standing hip target lies behind the prone shoulder. Reach to the outside
                // of the chest instead; never use the first-person clip to drag the torso.
                hip.lerp(new Vector3f(-sign*6.5f,-2.7f,.15f),low);
                grab.lerp(new Vector3f(-sign*4.1f,-3.25f,.1f).lerp(grab,window(phase,.24f,.44f)),low);
                var loadPoint=hip.lerp(grab,window(phase,.14f,.29f));
                float follow=window(phase,0,.14f)*(1-window(phase,.68f,.86f));
                support.lerp(new Vector3f(loadPoint).fma(-sign,lateral),follow);
                support.y-=low*3.4f*4*follow*(1-follow);
                foreSurface.lerp(loadPoint,follow);
                supportPole.lerp(new Vector3f(-sign,1,.28f).rotate(torsoTurn),follow);
            }
        } else if(cylinder==null && iterative==null && lift>0 && mag!=null) {
            var well=at.transformPosition(new Vector3f(mag)).mul(16);
            var moving=mainLoads?palm:support;
            float direction=mainLoads?sign:-sign;
            var palmOffset=new Vector3f(direction*.85f,1.4f,0).rotate(aim);
            travel.set(direction*1.25f,3.9f,.7f).mul(extract).rotate(aim);
            Vector3f handTravel=travel;
            if(hold!=null || pistol || tactical!=null || stance==ShotgunStance.Shape.HEAVY || launcher || twin) {
                boolean positiveSide=new Matrix4f(at).invert().transformDirection(
                        new Vector3f(lateral).mul(direction)).x>0;
                var magazine=ShoulderedPose.magazine(stack,geo,positiveSide);
                boolean energyPack=supportGun && !occupied && data.isEnergyMagazine() && tactical==null
                        && !dev.junran.gunworkshop.MagazineReload.quick(stack);
                if(magazine!=null || pistol || tactical!=null || energyPack || braced&&!occupied) {
                    if(magazine!=null)well=at.transformPosition(new Vector3f(magazine.surface())).mul(16);
                    var belt=new Vector3f(direction*5.35f,pistol?12.1f:11.8f,pistol?-1.15f:-2.8f)
                            .rotateY(hipTurn).add(model.body.x,model.body.y,model.body.z);
                    float height=magazine==null?4.2f:magazine.height()*size.z*16;
                    palmOffset.set(lateral).mul(direction*.95f);
                    var exchange=energyPack?ShoulderedPose.supportPack(phase,well,new Vector3f(0,1,0).rotate(aim),direction,low):
                            tactical!=null?ShoulderedPose.tactical(tactical,phase,new Vector3f(moving).sub(palmOffset),well,belt,
                            new Vector3f(0,1,0).rotate(aim),new Vector3f(lateral).mul(direction),height):
                            ShoulderedPose.exchange(phase,well,belt,new Vector3f(0,1,0).rotate(aim),
                            new Vector3f(lateral).mul(direction),height,pistol,dev.junran.gunworkshop.MagazineReload.quick(stack));
                    if(!energyPack&&braced&&low>0&&tactical==null&&!dev.junran.gunworkshop.MagazineReload.quick(stack)){
                        var crawl=ShoulderedPose.supportPack(phase,well,new Vector3f(),direction,1);
                        float mix=window(low,.15f,.95f);
                        var path=new Vector3f(exchange.hand()).lerp(crawl.hand(),mix);
                        exchange=new ShoulderedPose.Exchange(path,path,mix>.5f?crawl.hidden():exchange.hidden());
                    }
                    travel.set(exchange.magazine());
                    handTravel=exchange.hand();
                    if(shieldContact!=null){
                        // Between retrieval and seating the fresh magazine stays at the
                        // shield fingers. The gun hand closes the remaining distance.
                        if(shieldStroke!=null)travel.set(shieldStroke);
                        else if(!exchange.hidden())travel.lerp(new Vector3f(shieldContact).sub(well),ShoulderedPose.contact(phase)*shieldReload.work());
                    }
                    hideMagazine=exchange.hidden();
                    reachOut=tactical==null?ShoulderedPose.contact(phase):
                            1-window(tactical.age(phase),tactical.seated(),Math.min(tactical.total(),tactical.seated()+Math.max(4,tactical.base()*.16f)));
                    if(pistol)supportPole.lerp(new Vector3f(direction*.8f,1,.4f).rotate(torsoTurn),reachOut);
                    if(braced&&!mainLoads){
                        float arc=window(phase,.18f,.38f)*(1-window(phase,.62f,.82f));
                        if(!pistol)supportPole.lerp(new Vector3f(direction*1.3f,.50f,-.85f),arc*(1-low)*(energyPack?1:.60f));
                    }
                }
            }
            if(!occupied){
                if(pistol || hold!=null || stance==ShotgunStance.Shape.HEAVY)(mainLoads?rearSurface:foreSurface).lerp(new Vector3f(well).add(handTravel),reachOut);
                moving.lerp(well.add(palmOffset).add(handTravel),reachOut);
            }
        }
        var move=new Vector3f();
        boolean cycling=!occupied && !single && !bow && !cross && !data.reloading() && data.bolt.actionTimer.get()>0;
        if(cycling){
            float p=Mth.lerp(partial,data.bolt.previousProgress(),data.bolt.currentProgress());
            var pump=shotgun==ShotgunStance.Shape.PUMP?IterativeGunPose.mechanism(data,geo,"pump",p):null;
            if(pump!=null) {
                var travelPump=at.transformDirection(pump).mul(16);
                support.add(travelPump);foreSurface.add(travelPump);
            }
            var leverName=levered?"ganggan":"lever";
            boolean hasLever=shotgun!=null&&IterativeGunPose.hasPart(geo,leverName);
            if(hasLever){
                var lever=IterativeGunPose.mechanism(data,geo,leverName,p,levered?mainContact.surface():null);
                if(lever!=null){var motion=at.transformDirection(lever).mul(16);palm.add(motion);rearSurface.add(motion);}
            }
            var bolt=shotgun==ShotgunStance.Shape.PUMP||hasLever
                    ?null:WorldMechanismPlayback.contact(stack,geo,"Bolt","bolt",p);
            if(bolt!=null){
                float work=WorldHoldLayers.actionWeight(p,.22f,.28f);
                var boltPalm=at.transformPosition(new Vector3f(bolt)).mul(16);
                boltPalm.fma(sign*1.5f,lateral);
                rearSurface.lerp(boltPalm,work);
                palm.lerp(new Vector3f(boltPalm).fma(.5f,lateral.mul(sign,new Vector3f())),work);
            }
        }
        if(twoHandAim>0){
            // Keep the iron sight on its established line. Extend the entire grip
            // along that line only as far as BOTH shoulders can reach it.
            var forward=new Vector3f(0,0,-1).rotate(aim);
            // In the native first-person view each sleeve approaches its side of the same grip.
            support.lerp(new Vector3f(palm).fma(-sign*2.85f,lateral).fma(.70f,forward)
                    .fma(.32f,new Vector3f(0,1,0).rotate(aim)),twoHandAim);
            float reach=(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)*limbScale+.45f;
            float travelMain=alongSight(root,palm,forward,reach);
            float travelSupport=alongSight(supportRoot,support,forward,reach);
            move.set(forward).mul(Mth.clamp(Math.min(travelMain,travelSupport),-4,4)*twoHandAim);
        }else if(forwardHand&&(pistol||shortPose!=null)){
            // Preserve the alternate idle's hand spacing. Let both contacts and
            // the mesh move as one when the authored animation exceeds arm reach.
            var forward=new Vector3f(0,0,-1).rotate(aim);
            float reach=(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)*limbScale+1.42f;
            float limit=Math.min(alongSight(root,palm,forward,reach),alongSight(supportRoot,support,forward,reach));
            move.set(forward).mul(Math.min(0,limit));
            if(carriedRound!=null)carriedRound.add(move);
        }
        // Shift the entire arrangement before solving either elbow. Projecting a hand alone
        // would let a long gun drift away from that hand at the ends of a pose.
        for(int pass=0;bocek==null && !pistol && !launcher && !twin && shortPose==null && (fit==null||stance!=null&&!cradle) && pass<10;pass++) {
            float xBefore=move.x,yBefore=move.y,zBefore=move.z;
            if(!single || (!occupied && lift>.01f)){
                if(stance!=null)shotgunReach(move,support,supportRoot);
                else PlayerArmRig.bringWithinReach(move,support,supportRoot);
            }
            if(stance!=null)shotgunReach(move,palm,root);
            else PlayerArmRig.bringWithinReach(move,palm,root);
            if(move.distanceSquared(xBefore,yBefore,zBefore)<.000001f)break;
        }
        palm.add(move);support.add(move);
        at.translateLocal(move.x/16,move.y/16,move.z/16);
        if(hold!=null && shortPose==null) {
            var pad=at.transformPosition(new Vector3f(fit.pad())).mul(16);
            arms.seatShoulder(root,palm,pole,pad,(1-draw)*(1-lift),limbScale);
            hold.seatHand(palm,root,rearSurface);
            hold.seatHand(support,supportRoot,foreSurface);
        }
        Quaternionf shieldRotation=null;
        var mainInward=single?new Vector3f(lateral).mul(-sign):rearSurface.add(move).sub(palm);
        if(mainInward.lengthSquared()<.0001f)mainInward.set(lateral).mul(-sign);
        mainInward.normalize();
        if(micro>0)mainInward.lerp(new Vector3f(lateral).mul(-sign),micro);
        if(twoHandAim>0)mainInward.lerp(new Vector3f(lateral).mul(-sign),twoHandAim);
        if(gestureWrist!=null)mainInward.lerp(new Vector3f(-sign,0,0).rotateY(yaw),flourish);
        var supportInward=foreSurface.add(move).sub(support);
        if(supportInward.lengthSquared()<.0001f)supportInward.set(lateral).mul(sign);
        if(single)supportInward.set(lateral).mul(sign);
        supportInward.normalize();
        if(twoHandAim>0)supportInward.lerp(new Vector3f(lateral).mul(sign),twoHandAim);
        if(bocek!=null){
            bocek.place(stack,geo,sign,raise,low,yaw,pitch,sway,emptySwing(actor,side,partial),at,root,supportRoot,palm,support,
                    pole,supportPole,mainInward,supportInward);
            limbScale=1;travel.zero();
        }
        model.body.yRot+=twist;model.body.xRot+=bodyPitch;
        boolean freeSupport=single && (occupied || lift<=.01f && cowboy<=.01f);
        if(!shield&&loadingHand==null&&flourish<=0){
            var authored=ThirdPerformance.sample(stack,actor,type,data,partial,zoom,draw,phase,data.reloading(),last==Long.MIN_VALUE?-1:shotAge,Math.max(0,age-equipAge)*3);
            if(authored!=null)ThirdPerformance.apply(authored,arm==HumanoidArm.LEFT,freeSupport,model,at,mainContact.surface(),root,supportRoot,palm,support,pole,supportPole,mainInward,supportInward,carriedRound);
        }
        if(shortPose!=null || socketPistol && !shield && flourish<=0 && cowboy<=0){
            float proneCompact=shortPose==null?0:window(low,0,.82f);
            var correction=proneCompact>=1?new Vector3f():CompactStance.clear(WeaponSizes.hull(geo),actor,model,at,palm,root,
                    single?null:support,supportRoot,0,compactUp,-1,geo,compactUp*(1-compactAim));
            if(converted&&fit!=null){
                var offset=fit.clearHead(at,model.head,sign,.75f);
                at.translateLocal(offset.x/16,offset.y/16,offset.z/16);
                correction.add(offset);
            }
            if(proneCompact>0){
                // The upright clearance plane becomes the floor as the player rolls
                // forward. Transfer the whole prop and both contacts into the new frame.
                var pronePalm=new Vector3f(sign*6.9f,.30f+.60f*(1-compactAim)+lift,
                        -4.12f+.35f*kick+lift).rotateX(-low*Mth.HALF_PI).rotateY(yaw)
                        .add(model.body.x,model.body.y,model.body.z);
                var change=pronePalm.sub(palm).sub(correction).mul(proneCompact);
                at.translateLocal(change.x/16,change.y/16,change.z/16);
                correction.add(change);
            }
            palm.add(correction);
            CompactStance.follow(root,palm,limbScale);
            if(!freeSupport)support.add(correction);
            if(micro>0){
                var swing=emptySwing(actor,side,partial);
                var relaxedHand=new Vector3f(-sign*.22f,10.65f,.18f).rotateX(swing).rotateY(model.body.yRot).add(supportRoot);
                support.lerp(relaxedHand,micro);
                supportPole.lerp(new Vector3f(-sign*.15f,0,.65f).rotateX(swing).rotateY(model.body.yRot),micro);
                supportInward.lerp(new Vector3f(sign,0,0).rotateY(model.body.yRot),micro);
            }
            if(!single)CompactStance.follow(supportRoot,support,limbScale);
            if(carriedRound!=null)carriedRound.add(correction);
        }else if(forwardHand&&pistol){
            var correction=LauncherShoulder.clear(geo,at,model.head,sign,false);
            palm.add(correction);support.add(correction);
            if(carriedRound!=null)carriedRound.add(correction);
        }else if(pistol && freeSupport && !occupied && !shield && draft==null && flourish<=0 && cowboy<=0
                && blade>0 && zoom>0 && zoom<1){
            // Do not change the authored rest and raised poses, even in armor.
            float transition=window(zoom,0,.16f)*(1-window(zoom,.84f,1));
            palm.add(CompactStance.clearFreeArmPose(WeaponSizes.hull(geo),actor,model,at,transition));
            CompactStance.follow(root,palm,limbScale);
        }
        if(stance!=null&&fit!=null&&low<.99f){
            var correction=StockClearance.fit(actor,model,at,fit,sign,root,supportRoot,palm,support,low,cradle,highPose,frontCarry,sightBlend>0?mounted:null,sightBlend);
            palm.add(correction);support.add(correction);
            if(sightBlend>0){
                CompactStance.follow(root,palm,limbScale);
                CompactStance.follow(supportRoot,support,limbScale);
            }
            if(carriedRound!=null)carriedRound.add(correction);
        }
        if(braced&&low>0&&lift>0){
            // Move both contacts in lockstep. A compact prop is already farther
            // forward in prone space and needs less room than the long templates.
            float distance=pistol?9.7f:launcher||twin?5.1f:shortPose!=null?1.3f:mainLoads?1.85f:3.25f;
            float extension=lift*distance;
            if(launcher||twin)extension=Math.max(extension,(palm.y+3.8f)*window(phase,.01f,.17f)*(1-window(phase,.80f,1)));
            float forward=-window(low,.28f,1)*extension;
            palm.y+=forward;support.y+=forward;
            at.translateLocal(0,forward/16,0);
        }
        if(supportGun){
            var correction=LauncherShoulder.clear(geo,at,model.head,sign,false);
            palm.add(correction);support.add(correction);
            if(carriedRound!=null)carriedRound.add(correction);
        }
        if(launcher||twin||supportGun||grenade||mode==SPECIAL_SHOTGUN||forwardHand){
            CompactStance.follow(root,palm,limbScale);
            CompactStance.follow(supportRoot,support,limbScale);
        }
        if(braced&&lift>0&&low<1&&!occupied&&mag!=null&&iterative==null&&cylinder==null&&!shield){
            var moving=mainLoads?PlayerArmRig.checkGrip(root,palm,pole,limbScale):
                    PlayerArmRig.checkGrip(supportRoot,support,supportPole,limbScale);
            var shift=TacticalBody.sleeveClearance(model.body,moving,lift*(1-low));
            // Once detached, only the carried part and its hand take the detour.
            float detached=window(travel.length(),.1f,2f);
            travel.fma(detached,shift);
            (mainLoads?palm:support).fma(detached,shift);
            shift.mul(1-detached);
            palm.add(shift);support.add(shift);
            at.translateLocal(shift.x/16,shift.y/16,shift.z/16);
            if(carriedRound!=null)carriedRound.add(shift);
        }
        if(slideOffset!=null){
            support.add(slideOffset);
            // Let the support shoulder follow only at the limit of the two links.
            // Keep the elbow bent in the relaxed pose without pulling the item back.
            var reach=new Vector3f(support).sub(supportRoot);
            float length=reach.length();
            float limit=Mth.lerp(frontCarry,(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)*limbScale+.45f,9.24f);
            if(length>limit)supportRoot.fma(Math.min(2.75f*(1-lift),length-limit)/length,reach);
            limbScale=TacticalBody.anchorSleeve(model.body,supportRoot,support,limbScale);
        }
        if(preview==null&&gunHand==InteractionHand.MAIN_HAND&&phase==0&&draw<=0&&dive<=0&&!shieldProp){
            float beat=meleeBeat(actor,stack,data,partial);
            if(beat!=0){
                // Move the prop and its occupied sockets together, before floor and reach limits.
                float amount=beat*(1-.62f*low);
                var push=new Vector3f(sign*.66f,-1.20f,pistol?-1.65f:-2.35f).rotate(aim).mul(amount);
                var turn=new Quaternionf().rotationAxis(.18f*amount,lateral)
                        .rotateAxis(-.22f*amount*sign,new Vector3f(0,1,0).rotate(aim));
                var pivot=new Vector3f(palm);
                palm.add(push);
                at.set(new Matrix4f().translation(palm.x/16,palm.y/16,palm.z/16).rotate(turn)
                        .translate(-pivot.x/16,-pivot.y/16,-pivot.z/16).mul(at));
                mainInward.rotate(turn);
                CompactStance.follow(root,palm,limbScale);
                if(!freeSupport){
                    support.sub(pivot).rotate(turn).add(palm);
                    supportInward.rotate(turn);
                    CompactStance.follow(supportRoot,support,limbScale);
                }
            }
        }
        arms.freeGroundHand=low>.001f&&freeSupport&&otherItem.isEmpty()&&!shield&&loadingHand==null&&flourish<=0;
        if(arms.freeGroundHand){
            // On the ground +Y points towards the feet. Settle the unused hand
            // in front of its own shoulder; it isn't a second gun contact.
            float brace=window(low,.24f,.95f);
            support.lerp(new Vector3f(supportRoot.x-sign*1.35f,supportRoot.y-6.5f,-2.28f),brace);
            supportPole.lerp(new Vector3f(-sign*1.45f,.35f,-1.4f),brace);
            supportInward.lerp(new Vector3f(sign,0,0),brace);
        }
        if(low>.001f){
            var floorUp=TacticalBody.floorNormal(low);
            float floor=TacticalBody.skinsAboveFeet(actor,low);
            var bore=flare==null?null:at.transformPosition(new Vector3f(flare)).mul(16);
            for(int pass=0;pass<7;pass++){
                var jr=PlayerArmRig.checkGrip(root,palm,pole,limbScale);
                var jl=PlayerArmRig.checkGrip(supportRoot,support,supportPole,limbScale);
                float min=TacticalBody.armClearance(jr,floorUp);
                if(!arms.freeGroundHand)min=Math.min(min,TacticalBody.armClearance(jl,floorUp));
                // At full support the final elbow solve, not the unconstrained pole,
                // determines elbow height. Don't lift the hands for an imaginary collision.
                if(braced)min=Mth.lerp(window(low,.55f,.95f)*lift,min,
                        Math.min(floorUp.dot(palm),floorUp.dot(support))-2.8f);
                if(bore!=null)min=Math.min(min,floorUp.dot(bore)-1.25f);
                float deficit=.27f+1.03f*window(low,0,.65f)-floor-min;
                if(deficit<=.02f)break;
                float raiseBy=Math.min(5f,deficit);
                palm.fma(raiseBy,floorUp);
                if(!arms.freeGroundHand)support.fma(raiseBy,floorUp);
                float bendLift=braced?Math.min(.68f,raiseBy):.68f;
                pole.fma(bendLift,floorUp);
                if(!arms.freeGroundHand)supportPole.fma(bendLift,floorUp);
                at.translateLocal(floorUp.x*raiseBy/16,floorUp.y*raiseBy/16,floorUp.z*raiseBy/16);
                if(bore!=null)bore.fma(raiseBy,floorUp);
                if(carriedRound!=null)carriedRound.fma(raiseBy,floorUp);
            }
        }
        if(proneSight>0&&mounted!=null){
            float trim=actor.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()?.53f:1.08f;
            var offset=ThirdPersonSight.proneOffset(model,at,mounted,sign,window(zoom,0,1),trim).mul(proneSight);
            palm.add(offset);support.add(offset);
            at.translateLocal(offset.x/16,offset.y/16,offset.z/16);
            if(carriedRound!=null)carriedRound.add(offset);
        }
        if(bodyMotion!=null&&!freeSupport){
            limbScale=Math.max(bodyMotion.seat(model.body,supportRoot,support,limbScale),
                    bodyMotion.seat(model.body,root,palm,limbScale));
            if(bocek!=null)limbScale=1;
            if(low>0){
                var offset=bodyMotion.fitReach(root,palm,supportRoot,support,limbScale);
                if(proneSight>0&&mounted!=null&&offset.lengthSquared()>.000001f){
                    // The reach solve must not pull an already positioned optic into
                    // the face. Share the correction with the neck, then spend only
                    // the remaining reach, within a bounded extension, on the arms.
                    float shared=Math.min(1.18f,offset.length())*proneSight;
                    var neck=new Vector3f(offset).normalize(shared);
                    var head=model.head;
                    head.setPos(head.x+neck.x,head.y+neck.y,head.z+neck.z);
                    model.hat.copyFrom(head);
                    float reach=Math.max(root.distance(new Vector3f(palm).add(neck)),
                            supportRoot.distance(new Vector3f(support).add(neck)));
                    float needed=(reach-.45f)/(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP);
                    float extra=Mth.clamp(needed-limbScale,0,.16f)*proneSight;
                    if(extra>0){
                        limbScale+=extra;
                        offset=bodyMotion.fitReach(root,palm,supportRoot,support,limbScale);
                        if(offset.lengthSquared()<neck.lengthSquared())offset.set(neck);
                    }
                }
                palm.add(offset);support.add(offset);
                at.translateLocal(offset.x/16,offset.y/16,offset.z/16);
                if(carriedRound!=null)carriedRound.add(offset);
                if(braced){
                    bodyMotion.settleElbow(root,palm,pole,limbScale,sign,1);
                    bodyMotion.settleElbow(supportRoot,support,supportPole,limbScale,-sign,1);
                }
            }
        }
        if(bocek!=null)BocekPose.fit(at,root,supportRoot,palm,support,PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP+.45f);
        if((stance!=null || launcher || twin || shortPose!=null) && lift>.001f){
            // Hand orientation follows a bounded support normal, not its delta from
            // the now-distant bind grip. A crossing vector can reverse at zero.
            mainInward.set(lateral).mul(-sign);
            supportInward.set(lateral).mul(sign);
        }
        boolean steadyWrist=bocek!=null || stance!=null || shortPose!=null || launcher || twin;
        arms.armPlane(braced?low:0);
        arms.faceGrip(arm==HumanoidArm.LEFT,mainInward,
                single?PlayerArmRig.Wrist.CLOSED_PALM:pistol?PlayerArmRig.Wrist.PISTOL:steadyWrist?PlayerArmRig.Wrist.STOCKED:hold!=null?PlayerArmRig.Wrist.RELAXED:PlayerArmRig.Wrist.GRIP);
        if(gestureWrist!=null)arms.turnHand(arm==HumanoidArm.LEFT,gestureWrist);
        arms.faceGrip(side==HumanoidArm.LEFT,supportInward,single?PlayerArmRig.Wrist.RELAXED:pistol?PlayerArmRig.Wrist.PISTOL:steadyWrist?PlayerArmRig.Wrist.STOCKED:PlayerArmRig.Wrist.GRIP);
        var exit=shieldExits.get(actor);
        if(exit!=null&&(shield||!continuous||age-exit.age>=SHIELD_EXIT_TICKS||age<exit.age||occupied||freeSupport||slideHand!=null)){
            shieldExits.remove(actor);exit=null;
        }
        float progress=exit==null?1:window(age-exit.age,0,SHIELD_EXIT_TICKS);
        if(exit!=null)arms.handoff(exit.right,exit.left,progress);
        solve(model,arms,arm,root,palm,pole,limbScale,twoHandAim);
        if(shield){
            ShieldCarry.pose(actor,model,arms,shieldHand,supportRoot,partial,shieldReload);
            var held=ShieldCarry.frame(actor);support.set(held.palm());shieldRotation=held.turn();
            if(shieldAway>0||data.reloading())
                shieldExits.put(actor,new ShieldExit(age,arms.snapshot(false),arms.snapshot(true),new Matrix4f(at)));
        }else if(freeSupport && !arms.freeGroundHand && !(pistol && otherItem.isEmpty())){
            if(otherItem.isEmpty()){
                other.setRotation(emptySwing(actor,side,partial),0,0);
                (side==HumanoidArm.LEFT?model.leftSleeve:model.rightSleeve).copyFrom(other);
            }
            arms.showOnly(arm);
        }else solve(model,arms,side,supportRoot,support,supportPole,limbScale,twoHandAim);

        if(exit!=null){
            exit.place(at,palm,arms.joint(arm==HumanoidArm.LEFT).palm(),progress);
            support.set(arms.joint(side==HumanoidArm.LEFT).palm());
        }
        if(carriedRound!=null){
            var handCenter=arms.joint(side==HumanoidArm.LEFT).palm();
            var offset=new Vector3f(carriedRound).sub(handCenter);
            if(offset.lengthSquared()>1.21f)carriedRound=new Vector3f(handCenter).add(offset.normalize(1.1f));
        }
        model.jacket.copyFrom(model.body);
        frames.put(actor,new Frame(gunHand,stack,at,palm,support,travel,zoom,draw,phase,age,equipAge,meshFit,hideMagazine,cylinder,carriedRound,shieldRotation));
        return true;
    }

    // SBW's hit ticks count down. A held key, an ordinary swing or a decorative
    // melee clip alone must never start this motion.
    private static float meleeBeat(LivingEntity actor,ItemStack stack,GunData data,float partial){
        if(actor!=net.minecraft.client.Minecraft.getInstance().player){
            var pose=dev.junran.gunworkshop.ObservedPose.motion(actor,stack);
            if(pose==null||!data.hasMeleeAttack()||data.meleeOnly())return 0;
            return meleeCurve(pose.length(),pose.peak()==0?pose.length()*.4f:pose.peak(),pose.elapsed()+partial);
        }
        if(!com.atsuishio.superbwarfare.event.ClientEventHandler.isGunMeleeActive(stack)
                ||!data.hasMeleeAttack()||data.meleeOnly())return 0;
        var action=com.atsuishio.superbwarfare.client.gun.GunActionLock.of(stack);
        int duration=action.getMeleeDuration(),left=action.getMeleeTicks();
        if(duration<2||left<=0)return 0;
        var hits=action.getMeleeHitTicks();
        float peak=hits.length==0?duration*.4f:Mth.clamp(duration-hits[0],1,duration-1);
        return meleeCurve(duration,peak,duration-left+partial);
    }
    private static float meleeCurve(int duration,float peak,float t){
        // Pull back, transfer through the first-person hit marker, then settle.
        float ready=peak*.42f;
        float prepare=window(t,0,ready)*(1-window(t,ready,peak));
        float strike=window(t,ready,peak)*(1-window(t,peak,duration));
        return strike-.35f*prepare;
    }
    private static void shotgunReach(Vector3f offset,Vector3f hand,Vector3f shoulder){
        var reach=new Vector3f(hand).add(offset).sub(shoulder);
        float length=reach.length();
        if(length>10.58f)offset.fma((10.58f-length)/length,reach);
    }
    private static float longGunOffset(GunHandling type,float zoom) {
        return type==GunHandling.SIDEARM?0:Mth.lerp(zoom,1.15f,.45f);
    }
    private static float emptySwing(LivingEntity actor,HumanoidArm side,float partial) {
        float step=actor.walkAnimation.position(partial)*.6662f+(side==HumanoidArm.RIGHT?Mth.PI:0);
        return Mth.cos(step)*actor.walkAnimation.speed(partial);
    }
    private static Vector3f singleRestOffset(int sign,float pitch,float yaw){
        return new Vector3f(sign*.5f,1.1f,1.8f).rotateX(pitch).rotateY(yaw);
    }
    private static Vector3f singlePole(Vector3f outside,Vector3f down,Quaternionf aim){
        return new Vector3f(down).fma(.28f,outside).fma(.35f,new Vector3f(0,0,1).rotate(aim));
    }
    private static float alongSight(Vector3f shoulder,Vector3f hand,Vector3f forward,float reach){
        var radial=new Vector3f(hand).sub(shoulder);
        float depth=radial.dot(forward);
        return Mth.sqrt(Math.max(0,reach*reach-radial.lengthSquared()+depth*depth))-depth;
    }

    private static void turnHip(ModelPart leg,float pivotX,float pivotZ,float turn) {
        var offset=new Vector3f(leg.x-pivotX,0,leg.z-pivotZ).rotateY(turn);
        leg.setPos(pivotX+offset.x,leg.y,pivotZ+offset.z);
        leg.yRot+=turn;
    }

    private static Vector3f shoulder(ModelPart arm,Quaternionf turn) {
        // Turn around the body's spine while retaining the shoulder shift from crouch/walk.
        return new Vector3f(arm.x,-2,0).rotate(turn).add(0,arm.y+2,arm.z);
    }

    private static void solve(PlayerModel<?> model,PlayerArmRig arms,HumanoidArm arm,Vector3f shoulder,Vector3f palm,Vector3f pole,float maxScale,float straight) {
        boolean left=arm==HumanoidArm.LEFT;
        ModelPart skin=left?model.leftArm:model.rightArm;
        arms.pose(left,shoulder,palm,pole,skin,left?model.leftSleeve:model.rightSleeve,maxScale,straight);
    }

    public static Frame gunFrame(LivingEntity actor,HumanoidArm arm,ItemStack stack) {
        var slide=ParkourBridge.slideHand(actor);
        if(dev.junran.gunworkshop.DualPistols.paired(actor)&&(slide!=null||dev.junran.gunworkshop.PairReload.loadingHand(actor)==null))return PairGunPose.frame(actor,arm,stack);
        var frame=frames.get(actor);
        return frame!=null && frame.stack==stack && ShieldCarry.arm(actor,frame.gunHand)==arm
                && actor.getItemInHand(frame.gunHand)==stack?frame:null;
    }
    public static void begin(LivingEntity actor,HumanoidArm arm,ItemStack stack,PoseStack matrices) {
        drawing=gunFrame(actor,arm,stack);
        displayed=drawing!=null || arm==actor.getMainArm()?stack:ItemStack.EMPTY;
        bodyToCamera.set(matrices.last().pose());
    }

    private static boolean matches(ItemStack stack,ItemDisplayContext view) {
        return drawing!=null && ItemStack.isSameItem(drawing.stack(),stack)
                && (view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND || view==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }

    public static boolean needsGripModel(ItemStack stack,ItemDisplayContext view) {
        return matches(stack,view);
    }

    public static boolean place(PoseStack matrices,ItemDisplayContext view,GeoGunModel model,ItemStack stack) {
        if(!matches(stack,view))return false;
        HeldWeaponRig.setTransform(matrices,new Matrix4f(bodyToCamera).mul(drawing.gun));
        if(drawing.cylinder!=null)drawing.cylinder.render(model,drawing.gun,drawing.carriedRound);
        var stock=drawing.stock;
        if(stock!=null && stock.slider()!=null) {
            var moving=model.getBone(stock.slider());
            if(moving!=null)moving.z+=stock.sliderZ();
        }
        boolean shotgunExchange=family(stack)==GunHandling.SHOTGUN && ShotgunStance.of(stack)==ShotgunStance.Shape.HEAVY
                && GunData.from(stack).reloading() && model.getBone("magazine_pos")!=null;
        if(shotgunExchange || drawing.hideMagazine() || drawing.magazineTravel.lengthSquared()>.00001f) {
            var mag=model.getBone("magazine_pos");
            if(mag!=null) {
                // For a detachable magazine or energy pack, the hand and prop already share a
                // body-space route. Keep the bolt/receiver clip; don't add the viewmodel's
                // separate magazine offset a second time to the third-person exchange.
                if(shotgunExchange || GunData.from(stack).isEnergyMagazine()
                        && (GripResolver.style(stack)==SUPPORT || GripResolver.style(stack)==MACHINE)
                        && dev.junran.gunworkshop.ReloadMotion.read(stack)==null
                        && !dev.junran.gunworkshop.MagazineReload.quick(stack))mag.reset();
                if(drawing.hideMagazine())mag.visible=false;
                var parent=new Matrix4f(drawing.gun);
                if(mag.parentIndex()>=0)parent.mul(model.getGlobalTransform(mag.parentIndex()));
                // The arm solver uses skin pixels. Bone translations are also in pixels.
                var travel=parent.invert().transformDirection(new Vector3f(drawing.magazineTravel));
                mag.x+=travel.x;mag.y+=travel.y;mag.z+=travel.z;
            }
        }
        return true;
    }

    public static void sizeNative(PoseStack matrices,GeoGunModel model,ItemStack stack) {
        if(displayed.isEmpty() || !ItemStack.isSameItem(displayed,stack))return;
        var anchor=model.getBindGlobalTransform("thirdperson_hand");
        if(anchor==null)return;
        float base=bodyToCamera.getScale(new Vector3f()).z;
        float present=matrices.last().pose().getScale(new Vector3f()).z;
        if(base<1e-5f || present<1e-5f)return;
        float ratio=WeaponSizes.nativeFactor(stack,model,present/base)*WorldPoseSize.scale(stack);
        var pivot=anchor.getTranslation(new Vector3f());
        matrices.translate(pivot.x,pivot.y,pivot.z);
        matrices.scale(ratio,ratio,ratio);
        matrices.translate(-pivot.x,-pivot.y,-pivot.z);
    }

    public static void end(){drawing=null;displayed=ItemStack.EMPTY;}
}
