package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.overlay.CrossHairOverlay;
import dev.junran.gunworkshop.WorkshopOptions;
import dev.junran.gunworkshop.client.ReticleArt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=CrossHairOverlay.class,remap=false)
abstract class StudioReticleMixin {
  @Inject(method="renderKillIndicatorDynamic",at=@At("HEAD"),cancellable=true)
  private void workshop$hitMarkers(CallbackInfo ci){
    if(!WorkshopOptions.HIT_MARKERS.get())ci.cancel();
  }

  @Inject(method="renderGunDefaultCrosshair",at=@At("HEAD"),cancellable=true)
  private void workshop$art(GuiGraphics g,ItemStack s,Player p,int w,int h,float dx,float dy,float x,float y,float scale,double spread,CallbackInfo ci){
    if(ReticleArt.held(g,s,w,h,dx,dy,spread)||dev.junran.gunworkshop.client.PointingReticle.held(g,s,w,h))ci.cancel();
  }
}
