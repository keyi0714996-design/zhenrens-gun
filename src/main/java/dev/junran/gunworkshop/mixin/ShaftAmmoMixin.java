package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.AmmoConsumer;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.projectiles.ShaftAmmo;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=GunData.class,remap=false)
abstract class ShaftAmmoMixin {
    @WrapOperation(method="reloadAmmo(Lnet/minecraft/world/entity/Entity;Z)V",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/GunData;consumeBackupAmmo(Lnet/minecraft/world/entity/Entity;I)V"))
    private void workshop$rememberShaft(GunData gun, Entity holder,int count,Operation<Void> call){
        var before=ShaftAmmo.snapshot(gun,holder,count);
        call.call(gun,holder,count);
        ShaftAmmo.settled(gun,holder,before);
    }

    @WrapOperation(method="withdrawAmmo(Lnet/minecraft/world/entity/Entity;)V",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/AmmoConsumer;withdraw(Lnet/minecraft/world/entity/Entity;I)I"))
    private int workshop$returnShaft(AmmoConsumer source,Entity holder,int count,Operation<Integer> call){
        return ShaftAmmo.withdraw((GunData)(Object)this,holder,count)?count:call.call(source,holder,count);
    }
}
