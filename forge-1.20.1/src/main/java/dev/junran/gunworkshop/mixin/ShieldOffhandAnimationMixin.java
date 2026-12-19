package dev.junran.gunworkshop.mixin;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.animation.IFPAnimationInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=FirstPersonRenderHandler.class,remap=false)
abstract class ShieldOffhandAnimationMixin {
    // SBM's ordinary two-arm clips run in MAIN_STATE. Project only its animation
    // inputs, so a slot swap does not start a second, one-handed animation.
    @Redirect(method="onClientTick",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack workshop$mainAnimation(LocalPlayer p){
        return GunHandling.exclusiveHand(p)==InteractionHand.OFF_HAND?p.getOffhandItem():p.getMainHandItem();
    }
    @Redirect(method="onClientTick",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
    private static ItemStack workshop$otherAnimation(LocalPlayer p){
        return GunHandling.exclusiveHand(p)==null?p.getOffhandItem():ItemStack.EMPTY;
    }

    @Inject(method="mainHandBlocksOffhand",at=@At("HEAD"),cancellable=true)
    private static void workshop$keepBothHands(CallbackInfoReturnable<Boolean> cir){
        var p=Minecraft.getInstance().player;
        if(p!=null && dev.junran.gunworkshop.DualPistols.paired(p))cir.setReturnValue(false);
    }
    // SBM creates the offhand state but skips ticking a standard gun because its default
    // renderer only advertises the main hand. Allow this one real, independently held gun.
    @Inject(method="canActuallyRenderInHand",at=@At("HEAD"),cancellable=true)
    private static void workshop$animatePairedPistol(IFPAnimationInstance state,InteractionHand hand,CallbackInfoReturnable<Boolean> cir){
        if(hand!=InteractionHand.OFF_HAND || state==null)return;
        var p=Minecraft.getInstance().player;
        if(p!=null && (GunHandling.soloOffhand(p) || BallisticShields.reversePair(p) || dev.junran.gunworkshop.DualPistols.paired(p)) && state.currentItem()!=null && ItemStack.isSameItem(p.getOffhandItem(),state.currentItem()))cir.setReturnValue(true);
    }
}
