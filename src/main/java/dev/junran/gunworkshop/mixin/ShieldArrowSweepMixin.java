package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.ShieldSweep;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractArrow.class)
abstract class ShieldArrowSweepMixin {
    @Shadow protected abstract boolean canHitEntity(Entity target);
    @Inject(method="findHitEntity",at=@At("RETURN"),cancellable=true)
    private void workshop$plate(Vec3 from,Vec3 to,CallbackInfoReturnable<EntityHitResult> event){
        var before=event.getReturnValue();var after=ShieldSweep.arrowHit((AbstractArrow)(Object)this,from,to,before,this::canHitEntity);
        if(after!=before)event.setReturnValue(after);
    }
}
