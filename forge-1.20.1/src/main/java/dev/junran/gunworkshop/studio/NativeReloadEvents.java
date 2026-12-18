package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.io.IOException;

/** Independent side-local indexes, also usable when TaCZ imports are disabled. */
public final class NativeReloadEvents extends SimpleJsonResourceReloadListener {
    public static final String DIR="workshop_reload_events";
    public static final NativeReloadEvents SERVER=new NativeReloadEvents(), CLIENT=new NativeReloadEvents();
    private volatile Map<ResourceLocation,JsonObject> data=Map.of();
    private NativeReloadEvents(){super(new Gson(),DIR);}
    public JsonObject get(ItemStack stack){return data.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));}
    @Override protected void apply(Map<ResourceLocation,JsonElement> resources,ResourceManager manager,ProfilerFiller profiler){
        var loaded=new HashMap<ResourceLocation,JsonObject>();resources.forEach((id,element)->{try{
            var read=element.getAsJsonObject();var seats=new JsonObject();var totals=new JsonObject();var names=new JsonArray();var clips=new JsonObject();
            for(var e:read.entrySet()){
                if(!Set.of("empty","tactical").contains(e.getKey()))throw new IOException("未知仓态");var row=e.getValue().getAsJsonObject();
                var pair=ReloadEventPair.checked(row.get("feed").getAsBigDecimal().intValueExact(),row.get("unlock").getAsBigDecimal().intValueExact());
                String clip=row.get("clip").getAsString();if(clip.isBlank()||clip.length()>256)throw new IOException("片段名称无效");
                var s=new JsonArray();s.add(pair.feed());seats.add(e.getKey(),s);var t=new JsonArray();t.add(pair.countdown());totals.add(e.getKey(),t);names.add(clip);clips.addProperty(e.getKey(),clip);
            }
            if(!(seats.size()==0)){var m=new JsonObject();m.add("reloadFeedTicks",seats);m.add("reloadTimerTotals",totals);m.add("authoredReloads",names);m.add("branchClips",clips);loaded.put(id,m);}
        }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Ignoring invalid reload events for {}: {}",id,ex.getMessage());}});data=Map.copyOf(loaded);
    }
}
