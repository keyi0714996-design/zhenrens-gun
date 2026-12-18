package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.event.ClientEventHandler;
import dev.junran.gunworkshop.GunHandling;
import net.minecraft.world.entity.player.Player;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=ClientEventHandler.class,remap=false)
abstract class WorkshopSingleSprintMixin {
    @Inject(method="handleClientShoot",at=@At("HEAD"))
    private void workshop$endInspect(double power,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        dev.junran.gunworkshop.client.BridgeInspect.interruptInspect();
    }
    @Inject(method="handleClientShoot",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/ClientRenderHandler;freshMuzzleDirection()Lorg/joml/Vector3f;"))
    private void workshop$pointing(double power,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        dev.junran.gunworkshop.client.PointingReticle.beforeShot();
    }
    // Change only the two inputs of the spread interpolation, never the camera, zoom flag or pellet pattern.
    @ModifyArg(method="handleGunShoot",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/data/gun/GunData;zoomSpreadRateFor(ZLnet/minecraft/world/entity/Entity;)D"),index=0)
    private boolean workshop$spreadProfile(boolean zoom){
        return zoom||!dev.junran.gunworkshop.MuzzleOrigin.Rule.HIP_SPREAD.enabled(net.minecraft.client.Minecraft.getInstance().level);
    }
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="handleGunShoot",at=@At(value="FIELD",
            target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;zoomTime:D",ordinal=0))
    private double workshop$spreadBlend(double zoomTime){
        return dev.junran.gunworkshop.MuzzleOrigin.Rule.HIP_SPREAD.enabled(net.minecraft.client.Minecraft.getInstance().level)?zoomTime:1;
    }
    // SBW plays its entry/exit clip at full strength even with both sprint weights
    // at zero. Use its custom-pose gate for the whole pass, including transitions.
    @ModifyVariable(method="gunRootMoveV2",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private static boolean workshop$ownSprintPose(boolean custom){
        var p=net.minecraft.client.Minecraft.getInstance().player;
        if(custom||p==null||ClientEventHandler.isEditing)return custom;
        return dev.junran.gunworkshop.client.SinglePistolView.ownsRun(p)
                || dev.junran.gunworkshop.client.SinglePistolView.sharedCarry(p,p.getMainHandItem())
                || dev.junran.gunworkshop.client.ShieldFirstPerson.inPair()&&dev.junran.gunworkshop.DualPistols.paired(p);
    }
    // Render the native carry without changing the input weights used by sprintBlocksFire.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="gunRootMoveV2",at={
            @At(value="FIELD",target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;sprintRotWeight:D"),
            @At(value="FIELD",target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;sprintPosWeight:D")})
    private static double workshop$carryWeight(double value){
        var mc=net.minecraft.client.Minecraft.getInstance();var p=mc.player;
        if(p==null||dev.junran.gunworkshop.DualPistols.paired(p)||dev.junran.projectiles.client.ParkourBridge.slideRig(p)||ClientEventHandler.isEditing)return value;
        return Math.max(value,dev.junran.projectiles.client.FastRunView.stow(p,mc.getTimer().getGameTimeDeltaPartialTick(false)));
    }
    // Sample SBW's render-only strafe/turn inputs. Keep its walking, pitch and action clips.
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method="gunRootMoveV2",at={
            @At(value="FIELD",target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;movePosHorizon:D"),
            @At(value="FIELD",target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;moveRotZ:D")})
    private static double workshop$strafe(double value){
        return value*dev.junran.gunworkshop.client.SinglePistolView.lateralMotionScale();
    }
    @Redirect(method="gunRootMoveV2",at=@At(value="FIELD",
            target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;turnRot:[D",args="array=get"))
    private static double workshop$turn(double[] rotation,int axis){
        return axis!=0 && dev.junran.gunworkshop.client.SinglePistolView.steadyTurn()?0:rotation[axis];
    }

    // The authoritative chamber decides whether the shooter hears the native report or an empty click.
    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method="playGunClientSounds",at=@At(value="INVOKE",
            target="Lcom/atsuishio/superbwarfare/event/ClientEventHandler;playGunFire1PSound(Lnet/minecraft/world/entity/player/Player;Lcom/atsuishio/superbwarfare/data/gun/GunData;Lnet/minecraft/world/item/ItemStack;)V"))
    private boolean workshop$predictReport(Player player,com.atsuishio.superbwarfare.data.gun.GunData data,net.minecraft.world.item.ItemStack gun){
        return player.isPassenger() || gun!=player.getMainHandItem() || !gun.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS);
    }
    @Redirect(method={"handleWeaponMove","sprintBlocksFire"},at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/player/Player;isSprinting()Z"))
    private boolean workshop$carry(Player player){
        return player.isSprinting() && !dev.junran.gunworkshop.FastRun.active(player) && !GunHandling.singleReady(player);
    }
    @Redirect(method="handlePlayerSprint",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;setSprinting(Z)V"))
    private void workshop$keepHipFireStride(LocalPlayer player,boolean sprinting){
        if(!sprinting&&dev.junran.gunworkshop.FastRun.active(player))return;
        if(sprinting || ClientEventHandler.zoom || !GunHandling.singleReady(player))player.setSprinting(sprinting);
    }
    @Redirect(method="handleGunShoot",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isSprinting()Z"))
    private boolean workshop$ready(LocalPlayer player){
        return player.isSprinting() && !dev.junran.gunworkshop.FastRun.active(player) && !GunHandling.singleReady(player);
    }
}
