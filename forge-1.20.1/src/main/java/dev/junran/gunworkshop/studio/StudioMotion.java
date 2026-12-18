package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** The timeline edits its own clips. Neither the source file nor an imported clip is amended. */
public final class StudioMotion {
  public static final int FPS = 60, MAX_FRAME = 3600;
  public static final List<String> SLOTS =
      List.of(
          "",
          "Idle",
          "Fire",
          "ReloadNormal",
          "ReloadEmpty",
          "Draw",
          "PutAway",
          "Sprint",
          "Edit",
          "Bolt",
          "HoldOpen", "Charge");

  public enum Channel {
    position,
    rotation,
    scale
  }

  public static final class Clip {
    public String id = "motion", slot = "";
    public boolean mechanism; public String mechanismId,libraryTitle;
    // null: older draft, keep its existing renderer behaviour.
    public Boolean thirdVisible;
    public List<String> labels = new ArrayList<>();
    public String title(){ return libraryTitle==null||libraryTitle.isBlank()?id:libraryTitle; }
    public String searchText(){return title()+" "+id+" "+String.join(" ",labels);}

    public Set<String> thirdHidden = new TreeSet<>();
    public JsonObject template; public String attribution;
    public Map<String,HandBinding> follows=new TreeMap<>();
    public Map<String,StudioPalm.Fit> palms = new TreeMap<>();
    public int end = 60;
    public boolean loop = false;
    public TreeMap<Integer, String> sounds = new TreeMap<>();
    public List<PartEffects.Cue> effects = new ArrayList<>();
    public TreeMap<String, EnumMap<Channel, TreeMap<Integer, double[]>>> bones = new TreeMap<>();

    public NavigableMap<Integer, double[]> keys(String bone, Channel channel) {
      var b = bones.get(bone);
      if (b == null || !b.containsKey(channel)) return Collections.emptyNavigableMap();
      return b.get(channel);
    }

    public void key(String bone, Channel channel, int frame, double[] value) {
      bones
          .computeIfAbsent(bone, k -> new EnumMap<>(Channel.class))
          .computeIfAbsent(channel, k -> new TreeMap<>())
          .put(frame, value.clone());
    }

    public void remove(String bone, Channel ch, int frame) {
      var b = bones.get(bone);
      if (b == null) return;
      var k = b.get(ch);
      if (k == null) return;
      k.remove(frame);
      if (k.isEmpty()) b.remove(ch);
      if (b.isEmpty()) {bones.remove(bone);thirdHidden.remove(bone);}
    }

    public boolean move(String bone, Channel ch, int from, int to) {
      var k = keys(bone, ch);
      if (!k.containsKey(from) || to < 0 || to > end || k.containsKey(to)) return false;
      k.put(to, k.remove(from));
      return true;
    }

    /** Retime authored motion and sound together. Never merge two beats to fit a shorter clip. */
    public void retime(double speed)throws IOException{
      if(template!=null||!palms.isEmpty())throw new IOException("原包片段保留作者时间；请在自制机构片段上变速");
      if(!Double.isFinite(speed)||speed<=0)throw new IOException("无效倍率");
      int target=(int)Math.round(end/speed);if(target<1||target>MAX_FRAME)throw new IOException("调整后片长超出时间轴");
      var adjusted=new TreeMap<String,EnumMap<Channel,TreeMap<Integer,double[]>>>();
      for(var entry:bones.entrySet()){var out=new EnumMap<Channel,TreeMap<Integer,double[]>>(Channel.class);for(var track:entry.getValue().entrySet())out.put(track.getKey(),scaleKeys(track.getValue(),end,target));adjusted.put(entry.getKey(),out);}
      var cues=scaleKeys(sounds,end,target);var contacts=new TreeMap<String,HandBinding>();double ratio=target/(double)end;
      for(var e:follows.entrySet()){var v=e.getValue();int a=(int)Math.round(v.from()*ratio),b=(int)Math.round(v.to()*ratio);if(a==b&&v.to()>v.from())throw new IOException("握持区间会压成同一帧，保留原片长");var f=v.span(a,b,Math.max(1,(int)Math.round(v.fade()*ratio)),v.angles());f.valid(target);contacts.put(e.getKey(),f);}
      var fx=new ArrayList<PartEffects.Cue>();for(var v:effects){int life=Math.max(1,(int)Math.round(v.duration()*ratio));fx.add(new PartEffects.Cue((int)Math.round(v.frame()*ratio),v.bone(),v.effect(),v.view(),life));}
      PartEffects.check(fx,target,null);bones=adjusted;sounds=cues;effects=fx;follows=contacts;end=target;
    }
    public static <V> TreeMap<Integer,V> scaleKeys(Map<Integer,V> original,int from,int to)throws IOException{var out=new TreeMap<Integer,V>();for(var k:original.entrySet())if(out.put((int)Math.round(k.getKey()*(double)to/from),k.getValue())!=null)throw new IOException("相邻关键帧或声音会重叠，保留原片长");return out;}

