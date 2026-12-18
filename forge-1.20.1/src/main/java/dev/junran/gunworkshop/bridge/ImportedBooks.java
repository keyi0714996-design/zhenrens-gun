package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import java.util.HashMap;
import java.util.Map;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Only a release whose book data has been checked opts in. No display-name matching. */
public final class ImportedBooks {
    private static final Map<ResourceLocation,JsonObject> effects=new HashMap<>();
    public static final String STATE="JunranBook";

    private static boolean enabled(PackCompiler.Entry e){
        var release=PackExperience.release(e.pack());
        return release!=null && release.has("importBooks") && release.get("importBooks").getAsBoolean();
    }
    static void base(PackCompiler.Entry e,JsonObject data,JsonObject def,JsonObject meta){
        if(!enabled(e))return;
        var options=array(object(def.get("AvailableAttachments")),"Muzzle");
        boolean hasBook=false;
        for(var option:options)if(option.getAsString().matches("sbw_tacz:a/[^/]+/(skill_)?book_.+")){
            hasBook=true;
            break;
        }
        if(!hasBook)return;
        // SBW resolves effective weight with a floor of 1. Omitting the base made all reductions inert.
        if(data.has("weight") && data.get("weight").isJsonPrimitive() && data.getAsJsonPrimitive("weight").isNumber())
            def.add("Weight",data.get("weight"));
        var source=object(data.get("bullet"));
        var explosion=object(source.get("explosion"));
        meta.add("bookBase",obj("pierce",(int)num(source,"pierce",1),
                "igniteTicks",(int)num(source,"ignite_entity_time",2),
                "explode",explosion.has("explode") && explosion.get("explode").getAsBoolean()));
    }
    static void attachment(PackCompiler.Entry e,JsonObject data,JsonObject def,JsonObject meta,JsonArray mods){
        if(!enabled(e)||!e.id().matches("[^:]+:(skill_)?book_.+")||!"Muzzle".equals(str(def,"Slot","")))return;
        for(var field:Map.of("rpm","RPM","knockback","Knockback").entrySet()){
            var value=object(data.get(field.getKey()));
            if(value.has("addend"))mods.add(obj("Prop",field.getValue(),"Op","Add","Value",value.get("addend")));
        }
        var effect=new JsonObject();
        if(data.has("ignite"))effect.add("ignite",data.get("ignite"));
        if(data.has("pierce"))effect.add("extra",object(data.get("pierce")).get("addend"));
        var explosion=object(data.get("explosion"));
        if(explosion.has("explode")&&explosion.get("explode").getAsBoolean()){
            for(var field:Map.of("radius","ExplosionRadius","damage","ExplosionDamage").entrySet()){
                var value=object(explosion.get(field.getKey()));
                if(value.has("multiplier"))mods.add(obj("Prop",field.getValue(),"Op","Mul","Value",value.get("multiplier")));
            }
            def.add("Override",obj("ExplosionDestroy",explosion.get("destroy_block")));
            effect.addProperty("explode",true);
        }
        if(!(effect.size()==0))meta.add("bookEffect",effect);
    }
    static void register(String key,JsonObject meta){
        if(meta.has("bookEffect"))effects.put(new ResourceLocation(key),meta.getAsJsonObject("bookEffect"));
    }

    // Freeze the selected book on the game entity: subsequent inventory changes must not affect it.
    public static void apply(GunData gun,ProjectileEntity entity){
        if(effects.isEmpty()||entity.level().isClientSide)return;
        var meta=PackBridge.weapon(gun.stack);
        if(meta==null||!meta.has("bookBase"))return;
        var effect=effects.get(gun.attachment.id(AttachmentType.MUZZLE));
        if(effect==null)return;
        var base=meta.getAsJsonObject("bookBase");
        var tag=new net.minecraft.nbt.CompoundTag();
        if(effect.has("ignite")){
            var ignite=effect.getAsJsonObject("ignite");
            if(ignite.get("entity").getAsBoolean())tag.putInt("FireTicks",base.get("igniteTicks").getAsInt());
            if(ignite.get("block").getAsBoolean())tag.putBoolean("FireBlock",true);
        }
        if(effect.has("extra")){
            // TaCZ applies addend before the minimum of one; explosive entities always stop at one.
            int count=base.get("pierce").getAsInt()+effect.get("extra").getAsInt();
            tag.putInt("Remaining",base.get("explode").getAsBoolean()?1:Math.max(1,count));
        }
        if(effect.has("explode"))tag.putBoolean("Blast",true);
        if(!tag.isEmpty())entity.getPersistentData().put(STATE,tag);
    }
}
