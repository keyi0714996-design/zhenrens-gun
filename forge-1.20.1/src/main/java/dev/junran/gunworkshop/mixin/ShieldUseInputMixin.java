package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.init.ModMobEffects;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.client.ThrowView;
import net.minecraft.client.KeyMapping;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class ShieldUseInputMixin {
    @Inject(method="startAttack",at=@At("HEAD"),cancellable=true)
    private void workshop$leftUse(CallbackInfoReturnable<Boolean> ci){
        var mc=(Minecraft)(Object)this;
        if(ThrowView.capturesAttack(mc)){
            if(!mc.player.hasEffect(ModMobEffects.SHOCK.get()))ThrowView.use(mc,true);
            ci.setReturnValue(false);
        }
    }
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void workshop$ignoreMining(boolean down,CallbackInfo ci){
        if(down&&ThrowView.capturesAttack((Minecraft)(Object)this))ci.cancel();
    }
    @WrapOperation(method="handleKeybinds",at=@At(value="INVOKE",target="Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean workshop$heldUse(KeyMapping key,Operation<Boolean> original){
        var mc=(Minecraft)(Object)this;
        return key==mc.options.keyUse&&ThrowView.leftHeld(mc)?mc.options.keyAttack.isDown():original.call(key);
    }
    @Inject(method="startUseItem",at=@At("HEAD"),cancellable=true)
    private void workshop$guardWithShield(CallbackInfo ci){
        var mc=(Minecraft)(Object)this;
        var p=mc.player;
        if(p==null || mc.gameMode==null || mc.screen!=null || p.isSpectator() || p.isPassenger()
                || p.hasEffect(ModMobEffects.SHOCK.get()))return;
        if(ThrowView.use(mc,false)){ci.cancel();return;}
        // Keep the key held, but do not open a container or use the offhand while posing.
        if(dev.junran.gunworkshop.DualPistols.paired(p) || dev.junran.gunworkshop.client.WorkshopControls.usesGesture(p)){ci.cancel();return;}
        InteractionHand hand;
        if(BallisticShields.paired(p))hand=InteractionHand.OFF_HAND;
        else if(BallisticShields.reversePair(p))hand=InteractionHand.MAIN_HAND;
        else return;
        // Use the actual shield stack. The ordinary use packet, cooldown, held state
        // and release path remain authoritative for both hands and both perspectives.
        if(BallisticShields.canRaise(p,hand) && !p.isUsingItem() && !mc.gameMode.isDestroying())mc.gameMode.useItem(p,hand);
        ci.cancel();
    }
}