    public String name() {
      return "animation.workshop." + id;
    }

    public JsonObject data() {
      var out = template==null ? obj("animation_length", (double) end / FPS, "loop", loop) : template.deepCopy();
      var tracks = out.has("bones") ? out.getAsJsonObject("bones") : new JsonObject();
      bones.forEach(
          (bone, channels) -> {
            var obj = tracks.has(bone)?tracks.getAsJsonObject(bone):new JsonObject();
            channels.forEach(
                (k, frames) -> {
                  var old=obj.get(k.name());var keys=old!=null&&old.isJsonObject()?old.getAsJsonObject():new JsonObject();
                  if(old!=null&&old.isJsonArray()&&!frames.containsKey(0))keys.add("0",old);
                  frames.forEach((f,v)->{for(String time:new ArrayList<>(keys.keySet()))try{if(Math.abs(Double.parseDouble(time)*FPS-f)<.00001)keys.remove(time);}catch(NumberFormatException ignored){}
                    // Bedrock's reflected X makes native +Z the opposite of A→B in the model editor.
                    double[] nativeValue=bone.startsWith("ws_axis_drive_")&&k==Channel.rotation?new double[]{v[0],v[1],-v[2]}:v;
                    keys.add(seconds(f),JSON.toJsonTree(nativeValue));});
                  obj.add(k.name(), keys);
                });
            tracks.add(bone, obj);
          });
      out.add("bones",tracks);
      if (!sounds.isEmpty()) {
        var events = out.has("sound_effects")?out.getAsJsonObject("sound_effects"):new JsonObject();
        sounds.forEach((f, id) -> events.add(seconds(f), obj("effect", id)));
        out.add("sound_effects", events);
      }
      return out;
    }
  }

  static String seconds(int f) {
    return java.math.BigDecimal.valueOf(f)
        .divide(java.math.BigDecimal.valueOf(FPS), 8, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  public static final class Book {
    int version = 1;
    String rig = "";
    public List<Clip> clips = new ArrayList<>();
    public StudioFlow flow = new StudioFlow();
    public List<StudioCycle.Step> fireCycle = new ArrayList<>();
    public Map<String, double[]> cameras = new TreeMap<>();
    public StudioRail scopeRail;
    public StudioBalance balance;
    public Map<String,Pendant> pendants=new TreeMap<>();

    public double[] eye(String name) {
      return cameras.getOrDefault(name, new double[6]).clone();
    }

    public void eye(String name, double[] v) {
      if (Arrays.stream(v).allMatch(n -> n == 0)) cameras.remove(name);
      else cameras.put(name, v.clone());
    }
  }
  public record Pendant(String axis,double limit,double damping) {
    public boolean valid(){return ("X".equals(axis)||"Z".equals(axis))&&limit>=1&&limit<=80&&damping>=1&&damping<=20;}
  }

  record Rig(String sig, List<String> names) {}

  static Rig rig(Asset a) {
    var b = arr(arr(a.geo(), "minecraft:geometry").get(0).getAsJsonObject(), "bones");
    var signature = new TreeMap<String, JsonObject>();
    for (var n : b) {
      var o = n.getAsJsonObject();
      signature.put(
          text(o, "name", ""),
          obj(
              "parent",
              text(o, "parent", ""),
              "pivot",
              vec(o, "pivot"),
              "rotation",
              vec(o, "rotation")));
    }
    return new Rig(
        StudioAreas.hash(JSON.toJson(signature).getBytes(StandardCharsets.UTF_8)),
        List.copyOf(signature.keySet()));
  }

  static Path file(Path game, NativeStudio.Draft d) throws IOException {
    return NativeStudio.path(game, d.pack, d.id)
        .getParent()
        .resolve("motions")
        .resolve(d.id + ".json");
  }

  static Book read(byte[] bytes, Rig r) throws IOException {
    try {
      var b =
          bytes == null
              ? new Book()
              : JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), Book.class);
      if (b == null || b.version != 1 || b.clips == null || b.clips.size() > 64)
        throw new IOException("动作文件格式有误");
      if (b.cameras == null) throw new IOException("镜头草稿无效");
      if (b.flow == null) throw new IOException("流程图损坏");
      b.flow.storage();
      if(b.pendants==null||b.pendants.size()>16)throw new IOException("动态结构数量无效");
      if ((!b.clips.isEmpty() || !b.cameras.isEmpty() || !b.flow.nodes.isEmpty() || !b.pendants.isEmpty() || b.scopeRail!=null || b.balance!=null)
          && !r.sig.equals(b.rig)) throw new IOException("骨架或共同动作组已经改变。原动作草稿已保留，请恢复原骨架再编辑。");
      b.rig = r.sig;
      return b;
    } catch (RuntimeException e) {
      throw new IOException("无法读取动作草稿", e);
    }
  }

