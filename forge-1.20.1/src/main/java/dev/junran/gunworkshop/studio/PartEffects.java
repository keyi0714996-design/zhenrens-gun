package dev.junran.gunworkshop.studio;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;

/** Authored particle instances are independent of the default shot FX and the source animation. */
public final class PartEffects {
  public static final String DIR="workshop_part_effects";
  public record Cue(int frame,String bone,String effect,StudioEffectArt.View view,int duration) {
    public Cue move(int f){return new Cue(f,bone,effect,view,duration);}
    public Cue bind(String b){return new Cue(frame,b,effect,view,duration);}
  }
  public record Track(String clip,int end,boolean loop,List<Cue> cues){}
  public static void check(List<Cue> list,int end,Collection<String> names)throws IOException{
    if(list==null||list.size()>128)throw new IOException("每片段最多 128 个视效事件");
    for(var v:list)if(v==null||v.frame<0||v.frame>=end||v.duration<1||v.duration>600||v.view==null||
       v.bone==null||v.bone.isBlank()||v.bone.length()>256||(names!=null&&!names.contains(v.bone))||
       v.effect==null||v.effect.length()>256||!v.effect.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||v.effect.contains(".."))
      throw new IOException("视效需要有效部件、资源、片段内时刻与 1–600 帧的时长");
  }
  public static Set<String> parts(StudioMotion.Clip clip){var all=new TreeSet<>(clip.bones.keySet());for(var cue:clip.effects)all.add(cue.bone);return all;}
  public static Map<String,Track> publish(StudioMotion.Book book,JsonObject slots)throws IOException{
    var result=new TreeMap<String,Track>();for(var c:book.clips)if(!c.effects.isEmpty()){
      // Key by clip so unassigned clips and conditionally selected variants remain usable in FP.
      for(var slot:slots.entrySet())if(slot.getValue().isJsonPrimitive()&&c.name().equals(slot.getValue().getAsString())&&
          !WorldMechanism.SLOTS.contains(slot.getKey())&&c.effects.stream().anyMatch(v->v.view.shows(false)))
        throw new IOException(c.id+"："+slot.getKey()+" 尚无第三人称动作时钟，请先选仅第一人称");
      result.put(c.name(),new Track(c.name(),c.end,c.loop,List.copyOf(c.effects)));
    }return result;
  }
}
