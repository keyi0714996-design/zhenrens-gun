package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.animation.gun.GeoGunAnimationInstance;
import com.atsuishio.superbwarfare.client.animation.gun.GunAnimationState;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.gun.GunAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.maydaymemory.mae.basic.Pose;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.projectiles.client.IterativeGunPose;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import com.atsuishio.superbwarfare.data.gun.HandGuardInfoKt;
import com.atsuishio.superbwarfare.data.gun.GunData;
import java.util.HashMap;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=GeoGunAnimationInstance.class,remap=false)
abstract class WorkshopNativeRoundsMixin {
    @Shadow private ItemStack stack;
    @Shadow @Final private HashMap<String,BedrockAnimation> animations;
    @Shadow @Final private InteractionHand hand;
    @Shadow private GunAnimationState currentState;

    /** Replace only the sampled base layer. The native runner still dispatches
     * events and composes the camera, movement and other authored layers. */
    @ModifyArg(method="tick",index=0,at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/animation/gun/GeoGunAnimationInstance;applyMeleeFade(Lcom/maydaymemory/mae/basic/Pose;)Lcom/maydaymemory/mae/basic/Pose;"))
    private Pose workshop$continuousStage(Pose original){
        if(currentState==null||!currentState.isReload())return original;
        var mc=Minecraft.getInstance();var actor=mc.player;
        if(actor==null||stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS))return original;
        // SBM plays the mixed pair in MAIN_STATE, but the clip clock belongs to the real slot.
        var source=hand==InteractionHand.MAIN_HAND && GunHandling.exclusiveHand(actor)==InteractionHand.OFF_HAND
                ?InteractionHand.OFF_HAND:hand;
        var held=actor.getItemInHand(source);
        if(!ItemStack.isSameItem(held,stack))return original;
        var data=GunData.from(held);
        if(data.reload.stage()==0)return original;
        var action=IterativeGunPose.sample(actor,source,data,mc.getTimer().getGameTimeDeltaPartialTick(false));
        var clip=action==null?null:animations.get(action.clip());
        if(clip==null)return original;
        var sample=clip.evaluate(action.phase()*clip.getSpecifiedEndTimeS());
        var previous=action.previous();
        var outgoing=previous==null?null:animations.get(previous.clip());
        return outgoing==null?sample:action.blend(outgoing.evaluate(previous.phase()*outgoing.getSpecifiedEndTimeS()),sample);
    }

    @Redirect(method="wantsCustomSprint",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isSprinting()Z"))
    private boolean workshop$singleSprint(net.minecraft.client.player.LocalPlayer player){
        return player.isSprinting() && !dev.junran.gunworkshop.FastRun.active(player)
                && !dev.junran.gunworkshop.DualPistols.paired(player)
                && !dev.junran.gunworkshop.client.SinglePistolView.ownsRun(player)
                && !dev.junran.gunworkshop.GunHandling.singleReady(player);
    }

    @Inject(method="loadAnimations",at=@At("RETURN"))
    private void workshop$registerStages(CallbackInfo ci){
        if(!animations.containsKey("workshop.trachelium.insert"))return;
        var names=GunResource.compute(stack).animation;
        if(names==null)return;
        if(names.prepare==null)names.prepare="workshop.trachelium.prepare";
        if(names.iterative==null)names.iterative="workshop.trachelium.insert";
        if(names.finish==null)names.finish="workshop.trachelium.finish";
    }

    @Inject(method="animationName(Lcom/atsuishio/superbwarfare/resource/gun/GunAnimation;Lcom/atsuishio/superbwarfare/client/animation/gun/GunAnimationState;)Ljava/lang/String;",at=@At("RETURN"),cancellable=true)
    private void workshop$guardClip(GunAnimation names,GunAnimationState state,CallbackInfoReturnable<String> ci){
        String name=ci.getReturnValue();
        if(name!=null && name.startsWith("workshop.trachelium.") && HandGuardInfoKt.showsHandGuard(GunData.from(stack))
                && animations.containsKey(name+"_hand_guard"))ci.setReturnValue(name+"_hand_guard");
    }
}
