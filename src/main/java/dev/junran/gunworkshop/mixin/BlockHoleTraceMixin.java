package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import dev.junran.gunworkshop.BlockHoles;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.Predicate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// Resolve ImportedBookMixin's last entity contact before testing for block redirects at onHitWater.
@Mixin(value=ProjectileEntity.class,remap=false,priority=950)
abstract class BlockHoleTraceMixin implements BlockHoles.Continuation {
    @org.spongepowered.asm.mixin.Unique private boolean workshop$redirected;
    @Override public void workshop$redirect(){workshop$redirected=true;}

    // SBW stores the original velocity before the cast. Do not add that vector after a redirect.
    @org.spongepowered.asm.mixin.injection.Inject(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;onHitWater(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/BlockHitResult;)V"),cancellable=true,require=1)
    private void workshop$finishImpact(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(!workshop$redirected)return;
        workshop$redirected=false;
        var p=(ProjectileEntity)(Object)this;
        if(p.tickCount>p.getLife())p.discard();
        if(!p.isRemoved()){
            // ImportedBullet.syncMotion already applies its own drag and drop once.
            if(!(p instanceof dev.junran.gunworkshop.bridge.ImportedBullet))p.setDeltaMovement(p.getDeltaMovement().add(0,-p.getCustomGravity(),0));
            p.updateHeading();p.syncMotion();
        }
        ci.cancel();
    }

    @ModifyArg(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/IAdvancedHitDetection$Companion;rayTraceBlocksWithFluid(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;Ljava/util/function/Predicate;)Lkotlin/Pair;"),index=2,require=1)
    private Predicate<BlockState> workshop$testPanels(Predicate<BlockState> ignored){
        var p=(ProjectileEntity)(Object)this;
        return state->ignored.test(state)&&!BlockHoles.traceIgnoredPanel(p,state);
    }

    @ModifyArg(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/IAdvancedHitDetection$Companion;rayTraceBlocksWithFluid(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;Ljava/util/function/Predicate;)Lkotlin/Pair;"),index=1)
    private ClipContext workshop$openCells(ClipContext original){
        return BlockHoles.trace((ProjectileEntity)(Object)this,original);
    }
}
