package dev.junran.gunworkshop.mixin;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.client.model.attachment.BedrockAttachmentModel;
import com.atsuishio.superbwarfare.resource.model.*;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.*;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
import com.github.mcmodderanchor.simplebedrockmodel.v1.molang.MochaEngine;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModel;
import dev.junran.gunworkshop.bridge.PackBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import java.util.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** External assets are baked against the actual gun skeleton on first use, not on every startup. */
@Mixin(value=BedrockModelReloadListener.class,remap=false)
abstract class BridgeModelMixin {
    @Unique private final Map<ResourceLocation,Object> workshop$cache=Collections.synchronizedMap(new LinkedHashMap<>(32,.75f,true){protected boolean removeEldestEntry(Map.Entry<ResourceLocation,Object> entry){return size()>48;}});
    @Unique private static final Object workshop$missing=new Object();
    @Inject(method="prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;",at=@At("HEAD")) private void workshop$reload(ResourceManager rm, ProfilerFiller profiler,CallbackInfoReturnable<?> ci){workshop$cache.clear();}
    @Inject(method="getModel",at=@At("HEAD"),cancellable=true) private void workshop$model(ResourceLocation id,CallbackInfoReturnable<Object> ci){
        if(id==null||!id.getNamespace().equals(PackBridge.NS)||!id.getPath().startsWith("workshop_models/ported/"))return;
        var self=(BedrockModelReloadListener<?>)(Object)this;if(!(self instanceof GunModelReloadListener||self instanceof AttachmentModelReloadListener))return;
        Object value=workshop$cache.get(id);if(value==null){try(var r=Minecraft.getInstance().getResourceManager().openAsReader(id)){var tree=TreeBedrockModel.bake(self.getGson().fromJson((java.io.Reader)r,BedrockModelPOJO.class));value=self instanceof GunModelReloadListener?new GeoGunModel(tree):new BedrockAttachmentModel(tree);}catch(Exception failure){com.mojang.logging.LogUtils.getLogger().warn("SBW bridge geometry {}: {}",id,failure.toString());value=workshop$missing;}workshop$cache.put(id,value);}ci.setReturnValue(value==workshop$missing?null:value);
    }
    @Inject(method="getAnimation",at=@At("HEAD"),cancellable=true) private void workshop$motion(ResourceLocation id,CallbackInfoReturnable<List<BedrockAnimation>> ci){
        if(id==null||!id.getNamespace().equals(PackBridge.NS)||!id.getPath().startsWith("workshop_clips/ported/"))return;
        Object value=workshop$cache.get(id);
        if(value==null){
            var loader=GunModelReloadListener.INSTANCE;
            String path=PackBridge.animationModel(id.getPath());
            try(var r=Minecraft.getInstance().getResourceManager().openAsReader(id)){
                GeoGunModel model=path==null?null:loader.getModel(ResourceLocation.parse(path));
                if(model==null)throw new IllegalArgumentException("missing skeleton");
                var file=loader.getGson().fromJson((java.io.Reader)r,BedrockAnimationFile.class);
                var clips=new ArrayList<BedrockAnimation>();
                var expressions=MochaEngine.createStandard();
                for(var entry:file.getAnimations().entrySet()){
                    try{
                        clips.add(BedrockAnimation.createAnimation(entry.getKey(),entry.getValue(),model.getBaseModel(),expressions));
                    }catch(RuntimeException badClip){
                        com.mojang.logging.LogUtils.getLogger().warn("SBW bridge animation {} clip {}: {}",id,entry.getKey(),badClip.toString());
                    }
                }
                value=clips;
            }catch(Exception failure){
                com.mojang.logging.LogUtils.getLogger().warn("SBW bridge animation {}: {}",id,failure.toString());value=List.of();
            }
            workshop$cache.put(id,value);
        }
        ci.setReturnValue((List<BedrockAnimation>)value);
    }
}
