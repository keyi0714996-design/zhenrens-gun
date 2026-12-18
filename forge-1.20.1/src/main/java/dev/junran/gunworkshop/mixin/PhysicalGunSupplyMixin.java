package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import dev.junran.gunworkshop.WorkshopAbilities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(value=GunData.class,remap=false)
abstract class PhysicalGunSupplyMixin {
    @Inject(method="get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;",at=@At("HEAD"),cancellable=true)
    private void workshop$seatedCap(com.atsuishio.superbwarfare.data.gun.GunProp<?,?> prop,CallbackInfoReturnable<Object> ci){
        if(prop!=com.atsuishio.superbwarfare.data.gun.GunProp.MAGAZINE)return;
        int value=dev.junran.gunworkshop.MagazineUpgrades.seatedCapacity(((GunData)(Object)this).stack);
        if(value>0)ci.setReturnValue(value);
    }
    @org.spongepowered.asm.mixin.Shadow protected abstract com.atsuishio.superbwarfare.data.PMC<GunData,com.atsuishio.superbwarfare.data.gun.DefaultGunData> getPmcInstance();
    @ModifyArg(method="rebuildProperties",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;selectedAmmoConsumer(Ljava/util/List;)Lcom/atsuishio/superbwarfare/data/gun/AmmoConsumer;"),index=0)
    private java.util.List<com.atsuishio.superbwarfare.data.gun.AmmoConsumer> workshop$model(java.util.List<com.atsuishio.superbwarfare.data.gun.AmmoConsumer> types){
        var g=(GunData)(Object)this;
        if(dev.junran.projectiles.BowShaftRules.bocek(g.stack)){
            var updated=dev.junran.projectiles.BowShaftRules.ammo(types);
            getPmcInstance().set(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER,updated);
            return updated;
        }
        if(!g.stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS))return types;
        var allowed=types.stream().filter(c->dev.junran.gunworkshop.AmmoStrip.compatible(dev.junran.gunworkshop.RevolverCylinder.model(c))).toList();
        getPmcInstance().set(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER,allowed);return allowed;
    }
    @Inject(method="changeAmmoConsumer",at=@At("HEAD"),cancellable=true)
    private void workshop$select(int index,Entity actor,CallbackInfo ci){
        var g=(GunData)(Object)this;if(!g.stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS))return;
        if(actor instanceof net.minecraft.server.level.ServerPlayer p)dev.junran.gunworkshop.RevolverCylinder.migrate(g,p);
        var types=g.get(com.atsuishio.superbwarfare.data.gun.GunProp.AMMO_CONSUMER);
        if(index<0 || index>=types.size() || g.selectedAmmoType.get()>=types.size())ci.cancel();
    }
    @Inject(method="withdrawAmmo(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),cancellable=true)
    private void workshop$unload(Entity actor,CallbackInfo ci){
        var gun=(GunData)(Object)this;
        if(actor instanceof net.minecraft.server.level.ServerPlayer sp && dev.junran.gunworkshop.BoxMagazine.eject(sp,gun)){ci.cancel();return;}
        if(dev.junran.gunworkshop.RevolverCylinder.refundMixed(gun,actor)){ci.cancel();return;}
        if(!(actor instanceof Player p) || p.isCreative() || !WorkshopAbilities.physical(p))return;
        var consumer=gun.selectedAmmoConsumer();
        if(consumer.getPlayerAmmoType()==null)return;
        if(gun.ammo.get()>0)consumer.withdraw(p,gun.ammo.get());
        gun.ammo.reset();gun.cachedBackupAmmo=-1;gun.save();
        ci.cancel();
    }
    @Inject(method="reloadAmmo(Lnet/minecraft/world/entity/Entity;Z)V",at=@At("HEAD"),cancellable=true)
    private void workshop$seat(Entity actor,boolean tactical,CallbackInfo ci){var g=(GunData)(Object)this;if(actor instanceof Player p && dev.junran.gunworkshop.BoxMagazine.uses(p,g)){if(p instanceof net.minecraft.server.level.ServerPlayer sp)dev.junran.gunworkshop.BoxMagazine.exchange(sp,g,tactical);ci.cancel();}}
    @Inject(method="countBackupAmmo(Lnet/minecraft/world/entity/Entity;)I",at=@At("HEAD"),cancellable=true)
    private void workshop$count(Entity actor,CallbackInfoReturnable<Integer> result){
        var gun=(GunData)(Object)this;
        if(actor instanceof Player holder && dev.junran.gunworkshop.BoxMagazine.uses(holder,gun)){result.setReturnValue(dev.junran.gunworkshop.BoxMagazine.reserve(holder,gun));return;}
        if(!(actor instanceof Player p) || !WorkshopAbilities.physical(p) || p.isCreative())return;
        var type=gun.selectedAmmoConsumer().getPlayerAmmoType();
        if(type!=null)result.setReturnValue(WorkshopAbilities.loose(p,type,Integer.MAX_VALUE,false));
    }
    @Inject(method="consumeBackupAmmo(Lnet/minecraft/world/entity/Entity;I)V",at=@At("HEAD"),cancellable=true)
    private void workshop$consume(Entity actor,int amount,CallbackInfo ci){
        var gun=(GunData)(Object)this;
        if(!(actor instanceof Player p) || !WorkshopAbilities.physical(p) || p.isCreative())return;
        var type=gun.selectedAmmoConsumer().getPlayerAmmoType();
        if(type==null)return;
        WorkshopAbilities.loose(p,type,amount,true);
        gun.cachedBackupAmmo=-1;ci.cancel();
    }
}
