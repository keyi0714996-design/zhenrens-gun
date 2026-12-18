package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.world.phys.EntityResult;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.gunworkshop.ShieldSweep;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=ProjectileEntity.class,remap=false)
abstract class ShieldBulletSweepMixin {
    @Unique private EntityResult workshop$plate;
    @Unique private List<EntityResult> workshop$merge(ProjectileEntity shot,Vec3 from,Vec3 to,List<EntityResult> hits){
        var merged=ShieldSweep.gunHits(shot,from,to,hits);
        workshop$plate=merged instanceof ShieldSweep.GunContacts ordered?ordered.plate:null;
        return merged;
    }
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;findEntitiesOnPath(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/List;"))
    private List<EntityResult> workshop$standard(ProjectileEntity shot,Vec3 from,Vec3 to,Operation<List<EntityResult>> nativeHits){
        return workshop$merge(shot,from,to,nativeHits.call(shot,from,to));
    }
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;findEntitiesOnPath(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;DZ)Ljava/util/List;"))
    private List<EntityResult> workshop$assisted(ProjectileEntity shot,Vec3 from,Vec3 to,double margin,boolean assisted,Operation<List<EntityResult>> nativeHits){
        return workshop$merge(shot,from,to,nativeHits.call(shot,from,to,margin,assisted));
    }
    // This is the native per-hit early-return point, after the cancellable impact event and before any damage.
    @WrapOperation(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;tryHealAlly(Lcom/atsuishio/superbwarfare/world/phys/EntityResult;)Z"))
    private boolean workshop$stopAtPlate(ProjectileEntity shot,EntityResult hit,Operation<Boolean> nativeEarlyReturn){
        if(hit!=workshop$plate)return nativeEarlyReturn.call(shot,hit);
        workshop$plate=null;ShieldSweep.stopGun(shot,hit);return true;
    }
}
