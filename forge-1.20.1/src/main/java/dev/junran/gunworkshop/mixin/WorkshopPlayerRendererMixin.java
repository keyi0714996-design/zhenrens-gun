package dev.junran.gunworkshop.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.junran.projectiles.client.ParkourBridge;
import org.joml.Quaternionf;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.junran.projectiles.client.HeldWeaponRig;
import dev.junran.projectiles.client.WorkshopPoses;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=PlayerRenderer.class,remap=false)
abstract class WorkshopPlayerRendererMixin {
    // ParCool can cancel setupRotations at HEAD. Measure the complete root turn
    // around that call, including its entry/exit blend, independently of the camera.
    @WrapMethod(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V")
    private void workshop$parkourRoot(AbstractClientPlayer player,PoseStack pose,float age,float yaw,float partial,Operation<Void> rotate){
        boolean adjust=ParkourBridge.slideRig(player)||ParkourBridge.climbHand(player)!=null;
        Quaternionf before=adjust?pose.last().pose().getUnnormalizedRotation(new Quaternionf()).normalize():null;
        rotate.call(player,pose,age,yaw,partial);
        if(!adjust)return;
        var correction=pose.last().pose().getUnnormalizedRotation(new Quaternionf()).normalize().conjugate()
                .mul(before).rotateY((180f-yaw)*Mth.DEG_TO_RAD).normalize();
        // LivingEntityRenderer flips X and Y between setupRotations and the model.
        ParkourBridge.rootCorrection(player,new Quaternionf(-correction.x,-correction.y,correction.z,correction.w));
    }
    // Dry swimming toggles a full (-1, .3) translation on a single tick, even
    // though its rotation takes several ticks. Keep the feet on one continuous arc.
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",at=@At("RETURN"))
    private void workshop$groundArc(AbstractClientPlayer player,PoseStack pose,float age,float yaw,float partial,CallbackInfo ci){
        if(player.isInWater()||player.isSwimming()||player.isFallFlying()||player.isPassenger()||player.isSleeping()
                ||player.isInFluidType((type,height)->player.canSwimInFluidType(type)))return;
        float low=player.getSwimAmount(partial);
        if(low<=0||low>=1&&player.isVisuallySwimming())return;
        float s=Mth.sin(low*Mth.HALF_PI),c=Mth.cos(low*Mth.HALF_PI);
        float applied=player.isVisuallySwimming()?1:0;
        pose.translate(0,applied-s*s+.3f*s*c,s*c+.3f*(s*s-applied));
    }
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",at=@At("HEAD"))
    private void workshop$shoulderLead(AbstractClientPlayer player,PoseStack pose,float age,float bodyYaw,float partial,CallbackInfo callback) {
        if(dev.junran.gunworkshop.CrematorPack.isGun(player.getMainHandItem()))
            dev.junran.gunworkshop.client.CrematorEquipment.entityOrigin(player,pose);
        if (player.getVehicle() instanceof dev.junran.projectiles.CableRider ride) {
            var offset=dev.junran.projectiles.client.CablePose.carriageOffset(player,ride,partial);
            pose.translate(offset.x,offset.y,offset.z);
            return;
        }
        // ParCool is already steering the whole model relative to the wall.
        if(ParkourBridge.climbHand(player)!=null||ParkourBridge.slideRig(player))return;
        var profile=WorkshopPoses.profile(player.getMainHandItem());
        if(!dev.junran.projectiles.client.CommonGunPose.canTurn(player))return;
        if(profile==null || profile.heldRig()==null || dev.junran.projectiles.client.ShieldCarry.pairedShieldHand(player)!=null){
            float turn=dev.junran.projectiles.client.CommonGunPose.aimTurn(player,partial);
            if(turn!=0)pose.mulPose(Axis.YP.rotationDegrees(-turn));
            return;
        }
        var prone=profile.heldRig().prone();
        // Segmented rigs now use the same ground frame for the jacket and both legs.
        if(player.getPose()==net.minecraft.world.entity.Pose.SWIMMING && player.onGround()
                &&(prone.mainElbow()==null||prone.supportElbow()==null)) {
            float drop=profile.heldRig().prone().groundDrop();
            pose.translate(0,-drop*player.getSwimAmount(partial)/16f,0);
        }
        pose.mulPose(Axis.YP.rotationDegrees(Mth.wrapDegrees(bodyYaw-HeldWeaponRig.bodyYaw(player,partial))));
    }
}
