package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GunData.class,remap=false)
abstract class WorkshopPistolAimMixin {
    @Inject(method="zoomSpreadRateFor",at=@At("RETURN"),cancellable=true)
    private void workshop$singleAim(boolean aiming,Entity shooter,CallbackInfoReturnable<Double> cir) {
        var data=(GunData)(Object)this;
        if(shooter instanceof Player player && GunHandling.singleSighted(player,data.stack,aiming))
            cir.setReturnValue(cir.getReturnValue()*GunHandling.SINGLE_AIM_SPREAD_FACTOR);
    }
}
