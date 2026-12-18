package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GunModelReloadListener.class,remap=false)
abstract class WorkshopRevolverClipsMixin {
    // Let SBW bake the added takes against the exact same bone indices as the gun.
    @Inject(method="apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",at=@At("HEAD"))
    private void workshop$addRoundClips(Map<?,?> models,ResourceManager resources,ProfilerFiller profiler,CallbackInfo ci){
        var files=GunModelReloadListener.INSTANCE.getAnimFiles();
        var gun=files.get(ResourceLocation.parse("superbwarfare:animations/bedrock/gun/trachelium.animation.json"));
        var extra=files.get(ResourceLocation.parse("junran_gun_workshop:animations/bedrock/gun/trachelium_rounds.animation.json"));
        if(gun!=null && extra!=null && gun.getAnimations().containsKey("animation.trachelium.reload"))
            extra.getAnimations().forEach(gun.getAnimations()::putIfAbsent);
    }
}
