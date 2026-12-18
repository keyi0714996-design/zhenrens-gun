package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/** The first-person clip is never rewritten. This manifest only selects local bone channels for F5. */
public final class WorldMechanism {
  public static final Set<String> SLOTS=Set.of("Idle","Fire","ReloadNormal","ReloadEmpty","Prepare","PrepareLoad","Iterative","Finish","Bolt","HoldOpen","Sprint","Charge");
  public record Rule(String clip, boolean loop, int end, Map<String,Integer> channels,Boolean effectsOnly) {
    public Rule(String clip,boolean loop,int end,Map<String,Integer> channels){this(clip,loop,end,channels,null);}
  }
  public static Rule rule(StudioMotion.Clip c, boolean show, Set<String> hidden){
    Map<String,Integer> channels=new TreeMap<>();
    if(show)for(var bone:c.bones.entrySet())if(!hidden.contains(bone.getKey())&&!MechanismLibrary.reserved(bone.getKey())){
      int mask=0;for(var channel:bone.getValue().keySet())mask|=1<<channel.ordinal();
      if(mask!=0)channels.put(bone.getKey(),mask);
    }
    return new Rule(c.name(),c.loop,c.end,Map.copyOf(channels));
  }
  public static Map<String,Rule> publish(StudioMotion.Book book,JsonObject slots)throws IOException{
    var rules=new TreeMap<String,Rule>();
    for(var c:book.clips)if(c.thirdVisible!=null||c.effects.stream().anyMatch(v->v.view().shows(false)))for(var slot:slots.entrySet())if(slot.getValue().isJsonPrimitive()&&c.name().equals(slot.getValue().getAsString())){
      if(!SLOTS.contains(slot.getKey())){if(Boolean.TRUE.equals(c.thirdVisible))throw new IOException("「"+c.id+"」绑定的 "+slot.getKey()+" 没有第三人称事件，请关闭此片段的同步或更改绑定");continue;}
      rules.put(slot.getKey(),c.thirdVisible==null?new Rule(c.name(),c.loop,c.end,Map.of(),true):rule(c,c.thirdVisible,c.thirdHidden));
    }
    return rules;
  }
  public static JsonObject preview(StudioMotion.Clip c,boolean enabled,Set<String> hidden){
    var json=c.data();var bones=json.getAsJsonObject("bones");var allowed=rule(c,enabled,hidden).channels();
    bones.keySet().removeIf(n->!allowed.containsKey(n));json.remove("sound_effects");return json;
  }
}