  static void validate(Book book, Rig r, JsonObject sourceClips) throws IOException {
    if(book.balance!=null&&(!book.balance.valid()||!r.names.contains(book.balance.root())))
      throw new IOException("重心数值无效，或所跟随的模型根已不存在");
    for(var p:book.pendants.entrySet())if(!r.names.contains(p.getKey())||p.getValue()==null||!p.getValue().valid())
      throw new IOException("挂饰的结构、摆轴、摆幅或阻尼无效："+p.getKey());
    for (var entry : book.cameras.entrySet()) {
      var v = entry.getValue();
      if (!List.of("idle_view", "iron_view", "righthand_pos", "lefthand_pos")
              .contains(entry.getKey())
          || v == null
          || v.length != 6
          || Arrays.stream(v).anyMatch(n -> !Double.isFinite(n) || Math.abs(n) > 512))
        throw new IOException("镜头微调超出范围");
    }
    var names = new HashSet<String>();
    var slots = new HashSet<String>();
    int n = 0;
    if (book.clips.size() > 64) throw new IOException("每把枪最多 64 个片段");
    for (var c : book.clips) {
      if (c == null || c.id == null || !c.id.matches("[a-z][a-z0-9_]{0,47}") || !names.add(c.id))
        throw new IOException("片段编号需要唯一的小写字母、数字或下划线");
      if(c.libraryTitle!=null&&c.libraryTitle.length()>100||c.mechanismId!=null&&!c.mechanismId.matches("[a-z0-9_-]{1,72}"))throw new IOException("机构片段名称或编号无效");
      if(c.labels==null || c.labels.size()>12 || c.labels.stream().anyMatch(t->t==null||t.isBlank()||t.length()>32||t.chars().anyMatch(Character::isISOControl)))throw new IOException("动作标签无效");
      if(c.thirdHidden==null || c.bones==null || !c.bones.keySet().containsAll(c.thirdHidden))throw new IOException("第三人称轨道引用了不存在的部件");
      if(c.thirdVisible!=null && (c.template!=null || !c.palms.isEmpty() || c.bones.keySet().stream().anyMatch(MechanismLibrary::reserved)))throw new IOException("第三人称机构同步仅适用于枪身部件轨道");
      HandBinding.check(c,r.names);
      StudioPalm.check(c.palms,r.names,c.end);
      PartEffects.check(c.effects,c.end,r.names);
      if (sourceClips.has(c.name())) throw new IOException("与作者原片段重名：" + c.name());
      if (!SLOTS.contains(c.slot) || !c.slot.isEmpty() && !slots.add(c.slot))
        throw new IOException("动作槽无效或重复：" + c.slot);
      if (c.sounds == null || c.sounds.size() > 1024)
        throw new IOException(c.id + "：声音轨无效或超过 1024 个标记");
      for (var mark : c.sounds.entrySet())
        if (mark.getKey() == null
            || mark.getKey() < 0
            || mark.getKey() > c.end
            || mark.getValue() == null
            || mark.getValue().length() > 256
            || !mark.getValue().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
            || mark.getValue().contains("..")) throw new IOException(c.id + "：声音标记超出片长或资源编号无效");
      if(c.template!=null){var t=c.template.getAsJsonObject("bones");if(t==null||(t.size()==0)||!r.names.containsAll(t.keySet())||c.template.toString().length()>16*1024*1024)throw new IOException("原轨和目标骨架不符");}
      if (c.end < 1
          || c.end > MAX_FRAME
          || c.bones == null
          || c.bones.isEmpty() && c.sounds.isEmpty() && c.effects.isEmpty() && c.template==null)
        throw new IOException(c.id + "：至少录入一帧，片长 1–3600 帧");
      for (var t : c.bones.entrySet()) {
        if (!r.names.contains(t.getKey()) || t.getValue() == null || t.getValue().isEmpty())
          throw new IOException("动作找不到对应分件：" + t.getKey());
        for (var curve : t.getValue().entrySet()) {
          if (curve.getValue() == null || curve.getValue().isEmpty()) throw new IOException("空轨道");
          for (var key : curve.getValue().entrySet()) {
            var v = key.getValue();
            if (key.getKey() < 0
                || key.getKey() > c.end
                || ++n > 32000
                || v == null
                || v.length != 3
                || Arrays.stream(v).anyMatch(i -> !Double.isFinite(i) || Math.abs(i) > 10000))
              throw new IOException(c.id + "：关键帧超出片段或数值无效");
          }
        }
      }
    }
  }

