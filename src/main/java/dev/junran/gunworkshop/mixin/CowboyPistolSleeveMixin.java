package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.client.SinglePistolView;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=GeoGunModel.Companion.class,remap=false)
abstract class CowboyPistolSleeveMixin {
    @WrapMethod(method="renderFirstPersonArm")
    private void workshop$usePhysicalSkin(LocalPlayer p,MultiBufferSource buffers,HumanoidArm authored,PoseStack pose,int light,Operation<Void> render){
        // SBW authors the support socket on the left, before the dominant-hand reflection.
        var climbing=dev.junran.projectiles.client.ParkourBridge.climbHand(p);
        if(authored==HumanoidArm.LEFT&&(climbing!=null
                ||SinglePistolView.hideRunningFreeHand(p)))return;
        boolean reflectedOffhand=climbing==net.minecraft.world.InteractionHand.OFF_HAND&&p.getMainArm()==HumanoidArm.RIGHT;
        if(!SinglePistolView.mirrored()&&!reflectedOffhand){render.call(p,buffers,authored,pose,light);return;}
        // Geometry and skin UVs now come from the player's actual arm; undo local reflection
        // because the opposite vanilla arm already has the complementary shoulder pivot.
        pose.pushPose();
        try{pose.scale(-1,1,1);render.call(p,buffers,authored.getOpposite(),pose,light);}
        finally{pose.popPose();}
    }
}
