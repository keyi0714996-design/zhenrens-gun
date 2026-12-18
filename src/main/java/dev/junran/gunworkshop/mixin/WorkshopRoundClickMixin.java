package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.data.gun.ActiveGun;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.ClickEventHandler;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.atsuishio.superbwarfare.network.message.send.FireKeyMessage;
import com.atsuishio.superbwarfare.tools.MinecraftUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ClickEventHandler.class,remap=false)
abstract class WorkshopRoundClickMixin {
    @org.spongepowered.asm.mixin.injection.Redirect(method={"onButtonPressed","onKeyPressed","handleWeaponFireRelease"},
            at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack workshop$weaponHand(net.minecraft.client.player.LocalPlayer p){
        return dev.junran.gunworkshop.GunHandling.heldStack(p);
    }
    @org.spongepowered.asm.mixin.injection.Redirect(method="handleWeaponFirePress",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/player/Player;setSprinting(Z)V"))
    private void workshop$singleStride(Player player,boolean sprinting){
        if(!sprinting&&dev.junran.gunworkshop.FastRun.active(player))return;
        if(sprinting || com.atsuishio.superbwarfare.event.ClientEventHandler.zoom || !dev.junran.gunworkshop.GunHandling.singleReady(player))
            player.setSprinting(sprinting);
    }
    @Inject(method="onKeyPressed",at=@At("HEAD"),cancellable=true)
    private void workshop$proneInsteadOfInteract(net.neoforged.neoforge.client.event.InputEvent.Key key,CallbackInfo ci){
        // SBW's shared interaction key synthesises Use on foot. Keep vehicle input intact.
        if(com.atsuishio.superbwarfare.init.ModKeyMappings.INTERACT.matches(key.getKey(),key.getScanCode())
                &&dev.junran.projectiles.client.WorkshopClient.proneKey(key.getKey(),key.getScanCode()))ci.cancel();
    }
    @Inject(method="onKeyPressed",at=@At("HEAD"),cancellable=true)
    private void workshop$pairedModeKey(net.neoforged.neoforge.client.event.InputEvent.Key key,CallbackInfo ci){
        if(dev.junran.projectiles.client.WorkshopClient.gripKey(key))ci.cancel();
    }
    // Preserve the actual Use binding for gestures and guard. Cancelling its raw
    // press here would make the held state false on the very next client tick.
    @Inject(method="cancelZoomKey",at=@At("HEAD"),cancellable=true)
    private void workshop$keepUseBinding(Player player,ItemStack held,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> result){
        var use=net.minecraft.client.Minecraft.getInstance().options.keyUse;
        if(!player.isPassenger() && use.getKey().equals(com.atsuishio.superbwarfare.init.ModKeyMappings.HOLD_ZOOM.getKey())
                && (dev.junran.gunworkshop.DualPistols.paired(player) || dev.junran.gunworkshop.client.WorkshopControls.usesGesture(player) || dev.junran.gunworkshop.BallisticShields.paired(player) || dev.junran.gunworkshop.BallisticShields.reversePair(player)))
            result.setReturnValue(false);
    }
    @Inject(method="handleWeaponUsePress",at=@At("HEAD"),cancellable=true)
    private void workshop$raiseShield(Player player,ItemStack held,CallbackInfo ci){
        if(dev.junran.projectiles.client.ParkourBridge.active(player)){
            // Allow SBW to own its normal focus press, release and replicated zoom flag.
            // Vanilla Use and reload remain locked while the other hand supports the player.
            if(!dev.junran.projectiles.client.ParkourBridge.canFocusOnLedge(player,held))ci.cancel();
            return;
        }
        if(dev.junran.gunworkshop.DualPistols.paired(player)){dev.junran.gunworkshop.client.DualPistolView.press(player,true);ci.cancel();return;}
        if(dev.junran.gunworkshop.FastRun.active(player)&&held.getItem() instanceof GunItem){dev.junran.projectiles.client.FastRunView.stopAim();ci.cancel();return;}
        if(dev.junran.gunworkshop.WorkshopAbilities.raised(player,held)){
            // Visual state follows the vanilla Use binding, never SBW's separate zoom binding.
            ci.cancel();return;
        }
        boolean reverse=dev.junran.gunworkshop.BallisticShields.reversePair(player);
        if(player.isPassenger() || !(reverse || dev.junran.gunworkshop.BallisticShields.paired(player)))return;
        // Guard belongs to vanilla's rebindable Use action. A separate gun zoom key
        // must not start or release the shield.
        ci.cancel();
    }
    @Inject(method="handleWeaponFireRelease",at=@At("HEAD"),cancellable=true)
    private void workshop$endTrigger(CallbackInfo ci){if(dev.junran.gunworkshop.client.DualPistolView.release(false))ci.cancel();}
    @Inject(method="handleWeaponUseRelease",at=@At("HEAD"),cancellable=true)
    private void workshop$endFocus(CallbackInfo ci){if(dev.junran.gunworkshop.client.DualPistolView.release(true))ci.cancel();}
    // After vehicle and stun checks, before empty-click reload or buffered firing.
    @Inject(method="handleWeaponFirePress",cancellable=true,at=@At(value="INVOKE",target=
            "Lcom/atsuishio/superbwarfare/data/gun/ActiveGun;stackOf(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private void workshop$cancelRound(Player player,ItemStack held,CallbackInfo ci) {
        if(dev.junran.projectiles.client.ParkourBridge.fireLocked(player)){ci.cancel();return;}
        if(dev.junran.gunworkshop.DualPistols.paired(player)){dev.junran.gunworkshop.client.DualPistolView.press(player,false);ci.cancel();return;}
        dev.junran.projectiles.client.FastRunView.request(player);
        var active=ActiveGun.stackOf(player);
        if(!(active.getItem() instanceof GunItem))return;
        if(dev.junran.gunworkshop.WorkshopAbilities.displayOnly(player,active) || dev.junran.gunworkshop.client.WorkshopControls.sideRequested(player,active)){
            MinecraftUtil.sendPacketToServer(new dev.junran.gunworkshop.WorkshopAbilities.SceneClick(player.getInventory().selected,dev.junran.gunworkshop.WorkshopAbilities.started(active)));
            ci.cancel();return;
        }
        if(dev.junran.gunworkshop.AmmoStrip.moving(player)){ci.cancel();return;}
        var stage=GunData.from(active).reload.stage();
        boolean cowboy=active.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS)
                && dev.junran.gunworkshop.CowboyDraw.visualWeight(player,active,0)>0;
        if(!cowboy && stage==0 && active.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS) && GunData.from(active).ammo.get()<=0){
            MinecraftUtil.sendPacketToServer(new dev.junran.gunworkshop.RevolverCylinder.Turn(player.getInventory().selected,dev.junran.gunworkshop.RevolverCylinder.DRY));
            ci.cancel();return;
        }
        if((stage<1 || stage>3) && !cowboy)return;
        MinecraftUtil.sendPacketToServer(new FireKeyMessage(0,0d,false));
        ci.cancel();
    }
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method="handleWeaponFirePress",
        at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/tools/MinecraftUtil;sendPacketToServer(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V",ordinal=0),
        slice=@org.spongepowered.asm.mixin.injection.Slice(from=@At(value="FIELD",target="Lcom/atsuishio/superbwarfare/network/message/send/ReloadMessage;INSTANCE:Lcom/atsuishio/superbwarfare/network/message/send/ReloadMessage;")))
    private boolean workshop$emptyPress(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload){
        return !dev.junran.projectiles.client.ParkourBridge.useLocked(net.minecraft.client.Minecraft.getInstance().player);
    }
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method="onKeyPressed",
        at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/tools/MinecraftUtil;sendPacketToServer(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V",ordinal=0),
        slice=@org.spongepowered.asm.mixin.injection.Slice(from=@At(value="FIELD",target="Lcom/atsuishio/superbwarfare/network/message/send/ReloadMessage;INSTANCE:Lcom/atsuishio/superbwarfare/network/message/send/ReloadMessage;")))
    private boolean workshop$reloadPress(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload){
        return dev.junran.projectiles.client.ParkourBridge.slideHand(net.minecraft.client.Minecraft.getInstance().player)==null
                &&!dev.junran.projectiles.client.ParkourBridge.useLocked(net.minecraft.client.Minecraft.getInstance().player)
                &&!dev.junran.gunworkshop.client.CylinderInput.deferReload();
    }
}
