package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.animation.gun.*;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import dev.junran.gunworkshop.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A view drawing the shortened action owns its base pose, camera and authored sound track together. */
@Mixin(value=GeoGunAnimationInstance.class,remap=false)
abstract class ReloadPlaybackMixin {
    @Shadow @Final private InteractionHand hand;
    @Shadow private ItemStack stack;
    @Shadow protected abstract String animationName(GunAnimationState state);
    @Unique private long workshop$action=Long.MIN_VALUE;
    @Unique private float workshop$heard;

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="loadAnimations",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/resource/model/GunModelReloadListener;getAnimation(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/List;"))
    private java.util.List<com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation> workshop$nativeKeys(GunModelReloadListener loader,ResourceLocation path,com.llamalad7.mixinextras.injector.wrapoperation.Operation<java.util.List<com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation>> original){return dev.junran.gunworkshop.client.NativeMotionLayers.resolve(stack,path,original.call(loader,path));}

    @Inject(method="resolveState",at=@At("RETURN"),cancellable=true)
    private void workshop$ownReload(CallbackInfoReturnable<GunAnimationState> result){
        var state=result.getReturnValue();
        if(state!=GunAnimationState.RELOAD_NORMAL && state!=GunAnimationState.RELOAD_EMPTY)return;
        var mc=Minecraft.getInstance();var p=mc.player;
        if(p==null || !MagazineReload.quick(stack))return;
        boolean pair=DualPistols.paired(p);
        var motion=ReloadMotion.read(stack);
        if(!pair && motion==null)return;
        var data=GunData.from(stack);int total=data.reload.totalTicks.get();
        if(total<=0)return;
        var path=GunResource.compute(stack).getModel().animation;
        var clips=path==null?null:GunModelReloadListener.INSTANCE.getAnimation(path);
        if(clips==null)return;
        String name=motion!=null?motion.clip():animationName(state);
        for(var clip:clips)if(clip.getName().equals(name)){
            // The renderer samples this magazine motion. Running SBW's full reload too
            // leaks its camera, audio and one stale cached pose through the last frame.
            result.setReturnValue(GunAnimationState.IDLE);
            long stamp=MagazineReload.stamp(stack);
            if(stamp!=workshop$action){workshop$action=stamp;workshop$heard=-1;}
            float phase=dev.junran.gunworkshop.client.ReloadViewClock.phase(p,hand,mc.getTimer().getGameTimeDeltaPartialTick(false),false);
            float age=phase>=0?phase*total:total-data.reload.time(),len=clip.getSpecifiedEndTimeS();
            if(age<=workshop$heard||len<=0)return;
            var cues=clip.<ResourceLocation>clip("sound_effects",-.001f,len+.001f);
            if(cues==null)return;
            for(var key:cues){
                var id=key.getValue();if(id==null)continue;
                float at;String s=id.getPath();
                if(!pair&&motion.sourceSpan()>0){
                    float original=motion.cueTick(key.getTimeS(),len);
                    at=original-motion.cut()+motion.reach();
                    if(s.contains("mag_out")||s.endsWith("magout"))at=motion.release();
                    else if(s.endsWith("takeout")||s.endsWith("take_out"))at=Math.max(motion.release()+1,at);
                    else if(original<motion.cut())continue;
                }
                else if(s.contains("mag_out"))at=pair?total*MagazineReload.RELEASE:motion.release();
                else if(s.contains("mag_in"))at=pair?total*MagazineReload.PAIR_SEAT:
                        ReloadMotion.authoredInsertion(stack)?Math.clamp(key.getTimeS()/len*motion.base()-motion.cut()+motion.reach(),motion.reach(),motion.seated()):motion.seated();
                else if(pair){if(key.getTimeS()/len<.55f)continue;at=total*(MagazineReload.PAIR_SEAT+(1-MagazineReload.PAIR_SEAT)*key.getTimeS()/len);}
                else{float original=key.getTimeS()/len*motion.base();if(original<motion.cut())continue;at=original-motion.cut()+motion.reach();}
                if(at>workshop$heard && at<=age && mc.getCameraEntity()==p)
                    p.level().playLocalSound(p.getX(),p.getY(),p.getZ(),SoundEvent.createVariableRangeEvent(id),SoundSource.PLAYERS,1,1,false);
            }
            workshop$heard=age;return;
        }
    }
}
