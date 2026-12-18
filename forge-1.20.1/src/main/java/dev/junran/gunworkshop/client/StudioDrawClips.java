package dev.junran.gunworkshop.client;

import com.google.gson.*;
import dev.junran.gunworkshop.studio.ClipSlots;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.ItemStack;

/** The equip overlay is not a native GunAnimation field. Resolve it from the installed pack. */
public final class StudioDrawClips extends SimpleJsonResourceReloadListener {
    private record Pair(String draw,String away){}
    private static Map<ResourceLocation,Pair> clips=Map.of();
    private static String name(JsonObject o,String key){return o.get(key) instanceof JsonPrimitive p&&p.isString()&&!p.getAsString().isBlank()?p.getAsString():null;}
    public StudioDrawClips(){super(new Gson(),ClipSlots.DRAW_DIR);}
    static String clip(ItemStack item){var p=clips.get(BuiltInRegistries.ITEM.getKey(item.getItem()));return p==null?null:p.draw();}
    public static String away(ItemStack item){var p=clips.get(BuiltInRegistries.ITEM.getKey(item.getItem()));return p==null?null:p.away();}
    protected void apply(Map<ResourceLocation,JsonElement> files,ResourceManager resources,ProfilerFiller profiler){
        var next=new HashMap<ResourceLocation,Pair>();files.forEach((id,data)->{
            if(data.isJsonObject()){
                var o=data.getAsJsonObject();var pair=new Pair(name(o,"clip"),name(o,"put_away"));
                if(pair.draw()!=null||pair.away()!=null){next.put(id,pair);return;}
            }
            com.mojang.logging.LogUtils.getLogger().warn("跳过无效的切换片段 {}",id);
        });clips=Map.copyOf(next);
    }
}
