package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.WorkshopProne;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=LivingEntity.class,remap=false)
abstract class WorkshopDivePoseMixin {
    @Shadow private float f_20931_;

    // The vanilla 12-tick transition outlasts the flight. Advance the shared
    // pose while airborne, preserving previous-tick interpolation for all layers.
    @Inject(method="updateSwimAmount",at=@At("TAIL"))
    private void workshop$movementPose(CallbackInfo ci){
        if(!((Object)this instanceof AbstractClientPlayer p)||p.isPassenger()||p.isFallFlying()||p.isInWater())return;
        if(!p.isVisuallySwimming()&&f_20931_>0&&WorkshopProne.quickRise(p)){
            // Vanilla already advances .09; keep the same interpolation, finishing in four ticks.
            f_20931_=Math.max(0,f_20931_-.16f);
        }else if(WorkshopProne.prone(p)&&!p.onGround()&&p.isVisuallySwimming()){
            float dive=WorkshopProne.diveWeight(p,1);
            if(dive>0)f_20931_=Math.min(1f,f_20931_+.13f*dive);
        }
    }
}
