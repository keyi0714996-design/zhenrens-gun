package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import dev.junran.gunworkshop.WorkshopLaser;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class WorkshopLaserCaptureMixin {
  @Inject(method="captureLaserSight",at=@At("HEAD"),cancellable=true)
  private void workshop$skipDisabled(ItemDisplayContext view,Matrix4f pose,BedrockAttachmentModel model,AttachmentDefinition def,AttachmentType slot,ItemStack stack,CallbackInfo callback){
    if(def.getLaser()!=null&&!WorkshopLaser.visible(GunData.from(stack),slot))callback.cancel();
  }
}
