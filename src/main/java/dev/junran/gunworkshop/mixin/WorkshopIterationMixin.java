package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.event.GunEventHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.junran.gunworkshop.RoundLoading;
import dev.junran.gunworkshop.bridge.ImportedLaserRuntime;
import dev.junran.gunworkshop.bridge.TubeReload;
import dev.junran.gunworkshop.bridge.ImportedReload;
import dev.junran.gunworkshop.bridge.InternalReload;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GunEventHandler.class,remap=false)
abstract class WorkshopIterationMixin {
    @Inject(method="handleCooldown(Lnet/minecraft/world/entity/Entity;Lcom/atsuishio/superbwarfare/data/gun/GunData;Ljava/lang/Double;I)V",at=@At("HEAD"),cancellable=true)
    private void workshop$coolLaser(Entity holder,GunData gun,Double environment,int ticks,CallbackInfo ci){
        if(ImportedLaserRuntime.cooldown(holder,gun,ticks))ci.cancel();
    }
    @Inject(method="tryStartReload",at=@At("HEAD"),cancellable=true)
    private void workshop$cleanSink(Entity holder,GunData gun,boolean save,CallbackInfo ci){
        if(holder instanceof net.minecraft.world.entity.player.Player p&&dev.junran.gunworkshop.FastRun.climbing(p)){ci.cancel();return;}
        if(ImportedLaserRuntime.hasSink(gun)&&gun.heat.get()<=0&&!gun.overHeat.get())ci.cancel();
    }
    // The native start check compares current rounds to capacity. When exchanging
    // a full short box for a larger one the relevant capacity is the offered one.
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="tryStartReload",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;"))
    private Object workshop$offer(GunData data,com.atsuishio.superbwarfare.data.gun.GunProp<?,?> prop,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original,Entity holder,GunData gun,boolean pressed){
        var value=original.call(data,prop);
        if(prop==GunProp.RELOAD_TYPES)return InternalReload.reloadTypes(data,value);
        if(prop==GunProp.MAGAZINE&&InternalReload.sharedChamber(data)){
            // The clip branch already adds the native barrel flag in its own start check.
            return data.ammo.get()==0&&data.attachment.id(com.atsuishio.superbwarfare.data.gun.value.AttachmentType.SCOPE)==null
                ?value:InternalReload.iterativeCapacity(data,(Integer)value);
        }
        if(prop==com.atsuishio.superbwarfare.data.gun.GunProp.MAGAZINE&&holder instanceof net.minecraft.world.entity.player.Player p&&dev.junran.gunworkshop.BoxMagazine.uses(p,gun))return Math.max((Integer)value,dev.junran.gunworkshop.BoxMagazine.reserve(p,gun));
        return value;
    }
    @Inject(method="tryStartReload",at={
            @At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;startReload()V"),
            @At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/value/Starter;markStart()V")
    },cancellable=true,require=2)
    private void workshop$moveShieldAside(Entity holder,GunData gun,boolean save,CallbackInfo ci){
        if(holder instanceof net.minecraft.server.level.ServerPlayer p && (dev.junran.gunworkshop.ShieldReloadPose.defer(p,gun.stack,false)||!dev.junran.gunworkshop.BoxMagazine.plan(p,gun)))ci.cancel();
    }
    @Inject(method="gunTickInternal",at=@At("HEAD"))
    private void workshop$unequip(Entity actor,GunData gun,boolean active,double environment,CallbackInfo ci){
        if(!active&&actor instanceof net.minecraft.server.level.ServerPlayer player)ImportedReload.unequip(player,gun);
    }
    @Inject(method="startReload",at=@At("RETURN"))
    private void workshop$skipStow(Entity actor,GunData gun,CallbackInfo ci){if(actor instanceof net.minecraft.server.level.ServerPlayer p){ImportedReload.begin(p,gun);dev.junran.gunworkshop.MagazineReload.duration(p,gun);}}
    @Inject(method="tickActionTimeline",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunActionStepExecutor;tickReload(Lcom/atsuishio/superbwarfare/data/gun/GunData;)V"))
    private void workshop$release(Entity actor,GunData gun,CallbackInfo ci){
        if(ImportedLaserRuntime.hasSink(gun)){
            ImportedLaserRuntime.seat(actor,gun,gun.reload.totalTicks.get());
        }else if(actor instanceof net.minecraft.server.level.ServerPlayer p && gun.reload.time()>0){
            dev.junran.gunworkshop.MagazineReload.release(p,gun);dev.junran.gunworkshop.bridge.ImportedReload.tick(p,gun);
        }
    }
    @Inject(method="finishReload",at=@At("RETURN"))
    private void workshop$end(Entity actor,GunData gun,CallbackInfo ci){if(actor instanceof net.minecraft.server.level.ServerPlayer){ImportedReload.finish(gun.stack);dev.junran.gunworkshop.MagazineReload.clear(gun.stack);}}
    @Inject(method="handleGunSingleReload",at=@At("RETURN"))
    private void workshop$sourcePreparation(Entity actor,GunData gun,CallbackInfo ci){
        if(actor instanceof net.minecraft.server.level.ServerPlayer p){
            ImportedReload.onPreparation(p,gun);
            InternalReload.onFinish(gun);
        }
    }
    // Preserve SBW's end event and reset; skip only the inventory transfer already made during this action.
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method="finishGunNormalReload",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;reloadAmmo(Lnet/minecraft/world/entity/Entity;Z)V"))
    private boolean workshop$ordinarySeat(GunData gun,Entity actor,boolean chamber){return !ImportedLaserRuntime.hasSink(gun)&&!dev.junran.gunworkshop.bridge.ImportedReload.committed(gun.stack);}
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method="finishGunEmptyReload",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;reloadAmmo$default(Lcom/atsuishio/superbwarfare/data/gun/GunData;Lnet/minecraft/world/entity/Entity;ZILjava/lang/Object;)V"))
    private boolean workshop$emptySeat(GunData gun,Entity actor,boolean chamber,int mask,Object marker){return !ImportedLaserRuntime.hasSink(gun)&&!dev.junran.gunworkshop.bridge.ImportedReload.committed(gun.stack);}
    @Inject(method="handleGunSingleReload",at=@At("HEAD"))
    private void workshop$finishPreparationRound(Entity holder,GunData gun,CallbackInfo ci) {
        if(holder instanceof net.minecraft.server.level.ServerPlayer)InternalReload.begin(gun);
        RoundLoading.beforeIteration(gun);
    }
    @WrapOperation(method="handleGunSingleReload",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;"))
    private Object workshop$emptyTube(GunData gun,GunProp<?,?> prop,Operation<Object> original){
        Object value=original.call(gun,prop);
        if(prop==GunProp.MAGAZINE)return InternalReload.iterativeCapacity(gun,(Integer)value);
        if(prop==GunProp.FINISH_TIME)return InternalReload.finishClock(gun,(Integer)value);
        if(prop==GunProp.ITERATIVE_TIME||prop==GunProp.ITERATIVE_AMMO_LOAD_TIME)
            return InternalReload.loopClock(gun,prop,(Integer)value);
        return prop==GunProp.PREPARE_LOAD_TIME||prop==GunProp.PREPARE_AMMO_LOAD_TIME||
               prop==GunProp.PREPARE_TIME||prop==GunProp.PREPARE_EMPTY_TIME
            ?ImportedReload.openingClock(gun,prop,(Integer)value,false):value;
    }
    @WrapOperation(method="iterativeLoad",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/data/gun/GunData;get(Lcom/atsuishio/superbwarfare/data/gun/GunProp;)Ljava/lang/Object;"))
    private Object workshop$pairedTube(GunData gun,GunProp<?,?> prop,Operation<Object> original){
        Object value=original.call(gun,prop);
        if(prop==GunProp.MAGAZINE)return InternalReload.iterativeCapacity(gun,(Integer)value);
        return prop==GunProp.ITERATIVE_LOAD_AMOUNT?TubeReload.loopAmount(gun,(Integer)value):value;
    }
}
