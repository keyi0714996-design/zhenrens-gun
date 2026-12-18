package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.client.BallisticShieldView;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GeoGunModel.Companion.class,remap=false)
abstract class ShieldViewArmMixin {
    @Inject(method="renderFirstPersonArm",at=@At("HEAD"),cancellable=true)
    private void workshop$skipDuplicateArm(LocalPlayer actor,MultiBufferSource buffers,HumanoidArm authoredSide,
            PoseStack pose,int light,CallbackInfo ci){
        if(dev.junran.gunworkshop.client.ShieldFirstPerson.nativeArm(actor,authoredSide,pose,buffers,light)
                || (authoredSide==HumanoidArm.LEFT && BallisticShieldView.ownsSupportHand()))ci.cancel();
    }
}
