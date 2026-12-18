package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.animation.gun.GeoGunAnimationInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.maydaymemory.mae.basic.Pose;
import dev.junran.gunworkshop.client.BridgeInspect;
import java.util.HashMap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GeoGunAnimationInstance.class, remap = false)
abstract class BridgeInspectMixin implements dev.junran.gunworkshop.client.EquippedClipView {
  @Shadow private com.atsuishio.superbwarfare.client.animation.gun.GunAnimationState currentState;
  @Unique private String workshop$overlay;
  @Unique private long workshop$overlayStart;
  @Unique private float workshop$overlayFrame;
  public boolean workshop$overlayFx(dev.junran.gunworkshop.client.EffectRailClock.Sink sink){
    if(workshop$overlay==null)return false;
    sink.sample("equipped",workshop$overlay,workshop$overlayStart,workshop$overlayFrame);return true;
  }

  public String workshop$evaluatedOverlay() {
    return workshop$overlay;
  }

  @Inject(method="resolveMeleeName",at=@At("RETURN"),cancellable=true)
  private void workshop$stockMotion(CallbackInfoReturnable<String> result) {
    if (!"animation.workshop.melee_stock".equals(result.getReturnValue())) return;
    String clip=dev.junran.gunworkshop.bridge.PackBridge.stockMotion(stack);
    if (clip!=null && animations.containsKey(clip)) result.setReturnValue(clip);
  }

  @Unique private BedrockAnimation workshop$outgoing;
  @Unique private long workshop$awayStart;
  @Unique private float workshop$awayHeard;
  @Unique private BedrockAnimation workshop$awayClip(){
    if(hand!=InteractionHand.MAIN_HAND)return null;
    String name=dev.junran.gunworkshop.client.StudioDrawClips.away(stack);
    return name==null?null:animations.get(name);
  }
  public long workshop$putAwayMillis(){
    var clip=workshop$awayClip();if(clip==null)return 0;
    float seconds=clip.getSpecifiedEndTimeS();return Float.isFinite(seconds)&&seconds>0?(long)Math.ceil(seconds*1000d):0;
  }
  @Inject(method="triggerPutAway",at=@At("RETURN"))
  private void workshop$startOutgoing(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
    workshop$outgoing=workshop$awayClip();workshop$awayHeard=-.001f;
    if(workshop$outgoing!=null)workshop$awayStart=com.github.mcmodderanchor.simplebedrockmodel.v1.common.time.AnimationClocks.client().nowMillis();
  }
  @Shadow private ItemStack stack;
  @Shadow @Final private InteractionHand hand;
  @Shadow @Final private HashMap<String, BedrockAnimation> animations;
  @Shadow @Final private java.util.ArrayList<com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.ParticleEffectData> pendingParticles;

  @Inject(
      method = {"getPose", "getCachedPose"},
      at = @At("HEAD"),
      cancellable = true)
  private void workshop$inspect(CallbackInfoReturnable<Pose> ci) {
    if(workshop$outgoing!=null){
      var clip=workshop$outgoing;
      float t=net.minecraft.util.Mth.clamp((com.github.mcmodderanchor.simplebedrockmodel.v1.common.time.AnimationClocks.client().nowMillis()-workshop$awayStart)/1000f,0f,clip.getSpecifiedEndTimeS());
      if(t>workshop$awayHeard){BridgeInspect.cues(clip,workshop$awayHeard,t,pendingParticles::add);workshop$awayHeard=t;}
      workshop$overlay=clip.getName();workshop$overlayStart=workshop$awayStart;workshop$overlayFrame=t*60;
      ci.setReturnValue(clip.evaluate(t));return;
    }
    var sample =
        BridgeInspect.sample(
            stack,
            hand,
            animations,
            currentState == null
                || currentState
                    == com.atsuishio.superbwarfare.client.animation.gun.GunAnimationState.IDLE,
            pendingParticles::add);
    workshop$overlay = sample == null ? null : sample.name();
    if(sample!=null){workshop$overlayStart=sample.since();workshop$overlayFrame=sample.frame();}
    if (sample != null) ci.setReturnValue(sample.pose());
  }
}
