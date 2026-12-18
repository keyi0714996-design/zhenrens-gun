package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.ActiveGun;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Keep SBW's native handling when the active item is in the offhand. */
@Mixin(value=ActiveGun.class,remap=false)
abstract class ShieldWeaponHandMixin {
    @Redirect(method={"mainStack","mainGun","stackOf(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"},
            at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack workshop$weapon(Player p){return GunHandling.heldStack(p);}
    @Redirect(method="handlingData(Lnet/minecraft/world/entity/LivingEntity;)Lcom/atsuishio/superbwarfare/data/gun/GunData;",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack workshop$handling(LivingEntity e){return GunHandling.heldStack(e);}
}
