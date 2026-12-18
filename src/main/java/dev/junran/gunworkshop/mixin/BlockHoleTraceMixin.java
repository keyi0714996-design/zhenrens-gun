package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import dev.junran.gunworkshop.BlockHoles;
import net.minecraft.world.level.ClipContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value=ProjectileEntity.class,remap=false)
abstract class BlockHoleTraceMixin {
    @ModifyArg(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/IAdvancedHitDetection$Companion;rayTraceBlocksWithFluid(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;Ljava/util/function/Predicate;)Lkotlin/Pair;"),index=1)
    private ClipContext workshop$openCells(ClipContext original){
        return BlockHoles.trace((ProjectileEntity)(Object)this,original);
    }
}
