package dev.junran.gunworkshop.mixin;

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
    // Dry swimming toggles a full (-1, .3) translation on a single tick, even
    // though its rotation takes several ticks. Keep the feet on one continuous arc.
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",at=@At("RETURN"))
    private void workshop$groundArc(AbstractClientPlayer player,PoseStack pose,float age,float yaw,float partial,float scale,CallbackInfo ci){
        if(player.isInWater()||player.isSwimming()||player.isFallFlying()||player.isPassenger()||player.isSleeping()
                ||player.isInFluidType((type,height)->player.canSwimInFluidType(type)))return;
        float low=player.getSwimAmount(partial);
        if(low<=0||low>=1&&player.isVisuallySwimming())return;
        float s=Mth.sin(low*Mth.HALF_PI),c=Mth.cos(low*Mth.HALF_PI);
        float applied=player.isVisuallySwimming()?1:0;
        pose.translate(0,applied-s*s+.3f*s*c,s*c+.3f*(s*s-applied));
    }
    @Inject(method="setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",at=@At("HEAD"))
    private void workshop$shoulderLead(AbstractClientPlayer player,PoseStack pose,float age,float bodyYaw,float partial,float scale,CallbackInfo callback) {
        if(dev.junran.gunworkshop.CrematorPack.isGun(player.getMainHandItem()))
            dev.junran.gunworkshop.client.CrematorEquipment.entityOrigin(player,pose);
        if (player.getVehicle() instanceof dev.junran.projectiles.CableRider ride) {
            var offset=dev.junran.projectiles.client.CablePose.carriageOffset(player,ride,partial);
            pose.translate(offset.x/scale,offset.y/scale,offset.z/scale);
            return;
        }
        // ParCool is already steering the whole model relative to the wall.
        if(dev.junran.projectiles.client.ParkourBridge.climbHand(player)!=null)return;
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
            pose.translate(0,-drop*scale*player.getSwimAmount(partial)/16f,0);
        }
        pose.mulPose(Axis.YP.rotationDegrees(Mth.wrapDegrees(bodyYaw-HeldWeaponRig.bodyYaw(player,partial))));
    }
}
