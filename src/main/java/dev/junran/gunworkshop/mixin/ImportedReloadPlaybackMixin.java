package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.animation.gun.*;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.maydaymemory.mae.control.runner.AnimationRunner;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.bridge.ImportedReload;
import dev.junran.gunworkshop.bridge.InternalReload;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GeoGunAnimationInstance.class,remap=false)
abstract class ImportedReloadPlaybackMixin implements dev.junran.gunworkshop.client.AuthorClipView, dev.junran.gunworkshop.client.EffectRailClock {
    @Override public String workshop$currentClip(){return runner!=null&&runner.getAnimation() instanceof BedrockAnimation clip?clip.getName():null;}
    @Shadow private ItemStack stack;
    @Shadow private AnimationRunner runner;
    @Shadow private AnimationRunner fireRunner,loopRunner,holdOpenRunner,chargeRunner,subWeaponReloadRunner;
    @Unique private static void workshop$sample(dev.junran.gunworkshop.client.EffectRailClock.Sink sink,String lane,AnimationRunner r){
        if(r!=null&&r.getAnimation() instanceof BedrockAnimation c)sink.sample(lane,c.getName(),r,r.getAnimationContext().getProgressInSecond()*60);
    }
    public void workshop$effectFrames(dev.junran.gunworkshop.client.EffectRailClock.Sink sink){
        workshop$sample(sink,"main",runner);workshop$sample(sink,"fire",fireRunner);workshop$sample(sink,"loop",loopRunner);
        workshop$sample(sink,"hold",holdOpenRunner);workshop$sample(sink,"charge",chargeRunner);workshop$sample(sink,"sub",subWeaponReloadRunner);
    }
    @Shadow private GunAnimationState currentState;
    @Shadow private int fireSerial;
    @Shadow private int consumedFireSerial;
    @Unique private boolean workshop$allowTail;
    @Unique private boolean workshop$ordinary(){
        var player=Minecraft.getInstance().player;
        return player!=null&&ImportedReload.hasClock(stack)&&!MagazineReload.quick(stack)&&!BoxMagazine.uses(player,GunData.from(stack));
    }
    @Unique private static boolean workshop$mag(GunAnimationState s){
        return s==GunAnimationState.RELOAD_EMPTY || s==GunAnimationState.RELOAD_NORMAL;
    }
    @Inject(method="animationName(Lcom/atsuishio/superbwarfare/client/animation/gun/GunAnimationState;)Ljava/lang/String;",at=@At("RETURN"),cancellable=true)
    private void workshop$extended(GunAnimationState state,CallbackInfoReturnable<String> cb){
        String n=cb.getReturnValue();
        if(state.isReload()){
            String tube=ImportedReload.twinTubeClip(GunData.from(stack),state.name(),n);
            if(!java.util.Objects.equals(n,tube)){cb.setReturnValue(tube);return;}
        }
        if(workshop$mag(state)&&n!=null){String byLevel=ImportedReload.levelClip(stack,n);if(!byLevel.equals(n)){cb.setReturnValue(byLevel);return;}}
        if(workshop$mag(state)&&n!=null&&ImportedReload.extendedClip(stack)&&ImportedReload.authored(stack,n+"_xmag"))
            cb.setReturnValue(n+"_xmag");
    }
    @Inject(method="reloadPlaybackSpeed",at=@At("HEAD"),cancellable=true)
    private void workshop$sourceSpeed(GunAnimationState state,BedrockAnimation clip,CallbackInfoReturnable<Float> cb){
        // The native runner reads the weapon's base prop, not the accepted shield reload.
        if(workshop$mag(state)||state==GunAnimationState.RELOAD){
            var p=Minecraft.getInstance().player;
            if(p!=null && ShieldReloadPose.hand(p)!=null){
                var held=ShieldReloadPose.gun(p);
                if(ItemStack.isSameItem(stack,held)){
                    var data=GunData.from(held);
                    int ticks=data.reload.totalTicks.get();
                    if(data.reloading()&&data.reload.stage()==0&&ticks>0&&clip.getSpecifiedEndTimeS()>0){
                        cb.setReturnValue(clip.getSpecifiedEndTimeS()*20f/dev.junran.gunworkshop.client.ReloadViewClock.visibleTicks(ticks));
                        return;
                    }
                }
            }
        }
        if(workshop$mag(state)&&workshop$ordinary()&&ImportedReload.authored(stack,clip.getName(),state==GunAnimationState.RELOAD_EMPTY))cb.setReturnValue(1f);
    }
    @WrapOperation(method="reloadTicks",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;"))
    private Object workshop$emptyTube(GunData gun,GunProp<?,?> prop,Operation<Object> original){
        Object value=original.call(gun,prop);
        if(prop==GunProp.FINISH_TIME)return InternalReload.finishClock(gun,(Integer)value);
        if(prop==GunProp.ITERATIVE_TIME)return InternalReload.loopClock(gun,prop,(Integer)value);
        return prop==GunProp.PREPARE_LOAD_TIME||prop==GunProp.PREPARE_TIME
            ?ImportedReload.openingClock(gun,prop,(Integer)value,true):value;
    }
    @Inject(method="resolveState",at=@At("RETURN"),cancellable=true)
    private void workshop$finishClip(CallbackInfoReturnable<GunAnimationState> cb){
        var next=cb.getReturnValue();
        if(workshop$mag(next)){
            // Only allow the visual tail after witnessing the ordinary action approach its end.
            workshop$allowTail=workshop$ordinary()&&GunData.from(stack).reload.time()<=4;
        }else if(workshop$allowTail&&next==GunAnimationState.IDLE&&workshop$mag(currentState)&&runner!=null
                &&runner.getAnimation() instanceof BedrockAnimation clip&&ImportedReload.authored(stack,clip.getName(),currentState==GunAnimationState.RELOAD_EMPTY)
                &&fireSerial==consumedFireSerial&&runner.getProgress()<runner.getMaxProgress()){
            cb.setReturnValue(currentState);
        }else workshop$allowTail=false;
    }
}
