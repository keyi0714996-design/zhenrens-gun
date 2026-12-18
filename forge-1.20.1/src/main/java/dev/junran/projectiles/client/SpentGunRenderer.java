package dev.junran.projectiles.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.gunworkshop.SpentGun;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;

final class SpentGunRenderer extends EntityRenderer<SpentGun> {
    private final ItemRenderer items;
    SpentGunRenderer(EntityRendererProvider.Context ctx){super(ctx);items=ctx.getItemRenderer();shadowRadius=.22f;}
    @Override public ResourceLocation getTextureLocation(SpentGun gun){return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;}
    @Override public void render(SpentGun gun,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light){
        var angles=gun.orientation(partial);boolean mag=gun.getItem().getItem() instanceof dev.junran.gunworkshop.BoxMagazine;shadowRadius=mag?.085f:.22f;
        pose.pushPose();if(mag)dev.junran.gunworkshop.client.MagazineExit.offset(gun,pose,partial);
        pose.translate(0,mag?.038:.066,0);
        pose.mulPose(Axis.YP.rotationDegrees(angles.y));pose.mulPose(Axis.XP.rotationDegrees(angles.x));pose.mulPose(Axis.ZP.rotationDegrees(angles.z));
        items.renderStatic(gun.getItem(),ItemDisplayContext.GROUND,light,OverlayTexture.NO_OVERLAY,pose,buffers,gun.level(),gun.getId());
        pose.popPose();super.render(gun,yaw,partial,pose,buffers,light);
    }
}
