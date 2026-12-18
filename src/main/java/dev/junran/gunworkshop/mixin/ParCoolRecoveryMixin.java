package dev.junran.gunworkshop.mixin;

import dev.junran.projectiles.client.SharedStamina;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets="com.alrex.parcool.common.stamina.impl.ParCoolStamina",remap=false)
abstract class ParCoolRecoveryMixin {
    // ParCool 4: first call is infinite stamina, second is the grounded/airborne gain.
    @ModifyArg(method="tick()V",at=@At(value="INVOKE",
            target="Lcom/alrex/parcool/common/stamina/impl/ParCoolStamina;recover(D)V",ordinal=1),index=0,require=0)
    private double workshop$naturalRecovery(double amount){
        return SharedStamina.naturalRecovery(this,amount);
    }
}
