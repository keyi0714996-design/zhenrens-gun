package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.event.ClientEventHandler;
import dev.junran.gunworkshop.GunHandling;
import dev.junran.projectiles.client.SharedStamina;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=ClientEventHandler.class,remap=false)
abstract class ShieldClientWeaponMixin {
    @Inject(method="handleGunShoot",at=@At("HEAD"),cancellable=true)
    private void workshop$parkourBusy(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(dev.junran.projectiles.client.ParkourBridge.fireLocked(net.minecraft.client.Minecraft.getInstance().player))ci.cancel();
    }
    @Inject(method="staminaSystem",at=@At("HEAD"),cancellable=true)
    private void workshop$sharedStamina(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(SharedStamina.update())ci.cancel();
    }
    // Keep SBW's own meter and exhaustion handling when there is no shared pool.
    @ModifyConstant(method="staminaSystem",constant=@Constant(floatValue=.5f,ordinal=0))
    private float workshop$restWhileHolding(float step){
        double rate=dev.junran.gunworkshop.WorkshopOptions.BREATH_DRAIN.get();
        return rate>0?(float)(rate/20):-Math.min(ClientEventHandler.stamina,(float)(step*SharedStamina.recoveryRate()));
    }
    @Redirect(method="handleGunMelee",at=@At(value="INVOKE",target="Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean workshop$meleeKey(net.minecraft.client.KeyMapping key){
        if(!key.isDown())return false;
        if(key!=com.atsuishio.superbwarfare.init.ModKeyMappings.MELEE
                &&key!=com.atsuishio.superbwarfare.init.ModKeyMappings.BAYONET_CHARGE)return true;
        return !dev.junran.projectiles.client.ParkourBridge.active(net.minecraft.client.Minecraft.getInstance().player)
                &&!dev.junran.gunworkshop.ShieldBash.suppressesMelee(net.minecraft.client.Minecraft.getInstance().player)
                &&SharedStamina.allows(SharedStamina.Action.MELEE);
    }
    @Redirect(method="handleClientTick",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$held(LocalPlayer p){return GunHandling.heldStack(p);}
    // SBW updates its draw timer from this camera event. Leaving the main-hand shield
    // here holds drawTime at 1, hiding the pistol and rejecting every queued shot.
    @Redirect(method="computeCameraAngles",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$draw(net.minecraft.world.entity.LivingEntity p){return GunHandling.heldStack(p);}
}
