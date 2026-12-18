package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;
import com.google.gson.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;

/** Read-only Blockbench project import. Match the animator to the geometry by UUID, never by a guessed label. */
public final class EmbeddedClips {
  private EmbeddedClips(){}
  public record Clip(String name, JsonObject data, List<String> parts, int keys, String issue,List<CurveBake.Span> curves) {
    public boolean usable(){return data!=null;}
    public double seconds(){return usable()?data.get("animation_length").getAsDouble():0;}
    public JsonObject bake(int rate)throws IOException{return curves.isEmpty()?data.deepCopy():CurveBake.bake(data,curves,rate,keys);}
  }
  public record Catalog(List<Clip> clips) {
    public JsonObject select(List<String> selected)throws IOException {
      return select(selected,null);
    }
    public JsonObject select(List<String> selected,Map<String,Integer> rates)throws IOException {
      var result=new JsonObject();
      if(selected==null && clips.stream().anyMatch(c->!c.usable()))
        throw new IOException("模型含需核对的动作；打开「内嵌动作」选择，或指定外部 Bedrock 动作文件");
      Set<String> remaining=selected==null?null:new HashSet<>(selected);
      if(remaining!=null&&remaining.size()!=selected.size())throw new IOException("内嵌动作选择重复");
      for(var c:clips){
        if(remaining!=null&&!remaining.remove(c.name))continue;
        if(!c.usable())throw new IOException(c.name+"："+c.issue);
        result.add(c.name,c.bake(rates==null?CurveBake.DEFAULT:rates.getOrDefault(c.name,CurveBake.DEFAULT)));
      }
      if(remaining!=null&&!remaining.isEmpty())throw new IOException("原模型已不含所选动作："+String.join("、",remaining));
      return result;
    }
  }
  static final Catalog EMPTY=new Catalog(List.of());
  public record Scene(Catalog catalog, JsonObject geometry, StudioLayout layout,byte[] texture){}
  public static Scene open(NativeStudio.Draft d)throws IOException{
    if(!d.model.toLowerCase(Locale.ROOT).endsWith(".bbmodel"))throw new IOException("请先选择带动画的 .bbmodel 文件");
    var a=read("preview",d.model,d.texture,false,d.scale);
    return new Scene(a.embedded(),a.geo(),new StudioLayout(a),a.png());
  }
  public static Scene open(java.nio.file.Path game,NativeStudio.Draft d)throws IOException{
    if(!d.model.toLowerCase(Locale.ROOT).endsWith(".bbmodel"))throw new IOException("请先选择带动画的 .bbmodel 文件");
    var a=StudioSource.model(game,d.pack,"preview",d.model,d.texture,false,d.scale);
    return new Scene(a.embedded(),a.geo(),new StudioLayout(a),a.png());
  }
  static Catalog inspect(JsonObject model,Map<String,String> ids)throws IOException{
    var entries=arr(model,"animations");if(entries.isEmpty())return EMPTY;
    if(entries.size()>1024)throw new IOException("单一模型最多检查 1024 段动作");
    String version=model.get("meta") instanceof JsonObject m?text(m,"format_version",""):"";
    Map<String,Integer> names=new HashMap<>();for(var v:entries)if(v instanceof JsonObject a)names.merge(text(a,"name",""),1,Integer::sum);
    var clips=new ArrayList<Clip>();for(var v:entries){
      var a=v instanceof JsonObject o?o:new JsonObject();String name=text(a,"name","");
      try{
        if(name.isBlank()||name.length()>200)throw new IOException("动作名称为空或过长");
        if(names.get(name)!=1)throw new IOException("模型内有重名片段，请在副本中区分名称");
        if(!version.matches("[45](?:\\.\\d+)*"))throw new IOException("未核对的工程格式 "+version+"，请另选 Bedrock 导出");
        clips.add(convert(a,name,ids,version.charAt(0)=='5'));
      }catch(IOException|IllegalStateException|ClassCastException|NumberFormatException ex){
        clips.add(new Clip(name,null,List.of(),0,Objects.toString(ex.getMessage(),"片段结构无效"),List.of()));
      }
    }
    return new Catalog(List.copyOf(clips));
  }
  private static BigDecimal num(JsonElement e,String where)throws IOException{
    if(!(e instanceof JsonPrimitive p)||p.isBoolean())throw new IOException(where+"：缺少数值");
    try{var v=new BigDecimal(p.getAsString().strip());if(Math.abs((long)v.scale())>24||v.abs().compareTo(BigDecimal.valueOf(100000))>0)throw new NumberFormatException();return v.stripTrailingZeros();}
    catch(NumberFormatException ex){throw new IOException(where+"：无法等价转换表达式或超范围数值 "+p.getAsString());}
  }
  private static BigDecimal time(JsonElement e,String where)throws IOException{
    var v=num(e,where);if(v.signum()<0||v.compareTo(BigDecimal.valueOf(3600))>0)throw new IOException(where+"：时间不在 0–3600 秒内");return v;
  }
  private static JsonArray point(JsonElement p,String channel,boolean flip,String where)throws IOException{
    if(!(p instanceof JsonObject o))throw new IOException(where+"：关键帧没有坐标");
    var a=new JsonArray();for(var axis:List.of("x","y","z")){
      var v=o.has(axis)?num(o.get(axis),where+" "+axis):channel.equals("scale")?BigDecimal.ONE:BigDecimal.ZERO;
      if(flip&&(axis.equals("x")&&!channel.equals("scale")||axis.equals("y")&&channel.equals("rotation")))v=v.negate();
      a.add(v);
    }return a;
  }
  private record Key(String mode,JsonArray before,JsonArray after,boolean split,JsonObject handles){}
  private static double[] handle(Key key,String field,String ch,boolean flip)throws IOException{
    var v=new double[3];if(!key.mode.equals("bezier"))return v;
    boolean value=field.endsWith("value");var p=key.handles.get(field);
    if(p!=null&&(!(p instanceof JsonArray a)||a.size()!=3))throw new IOException("贝塞尔手柄 "+field+" 需要三轴数值");
    for(int i=0;i<3;i++){v[i]=p==null?(value?0:field.contains("right")?.1:-.1):num(p.getAsJsonArray().get(i),field).doubleValue();
      if(value&&flip&&(i==0&&!ch.equals("scale")||i==1&&ch.equals("rotation")))v[i]*=-1;}
    return v;
  }
  private static double[] vector(JsonArray a){return new double[]{a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble()};}
  private static Clip convert(JsonObject a,String name,Map<String,String> ids,boolean flip)throws IOException{
    for(var f:List.of("anim_time_update","blend_weight","start_delay","loop_delay"))
      if(!text(a,f,"").isBlank())throw new IOException("含动态播放属性 "+f+"，请用 Bedrock 导出");
    var duration=a.has("length")?time(a.get("length"),"时长"):BigDecimal.ZERO;
    var bones=new JsonObject();int count=0;var spans=new ArrayList<CurveBake.Span>();
    if(!(a.get("animators") instanceof JsonObject animators))throw new IOException("没有部件轨道");
    for(var en:animators.entrySet()){
      if(!(en.getValue() instanceof JsonObject b))throw new IOException("部件轨道格式无效");
      if(b.has("rotation_global")&&b.get("rotation_global").getAsBoolean())throw new IOException("使用全局旋转："+text(b,"name",en.getKey()));
      var keys=arr(b,"keyframes");if(keys.isEmpty())continue;
      String part=ids.get(en.getKey());
      if(!text(b,"type","bone").equals("bone")||part==null)throw new IOException("非骨骼轨或无法匹配部件："+text(b,"name",en.getKey()));
      Map<String,TreeMap<BigDecimal,Key>> channels=new LinkedHashMap<>();
      for(var item:keys){
        if(++count>65536)throw new IOException("单片段超过 65536 个关键帧");
        if(!(item instanceof JsonObject k))throw new IOException(part+"：关键帧格式无效");
        String ch=text(k,"channel",""),mode=text(k,"interpolation","linear");
        if(!Set.of("position","rotation","scale").contains(ch))throw new IOException(part+"：未支持的通道 "+ch);
        if(ch.equals("rotation")&&b.has("quaternion_interpolation")&&b.get("quaternion_interpolation").getAsBoolean())
          throw new IOException(part+"：旋转使用四元数插值，请先烘焙，避免中途转向不同");
        var t=time(k.get("time"),part+" 帧时间");String where=part+" / "+ch+" / "+t.toPlainString()+" 秒";
        if(!Set.of("linear","step","catmullrom","bezier").contains(mode))throw new IOException(where+"："+mode+" 曲线请在 Blockbench 烘焙或另行导出");
        var points=arr(k,"data_points");if(points.size()<1||points.size()>2)throw new IOException(where+"：需要一或两个坐标点");
        var pre=point(points.get(0),ch,flip,where);var post=points.size()==1?pre:point(points.get(1),ch,flip,where);
        if(channels.computeIfAbsent(ch,v->new TreeMap<>()).put(t,new Key(mode,pre,post,points.size()==2,k))!=null)throw new IOException(where+"：同一轨道有重叠关键帧");
        duration=duration.max(t);
      }
      var bone=new JsonObject();bones.add(part,bone);
      for(var en2:channels.entrySet()){
        var track=new JsonObject();Key previous=null;double last=0;String channel=en2.getKey();
        var modes=en2.getValue().values().stream().map(Key::mode).collect(java.util.stream.Collectors.toSet());
        if(modes.contains("bezier")&&modes.contains("catmullrom"))throw new IOException(part+" / "+channel+"：同一轨道混用贝塞尔与样条，插键会改变相邻样条，请先在副本中烘焙");
        for(var f:en2.getValue().entrySet()){
          var k=f.getValue();JsonElement frame;
          double now=f.getKey().doubleValue();
          if(previous!=null&&!previous.mode.equals("step")&&(k.mode.equals("bezier")||previous.mode.equals("bezier"))){
            if((float)now<=(float)last)throw new IOException(part+"：曲线端点太近，游戏时间精度不足");
            spans.add(new CurveBake.Span(part,channel,last,now,vector(previous.after),vector(k.before),
                  handle(previous,"bezier_right_time",channel,flip),handle(previous,"bezier_right_value",channel,flip),
                  handle(k,"bezier_left_time",channel,flip),handle(k,"bezier_left_value",channel,flip)));
          }
          if(k.mode.equals("catmullrom")){
            boolean incoming=previous==null?f.getKey().signum()>0:!previous.mode.equals("catmullrom");
            var o=obj("lerp_mode","catmullrom","post",incoming?k.after:k.before);if(incoming)o.add("pre",k.before);frame=o;
          }else if(k.split)frame=obj("pre",k.before,"post",k.after);
          else if(previous!=null&&previous.mode.equals("step"))frame=obj("pre",previous.after,"post",k.after);
          else frame=k.after;
          track.add(f.getKey().toPlainString(),frame);previous=k;last=now;
        }
        var only=en2.getValue().firstEntry().getValue();
        bone.add(en2.getKey(),track.size()==1&&!only.split&&!only.mode.equals("catmullrom")?only.after:track);
      }
    }
    if((bones.size()==0))throw new IOException("没有可播放的部件关键帧");
    var clip=obj("animation_length",duration,"bones",bones);
    switch(text(a,"loop","once")){
      case "loop"->clip.addProperty("loop",true);case "hold"->clip.addProperty("loop","hold_on_last_frame");
      case "once"->{if(duration.signum()==0)clip.addProperty("loop",true);}default->throw new IOException("未知循环类型");
    }
    if(a.has("override")&&a.get("override").getAsBoolean())clip.addProperty("override_previous_animation",true);
    return new Clip(name,clip,List.copyOf(bones.keySet()),count,"",List.copyOf(spans));
  }
}
