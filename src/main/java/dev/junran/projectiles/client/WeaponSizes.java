package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.junran.gunworkshop.GunHandling;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** Third-person artwork is sized in fractions of a standing player's height (32 skin pixels). */
public final class WeaponSizes extends SimpleJsonResourceReloadListener {
    record Range(float min, float typical, float max) {}
    private static final Gson JSON=new Gson();
    private static final Map<ResourceLocation, Range> ranges=new HashMap<>();
    private static final Map<GeoGunModel,Float> spans=new HashMap<>();
    private static final Map<GeoGunModel,GripSurface.Hull> hulls=new HashMap<>();
    static GripSurface.Hull hull(GeoGunModel model){return hulls.computeIfAbsent(model,GripSurface::launcherHull);}
    WeaponSizes(){super(JSON,"workshop_sizes");}

    @Override protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager manager,ProfilerFiller profiler) {
        ranges.clear();spans.clear();hulls.clear();pistolSpans.clear();
        files.forEach((id,json)->{
            var r=JSON.fromJson(json,Range.class);
            if(r!=null && r.min>0 && r.min<=r.typical && r.typical<=r.max && Float.isFinite(r.max))ranges.put(id,r);
        });
    }

    static float heldSpan(ItemStack stack,GeoGunModel model) {
        var profile=ModelGrip.profile(stack);
        if(profile==null || !"pistol".equals(profile.poseTemplate()))return wholeSpan(model);
        String body=profile.sizeBone()!=null?profile.sizeBone():profile.main();
        return pistolSpans.computeIfAbsent(new Frame(model,body),k->GripSurface.pistolLength(k.model,k.bone));
    }
    private record Frame(GeoGunModel model,String bone) {}
    private static final Map<Frame,Float> pistolSpans=new HashMap<>();
    static void forget(GeoGunModel model){spans.remove(model);hulls.remove(model);pistolSpans.keySet().removeIf(k->k.model==model);}

    /** 没有尺寸档、作者长度又留空时按步枪典型值兜底。
     *  否则 authoredScale 为 0 会把整把枪缩成一个点，配置错一处就等于看不见。 */
    private static final float FALLBACK_LENGTH=0.6875f;
    private static float usable(float authoredScale) {
        return Float.isFinite(authoredScale) && authoredScale>0 ? authoredScale : 0;
    }
    static float scale(ItemStack stack, float span, float authoredScale) {
        if(!(span>0) || !Float.isFinite(span))return usable(authoredScale);
        var profile=ModelGrip.profile(stack);
        var family=GunHandling.classify(stack);
        String type=profile!=null && profile.sizeClass()!=null ? profile.sizeClass() : family.name().toLowerCase(java.util.Locale.ROOT);
        ResourceLocation id=type.contains(":")?ResourceLocation.parse(type):ResourceLocation.fromNamespaceAndPath("junran_gun_workshop",type);
        var r=ranges.get(id);
        if(r==null){float authored=usable(authoredScale);return authored>0?authored:FALLBACK_LENGTH*2/span;}
        float length=profile!=null && profile.length()>0?profile.length()/32:r.typical;
        // The pistol template accepts authored sizes within its band to preserve individual silhouettes.
        if(family==GunHandling.SIDEARM && (profile==null || profile.length()==0))length=span*authoredScale/2;
        return Math.clamp(length,r.min,r.max)*2/span;
    }

    public static float wholeSpan(GeoGunModel model) {
        return spans.computeIfAbsent(model,GripSurface::weaponSpan);
    }

    public static float nativeFactor(ItemStack stack, GeoGunModel model,float previous) {
        return previous>0 ? scale(stack,wholeSpan(model),previous)/previous : 1;
    }
}

