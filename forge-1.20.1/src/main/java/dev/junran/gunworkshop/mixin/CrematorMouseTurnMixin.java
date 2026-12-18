package dev.junran.gunworkshop.mixin;

import dev.junran.gunworkshop.client.CrematorFeedback;
import dev.junran.gunworkshop.client.PointingReticle;
import dev.junran.gunworkshop.WorkshopProne;
import dev.junran.projectiles.client.ProneTurn;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
abstract class CrematorMouseTurnMixin {
    // Apply after sensitivity/ADS/invert-Y, before the same rotation is used by the camera and game.
    @WrapOperation(method="turnPlayer",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void workshop$jetTurn(LocalPlayer p,double x,double y,Operation<Void> original,
                                  @Local(ordinal=1) double elapsed){
        double k=CrematorFeedback.turnScale(x,y,elapsed);
        double horizontal=x*k,vertical=y*k;
        if(k==1&&(x!=0||y!=0)){
            var camera=PointingReticle.mouseTurn(x,y,elapsed);
            horizontal=camera.x();vertical=camera.y();
        }
        horizontal=dev.junran.projectiles.client.ParkourBridge.turn(p,horizontal);
        horizontal=ProneTurn.limitTurn(p,horizontal,false);
        vertical=ProneTurn.limitTurn(p,vertical,true);
        float pitch=p.getXRot()+(float)vertical*.15f;
        original.call(p,horizontal,vertical);
        // SBW's dry-swimming handler clamps the current pitch after applying
        // both deltas (including a zero delta). It already updates xRotO.
        // Only replace that exact clamp while our own view cone is active.
        if((p.getXRot()==-45f&&pitch< -45f||p.getXRot()==30f&&pitch>30f)
                &&WorkshopProne.owned(p)&&!p.isSwimming()&&!p.isPassenger()
                &&WorkshopProne.diveWeight(p,1)==0
                &&!com.atsuishio.superbwarfare.event.DeployedWeaponHandler.isDeployed(p))
            p.setXRot(net.minecraft.util.Mth.clamp(pitch,-90f,90f));
    }
}
