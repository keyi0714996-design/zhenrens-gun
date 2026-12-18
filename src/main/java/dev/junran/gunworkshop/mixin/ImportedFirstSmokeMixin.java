package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.renderer.gun.*;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import dev.junran.gunworkshop.client.SourceSmokeLayers;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=GeoGunRenderer.class,remap=false)
abstract class ImportedFirstSmokeMixin {
    @Redirect(method="renderModel$lambda$6",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleParticles;layers(Lcom/atsuishio/superbwarfare/resource/gun/DefaultGunResource;ZZDLkotlin/jvm/functions/Function1;)V"))
    private static void workshop$first(MuzzleParticles n,DefaultGunResource r,boolean smoke,boolean sparks,double d,Function1<? super ResourceLocation,Unit> emit){
        SourceSmokeLayers.layers(true,n,r,smoke,sparks,d,emit);
    }
}
