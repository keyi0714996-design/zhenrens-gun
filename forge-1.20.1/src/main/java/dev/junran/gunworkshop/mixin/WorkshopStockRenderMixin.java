package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.ammo.AmmoReadout;
import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.atsuishio.superbwarfare.data.attachment.ScopeMode;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.WorkshopStock;
import dev.junran.gunworkshop.client.StockExtensionView;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class WorkshopStockRenderMixin {
  @WrapOperation(method="renderStockAttachment",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/model/attachment/BedrockAttachmentModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/resources/ResourceLocation;IILcom/atsuishio/superbwarfare/data/attachment/ScopeMode;Lcom/atsuishio/superbwarfare/client/renderer/ammo/AmmoReadout;)V"))
  private void workshop$drawExtended(BedrockAttachmentModel model,PoseStack pos,MultiBufferSource buffers,ResourceLocation texture,int light,int overlay,ScopeMode optic,AmmoReadout readout,Operation<Void> original,
      ItemStack stack,GeoGunModel gun,PoseStack gunPos,MultiBufferSource gunBuffers,int gunLight,int gunOverlay){
    var spec=WorkshopStock.spec(stack);
    if(spec==null){original.call(model,pos,buffers,texture,light,overlay,optic,readout);return;}
    try(var applied=StockExtensionView.shift(model.getInstance$superbwarfare(),spec,StockExtensionView.phase(stack,spec))){original.call(model,pos,buffers,texture,light,overlay,optic,readout);}
  }
}
