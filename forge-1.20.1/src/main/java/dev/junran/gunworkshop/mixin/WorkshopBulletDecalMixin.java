package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.particle.BulletDecalParticle;
import dev.junran.gunworkshop.client.ImpactModels;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=BulletDecalParticle.class,remap=false)
abstract class WorkshopBulletDecalMixin extends net.minecraft.client.particle.TextureSheetParticle {
    protected WorkshopBulletDecalMixin(net.minecraft.client.multiplayer.ClientLevel level,double x,double y,double z){super(level,x,y,z);}
    @Shadow @Final private net.minecraft.core.Direction direction;
    @Shadow @Final private BlockPos pos;

    @Inject(method="shouldRemove()Z",at=@At("HEAD"),cancellable=true)
    private void workshop$voxelCut(CallbackInfoReturnable<Boolean> ci){
        if(ImpactModels.suppressDecal(pos,x-direction.getStepX()*.01,y-direction.getStepY()*.01,z-direction.getStepZ()*.01))ci.setReturnValue(true);
    }
}
