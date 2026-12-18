package dev.junran.projectiles;

import com.google.gson.*;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;

/** Optional data pack overrides are keyed by the consumed arrow item, never by display name. */
final class ArrowTuning extends SimpleJsonResourceReloadListener {
    private static volatile Map<ResourceLocation,JsonObject> values=Map.of();
    private static final Gson GSON=new Gson();
    ArrowTuning(){super(GSON,"workshop_arrows");}
    @Override protected void apply(Map<ResourceLocation,JsonElement> docs,ResourceManager mgr,ProfilerFiller profiler){
        var loaded=new HashMap<ResourceLocation,JsonObject>();
        docs.forEach((id,e)->{
            if(e.isJsonObject())loaded.put(id,e.getAsJsonObject());
            else com.mojang.logging.LogUtils.getLogger().warn("Invalid arrow tuning {}",id);
        });
        values=Map.copyOf(loaded);
    }
    static BowAmmoTypes.Profile resolve(ResourceLocation id,BowAmmoTypes.Profile base){
        var d=values.get(id);
        if(d==null)return base;
        return new BowAmmoTypes.Profile(base.style(),finite(d,"speed_scale",base.speedScale(),.03,2),
                finite(d,"gravity",base.gravity(),0,2),finite(d,"drag",base.drag(),.1,1),
                (int)finite(d,"durability",base.durability(),0,64),base.recover());
    }
    static double finite(JsonObject d,String field,double fallback,double low,double high){
        var v=d.get(field);
        if(v==null||!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber())return fallback;
        double n=v.getAsDouble();return Double.isFinite(n)&&n>=low&&n<=high?n:fallback;
    }
}
