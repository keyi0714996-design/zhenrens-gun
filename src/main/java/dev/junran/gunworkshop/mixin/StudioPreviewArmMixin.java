package dev.junran.gunworkshop.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.mojang.blaze3d.vertex.*;
import dev.junran.gunworkshop.client.StudioPreviewSkin;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
@Mixin(value=PlayerRenderer.class,remap=false)
abstract class StudioPreviewArmMixin {
  @WrapOperation(method="renderHand",at=@At(value="INVOKE",target="Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
  private void workshop$preview(ModelPart part,PoseStack pose,VertexConsumer sink,int light,int overlay,Operation<Void> original){
    if(StudioPreviewSkin.active())StudioPreviewSkin.neutral(part,()->original.call(part,pose,sink,light,overlay));else original.call(part,pose,sink,light,overlay);
  }
}
