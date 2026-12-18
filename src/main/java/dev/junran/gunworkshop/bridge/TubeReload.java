package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.FireMode;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.item.ItemStack;
import static dev.junran.gunworkshop.bridge.ImportedReload.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Verified source stage machines, independent of weapon IDs. Unknown programs are left editable. */
public final class TubeReload {
    private static final String KEY = "sourceTubeStages";
    private static final Map<String, String> MODES = Map.of(
        "03e748314776f319bd897cd76f726e5e33a5cef81d2f012abbfccfba5a3d77a1",
        "73bf8049a74dffbc1033c374778c0aa6b22ea82c6fd5927bd33058ea070e9718",
        "228531102252d9733f06c717e511f3e917dda476e8d828e12770eff94a0f3ac1",
        "f7719f15a274634f14633587549917debef06be15321db46fd9588e7beabd05c"
    );
    private record Loop(int serial, int remaining, boolean pair) {}
    // Client presentation only. The server chooses the amount before consuming any rounds.
    private static final Map<ItemStack, Loop> playing = new WeakHashMap<>();

    static JsonObject discover(PackCompiler c, Entry entry, JsonObject d, JsonObject display, JsonObject clips) throws IOException {
        var p = object(d.get("script_param"));
        if (!p.has("intro_empty") || !p.has("intro_empty_feed")) return null;
        for (String field : List.of("intro", "intro_empty", "intro_empty_feed", "loop", "loop_feed", "ending"))
            if (ticks(p, field) < 1) return null;
        if (ticks(p, "intro_empty_feed") >= ticks(p, "intro_empty") || ticks(p,"loop_feed") >= ticks(p,"loop")) return null;
        String logic = digest(c.find(entry.pack(),resource(str(d,"script",""),"data/%/scripts/",".lua")));
        String view = digest(c.find(entry.pack(),resource(str(display,"state_machine",""),"assets/%/scripts/",".lua")));
        String empty = clips.has("reload_intro_empty") ? "reload_intro_empty" : "reload_empty_intro";
        var stages = obj("empty", empty);
        if (!clips.keySet().containsAll(List.of("reload_intro", empty, "reload_loop", "reload_end"))) return null;
        if (view.equals(MODES.get(logic))) {
            int open = ticks(p,"intro_empty_semi"), feed = ticks(p,"intro_empty_feed_semi");
            if (feed < 1 || feed >= open || !array(d,"fire_mode").asList().stream().anyMatch(v -> v.isJsonPrimitive() && "burst".equals(v.getAsString()))
                || !clips.keySet().containsAll(List.of("reload_intro_semi", empty+"_semi", "reload_loop_semi", "reload_end_semi"))) return null;
            stages.add("alternate", obj("emptyTime",open,"emptySeat",open-feed));
        } else if (logic.equals("ea6ce6b5a284646cbb9547b636d53023a0772a7f74c6ba5de8460140408bde27")
                   && view.equals("cdfdc88dd1fae45c4b4b64aa9a207fcd0aaa59ad856b65e10d586a1765c9118f")) {
            // Both authored loops occupy the same native tick count. The source's normal
            // one-update-per-feed path uses loop_feed, including when it inserts a pair.
            if (ticks(p,"loop_2") != ticks(p,"loop") || !clips.has("reload_loop_2")) return null;
            stages.addProperty("pairedLoop","reload_loop_2");
        } else return null;
        return stages;
    }

    static void apply(JsonObject source, JsonObject stages, JsonObject def, JsonObject meta, JsonObject client) {
        tube(source,def,meta,client);
        def.addProperty("IterativeLoadAmount",1);
        if (stages.has("alternate")) def.addProperty("BurstAmount",1); // Source uses the BURST selector token for its single-shot semi mode.
        client.getAsJsonObject("Animation").add("PrepareLoad",stages.get("empty"));
        meta.add(KEY, stages);
    }

    private static JsonObject profile(GunData gun) {
        var meta = PackBridge.weapon(gun.stack);
        return meta == null ? null : meta.getAsJsonObject(KEY);
    }
    private static boolean alternate(GunData gun) {
        return gun.selectedFireModeInfo().mode == FireMode.BURST;
    }
    public static int prepareProperty(GunData gun, GunProp<?, ?> prop, int fallback) {
        var spec = profile(gun);
        if (spec == null || !spec.has("alternate") || !alternate(gun)) return fallback;
        var timing = spec.getAsJsonObject("alternate");
        if (prop == GunProp.PREPARE_LOAD_TIME) return timing.get("emptyTime").getAsInt();
        if (prop == GunProp.PREPARE_AMMO_LOAD_TIME) return timing.get("emptySeat").getAsInt();
        return fallback;
    }

    static boolean pair(int capacity, int loaded) { return capacity - loaded >= 2; }
    private static boolean pair(GunData gun) { return pair(gun.get(GunProp.MAGAZINE), gun.ammo.get()); }
    public static int loopAmount(GunData gun, int fallback) {
        var spec = profile(gun);
        return spec != null && spec.has("pairedLoop") && pair(gun) ? 2 : fallback;
    }

    public static String clip(GunData gun, String state, String fallback) {
        var spec = profile(gun);
        if (spec == null) return fallback;
        boolean loop = state.equals("ITERATIVE") || state.equals("ITERATIVE_2");
        if (!loop) playing.remove(gun.stack);
        if (spec.has("alternate")) {
            String name = switch(state) {
                case "PREPARE" -> "reload_intro";
                case "PREPARE_LOAD" -> spec.get("empty").getAsString();
                case "ITERATIVE", "ITERATIVE_2" -> "reload_loop";
                case "FINISH" -> "reload_end";
                default -> null;
            };
            return name == null || !name.equals(fallback) ? fallback : name + (alternate(gun) ? "_semi" : "");
        }
        if (loop && spec.has("pairedLoop")) {
            int serial = gun.loadIndex.get(), remaining = gun.reload.iterativeLoadTimer.get();
            var last = playing.get(gun.stack);
            boolean usePair = last != null && last.serial() == serial && remaining <= last.remaining() ? last.pair() : pair(gun);
            playing.put(gun.stack, new Loop(serial,remaining,usePair));
            return usePair ? spec.get("pairedLoop").getAsString() : fallback;
        }
        return fallback;
    }
}
