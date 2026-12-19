package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.tools.CustomExplosion;
import com.atsuishio.superbwarfare.world.phys.EntityResult;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.junran.gunworkshop.CrematorJet;
import dev.junran.gunworkshop.ImpactBodies;
import net.minecraft.world.entity.LivingEntity;
import dev.junran.gunworkshop.bridge.ImportedBooks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=ProjectileEntity.class,remap=false)
abstract class ImportedBookMixin {
    @Shadow protected abstract void m_6532_(HitResult hit);
    @Unique private boolean workshop$continueBook;
    @Unique private boolean workshop$passedEntity;

    @Unique private LivingEntity workshop$contactTarget;
    @Unique private int workshop$armor;
    @Unique private boolean workshop$damaged;
    @Unique private java.util.Set<java.util.UUID> workshop$passed;

    // SBW can split one strike into armor-bypassing and ordinary damage. Count a single exit,
    // using armor before equipment wear and only if at least one damage call was accepted.
    @Inject(method="performOnHit",at=@At("HEAD"),require=1)
    private void workshop$beforeDamage(Entity target,float amount,boolean head,double knockback,CallbackInfo ci){
        workshop$contactTarget=target instanceof LivingEntity living?living:null;
        workshop$armor=workshop$contactTarget==null?0:workshop$contactTarget.getArmorValue();
        workshop$damaged=false;
    }
    @ModifyExpressionValue(method="performDamage",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/tools/DamageHandlerKt;forceHurt(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;F)Z"),require=2)
    private boolean workshop$accepted(boolean accepted){
        workshop$damaged|=accepted;
        return accepted;
    }
    // A high bypass rate may keep SBW's precomputed list running after the bullet was discarded.
    @Inject(method="tryHealAlly",at=@At("HEAD"),cancellable=true,require=1)
    private void workshop$stopRemoved(EntityResult hit,CallbackInfoReturnable<Boolean> ci){
        if(((ProjectileEntity)(Object)this).isRemoved())ci.setReturnValue(true);
    }

    @Unique private CompoundTag workshop$book(){
        var entity=(ProjectileEntity)(Object)this;
        if(entity.level().isClientSide)return null;
        var tag=entity.getPersistentData();
        return tag.contains(ImportedBooks.STATE)?tag.getCompound(ImportedBooks.STATE):null;
    }

    @Inject(method="getHitResult",at=@At("HEAD"),cancellable=true)
    private void workshop$alreadyVisited(Entity target,Vec3 from,Vec3 to,CallbackInfoReturnable<EntityResult> ci){
        if(workshop$passed!=null&&workshop$passed.contains(target.getUUID())){ci.setReturnValue(null);return;}
        var book=workshop$book();
        if(book!=null && book.contains("Visited") && book.getCompound("Visited").contains(target.getStringUUID()))
            ci.setReturnValue(null);
    }

    @Inject(method="afterHitEntity",at=@At("HEAD"),cancellable=true)
    private void workshop$contact(EntityHitResult hit,CallbackInfo ci){
        var book=workshop$book();
        var target=hit.getEntity();
        if(book!=null){
            int ticks=book.getInt("FireTicks");
            if(ticks>0&&!target.fireImmune())target.setRemainingFireTicks(Math.max(ticks,target.getRemainingFireTicks()));
            workshop$blast(book,hit);
        }
        var contact=workshop$contactTarget;
        workshop$contactTarget=null;
        var result=contact!=null&&contact==target?ImpactBodies.hit((ProjectileEntity)(Object)this,contact,
                hit.getLocation(),workshop$armor,workshop$damaged):ImpactBodies.Result.NATIVE;
        if(result==ImpactBodies.Result.STOP)return;
        if(result==ImpactBodies.Result.PASS){
            if(workshop$passed==null)workshop$passed=new java.util.HashSet<>();
            workshop$passed.add(target.getUUID());
        }else{
            // Inactive rule or non-kinetic payload: preserve the pack's original counter.
            if(book==null||!book.contains("Remaining"))return;
            int left=book.getInt("Remaining")-1;
            book.putInt("Remaining",left);
            if(left<=0)return;
            var visited=book.getCompound("Visited");
            visited.putBoolean(target.getStringUUID(),true);
            book.put("Visited",visited);
        }
        workshop$continueBook=true;
        workshop$passedEntity=true;
        ci.cancel();
    }

    // Only continue the sorted contact loop after an accepted entity hit. Do not alter block filtering.
    @ModifyExpressionValue(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;isBeast()Z"))
    private boolean workshop$next(boolean original){
        boolean more=workshop$continueBook;
        workshop$continueBook=false;
        return original||more;
    }

    // SBW normally processes the clipped block only when the entity list was empty.
    @Inject(method="tick",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/entity/projectile/ProjectileEntity;onHitWater(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/BlockHitResult;)V"))
    private void workshop$endOfPath(CallbackInfo ci,@Local(ordinal=0) BlockHitResult block){
        if(!workshop$passedEntity)return;
        workshop$passedEntity=false;
        var entity=(ProjectileEntity)(Object)this;
        if(!entity.isRemoved() && block!=null && block.getType()==HitResult.Type.BLOCK &&
                !net.minecraftforge.event.ForgeEventFactory.onProjectileImpact(entity,block))m_6532_(block);
    }

    // This site is after SBW's cancellable block event.
    @Inject(method="onHitBlock",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/block/state/BlockState;onProjectileHit(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/BlockHitResult;Lnet/minecraft/world/entity/projectile/Projectile;)V",shift=At.Shift.AFTER))
    private void workshop$block(BlockHitResult hit,CallbackInfo ci){
        var book=workshop$book();
        if(book==null)return;
        var entity=(ProjectileEntity)(Object)this;
        if(book.getBoolean("FireBlock") && entity.getOwner() instanceof ServerPlayer p
                && entity.level() instanceof ServerLevel level && p.level()==level)
            CrematorJet.ignite(level,p,hit);
        workshop$blast(book,hit);
    }

    @Unique private void workshop$blast(CompoundTag book,HitResult hit){
        if(!book.getBoolean("Blast"))return;
        var entity=(ProjectileEntity)(Object)this;
        // The source explicitly sets zero. SBW skips its builder in that case.
        if(entity.getExplosionDamage()!=0 || entity.getExplosionRadius()<=0)return;
        book.remove("Blast");
        new CustomExplosion.Builder(entity).attacker(entity.getOwner()).damage(0)
                .radius(entity.getExplosionRadius()).position(hit.getLocation())
                .destroyBlock(entity.hasExplosionDestroy()).explode();
    }
}
