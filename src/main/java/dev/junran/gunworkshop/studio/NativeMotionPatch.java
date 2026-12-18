package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import dev.junran.gunworkshop.studio.StudioMotion.Channel;

/** Edits the selected endpoint at its original decimal timestamp. Unselected fields stay in the source. */
public final class NativeMotionPatch {
  public static final String DIR="workshop_native_motion";
  public enum Side { VALUE, PRE, POST, INSERT }
  public record Point(String clip,String bone,Channel channel,String time,Side side) {}
  public record Vec(double x,double y,double z) {public double[] array(){return new double[]{x,y,z};}}
  public record Edit(Point at,Vec value){}
  public record Patch(int version,UUID series,String target,String source,List<Edit> edits){}
  public static final Comparator<Point> ORDER=Comparator.comparing(Point::clip).thenComparing(Point::bone).thenComparing(p->p.channel.name()).thenComparing(Point::time).thenComparing(p->p.side.name());
  public static void validate(Patch p,ResourceLocation id)throws IOException{
    if(p==null||p.version!=1||p.series==null||!id.toString().equals(p.target)||p.source==null||!p.source.matches("[0-9a-f]{64}")||p.edits==null||p.edits.size()>8192)throw new IOException("无效的动作扩展目标或来源");var seen=new HashSet<Point>();
    for(var e:p.edits){var a=e==null?null:e.at;if(a==null||!name(a.clip)||!name(a.bone)||a.channel==null||a.side==null||a.time==null||a.time.length()>32||!a.time.isEmpty()&&(!number(a.time)||Double.parseDouble(a.time)<0)||!seen.add(a)||e.value==null)throw new IOException("无效或重复的关键帧");for(double v:e.value.array())if(!Double.isFinite(v)||Math.abs(v)>65536)throw new IOException("关键帧数值超出范围");}
  }
  static boolean name(String s){return s!=null&&!s.isBlank()&&s.length()<=250&&!s.chars().anyMatch(Character::isISOControl);}
  static boolean number(String s){try{return Double.isFinite(Double.parseDouble(s));}catch(NumberFormatException e){return false;}}
  static JsonElement channel(JsonObject clip,String bone,Channel c){var all=clip.get("bones");if(!(all instanceof JsonObject b)||!(b.get(bone) instanceof JsonObject t))return null;return t.get(c.name());}
  static JsonElement stop(JsonElement c,String time){return time.isEmpty()?c:c instanceof JsonObject j?j.get(time):null;}
  static JsonElement endpoint(JsonElement stop,Side side){return side==Side.VALUE?stop:stop instanceof JsonObject j?j.get(side==Side.PRE?"pre":"post"):null;}
  static Vec vec(JsonElement v){try{if(v instanceof JsonPrimitive p&&p.isNumber()){double n=p.getAsDouble();return new Vec(n,n,n);}if(v instanceof JsonArray a&&a.size()==3&&a.asList().stream().allMatch(j->j instanceof JsonPrimitive p&&p.isNumber()))return new Vec(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());}catch(RuntimeException ignored){}return null;}
  public static Vec value(JsonObject clip,Point a){return vec(endpoint(stop(channel(clip,a.bone,a.channel),a.time),a.side));}
  public static List<Point> points(JsonObject clip,String name,String bone,Channel c){var ch=channel(clip,bone,c);var out=new ArrayList<Point>();if(ch==null)return out;var times=new ArrayList<String>();if(ch instanceof JsonObject j&&!j.has("pre")&&!j.has("post")){for(String k:j.keySet())if(number(k))times.add(k);times.sort(Comparator.comparingDouble(Double::parseDouble));}else times.add("");for(String t:times){var a=stop(ch,t);if(a instanceof JsonObject j){for(Side s:new Side[]{Side.PRE,Side.POST})if(endpoint(a,s)!=null)out.add(new Point(name,bone,c,t,s));}else out.add(new Point(name,bone,c,t,Side.VALUE));}return out;}
  public static double duration(JsonObject clip){
    if(clip.has("animation_length"))try{double n=clip.get("animation_length").getAsDouble();return Double.isFinite(n)&&n>=0&&n<=3600?n:-1;}catch(RuntimeException ex){return -1;}
    double end=0;if(clip.get("bones") instanceof JsonObject bones)for(var b:bones.asMap().values())if(b instanceof JsonObject bone)for(var ch:bone.asMap().values())if(ch instanceof JsonObject track)for(String key:track.keySet())if(number(key))end=Math.max(end,Double.parseDouble(key));return end<=3600?end:-1;
  }
  static boolean numericStop(JsonElement e){if(vec(e)!=null)return true;if(!(e instanceof JsonObject k)||!k.has("pre")&&!k.has("post"))return false;return (!k.has("pre")||vec(k.get("pre"))!=null)&&(!k.has("post")||vec(k.get("post"))!=null);}
  public static boolean canInsert(JsonObject clip,Point a){
    if(a.side!=Side.INSERT||a.time==null||!a.time.matches("(?:0|[1-9][0-9]{0,3})(?:[.][0-9]{0,8}[1-9])?"))return false;
    double t=Double.parseDouble(a.time);if(t>duration(clip))return false;var ch=channel(clip,a.bone,a.channel);
    if(ch==null)return true;if(vec(ch)!=null)return t>0;
    if(!(ch instanceof JsonObject track))return false;for(var e:track.entrySet())if(!number(e.getKey())||!numericStop(e.getValue())||(float)Double.parseDouble(e.getKey())==(float)t)return false;
    return true;
  }
  public static Vec neutral(Channel c){double n=c==Channel.scale?1:0;return new Vec(n,n,n);}
  static JsonArray vector(Vec v){var out=new JsonArray();for(double n:v.array())out.add(n);return out;}
  public static JsonObject applyClip(JsonObject original,String name,List<Edit> edits)throws IOException{
    var clip=original.deepCopy();for(var e:edits){var a=e.at;if(!a.clip.equals(name)||a.side==Side.INSERT)continue;if(value(original,a)==null)throw new IOException("原关键帧不存在或包含表达式："+a.bone+" / "+a.time);var b=clip.getAsJsonObject("bones").getAsJsonObject(a.bone);var c=b.get(a.channel.name());var out=vector(e.value);if(a.side!=Side.VALUE)stop(c,a.time).getAsJsonObject().add(a.side==Side.PRE?"pre":"post",out);else if(a.time.isEmpty())b.add(a.channel.name(),out);else c.getAsJsonObject().add(a.time,out);}
    // Insert zero first so an author's zero key takes precedence over the neutral lead-in.
    for(var e:edits.stream().filter(x->x.at.clip.equals(name)&&x.at.side==Side.INSERT).sorted(Comparator.comparingDouble(x->Double.parseDouble(x.at.time))).toList()){
      var a=e.at;if(!canInsert(original,a)||!canInsert(clip,a))throw new IOException("此时间已有原键、超出片段，或轨道含表达式："+a.bone+" / "+a.time);
      if(!clip.has("bones"))clip.add("bones",new JsonObject());var bones=clip.getAsJsonObject("bones");if(!bones.has(a.bone))bones.add(a.bone,new JsonObject());var b=bones.getAsJsonObject(a.bone);var c=b.get(a.channel.name());JsonObject track;
      if(c instanceof JsonObject map)track=map;else{track=new JsonObject();if(!a.time.equals("0"))track.add("0.0",c==null?vector(neutral(a.channel)):c);b.add(a.channel.name(),track);}track.add(a.time,vector(e.value));
    }return clip;
  }
  public static List<Edit> edits(Map<Point,Vec> values){return values.entrySet().stream().sorted(Map.Entry.comparingByKey(ORDER)).map(e->new Edit(e.getKey(),e.getValue())).toList();}
  public static final class Session {
    public final UUID series;public final Patch saved;final Path file,game;final byte[] opened;final ResourceLocation id;final String digest;
    public Session(Path game,ResourceLocation id,String digest)throws IOException{this.game=game;this.id=id;this.digest=digest;file=NativeStudio.root(game).resolve("native-motion").resolve(NativePosePatch.safeKey(id)+".json");opened=NativePosePatch.current(file);saved=opened==null?null:NativePosePatch.JSON.fromJson(new String(opened,StandardCharsets.UTF_8),Patch.class);if(opened!=null){validate(saved,id);if(!digest.equals(saved.source))throw new IOException("此枪的模型或动作来源已变，请先备份并移出旧动作草稿："+file.getFileName());}series=saved==null?UUID.randomUUID():saved.series;}
    public Path publish(Map<Point,Vec> values)throws IOException{var p=new Patch(1,series,id.toString(),digest,edits(values));validate(p,id);if(p.edits.isEmpty()&&saved==null)throw new IOException("还没有修改关键帧");return NativePosePatch.publishArtwork(game,id,file,opened,NativePosePatch.JSON.toJson(p).getBytes(StandardCharsets.UTF_8),DIR,"motion","原生动作");}
  }
}