  public static final class Editor {
    final Path game, file, draft, areas;
    final List<StudioMount.Entry> mounts=new ArrayList<>();
    public final Map<String,MechanismLibrary.Part> structureParts=new LinkedHashMap<>();
    final NativeStudio.Draft d;
    final Rig rig;
    final byte[] opened, draftBefore, areaBefore;
    final JsonObject original;
    public Set<String> originalNames(){return Set.copyOf(original.keySet());}
    public NativeStudio.Draft draft(){return NativeStudio.copy(d);}

    public final JsonObject geo;
    public final byte[] texture;
    public final StudioLayout layout;
    public final PartLabels labels;
    public final String name, sourceIdle;
    public final JsonObject idleData;
    public final Book book;
    public final List<String> bones;
    public final Map<String,String> structures = new LinkedHashMap<>();
    public final Map<String,String> hingeDrivers=new LinkedHashMap<>();

    Editor(Path g, NativeStudio.Draft provided) throws IOException {
      game = g;
      draft = NativeStudio.path(g, provided.pack, provided.id);
      draftBefore = StudioAreas.current(draft);
      if (draftBefore == null) throw new IOException("请先保存草稿");
      d = JSON.fromJson(new String(draftBefore, StandardCharsets.UTF_8), NativeStudio.Draft.class);
      name = d.name;
      file = file(g, d);
      areas = StudioAreas.file(g, d);
      areaBefore = StudioAreas.current(areas);
      opened = StudioAreas.current(file);
      var built = materialize();var a=built.asset();
      labels=PartLabels.draft(game,d,built.sourceSignature());
      texture = a.png();
      layout = new StudioLayout(a);
      if (areaBefore != null) {
        var source = NativeStudio.model(game,d);
        var selections = StudioAreas.read(areaBefore,new StudioLayout(source).signature);
        mounts.addAll(StudioMount.entries(selections));
        for(var part:selections.layers)
          if(StudioHierarchy.rigged(part)){
            String key=StudioHierarchy.key(part);structures.put(key,part.name+" · "+part.role);structureParts.put(key,new MechanismLibrary.Part(key,part.name,part.role));
            if(part.hinge!=null){String track=StudioHinge.driver(key);hingeDrivers.put(key,track);structureParts.put(track,new MechanismLibrary.Part(track,part.name+" · 转轴","转轴/"+part.role));}}
      }
      rig = built.rig();
      NativeStudio.prepareLocators(a, d);
      geo = a.geo();
      bones = rig.names;
      original = NativeStudio.animation(game,d,"gun",a.embedded()).getAsJsonObject("animations");
      String idle=ClipSlots.source("Idle",original,ClipSlots.parse(d.clips));
      sourceIdle = idle;
      idleData = idle != null && original.has(idle) ? original.getAsJsonObject(idle) : null;
      book = read(opened, rig);
      validate(book, rig, original);
      StudioMount.bake(mounts,geo,clips(),book.scopeRail);
    }

