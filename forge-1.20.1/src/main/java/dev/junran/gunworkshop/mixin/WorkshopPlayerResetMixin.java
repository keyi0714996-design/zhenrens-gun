package dev.junran.gunworkshop.mixin;

import dev.junran.projectiles.client.PlayerArmRig;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Restore the previous pass BEFORE ParCool's reset/animatePre (priority 1000).
// The normal gun pose still runs AFTER animatePost so it can use this frame's shoulders.
@Mixin(value=PlayerModel.class,remap=false,priority=1100)
abstract class WorkshopPlayerResetMixin {
    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",at=@At("HEAD"))
    private void workshop$beginPose(LivingEntity actor,float walk,float stride,float age,float yaw,float pitch,CallbackInfo ci) {
        ((PlayerArmRig.Holder)(Object)this).workshop$resetPose();
    }
}
