package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.client.SinglePistolView;
import dev.junran.projectiles.client.ProneTurn;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.ItemInHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import dev.junran.gunworkshop.client.PointingReticle;

@Mixin(ItemInHandRenderer.class)
abstract class WorkshopHandTurnMixin {
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="renderHandsWithItems")
    private void workshop$lowerHands(float partial,com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,
            net.minecraft.client.player.LocalPlayer player,int light,com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original){
        float amount=dev.junran.projectiles.client.ParkourBridge.progress(player,partial);
        if(amount>=1)return;
        boolean prone=dev.junran.projectiles.client.ProneTurn.aimWeight(player,partial)>0;
        boolean steering=PointingReticle.steersHands();
        if(amount>0||prone||steering)pose.pushPose();
        if(steering)PointingReticle.pose(pose);
        if(prone)dev.junran.projectiles.client.ProneTurn.hands(player,partial,pose);
        if(amount>0){
            float fold=dev.junran.projectiles.client.ParkourBridge.rollWeight(player,partial);
            int side=(player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT)^player.getMainHandItem().isEmpty()?1:-1;
            pose.translate(-.15f*side*fold,-1.2f*amount,.16f*fold);
            if(fold>0)pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(side*24f*fold));
        }
        try{original.call(partial,pose,buffers,player,light);}
        finally{if(amount>0||prone||steering)pose.popPose();}
    }
    @org.spongepowered.asm.mixin.injection.Inject(method="renderHandsWithItems",at=@At("HEAD"),cancellable=true)
    private void workshop$pairedHands(float partial,com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,
            net.minecraft.client.player.LocalPlayer p,int light,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(dev.junran.projectiles.client.ParkourBridge.climbHand(p)==net.minecraft.world.InteractionHand.OFF_HAND){
            dev.junran.gunworkshop.client.ShieldFirstPerson.gun(p,net.minecraft.world.InteractionHand.MAIN_HAND,pose,buffers,light,partial,new org.joml.Vector3f());
            buffers.endBatch();ci.cancel();return;
        }
        var slide=dev.junran.projectiles.client.ParkourBridge.slideHand(p);
        if(slide!=null){
            if(dev.junran.gunworkshop.client.DualPistolView.draw(p,partial,pose,buffers,light)){ci.cancel();return;}
            if(dev.junran.projectiles.client.ParkourBridge.slideRig(p)){
                var other=slide==net.minecraft.world.InteractionHand.MAIN_HAND?net.minecraft.world.InteractionHand.OFF_HAND:net.minecraft.world.InteractionHand.MAIN_HAND;
                dev.junran.gunworkshop.client.ShieldFirstPerson.gun(p,other,pose,buffers,light,partial,new org.joml.Vector3f());
                buffers.endBatch();ci.cancel();
            }
            return;
        }
        if(dev.junran.gunworkshop.GunHandling.soloOffhand(p)){
            dev.junran.gunworkshop.client.ShieldFirstPerson.gun(p,net.minecraft.world.InteractionHand.MAIN_HAND,pose,buffers,light,partial,new org.joml.Vector3f());
            buffers.endBatch();ci.cancel();return;
        }
        if(dev.junran.gunworkshop.client.MagazineHands.drawFirst(p,partial,pose,buffers,light)||dev.junran.gunworkshop.client.DualPistolView.draw(p,partial,pose,buffers,light))ci.cancel();
    }
    // Vanilla compares the view to interpolated xBob/yBob. Feed it the same
    // view as the camera so the tick boundary does not kick the hands twice.
    @ModifyExpressionValue(method="renderHandsWithItems",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getViewXRot(F)F"))
    private float workshop$groundPitch(float angle,float pt){
        return ProneTurn.view(net.minecraft.client.Minecraft.getInstance().player,angle,pt,true);
    }
    @ModifyExpressionValue(method="renderHandsWithItems",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getViewYRot(F)F"))
    private float workshop$groundYaw(float angle,float pt){
        return ProneTurn.view(net.minecraft.client.Minecraft.getInstance().player,angle,pt,false);
    }
    // Vanilla applies pitch, then yaw. Directional mode has already added both above.
    @ModifyArg(method="renderHandsWithItems", index=0,
            at=@At(value="INVOKE", target="Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;",ordinal=0))
    private float workshop$steadyPitch(float degrees){return PointingReticle.steersHands()?0f:degrees;}
    @ModifyArg(method="renderHandsWithItems", index=0,
            at=@At(value="INVOKE", target="Lcom/mojang/math/Axis;rotationDegrees(F)Lorg/joml/Quaternionf;",ordinal=1))
    private float workshop$steadyYaw(float degrees){return PointingReticle.steersHands()||SinglePistolView.steadyTurn()?0f:degrees;}
}
