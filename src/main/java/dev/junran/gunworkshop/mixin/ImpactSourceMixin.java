package dev.junran.gunworkshop.mixin;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import com.llamalad7.mixinextras.sugar.Local;
@Mixin(value=GunItem.class,remap=false)
abstract class ImpactSourceMixin {
    @ModifyArg(method="shootBullet",at=@At(value="INVOKE",target="Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"),index=0)
    private Entity workshop$source(Entity p,@Local(argsOnly=true) ShootParameters shot){dev.junran.gunworkshop.HoleRules.stamp(p,shot);return p;}
}
