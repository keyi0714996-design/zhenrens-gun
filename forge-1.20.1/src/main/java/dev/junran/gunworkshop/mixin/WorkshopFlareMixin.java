package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleFlashRenderer;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=MuzzleFlashRenderer.class,remap=false)
abstract class WorkshopFlareMixin {
    // Forge 0.9 passes the perspective to renderShot, not drawFlash. Keep it local to this call.
    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method="renderShot",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer;drawFlash(Lnet/minecraft/client/renderer/MultiBufferSource;Lorg/joml/Matrix4f;Lcom/atsuishio/superbwarfare/resource/gun/DefaultGunResource;FLcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleFlashRenderer$Shot;FZ)V"))
    private void workshop$sourceFlash(MuzzleFlashRenderer renderer,net.minecraft.client.renderer.MultiBufferSource buffers,Matrix4f muzzle,
            com.atsuishio.superbwarfare.resource.gun.DefaultGunResource display,float scale,@Coerce Object shot,float progress,boolean firstFrame,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly=true) boolean firstPerson){
        Matrix4f camera=firstPerson?null:new Matrix4f().rotation(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        if(dev.junran.gunworkshop.client.WeaponMuzzleArt.draw(buffers,muzzle,camera,display,scale,progress)||dev.junran.gunworkshop.client.PortedFlashView.draw(buffers,muzzle,camera,display,scale,shot,progress))return;
        original.call(renderer,buffers,muzzle,display,scale,shot,progress,firstFrame);
    }
    @Unique private static final String[] workshop$ports=java.util.stream.IntStream.rangeClosed(1,24)
        .mapToObj(i->"flare_port_"+(i<10?"0":"")+i).toArray(String[]::new);

    @Inject(method="resolveFlareTransform",at=@At("HEAD"),cancellable=true)
    private void workshop$array(GeoGunModel model,ItemStack stack,Matrix4f attachment,Matrix4f secondary,boolean alt,
                                CallbackInfoReturnable<Matrix4f> result){
        if(alt || attachment!=null || model.getBone("flare_port_01")==null)return;
        var gun=GunData.from(stack);
        int fired=gun.get(GunProp.MAGAZINE)-gun.ammo.get();
        var port=model.getGlobalTransform(workshop$ports[Math.floorMod(Math.max(1,fired)-1,workshop$ports.length)]);
        if(port!=null)result.setReturnValue(new Matrix4f(port));
    }
}
