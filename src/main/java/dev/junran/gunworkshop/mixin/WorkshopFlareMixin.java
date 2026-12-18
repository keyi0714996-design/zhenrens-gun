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
    @Inject(method="drawFlash",at=@At("HEAD"),cancellable=true,require=1)
    private void workshop$sourceFlash(net.minecraft.client.renderer.MultiBufferSource buffers,Matrix4f muzzle,Matrix4f camera,
            com.atsuishio.superbwarfare.resource.gun.DefaultGunResource display,float scale,@Coerce Object shot,float progress,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        if(dev.junran.gunworkshop.client.WeaponMuzzleArt.draw(buffers,muzzle,camera,display,scale,progress)||dev.junran.gunworkshop.client.PortedFlashView.draw(buffers,muzzle,camera,display,scale,shot,progress))ci.cancel();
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
