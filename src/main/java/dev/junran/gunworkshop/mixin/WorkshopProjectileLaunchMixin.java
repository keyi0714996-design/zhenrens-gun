package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.projectiles.WorkshopSpear;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GunItem.class, remap = false)
public abstract class WorkshopProjectileLaunchMixin {
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="doShoot")
    private void workshop$laserVolley(ShootParameters shot,com.atsuishio.superbwarfare.data.gun.ChargeAction charge,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        dev.junran.gunworkshop.bridge.ImportedBullet.withLaserVolley(shot,()->original.call(shot,charge));
    }
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method="shootInternal",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private ShootParameters workshop$hipOrigin(ShootParameters shot){
        var hip=dev.junran.gunworkshop.CowboyDraw.hipOrigin(shot);
        if(hip!=shot)return hip;
        return dev.junran.gunworkshop.MuzzleOrigin.apply(shot,dev.junran.gunworkshop.TacticalPeek.shotOrigin(shot));
    }
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method="doShoot",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private ShootParameters workshop$raisedDirection(ShootParameters shot){return dev.junran.gunworkshop.WorkshopAbilities.sky(shot);}
    @Inject(method="doShoot",at=@At("HEAD"),cancellable=true)
    private void workshop$pull(ShootParameters shot,com.atsuishio.superbwarfare.data.gun.ChargeAction charge,CallbackInfo ci){
        if(!dev.junran.gunworkshop.bridge.ImportedPayload.validCharge(shot)
                ||shot.shooter instanceof net.minecraft.server.level.ServerPlayer p
                &&p.getCooldowns().isOnCooldown(shot.data.stack.getItem())
                &&dev.junran.gunworkshop.bridge.ImportedPayload.cooldownManaged(shot.data.stack)){ci.cancel();return;}
        if(shot.shooter instanceof net.minecraft.server.level.ServerPlayer sp)dev.junran.gunworkshop.BoxMagazine.selectNext(sp,shot.data);
        if(shot.shooter instanceof net.minecraft.world.entity.LivingEntity actor && dev.junran.gunworkshop.WorkshopAbilities.displayOnly(actor,shot.data.stack) || !dev.junran.gunworkshop.RevolverCylinder.pull(shot))ci.cancel();
    }
    @Inject(method="doShoot",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/item/gun/GunItem;afterShoot(Lcom/atsuishio/superbwarfare/data/gun/ShootParameters;)V",shift=At.Shift.AFTER))
    private void workshop$laserHeat(ShootParameters shot,com.atsuishio.superbwarfare.data.gun.ChargeAction charge,CallbackInfo ci){
        dev.junran.gunworkshop.bridge.ImportedLaserRuntime.shot(shot.data,shot.shooter,shot.level.getGameTime());
        dev.junran.gunworkshop.bridge.ImportedPayload.afterShot(shot);
        dev.junran.projectiles.ShaftAmmo.clear(shot.data);
    }
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="doShoot",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/GunData;get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;"))
    private Object workshop$radiator(com.atsuishio.superbwarfare.data.gun.GunData gun,
            com.atsuishio.superbwarfare.data.gun.GunProp<?,?> prop,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original){
        var value=original.call(gun,prop);
        if(prop==com.atsuishio.superbwarfare.data.gun.GunProp.PROJECTILE_AMOUNT
                &&dev.junran.gunworkshop.bridge.ImportedPayload.cluster(gun.stack)
                &&net.minecraft.resources.ResourceLocation.parse("sbw_tacz:a/zeta/jet").equals(gun.attachment.id(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.MAGAZINE)))return 25;
        return prop==com.atsuishio.superbwarfare.data.gun.GunProp.HEAT_PER_SHOOT
                ?dev.junran.gunworkshop.bridge.ImportedLaserRuntime.heatPerShot(gun,(Double)value):value;
    }
    @Inject(method="allowTacticalReload",at=@At("HEAD"),cancellable=true)
    private void workshop$lockedSink(com.atsuishio.superbwarfare.data.gun.GunData data,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result) {
        if(dev.junran.gunworkshop.bridge.ImportedLaserRuntime.hasSink(data))result.setReturnValue(!data.overHeat.get());
    }

    @Inject(method = "canShoot", at = @At("HEAD"), cancellable = true)
    private void workshop$requirePack(com.atsuishio.superbwarfare.data.gun.GunData data, Entity holder,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result) {
        if(holder instanceof net.minecraft.world.entity.player.Player p
                &&dev.junran.gunworkshop.bridge.ImportedPayload.cooldownManaged(data.stack)
                &&p.getCooldowns().isOnCooldown(data.stack.getItem())){result.setReturnValue(false);return;}
        if(holder instanceof net.minecraft.world.entity.LivingEntity actor && dev.junran.gunworkshop.WorkshopAbilities.displayOnly(actor,data.stack)){result.setReturnValue(false);return;}
        if (dev.junran.gunworkshop.CrematorPack.isGun(data.stack) && !dev.junran.gunworkshop.CrematorPack.ready(holder,data.stack)) result.setReturnValue(false);
    }

    @Inject(method = "shootBullet", at = @At("HEAD"), cancellable = true)
    private void workshop$emitFlame(ShootParameters shot, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result) {
        if (dev.junran.gunworkshop.CrematorPack.isGun(shot.data.stack)) result.setReturnValue(dev.junran.gunworkshop.CrematorPack.pulse(shot));
    }
    // Swap the base entity before native SBW and perk initialization; respect explicit third-party projectile types.
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="shootBullet$lambda$10",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/EntityType;create(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"))
    private static Entity workshop$physicalArrow(net.minecraft.world.entity.EntityType<?> type,net.minecraft.world.level.Level level,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Entity> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly=true) com.atsuishio.superbwarfare.data.gun.GunData gun){
        var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if(dev.junran.projectiles.BowShaftRules.bocek(gun.stack)&&level instanceof net.minecraft.server.level.ServerLevel world
                &&key!=null&&key.toString().equals("superbwarfare:projectile")&&dev.junran.projectiles.BowShaftRules.enabled(world)){
            var arrow=dev.junran.projectiles.WorkshopProjectiles.ARROW.get().create(level);
            if(arrow!=null)return arrow;
        }
        return original.call(type,level);
    }
    @Inject(method = "onProjectileCreated(Lcom/atsuishio/superbwarfare/data/gun/ShootParameters;Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void workshop$finishSpear(ShootParameters shot, Entity entity, CallbackInfo callback) {
        if(dev.junran.gunworkshop.bridge.PackBridge.pack(shot.data.stack)!=null)entity.getPersistentData().putString("JunranPortedWeapon",net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(shot.data.stack.getItem()).toString());
        dev.junran.gunworkshop.FlightSignal.stamp(entity,shot.data.stack);
        if(entity instanceof dev.junran.gunworkshop.bridge.ImportedBullet bullet)bullet.configure(shot);
        if(entity instanceof com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity projectile)
            dev.junran.gunworkshop.bridge.ImportedBooks.apply(shot.data,projectile);
        if (entity instanceof WorkshopSpear spear) spear.finishLaunch(shot);
        if (entity instanceof dev.junran.projectiles.WorkshopArrow arrow) arrow.configure(shot);
    }
}
