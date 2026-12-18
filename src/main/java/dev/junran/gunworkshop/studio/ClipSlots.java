package dev.junran.gunworkshop.studio;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;

/** Logical author slots are distinct from the SBW resource fields that consume them. */
public final class ClipSlots {
  private ClipSlots(){}
  public static final String DRAW_DIR="workshop_draw_clips";
  public static final List<String> labels=List.of("不绑定","待机","射击","普通换弹","空仓换弹","拔出","收起","奔跑","改装","拉栓","空仓挂机","蓄力／拉弦");
  public static String label(String slot){int i=StudioMotion.SLOTS.indexOf(slot);return i<0?slot:labels.get(i);}
  static final Map<String,String> suffix=Map.ofEntries(Map.entry("Idle","idle"),Map.entry("Fire","fire"),Map.entry("ReloadNormal","reload_normal"),Map.entry("ReloadEmpty","reload_empty"),Map.entry("Draw","draw"),Map.entry("PutAway","put_away"),Map.entry("Sprint","sprint"),Map.entry("Edit","edit"),Map.entry("Bolt","bolt"),Map.entry("HoldOpen","hold_open"),Map.entry("Charge","charge"));
  static List<String> matches(String slot,JsonObject clips){
    String s=suffix.get(slot);
    return clips.keySet().stream().filter(k->ends(k,s)||slot.equals("Sprint")&&ends(k,"run")).toList();
  }
  static boolean ends(String name,String suffix){return name.equals(suffix)||name.endsWith("."+suffix);}
  static Map<String,String> parse(String raw)throws IOException{
    var map=new LinkedHashMap<String,String>();if(raw==null||raw.isBlank())return map;
    for(String pair:raw.split(";")){String[] kv=pair.strip().split("=",2);
      if(kv.length!=2||!suffix.containsKey(kv[0].strip())||kv[1].isBlank())throw new IOException("请检查高级设置里的绑定："+pair);
      map.put(kv[0].strip(),kv[1].strip()); // Legacy strings used the last occurrence.
    }return map;
  }
  static JsonObject automatic(JsonObject clips){
    var slots=new JsonObject();for(String key:suffix.keySet()){var choices=matches(key,clips);if(choices.size()==1)slots.addProperty(key,choices.getFirst());}return slots;
  }
  private static String otherReload(String slot){return switch(slot){case "ReloadNormal"->"ReloadEmpty";case "ReloadEmpty"->"ReloadNormal";default->null;};}
  static void shareBoxReload(JsonObject slots,JsonObject sourceClips){
    for(String slot:List.of("ReloadNormal","ReloadEmpty")){
      String other=otherReload(slot);
      if(!slots.has(slot)&&slots.has(other)&&matches(slot,sourceClips).isEmpty())slots.add(slot,slots.get(other));
    }
  }
  static void bindBoxReload(JsonObject slots,JsonObject clips,JsonObject gun){
    // SBW always chooses its empty route unless the normal route is enabled.
    boolean normal=slots.has("ReloadNormal");
    shareBoxReload(slots,clips);
    if(!slots.has("ReloadNormal")&&!slots.has("ReloadEmpty"))return;
    var lengths=StudioFlow.lengths(clips);
    for(String slot:List.of("ReloadNormal","ReloadEmpty")){
      if(!slots.has(slot))continue;
      Integer frames=lengths.get(slots.get(slot).getAsString());
      if(frames!=null)gun.addProperty(slot.equals("ReloadNormal")?"NormalReloadTime":"EmptyReloadTime",boxTicks(frames));
    }
    if(normal)gun.addProperty("TacticalReload",true);
  }
  private static int boxTicks(int frames){
    // SBW decrements at entry and finishes at remaining==1; leave a visible active phase.
    return Math.max(3,StudioFlow.ticks(frames));
  }
  static void apply(String raw,JsonObject clips,JsonObject result)throws IOException{
    for(var e:parse(raw).entrySet()){
      if(!clips.has(e.getValue()))throw new IOException(label(e.getKey())+"引用的片段已移除："+e.getValue());
      result.addProperty(e.getKey(),e.getValue());
    }
  }
  static String source(String slot,JsonObject clips,Map<String,String> manual){
    if(manual.containsKey(slot))return manual.get(slot);
    var choices=matches(slot,clips);return choices.size()==1?choices.getFirst():null;
  }
  public record Row(String name,String origin,boolean locked){}
  public static final class Desk {
    public final StudioMotion.Editor editor;
    final Map<String,String> manual;final JsonObject clips;final Map<String,Integer> lengths;final boolean validFlow;
    public Desk(StudioMotion.Editor ed)throws IOException{editor=ed;manual=parse(ed.d.clips);clips=ed.clips();lengths=StudioFlow.lengths(clips);validFlow=!ed.book.flow.nodes.isEmpty()&&ed.book.flow.publishIssue(lengths).isEmpty();}
    public List<String> candidates(String query){var terms=query.strip().toLowerCase(Locale.ROOT).split("\\s+");return editor.original.keySet().stream().filter(k->{
      String v=(editor.clipSearch(k)+" "+String.join(" ",PartLabels.terms("clip",k.substring(k.lastIndexOf('.')+1)))).toLowerCase(Locale.ROOT);
      return Arrays.stream(terms).allMatch(v::contains);}).sorted().toList();}
    public JsonObject preview(String key){return clips.getAsJsonObject(key);}
    public Integer boxDuration(String slot){
      if(otherReload(slot)==null||editor.d.feed!=StudioProjects.Feed.BOX||!editor.book.flow.nodes.isEmpty())return null;
      var name=row(slot).name();
      if(name==null)return null;
      var frames=lengths.get(name);
      return frames==null?null:boxTicks(frames);
    }
    public boolean specified(String slot){return manual.containsKey(slot);}
    public Row row(String slot){
      var own=direct(slot);String other=otherReload(slot);
      if(other!=null&&editor.d.feed==StudioProjects.Feed.BOX&&editor.book.flow.nodes.isEmpty()
          &&own.name()==null&&!own.locked()&&matches(slot,editor.original).isEmpty()){
        var fallback=direct(other);
        if(fallback.name()!=null&&clips.has(fallback.name()))return new Row(fallback.name(),"沿用"+label(other)+"；可单独指定",false);
      }
      return own;
    }
    private Row direct(String slot){
      var b=editor.book;
      if("Fire".equals(slot)&&!b.fireCycle.isEmpty())return new Row(null,"由射击循环提供",true);
      if(slot.startsWith("Reload")&&validFlow){
          var entry=b.flow.get(b.flow.entry);if(entry.kind==StudioFlow.Kind.GATE){var n=b.flow.get(entry.target(slot.equals("ReloadEmpty")));return new Row(n.clip,"由换弹流程提供",true);}
          return new Row(null,"使用逐发装填流程",true);
      }
      for(var c:b.clips)if(c.slot.equals(slot))return new Row(c.name(),"由自制时间轴提供",true);
      if(manual.containsKey(slot)){String v=manual.get(slot);return new Row(v,clips.has(v)?"作者指定":"引用的片段已移除",false);}
      var auto=matches(slot,editor.original);return new Row(auto.size()==1?auto.getFirst():null,auto.size()==1?"按片段名匹配":auto.isEmpty()?"未绑定":"有 "+auto.size()+" 个同名候选",false);
    }
    public void set(String slot,String key)throws IOException{
      if(!suffix.containsKey(slot)||row(slot).locked())throw new IOException("此用途不接受源片段绑定");
      if(key.contains(";")||!editor.original.has(key))throw new IOException("片段不存在或原名含保留字符 ;");
      manual.put(slot,key);
    }
    public void clear(String slot){manual.remove(slot);}
    public void save()throws IOException{
      var text=new StringJoiner(";");manual.forEach((k,v)->text.add(k+"="+v));
      var copy=NativeStudio.copy(editor.d);copy.clips=text.toString();
      if(!Arrays.equals(editor.opened,StudioAreas.current(editor.file))||!Arrays.equals(editor.areaBefore,StudioAreas.current(editor.areas)))throw new IOException("动作或结构已在别处修改，请重新打开");
      var fresh=editor.materialize();var source=NativeStudio.animation(editor.game,copy,"gun",fresh.asset().embedded()).getAsJsonObject("animations");
      if(!editor.original.equals(source))throw new IOException("来源动作已变更，请重新打开");
      apply(copy.clips,clips,new JsonObject());StudioMotion.validateBindings(editor.book,copy);
      StudioProjects.update(editor.game,copy,editor.draftBefore);
    }
  }
}
