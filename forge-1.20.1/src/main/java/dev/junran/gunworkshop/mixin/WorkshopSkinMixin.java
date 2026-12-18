package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun_skin.GunSkin;
import com.atsuishio.superbwarfare.data.gun_skin.GunSkinInfo;
import dev.junran.gunworkshop.client.PaintedSkin;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GunSkin.Companion.class,remap=false)
abstract class WorkshopSkinMixin {
    @Inject(method="getSkin(Lnet/minecraft/world/item/ItemStack;)Lcom/atsuishio/superbwarfare/data/gun_skin/GunSkinInfo;",at=@At("RETURN"),cancellable=true)
    private void workshop$paint(ItemStack stack,CallbackInfoReturnable<GunSkinInfo> ci){
        var original=ci.getReturnValue();
        var painted=PaintedSkin.resolve(stack,original);
        if(painted!=original)ci.setReturnValue(painted);
    }
}
