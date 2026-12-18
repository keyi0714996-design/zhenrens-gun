package dev.junran.projectiles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.projectiles.WorkshopArrow;
import dev.junran.projectiles.WorkshopSpear;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class BocekArrowRenderer extends EntityRenderer<WorkshopArrow> {
    BocekArrowRenderer(EntityRendererProvider.Context ctx){super(ctx);}
    @Override public ResourceLocation getTextureLocation(WorkshopArrow arrow){return ArrowPalette.texture(arrow.style());}
    @Override public void render(WorkshopArrow arrow,float yaw,float partial,PoseStack pose,MultiBufferSource source,int light){
        pose.pushPose();
        pose.mulPose(WorkshopSpear.modelRotation(Mth.rotLerp(partial,arrow.yRotO,arrow.getYRot()),Mth.rotLerp(partial,arrow.xRotO,arrow.getXRot())));
        ArrowPalette.flight(pose,source,getTextureLocation(arrow),light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
