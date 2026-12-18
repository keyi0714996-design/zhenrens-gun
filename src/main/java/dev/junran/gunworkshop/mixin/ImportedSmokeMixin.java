package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleParticles;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.runtime.ParticleEmitterInstance;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.render.CameraStateCache;
import dev.junran.gunworkshop.client.SourceSmokeLayers;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=MuzzleParticles.class,remap=false)
abstract class ImportedSmokeMixin {
    @Redirect(method="spawnWorld",at=@At(value="INVOKE",target="Lcom/atsuishio/superbwarfare/client/renderer/gun/MuzzleParticles;layers(Lcom/atsuishio/superbwarfare/resource/gun/DefaultGunResource;ZZDLkotlin/jvm/functions/Function1;)V"))
    private void workshop$world(MuzzleParticles n,DefaultGunResource r,boolean smoke,boolean sparks,double d,Function1<? super ResourceLocation,Unit> emit){
        SourceSmokeLayers.layers(false,n,r,smoke,sparks,d,emit);
    }
    @Inject(method="configure",at=@At("HEAD"),cancellable=true)
    private void workshop$variables(ParticleEmitterInstance emitter,DefaultGunResource resource,ResourceLocation effect,CallbackInfo ci){
        var recipe=SourceSmokeLayers.recipe(resource);
        if(recipe==null||(!effect.equals(recipe.first())&&!effect.equals(recipe.third())))return;
        recipe.variables().forEach(emitter::setVariable);ci.cancel();
    }
    @Inject(method="bindSmokeDelivery",at=@At("HEAD"),cancellable=true)
    private void workshop$viewSize(ParticleEmitterInstance emitter,ResourceLocation effect,boolean first,CallbackInfo ci){
        if(dev.junran.gunworkshop.client.WeaponMuzzleArt.authoredSmoke(effect)){
            // The native delivery code only recognizes its two own layer IDs. The emitter still owns the authored definition and atlas.
            if(first){float ratio=CameraStateCache.getFirstPersonToWorldDepthScale();emitter.setWorldParticleScale(ratio>.0001f?1/ratio:1);}
            MuzzleParticles.INSTANCE.bindSmokeDelivery(emitter,MuzzleParticles.INSTANCE.getSmoke(),first);ci.cancel();return;
        }
        if(first&&effect.getNamespace().equals("sbw_tacz")&&effect.getPath().startsWith("ported_smoke/")){
            float ratio=CameraStateCache.getFirstPersonToWorldDepthScale();emitter.setWorldParticleScale(ratio>.0001f?1/ratio:1);
        }
    }
}
