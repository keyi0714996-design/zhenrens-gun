package dev.junran.gunworkshop.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.atsuishio.superbwarfare.client.renderer.gun.GunRenderContext;
import com.atsuishio.superbwarfare.event.DeployedWeaponHandler;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import dev.junran.projectiles.client.GripContact;
import dev.junran.gunworkshop.BallisticShields;
import dev.junran.projectiles.client.ParkourBridge;
import dev.junran.projectiles.client.CommonGunPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ItemInHandLayer.class,remap=false)
abstract class WorkshopItemLayerMixin {
    private static boolean workshop$backShield(LivingEntity actor){
        return BallisticShields.mainOnBack(actor) ||
                (ParkourBridge.backCarry(actor) && BallisticShields.hasHarness(actor));
    }
    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V")
    private void workshop$lowerLayer(PoseStack pose,MultiBufferSource buffers,int light,LivingEntity actor,float a,float b,float partial,float age,float yaw,float pitch,Operation<Void> original){
        if(workshop$backShield(actor)&&((ItemInHandLayer<?,?>)(Object)this).getParentModel() instanceof net.minecraft.client.model.HumanoidModel<?> body){
            var shield=dev.junran.gunworkshop.BallisticShields.isShield(actor.getOffhandItem())?actor.getOffhandItem():actor.getMainHandItem();
            if(dev.junran.gunworkshop.BallisticShields.isShield(shield))
                dev.junran.gunworkshop.client.BallisticShieldView.back(actor,body,shield,false,pose,buffers,light);
        }
        if(!ParkourBridge.backCarry(actor)&&((ItemInHandLayer<?,?>)(Object)this).getParentModel() instanceof net.minecraft.client.model.ArmedModel arms)
            dev.junran.gunworkshop.client.ThrowView.world(actor,arms,pose,buffers,light,partial);
        float amount=ParkourBridge.worldProgress(actor,partial);
        if(amount>=1)return;
        if(amount<=0){original.call(pose,buffers,light,actor,a,b,partial,age,yaw,pitch);return;}
        var previous=ParkourBridge.layer(actor);
        pose.pushPose();
        try{
            ParkourBridge.lowerWorld(pose,amount);
            original.call(pose,buffers,light,actor,a,b,partial,age,yaw,pitch);
        }finally{pose.popPose();ParkourBridge.layer(previous);}
    }
    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",at=@At("HEAD"),cancellable=true)
    private void workshop$pack(PoseStack pose,MultiBufferSource buffers,int light,LivingEntity actor,float a,float b,float partial,float age,float yaw,float pitch,CallbackInfo ci){
        if(ParkourBridge.slideHand(actor)!=null||!dev.junran.gunworkshop.client.MagazineHands.active(actor))return;
        var layer=(ItemInHandLayer<?,?>)(Object)this;if(!(layer.getParentModel() instanceof net.minecraft.client.model.ArmedModel model))return;
        var items=net.minecraft.client.Minecraft.getInstance().getItemRenderer();for(var side:HumanoidArm.values()){boolean left=side==HumanoidArm.LEFT;pose.pushPose();try{model.translateToHand(side,pose);pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));pose.translate((left?-1:1)/16.0,.125,-.625);if(dev.junran.gunworkshop.client.MagazineHands.loosePreview(actor,side))pose.scale(.40f,.40f,.40f);items.renderStatic(actor,dev.junran.gunworkshop.client.MagazineHands.preview(actor,side),left?ItemDisplayContext.THIRD_PERSON_LEFT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,left,pose,buffers,actor.level(),light,OverlayTexture.NO_OVERLAY,actor.getId());}finally{pose.popPose();}}ci.cancel();
    }
    // Submit the offhand gun with its actual physical side. A left-handed main gun also
    // needs this route because SBW suppresses its vanilla pass; right main stays native.
    @WrapOperation(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
        at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/layers/ItemInHandLayer;renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void workshop$gunHand(ItemInHandLayer<?,?> layer,LivingEntity actor,ItemStack item,ItemDisplayContext view,HumanoidArm side,
            PoseStack stack,MultiBufferSource buffers,int light,Operation<Void> original) {
        if(BallisticShields.isShield(item)&&workshop$backShield(actor))return;
        if(dev.junran.gunworkshop.client.ThrowView.owns(actor,side))return;
        if(dev.junran.projectiles.client.DraftMannequin.draw(actor,side,item,stack,buffers,light))return;
        // SBW cancels the vanilla left-arm pass when the main stack is a gun.
        // While hanging, ParCool owns the model, so use its actual hand transform.
        if(side==HumanoidArm.LEFT&&actor.getMainArm()==side&&item==actor.getMainHandItem()
                &&ParkourBridge.climbHand(actor)==net.minecraft.world.InteractionHand.MAIN_HAND
                &&layer.getParentModel() instanceof net.minecraft.client.model.ArmedModel model
                &&actor instanceof Player player&&!player.isPassenger()&&!DeployedWeaponHandler.isDeployed(player)){
            stack.pushPose();
            GunRenderContext.push(actor,side);
            try{
                model.translateToHand(side,stack);
                stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
                stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
                stack.translate(-1/16.0,.125,-.625);
                net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(actor,item,view,true,stack,buffers,
                        actor.level(),light,OverlayTexture.NO_OVERLAY,actor.getId());
            }finally{GunRenderContext.pop();stack.popPose();}
            return;
        }
        var slide=ParkourBridge.slideHand(actor);
        var mixed=slide==null?dev.junran.gunworkshop.GunHandling.exclusiveHand(actor):null;
        if(mixed!=null && side!=dev.junran.projectiles.client.ShieldCarry.arm(actor,mixed))return;
        boolean strip=slide==null&&dev.junran.projectiles.client.CylinderReloadPose.worldStrip(actor,side,stack,buffers,light);
        if(slide==null&&dev.junran.gunworkshop.client.BallisticShieldView.drawWorld(actor,side,stack,buffers,light) || strip)return;
        if(slide==null && actor instanceof Player holder && dev.junran.gunworkshop.PairReload.parked(holder,item))return;
        var gun=CommonGunPose.gunFrame(actor,side,item);
        if(gun==null || (side!=HumanoidArm.LEFT && gun.gunHand()!=net.minecraft.world.InteractionHand.OFF_HAND) || !(actor instanceof Player player)
                || actor.getVehicle() instanceof dev.junran.projectiles.CableRider || DeployedWeaponHandler.isDeployed(player)
                || actor.getVehicle() instanceof VehicleEntity vehicle && vehicle.banHand(actor)) {
            original.call(layer,actor,item,view,side,stack,buffers,light);
            return;
        }
        CommonGunPose.begin(actor,side,item,stack);
        stack.pushPose();
        GunRenderContext.push(actor,side);
        try {
            IClientItemExtensions.of(item).getCustomRenderer().renderByItem(item,view,stack,buffers,light,OverlayTexture.NO_OVERLAY);
        } finally {
            GunRenderContext.pop();stack.popPose();CommonGunPose.end();
        }
    }

    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void workshop$begin(LivingEntity actor,ItemStack item,ItemDisplayContext view,HumanoidArm side,
                               PoseStack stack,MultiBufferSource buffers,int light,CallbackInfo ci) {
        CommonGunPose.begin(actor,side,item,stack);
        if(actor.getVehicle() instanceof dev.junran.projectiles.CableRider){GripContact.end();ci.cancel();return;}
        if(side==actor.getMainArm())GripContact.begin(actor,item,stack);else GripContact.end();
    }
    @Inject(method="renderArmWithItem",at=@At("RETURN"))
    private void workshop$end(LivingEntity actor,ItemStack item,ItemDisplayContext view,HumanoidArm side,
                             PoseStack stack,MultiBufferSource buffers,int light,CallbackInfo ci) { CommonGunPose.end(); GripContact.end(); }
}