    record Built(Asset asset,Rig rig,String sourceSignature){}
    Built materialize() throws IOException {
      var a = NativeStudio.model(game,d);
      var signature=PartLabels.signature(a.geo());
      var rest=StudioAreas.export(game, d, a, new HashMap<>(), "preview");
      return new Built(a,rest==null?rig(a):rest,signature);
    }

    public JsonObject effectFields() throws IOException {var fields=StudioMuzzle.legacy(d.flash);if(d.muzzleEffects!=null)StudioMuzzle.publish(fields,d.muzzleEffects);if(d.effectArt!=null)d.effectArt.spec.apply(fields);return fields;}
    public int rpm(){return NativeStudio.baseRpm(d);}
    public String clipTitle(String key){for(var c:book.clips)if(c.name().equals(key))return c.title();return PartLabels.clip(key.substring(key.lastIndexOf('.')+1));}
    public String clipSearch(String key){for(var c:book.clips)if(c.name().equals(key))return c.searchText()+" "+key;return clipTitle(key)+" "+key;}
    public String partFamily(){return StudioProjects.Family.of(d).label;}
    public String templateType(){if(d.authorFamily==null)return "全部枪型";return switch(d.authorFamily){case Sniper->"精确步枪";case Launcher->"发射器";case Handgun,Smg,Rifle,Shotgun,MachineGun->d.authorFamily.label;default->"全部枪型";};}
    public boolean canAddReloadFlow(){if(!book.flow.nodes.isEmpty()||book.clips.stream().anyMatch(c->c.slot.startsWith("Reload")))return false;
      for(String s:d.clips.split(";"))if(s.strip().startsWith("Reload"))return false;
      return original.keySet().stream().noneMatch(s->s.matches("(?:.*\\.)?reload_(?:normal|empty)"));
    }
    public JsonObject sourceClips() {
      return original.deepCopy();
    }
    public String sourceFire(){
      try{String name=ClipSlots.source("Fire",original,ClipSlots.parse(d.clips));return name!=null&&original.has(name)?name:null;}catch(IOException ignored){return null;}
    }

    /** Produces ordinary keys in a new unbound clip; original clips and bindings remain intact. */
    public Clip motionPreset(String target, boolean rotate, int axis, double value, int duration) throws IOException {
      if(!bones.contains(target) || axis<0 || axis>2 || !Double.isFinite(value) || value==0 || Math.abs(value)>10000 || duration<2 || duration>MAX_FRAME)
        throw new IOException("请选择部件；行程不能为零，片长为 2–3600 帧");
      if(book.clips.size()>=64)throw new IOException("已有 64 个片段，请先释放一个位置");
      String prefix=rotate?"hinge_":"slide_"; var names=new HashSet<>(original.keySet());
      book.clips.forEach(c->names.add(c.name()));
      Clip c=new Clip(); c.mechanism=true;c.mechanismId=UUID.randomUUID().toString(); int i=1;
      do {c.id=prefix+i++;}while(names.contains(c.name()));
      Channel ch=rotate?Channel.rotation:Channel.position;
      c.end=duration;
      double[] peak=new double[3];peak[axis]=value;
      c.key(target,ch,0,new double[3]);c.key(target,ch,duration/2,peak);c.key(target,ch,duration,new double[3]);
      book.clips.add(c);
      return c;
    }

    public JsonObject clips() {
      var out = original.deepCopy();
      for (var c : book.clips) out.add(c.name(), c.data());
      return out;
    }

