package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.FireModeInfo;
import com.atsuishio.superbwarfare.data.gun.ChargeInfo;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.event.ClickEventHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.gunworkshop.client.StudioBowInput;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ClientEventHandler.class,remap=false)
abstract class BocekDrawMixin {
    @Inject(method="updateChargeFireState",at=@At("TAIL"))
    private void workshop$drawStop(Player p,GunData gun,FireModeInfo mode,CallbackInfo ci){
        StudioBowInput.applyStop(p,gun,mode);
    }
}

@Mixin(value=ClickEventHandler.class,remap=false)
abstract class BocekReleaseMixin {
    @WrapOperation(method="handleWeaponFireRelease",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/ChargeInfo;getTrigger()Lcom/atsuishio/superbwarfare/data/gun/ChargeTrigger;"))
    private com.atsuishio.superbwarfare.data.gun.ChargeTrigger workshop$stagedRelease(ChargeInfo cfg,
            Operation<com.atsuishio.superbwarfare.data.gun.ChargeTrigger> original){
        var p=net.minecraft.client.Minecraft.getInstance().player;
        return p!=null&&dev.junran.gunworkshop.bridge.ImportedPayload.staged(p.getMainHandItem())
                ?com.atsuishio.superbwarfare.data.gun.ChargeTrigger.ON_RELEASE:original.call(cfg);
    }
    // The release path recomputes raw progress from held ticks before it chooses the outgoing power.
    @WrapOperation(method="handleWeaponFireRelease",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/ChargeInfo;powerForProgress(D)D"))
    private double workshop$releaseStop(ChargeInfo cfg,double progress,Operation<Double> nativePower){
        return nativePower.call(cfg,StudioBowInput.release(progress));
    }
}
