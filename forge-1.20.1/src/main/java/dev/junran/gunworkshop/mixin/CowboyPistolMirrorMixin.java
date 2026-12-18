package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.renderer.gun.GeoGunRenderer;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.client.SinglePistolView;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class CowboyPistolMirrorMixin {
    @WrapMethod(method="renderFirstPerson")
    private void workshop$dominantSide(LocalPlayer player,ItemStack gun,ItemDisplayContext view,PoseStack pose,MultiBufferSource buffers,
                                       int light,float partial,Operation<Void> render){
        if(!SinglePistolView.needsMirror(player,gun,view,pose)){render.call(player,gun,view,pose,buffers,light,partial);return;}
        pose.pushPose();SinglePistolView.mirrored(true);
        try{pose.scale(-1,1,1);render.call(player,gun,view,pose,buffers,light,partial);}
        finally{SinglePistolView.mirrored(false);pose.popPose();}
    }
}
