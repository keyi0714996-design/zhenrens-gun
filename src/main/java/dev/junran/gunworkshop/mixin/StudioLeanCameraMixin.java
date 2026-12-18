package dev.junran.gunworkshop.mixin;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.junran.projectiles.client.ProneTurn;
import dev.junran.gunworkshop.client.StudioLean;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(Camera.class)
abstract class StudioLeanCameraMixin {
  @Shadow protected abstract void setPosition(double x,double y,double z);
  // Apply before the third-person boom is positioned, not just to its final orientation.
  @ModifyExpressionValue(method="setup",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
  private float workshop$rollYaw(float angle,BlockGetter level,Entity viewer,boolean detached,boolean reverse,float pt){
      return (Object)this==net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera()
              ?ProneTurn.view(viewer,angle,pt,false):angle;
  }
  @ModifyExpressionValue(method="setup",at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
  private float workshop$rollPitch(float angle,BlockGetter level,Entity viewer,boolean detached,boolean reverse,float pt){
      return (Object)this==net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera()
              ?ProneTurn.view(viewer,angle,pt,true):angle;
  }
  @Inject(method="setup",at=@At("TAIL"))
  private void workshop$lean(BlockGetter level,Entity viewer,boolean detached,boolean reverse,float pt,CallbackInfo ci){if(detached)return;Camera cam=(Camera)(Object)this;Vec3 d=StudioLean.offset(cam,pt);if(d.lengthSqr()==0)return;var p=cam.getPosition().add(d);setPosition(p.x,p.y,p.z);}
}