    public void save() throws IOException {
      book.flow.storage();
      if (!Arrays.equals(opened, StudioAreas.current(file))
          || !Arrays.equals(draftBefore, StudioAreas.current(draft))
          || !Arrays.equals(areaBefore, StudioAreas.current(areas)))
        throw new IOException("草稿、分件或动作已在别处保存，请重开");
      if (!rig.sig.equals(materialize().rig().sig)) throw new IOException("模型骨架已经变化，请重开");
      var raw = NativeStudio.animation(game,d,"gun").getAsJsonObject("animations");
      validate(book, rig, raw);
      validateBindings(book, d);
      StudioCycle.check(book,rpm(),raw);
      StudioPalm.bake(geo.deepCopy(),clips(),book);
      HandBinding.bake(geo.deepCopy(),clips(),book);
      if(!mounts.isEmpty()){var fresh=materialize().asset();NativeStudio.prepareLocators(fresh,d);StudioMount.bake(mounts,fresh.geo(),clips(),book.scopeRail);}
      if(book.scopeRail!=null) book.scopeRail.bake(geo.deepCopy(),clips());
      MechanismLibrary.writeMotion(this);
    }
  }

  // Keep the authored camera's own keys, hierarchy, and pivot intact under a new leaf.
  // A zero adjustment produces byte-for-byte identical animation content.
  public static void applyCameras(JsonObject geo, JsonObject clips, Book book) throws IOException {
    var bones = arr(arr(geo, "minecraft:geometry").get(0).getAsJsonObject(), "bones");
    for (var en : book.cameras.entrySet()) {
      String name = en.getKey(), base = "ws_basis_" + name;
      var nodes = bones.asList().stream().map(JsonElement::getAsJsonObject).toList();
      var eye =
          nodes.stream().filter(b -> name.equals(text(b, "name", ""))).findFirst().orElseThrow();
      if (nodes.stream().anyMatch(b -> base.equals(text(b, "name", ""))))
        throw new IOException("镜头辅助骨重名：" + base);
      eye.addProperty("name", base);
      for (var n : nodes) if (name.equals(text(n, "parent", ""))) n.addProperty("parent", base);
      for (var a : clips.entrySet()) {
        var tracks = a.getValue().getAsJsonObject().getAsJsonObject("bones");
        if (tracks == null || !tracks.has(name)) continue;
        if (tracks.has(base)) throw new IOException("动作含同名镜头轨：" + base);
        tracks.add(base, tracks.remove(name));
      }
      double[] pivot = vec(eye, "pivot"), v = en.getValue();
      for (int i = 0; i < 3; i++) pivot[i] += v[i];
      var locator=obj(
              "name",
              name,
              "parent",
              base,
              "pivot",
              pivot,
              "rotation",
              Arrays.copyOfRange(v, 3, 6));
      StudioPalm.keepLocatorGeometry(name,eye,locator);
      bones.add(locator);
    }
  }

  /**
   * A tiny locator baked by the same Bedrock loader as the published child, including axis signs.
   */
  public static JsonObject lensDelta(double[] v) {
    var b = new JsonArray();
    b.add(obj("name", "basis", "pivot", new int[3]));
    b.add(
        obj(
            "name",
            "lens",
            "parent",
            "basis",
            "pivot",
            Arrays.copyOf(v, 3),
            "rotation",
            Arrays.copyOfRange(v, 3, 6)));
    return geo("lens", 16, 16, b);
  }

  static void validateBindings(Book b, NativeStudio.Draft d) throws IOException {
    for (var line : d.clips.split(";")) {
      var kv = line.split("=", 2);
      if (kv.length != 2) continue;
      for (var c : b.clips)
        if (c.slot.equals(kv[0].strip()) && !c.name().equals(kv[1].strip()))
          throw new IOException("槽 " + c.slot + " 已在枪械草稿绑定：" + kv[1].strip());
    }
  }

  public static Editor open(Path g, NativeStudio.Draft d) throws IOException {
    return new Editor(g, d);
  }

  static Book publishing(Path g, NativeStudio.Draft d, Rig rig) throws IOException {
    var bytes = StudioAreas.current(file(g, d));
    return bytes == null ? null : read(bytes, rig);
  }

  static void append(
      Book book, NativeStudio.Draft d, Rig rig, JsonObject clips, JsonObject bindings)
      throws IOException {
    if (book == null) return;
    validate(book, rig, clips);
    validateBindings(book, d);
    for (var c : book.clips) {
      clips.add(c.name(), c.data());
      if (!c.slot.isEmpty()) bindings.addProperty(c.slot, c.name());
    }
  }
}
