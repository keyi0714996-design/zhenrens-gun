package dev.junran.projectiles;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

public final class SpearProfiles extends SimpleJsonResourceReloadListener {
    private static volatile Map<ResourceLocation, Profile> profiles = Map.of();

    public record GasEffect(net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> type,int ticks,int amplifier) {
        net.minecraft.world.effect.MobEffectInstance instance() {
            return new net.minecraft.world.effect.MobEffectInstance(type.value(),ticks,amplifier,false,false,true);
        }
    }
    public enum Payload { CLOUD, IMPACT, DELAYED, TETHER, PLAIN }
    public record Profile(Payload payload, int delayTicks, ResourceLocation reel, double cableLength, ResourceLocation family, ResourceLocation gun, int smokeColor, float speed, float gravity, float drag, float damage, float glassDamage, float headshot, float armorBypass, int airburstTicks, int passes,
                          int hardArmor, ResourceLocation stopsTag, int flightTicks,
                          int embedTicks, float radius, int smokeTicks, float gasDamage, boolean releaseOnExpiry,
                          Map<String, ResourceLocation> finishes,java.util.List<GasEffect> effects,int durability) {
        public Profile {
            if (payload == Payload.DELAYED && (delayTicks < 1 || delayTicks > flightTicks)
                    || payload == Payload.TETHER && (reel == null || !(cableLength >= 2 && cableLength <= 150)))
                throw new IllegalArgumentException("Invalid spear payload");
            finishes = Map.copyOf(finishes); effects=java.util.List.copyOf(effects);
            if (!(speed > 0 && speed <= 32 && gravity >= 0 && gravity <= 1 && drag > 0 && drag <= 1 &&
                    damage >= 0 && damage <= 2048 && glassDamage >= 0 && glassDamage <= 2048 && passes >= 0 && passes <= 32 &&
                    hardArmor >= 0 && hardArmor <= 100 && flightTicks >= 1 && flightTicks <= 1200 && airburstTicks >= 0 && airburstTicks <= flightTicks && headshot >= 0 && headshot <= 32 && armorBypass >= 0 && armorBypass <= 1 &&
                    embedTicks >= 1 && embedTicks <= (payload == Payload.TETHER ? 7200 : 1200) && (payload != Payload.CLOUD || (radius > 0 && radius <= 12 && smokeTicks >= 10 && smokeTicks <= 1200)) && gasDamage >= 0 && gasDamage <= 64))
                throw new IllegalArgumentException("Invalid spear profile values");
        }
    }

    public SpearProfiles() { super(new Gson(), "workshop_spears"); }
    public static Profile get(ResourceLocation ammo) { return ammo == null ? null : profiles.get(ammo); }
    static Profile forGun(ResourceLocation gun) {
        return profiles.values().stream().filter(p -> p.gun().equals(gun)).findFirst().orElse(null);
    }
    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, Profile> loaded = new HashMap<>();
        data.forEach((ammo, element) -> {
            JsonObject j = element.getAsJsonObject();
            Map<String, ResourceLocation> finishes = new HashMap<>();
            if (j.has("finishes")) {
                j.getAsJsonObject("finishes").entrySet().forEach(entry ->
                        finishes.put(entry.getKey(), new ResourceLocation(entry.getValue().getAsString())));
            }
            var effects=new java.util.ArrayList<GasEffect>();
            if(j.has("effects"))for(var entry:j.getAsJsonArray("effects")) {
                var e=entry.getAsJsonObject();
                var id=new ResourceLocation(GsonHelper.getAsString(e,"id"));
                var key=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.MOB_EFFECT,id);
                int ticks=GsonHelper.getAsInt(e,"ticks"),amp=GsonHelper.getAsInt(e,"amplifier",0);
                if(ticks<1 || ticks>1200 || amp<0 || amp>255)throw new IllegalArgumentException("Invalid effect in "+ammo);
                effects.add(new GasEffect(net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getHolderOrThrow(key),ticks,amp));
            }
            var payload=Payload.valueOf(GsonHelper.getAsString(j,"payload","cloud").toUpperCase(java.util.Locale.ROOT));
            int durability=payload==Payload.PLAIN?net.minecraft.util.Mth.clamp(GsonHelper.getAsInt(j,"durability",8),0,64):0;
            loaded.put(ammo, new Profile(payload,
                    GsonHelper.getAsInt(j,"delay_ticks",0), j.has("reel") ? new ResourceLocation(j.get("reel").getAsString()) : null,
                    GsonHelper.getAsDouble(j,"cable_length",0), new ResourceLocation(GsonHelper.getAsString(j,"family")),
                    new ResourceLocation(GsonHelper.getAsString(j,"gun")),
                    Integer.parseInt(GsonHelper.getAsString(j,"color"),16),
                    GsonHelper.getAsFloat(j,"speed"), GsonHelper.getAsFloat(j,"gravity"),
                    GsonHelper.getAsFloat(j,"drag"), GsonHelper.getAsFloat(j,"damage"),
                    GsonHelper.getAsFloat(j,"glass_damage",0), GsonHelper.getAsFloat(j,"headshot",1), GsonHelper.getAsFloat(j,"armor_bypass",0),
                    GsonHelper.getAsInt(j,"airburst_ticks",0), GsonHelper.getAsInt(j,"passes"),
                    GsonHelper.getAsInt(j,"hard_armor"), new ResourceLocation(GsonHelper.getAsString(j,"stops_tag")),
                    GsonHelper.getAsInt(j,"flight_ticks"), GsonHelper.getAsInt(j,"embed_ticks"),
                    GsonHelper.getAsFloat(j,"smoke_radius",0), GsonHelper.getAsInt(j,"smoke_ticks",0),
                    GsonHelper.getAsFloat(j,"gas_damage_per_second", 2 * GsonHelper.getAsFloat(j,"gas_damage",0)), GsonHelper.getAsBoolean(j,"release_on_expiry",false), finishes,effects,durability));
        });
        profiles = Map.copyOf(loaded);
        LogUtils.getLogger().info("Loaded {} workshop spear profiles", profiles.size());
    }
}
