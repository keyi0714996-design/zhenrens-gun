package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.client.ThrowView;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** During a catch the player layer owns the image; leave the native entity ticking. */
@Mixin(EntityRenderDispatcher.class)
abstract class CarriedItemViewMixin {
    @Inject(method="shouldRender",at=@At("HEAD"),cancellable=true)
    private void workshop$carried(Entity entity,Frustum frustum,double x,double y,double z,CallbackInfoReturnable<Boolean> ci){
        if(ThrowView.attached(entity))ci.setReturnValue(false);
    }
}
