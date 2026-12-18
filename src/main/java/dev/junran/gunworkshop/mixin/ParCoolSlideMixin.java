package dev.junran.gunworkshop.mixin;

import dev.junran.projectiles.client.ParCoolStride;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.alrex.parcool.common.action.impl.Crawl",remap=false)
abstract class ParCoolSlideMixin {
    // Add a one-tick request. The actual Crawl -> Slide chain still owns collision and cost.
    @Inject(method="canStart()Z",at=@At("RETURN"),cancellable=true,require=0)
    private void workshop$sneakSlide(CallbackInfoReturnable<Boolean> result){
        result.setReturnValue(ParCoolStride.nativeCrawl(this,false,result.getReturnValueZ()));
    }
    @Inject(method="canContinue()Z",at=@At("RETURN"),cancellable=true,require=0)
    private void workshop$holdSlide(CallbackInfoReturnable<Boolean> result){
        result.setReturnValue(ParCoolStride.nativeCrawl(this,true,result.getReturnValueZ()));
    }
    // Sneaking may already have ended SuperSprint earlier in this same tick.
    // Preserve the state from the key edge for this one native request only.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="onStartInLocalClient()V",
            at=@At(value="INVOKE",target="Lcom/alrex/parcool/common/action/impl/SuperSprint;isDoing()Z"),require=0)
    private boolean workshop$slideOnPress(boolean running){return running||ParCoolStride.wantsSlide(this);}
}
