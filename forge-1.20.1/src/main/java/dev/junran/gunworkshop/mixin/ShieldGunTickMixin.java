package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=GunItem.class,remap=false)
abstract class ShieldGunTickMixin {
    @Redirect(method="inventoryTick",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$both(LivingEntity p,@com.llamalad7.mixinextras.sugar.Local(argsOnly=true) ItemStack ticking){
        if(dev.junran.gunworkshop.DualPistols.paired(p) && ticking==p.getOffhandItem())return ticking;
        return GunHandling.heldStack(p);
    }
    @Redirect(method="doShoot",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$held(LivingEntity p,@com.llamalad7.mixinextras.sugar.Local(argsOnly=true) com.atsuishio.superbwarfare.data.gun.ShootParameters shot){
        if(dev.junran.gunworkshop.DualPistols.paired(p) && shot.shooter==p && shot.data.stack==p.getOffhandItem())return p.getOffhandItem();
        return GunHandling.heldStack(p);
    }
}
