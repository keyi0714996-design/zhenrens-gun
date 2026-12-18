package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Named non-destructive selections. Only explicit movement groups alter the generated hierarchy.
 */
public final class StudioAreas {
  public enum Mode {
    PART,
    TRACK,
    PAINT,
    CUBES, STRUCTURE
  }

  public static final class Layer {
    public String name = "", role = "外壳", anchor = "";
    public Mode mode = Mode.PART;
    public StudioDisplay.Spec display;
    public StudioHinge hinge;
    public Map<StudioMount.Slot,StudioMount> mounts=new LinkedHashMap<>();
    public SortedSet<String> members = new TreeSet<>();
  }

  static String member(Mode mode, StudioLayout.Face f) {
    if (mode == Mode.PAINT) return f.key();
    if (mode != Mode.CUBES) return f.part();
    String prefix = f.part() + "/cube/";
    return f.key().startsWith(prefix) ? f.key().substring(0, f.key().lastIndexOf('/')) : "";
  }

  public static final class Book {
    int version = 1;
    String signature = "";
    public List<Layer> layers = new ArrayList<>();
    public Map<String,StudioUsageSets.Entry> usageSets = new LinkedHashMap<>();
    public Map<String,double[]> placements = new TreeMap<>();
    public Map<String,double[]> sizes = new TreeMap<>();
    // Absent in older projects. Keep the exact pixel addresses of existing painted regions.
    int boxUvRevision;
  }

  public static String hash(byte[] data) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }

  public static String track(String name) {
    return "ws_group_"
        + (name.matches("[a-z][a-z0-9_]{0,40}")
            ? name
            : hash(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)).substring(0, 16));
  }

  public static Path file(Path game, NativeStudio.Draft d) throws IOException {
    return NativeStudio.path(game, d.pack, d.id)
        .getParent()
        .resolve("selections")
        .resolve(d.id + ".json");
  }

  public static byte[] current(Path f) throws IOException {
    if (!Files.exists(f, LinkOption.NOFOLLOW_LINKS)) return null;
    if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > 8 * 1024 * 1024)
      throw new IOException("选区文件无法读取");
    return Files.readAllBytes(f);
  }

  static Book read(byte[] bytes, String signature) throws IOException {
    if (bytes == null) {
      var b = new Book();
      b.boxUvRevision=1;
      b.signature = signature;
      return b;
    }
    try {
      var b = JSON.fromJson(new String(bytes, java.nio.charset.StandardCharsets.UTF_8), Book.class);
      if (b == null || b.layers == null || b.version != 1 || b.layers.size() > 128)
        throw new IOException("不支持的选区文件");
      if (b.placements==null||b.sizes==null)throw new IOException("摆位或尺寸数据损坏");
      if(b.boxUvRevision<0||b.boxUvRevision>1)throw new IOException("不支持此贴图选区版本");
      if(b.boxUvRevision==0&&b.layers.stream().noneMatch(l->l.mode==Mode.PAINT))b.boxUvRevision=1;
      if (b.usageSets==null)throw new IOException("用途集合数据损坏");
      if (!b.signature.equals(signature) && (!b.layers.isEmpty()||!b.placements.isEmpty()||!b.sizes.isEmpty()||!b.usageSets.isEmpty()))
        throw new IOException("模型结构或 UV 已改变。原选区已保留；请恢复原模型或另建草稿重选");
      b.signature = signature;
      return b;
    } catch (RuntimeException e) {
      throw new IOException("选区文件损坏，未覆盖", e);
    }
  }

  public static final class Editor {
    final Path game;boolean mayRemoveAxis(String track)throws IOException{
      byte[] bytes=current(StudioMotion.file(game,data));if(bytes==null)return true;
      var storage=JSON.fromJson(new String(bytes,java.nio.charset.StandardCharsets.UTF_8),StudioMotion.Book.class);
      return storage.clips.stream().noneMatch(c->c.bones.containsKey(track)||c.template!=null&&c.template.has("bones")&&c.template.getAsJsonObject("bones").has(track));
    }
    public void removeAxis(Layer layer)throws IOException{
      if(!mayRemoveAxis(StudioHinge.driver(layer.anchor)))throw new IOException("已有动作使用该轴；请先移除对应动作轨");
      layer.hinge=null;
    }
    public final StudioLayout layout;
    private StudioLayout sized;
    public StudioLayout sized(){return sized;}
    public void setSizes(Map<String,double[]> sizes)throws IOException{
      var next=StudioSizing.layout(layout,sizes);book.sizes=sizes;sized=next;
    }
    public final Book book;
    final Path file;
    final byte[] opened, draftOpened;
    final Path draft;
    final NativeStudio.Draft data;
    public final PartLabels labels;

    private Editor(Path game, NativeStudio.Draft d) throws IOException {
      this.game=game;
      data = d;
      draft = NativeStudio.path(game, d.pack, d.id);
      draftOpened = current(draft);
      if (draftOpened == null) throw new IOException("请先保存枪械草稿");
      var fresh =
          JSON.fromJson(
              new String(draftOpened, java.nio.charset.StandardCharsets.UTF_8),
              NativeStudio.Draft.class);
      var source = StudioLayout.read(game,fresh.pack,fresh.model,fresh.texture,fresh.animation,fresh.scale);
      labels=PartLabels.draft(game,fresh,PartLabels.signature(source.source.geo()));
      file = file(game, d);
      opened = current(file);
      book = read(opened, source.signature);
      layout=book.boxUvRevision==0?new StudioLayout(source.source,source.tex,true):source;
      StudioPlacement.validate(layout,book.placements);
      setSizes(book.sizes);
    }

    public record MountScene(StudioLayout layout,JsonObject geometry,byte[] texture,JsonObject clips,StudioRail oldScope){}
    public MountScene mountScene()throws IOException{
      var asset=StudioSizing.cloneAsset(sized);var l=new StudioLayout(asset,sized.tex);StudioPlacement.bake(l,book.placements);
      var list=arr(arr(asset.geo(),"minecraft:geometry").get(0).getAsJsonObject(),"bones");group(book,l.bones,list);StudioHinge.emit(book,l.bones,list);
      var layout=new StudioLayout(asset,sized.tex);var clips=NativeStudio.animation(game,data,layout.rootPart()).getAsJsonObject("animations");
      var bytes=current(StudioMotion.file(game,data));StudioRail old=null;
      if(bytes!=null){var m=JSON.fromJson(new String(bytes,java.nio.charset.StandardCharsets.UTF_8),StudioMotion.Book.class);old=m.scopeRail;for(var c:m.clips)clips.add(c.name(),c.data());}
      return new MountScene(layout,asset.geo(),asset.png(),clips,old);
    }
    public JsonObject checkedMounts(MountScene scene,Layer layer,StudioMount.Slot slot,StudioMount pending)throws IOException{
      var entries=new ArrayList<StudioMount.Entry>();for(var e:StudioMount.entries(book)){
        if(e.slot()==slot){if(!e.parent().equals(layer.anchor))throw new IOException("此槽位已属于其他结构");continue;}entries.add(e);}
      if(pending!=null)entries.add(new StudioMount.Entry(layer.anchor,slot,pending));
      var g=scene.geometry.deepCopy();StudioMount.bake(entries,g,scene.clips,scene.oldScope);return g;
    }
    public void save() throws IOException {
      if (!Arrays.equals(opened, current(file)) || !Arrays.equals(draftOpened, current(draft)))
        throw new IOException("草稿或选区已在别处修改，请重开");
      validate(book, layout);
      var mounts=StudioMount.entries(book);if(!mounts.isEmpty()){var scene=mountScene();StudioMount.bake(mounts,scene.geometry,scene.clips,scene.oldScope);}
      if (!layout.signature.equals(
          StudioLayout.read(game,data.pack,data.model,data.texture,data.animation,data.scale).signature))
        throw new IOException("模型已变更，请重开");
      Files.createDirectories(file.getParent());
      var tmp = Files.createTempFile(file.getParent(), ".areas-", ".tmp");
      try {
        Files.writeString(tmp, JSON.toJson(book));
        if (opened == null) Files.move(tmp, file);
        else {
          try {
            Files.move(
                tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
          } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
          }
        }
      } finally {
        Files.deleteIfExists(tmp);
      }
    }
  }

  public static Editor open(Path game, NativeStudio.Draft d) throws IOException {
    return new Editor(game, d);
  }

  static double[][] cubeUV(JsonObject c, JsonObject bone, double[] size, int side, int w, int h)
      throws IOException {
    JsonElement uv = c.get("uv");
    double u,v,du,dv;
    if (uv != null && uv.isJsonObject()) {
      var f = uv.getAsJsonObject().getAsJsonObject(FACES.get(side));
      if (f == null) return null;
      var o = arr(f, "uv");
      if (o.size() != 2) throw new IOException("缺少面 UV");
      u = o.get(0).getAsDouble();
      v = o.get(1).getAsDouble();
      var d = arr(f, "uv_size");
      if (d.size() != 2) return null;
      du = d.get(0).getAsDouble();
      dv = d.get(1).getAsDouble();
      if (Math.abs(du) < 1e-9 || Math.abs(dv) < 1e-9) return null;
    } else if (uv != null && uv.isJsonArray() && uv.getAsJsonArray().size() == 2) {
      var r=StudioSizing.boxRect(c,bone,size,side);u=r[0];v=r[1];du=r[2];dv=r[3];
    } else throw new IOException("方块面无贴图坐标");
    return new double[][] {
      {u / w, v / h}, {(u + du) / w, v / h}, {(u + du) / w, (v + dv) / h}, {u / w, (v + dv) / h}
    };
  }

  interface Span {
    boolean row(int a, int b);
  }

  // Intersect the triangle with each pixel-high strip. Positive area touches a texel, even at a
  // subpixel seam.
  static boolean spans(StudioLayout.Face f, int w, int h, Span out) throws IOException {
    var uv = f.uv();
    if (uv.length < 3 || uv.length > 4) throw new IOException("只支持三角和四边 UV 面：" + f.key());
    for (var p : uv)
      if (p[0] < -1e-8 || p[1] < -1e-8 || p[0] > 1 + 1e-8 || p[1] > 1 + 1e-8)
        throw new IOException("UV 超出图集，请先烘焙平铺区域：" + f.key());
    for (int i = 1; i + 1 < uv.length; i++) {
      var tri = new double[][] {uv[0], uv[i], uv[i + 1]};
      double area =
          (tri[1][0] - tri[0][0]) * (tri[2][1] - tri[0][1])
              - (tri[2][0] - tri[0][0]) * (tri[1][1] - tri[0][1]);
      if (Math.abs(area) < 1e-15) {
        for (int j = 0; j < 3; j++) {
          var p = tri[j];
          var q = tri[(j + 1) % 3];
          double a = p[1] * h, b = q[1] * h;
          int y0 = net.minecraft.util.Mth.clamp((int) Math.floor(Math.min(a, b)), 0, h - 1),
              y1 = net.minecraft.util.Mth.clamp((int) Math.floor(Math.max(a, b)), 0, h - 1);
          for (int y = y0; y <= y1; y++) {
            double t1 = a == b ? 0 : net.minecraft.util.Mth.clamp((y - a) / (b - a), 0, 1),
                t2 = a == b ? 1 : net.minecraft.util.Mth.clamp((y + 1d - a) / (b - a), 0, 1),
                x1 = (p[0] + t1 * (q[0] - p[0])) * w,
                x2 = (p[0] + t2 * (q[0] - p[0])) * w;
            int l = net.minecraft.util.Mth.clamp((int) Math.floor(Math.min(x1, x2)), 0, w - 1),
                r = net.minecraft.util.Mth.clamp((int) Math.floor(Math.max(x1, x2)), 0, w - 1);
            if (out.row(y * w + l, y * w + r + 1)) return true;
          }
        }
        continue;
      }
      int low = h, high = 0;
      for (var p : tri) {
        low = Math.min(low, (int) Math.floor(p[1] * h));
        high = Math.max(high, (int) Math.ceil(p[1] * h));
      }
      for (int y = Math.max(low, 0); y < Math.min(high, h); y++) {
        double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < 3; k++) {
          var p = tri[k];
          var q = tri[(k + 1) % 3];
          double a = p[1] * h, b = q[1] * h;
          if (a >= y && a <= y + 1) {
            min = Math.min(min, p[0] * w);
            max = Math.max(max, p[0] * w);
          }
          if (a == b) continue;
          for (int e = y; e <= y + 1; e++) {
            double t = (e - a) / (b - a);
            if (t >= 0 && t <= 1) {
              double x = (p[0] + t * (q[0] - p[0])) * w;
              min = Math.min(min, x);
              max = Math.max(max, x);
            }
          }
        }
        if (max - min > 1e-8) {
          int l = Math.max(0, (int) Math.floor(min + 1e-9)),
              r = Math.min(w, (int) Math.ceil(max - 1e-9));
          if (l < r && out.row(y * w + l, y * w + r)) return true;
        }
      }
    }
    return false;
  }

  static void add(BitSet b, StudioLayout l, StudioLayout.Face f) throws IOException {
    spans(
        f,
        l.tex.getWidth(),
        l.tex.getHeight(),
        (a, c) -> {
          b.set(a, c);
          return false;
        });
  }

  static boolean hits(BitSet b, StudioLayout l, StudioLayout.Face f) throws IOException {
    return spans(
        f,
        l.tex.getWidth(),
        l.tex.getHeight(),
        (a, c) -> {
          int i = b.nextSetBit(a);
          return i >= 0 && i < c;
        });
  }

  static BitSet marked(StudioLayout l, Layer layer) throws IOException {
    var bits = new BitSet();
    for (var f : l.faces) if (layer.members.contains(f.key())) add(bits, l, f);
    return bits;
  }

  public static List<String> conflicts(StudioLayout l, Layer layer) throws IOException {
    if (layer.mode != Mode.PAINT) return List.of();
    var bits = marked(l, layer);
    var keys = new ArrayList<String>();
    for (var f : l.faces)
      if (!layer.members.contains(f.key()) && hits(bits, l, f)) keys.add(f.key());
    return keys;
  }

  public static int includeShared(StudioLayout l, Layer layer) throws IOException {
    var members = new TreeSet<>(layer.members);
    var bits = marked(l, layer);
    boolean changed;
    int passes = 0;
    do {
      changed = false;
      if (++passes > 128) throw new IOException("共享链太长，请按部件选择");
      for (var f : l.faces)
        if (!members.contains(f.key()) && hits(bits, l, f)) {
          add(bits, l, f);
          members.add(f.key());
          changed = true;
        }
    } while (changed);
    int n = members.size() - layer.members.size();
    layer.members = members;
    return n;
  }

  public record Atlas(int w, int h, int[] rgb, int[] texels) {}

  public static Atlas atlas(StudioLayout l, Layer layer, int w, int h) throws IOException {
    int tw = l.tex.getWidth(), th = l.tex.getHeight();
    var selected = new BitSet();
    var unselected = new BitSet();
    for (var f : l.faces) {
      boolean on =
          layer != null && layer.members.contains(member(layer.mode, f));
      add(on ? selected : unselected, l, f);
    }
    int[] rgb = new int[w * h], texels = new int[w * h];
    Arrays.fill(texels, -1);
    Arrays.fill(rgb, 0x15232d);
    double scale = Math.min((w - 8d) / tw, (h - 8d) / th);
    double left = (w - tw * scale) / 2, top = (h - th * scale) / 2;
    for (int y = 0; y < h; y++)
      for (int x = 0; x < w; x++) {
        int tx = (int) Math.floor((x + .5 - left) / scale),
            ty = (int) Math.floor((y + .5 - top) / scale);
        if (tx < 0 || ty < 0 || tx >= tw || ty >= th) continue;
        int at = y * w + x, texel = ty * tw + tx;
        texels[at] = texel;
        int c = l.tex.getRGB(tx, ty) & 0xffffff;
        if (selected.get(texel))
          c = ((c & 0xfefefe) >>> 1) + (unselected.get(texel) ? 0x7f3911 : 0x14684e);
        rgb[at] = c;
      }
    return new Atlas(w, h, rgb, texels);
  }

  public static List<Integer> owners(StudioLayout l, int index) throws IOException {
    var result = new ArrayList<Integer>();
    int w = l.tex.getWidth(), h = l.tex.getHeight();
    for (int i = 0; i < l.faces.size(); i++)
      if (spans(l.faces.get(i), w, h, (a, b) -> index >= a && index < b)) result.add(i);
    return result;
  }

  static void validate(Book b, StudioLayout l) throws IOException {
    StudioUsageSets.validate(b,l);
    StudioPlacement.validate(l,b.placements);
    StudioSizing.validate(l.bones,b.sizes);
    var names = new HashSet<String>();
    var uniquePixels = new BitSet();
    var ids = new HashSet<String>();
    var cubes = new HashSet<String>();
    for (var f : l.faces) {
      ids.add(f.key());
      var cube = member(Mode.CUBES, f);
      if (!cube.isEmpty()) cubes.add(cube);
    }
    if (b.layers.size() > 128) throw new IOException("最多 128 个选区");
    int displayBytes=0;
    for (var layer : b.layers) {
      if (layer == null
          || layer.name == null
          || layer.name.isBlank()
          || layer.name.length() > 64
          || !names.add(layer.name)
          || layer.role == null
          || layer.role.length() > 64
          || layer.mode == null
          || layer.members == null
          || layer.members.isEmpty()) throw new IOException("每个选区需要独立名称及至少一个成员");
      if(layer.display!=null){StudioDisplay.check(b,layer,l,layer.display);displayBytes+=layer.display.png.length();if(layer.display.pictures!=null)for(var pic:layer.display.pictures)displayBytes+=pic.png().length();if(layer.display.symbolStack!=null)for(var entry:layer.display.symbolStack.layers())if(entry.png()!=null)displayBytes+=entry.png().length();if(displayBytes>3*1024*1024)throw new IOException("显示面贴图总量过大，请减少或缩小图片");}
      if (layer.mode != Mode.STRUCTURE && !(layer.mode == Mode.PAINT ? ids : layer.mode == Mode.CUBES ? cubes : l.bones.keySet()).containsAll(layer.members))
        throw new IOException(layer.name + " 存在失效成员");
      if (layer.mode == Mode.PAINT) {
        var pixels = marked(l, layer);
        if (uniquePixels.intersects(pixels))
          throw new IOException(layer.name + " 与另一命名漆区重复，请合并或改选");
        uniquePixels.or(pixels);
        if (pixels.isEmpty()) throw new IOException(layer.name + " 所选面没有可涂像素");
        var other = conflicts(l, layer);
        if (!other.isEmpty())
          throw new IOException(
              layer.name + " 的贴图与 " + other.size() + " 个未选面共用，如 " + other.get(0) + "。可同选共享面");
      }
    }
    var copy = new LinkedHashMap<String, JsonObject>();
    l.bones.forEach((k, v) -> copy.put(k, v.deepCopy()));
    var tmp=new JsonArray();group(b, copy, tmp);StudioHinge.emit(b,copy,tmp);
  }

  static void group(Book book, Map<String, JsonObject> bones, JsonArray list) throws IOException {
    // Resolve all indices against the original arrays before removing any cubes.
    var taken = new HashMap<String, SortedSet<Integer>>();
    for (var layer : book.layers) {
      if (layer.mode != Mode.CUBES) continue;
      String key = track(layer.name), parent = null;
      var pieces = new JsonArray();
      var pivot = new double[3];
      if (bones.containsKey(key)) throw new IOException("结构名称冲突：" + layer.name);
      for (var id : layer.members) {
        int cut = id.lastIndexOf("/cube/");
        if (cut < 0) throw new IOException("方块编号无效：" + id);
        String source = id.substring(0, cut);
        if (parent != null && !parent.equals(source))
          throw new IOException(layer.name + " 选中了不同父部件的方块；请分别建组，以保留各自原动作");
        parent = source;
        int i = Integer.parseInt(id.substring(cut + 6));
        if (!taken.computeIfAbsent(source, k -> new TreeSet<>()).add(i))
          throw new IOException(id + " 已属于另一个方块结构");
        var owner = bones.get(source);
        var cube = owner.getAsJsonArray("cubes").get(i).getAsJsonObject().deepCopy();
        for (var property : List.of("mirror","inflate"))
          if (!cube.has(property) && owner.has(property)) cube.add(property,owner.get(property).deepCopy());
        var pos = vec(cube, "origin");
        var size = vec(cube, "size");
        for (int a = 0; a < 3; a++) pivot[a] += pos[a] + size[a] * .5;
        pieces.add(cube);
      }
      for (int a = 0; a < 3; a++) pivot[a] /= pieces.size();
      var group = obj("name", key, "parent", parent, "pivot", pivot);
      group.add("cubes", pieces);
      bones.put(key, group);
      list.add(group);
    }
    taken.forEach((owner, indices) -> {
      var original = bones.get(owner).getAsJsonArray("cubes");
      for (int i : com.google.common.collect.Lists.reverse(new java.util.ArrayList<>(indices))) original.remove(i);
    });
    var owned = new HashSet<String>();
    for (var layer : book.layers) {
      if (layer.mode != Mode.TRACK) continue;
      String key = track(layer.name);
      if (bones.containsKey(key)) throw new IOException("动作骨名称冲突：" + key);
      var roots = new ArrayList<String>();
      for (String n : layer.members) {
        String p = text(bones.get(n), "parent", "");
        boolean covered = false;
        while (bones.containsKey(p)) {
          if (layer.members.contains(p)) {
            covered = true;
            break;
          }
          p = text(bones.get(p), "parent", "");
        }
        if (!covered) roots.add(n);
      }
      String up = text(bones.get(roots.get(0)), "parent", "");
      for (String n : roots)
        if (!text(bones.get(n), "parent", "").equals(up))
          throw new IOException(layer.name + " 的成员不在同一父轨；用用途集合可保留原父级");
      for (String n : bones.keySet()) {
        String p = n;
        while (bones.containsKey(p)) {
          if (roots.contains(p)) {
            if (!owned.add(n)) throw new IOException("多个动作组会同时驱动 " + n);
            break;
          }
          p = text(bones.get(p), "parent", "");
        }
      }
      var pivot = vec(bones.get(roots.get(0)), "pivot");
      var group = obj("name", key, "pivot", pivot);
      if (!up.isEmpty()) group.addProperty("parent", up);
      for (String n : roots) bones.get(n).addProperty("parent", key);
      bones.put(key, group);
      list.add(group);
    }
    StudioHierarchy.emit(book,bones,list,taken);
  }

  static byte[] png(BitSet pixels, int w, int h) throws IOException {
    var im = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_BINARY);
    var raster = im.getRaster();
    for (int i = pixels.nextSetBit(0); i >= 0; i = pixels.nextSetBit(i + 1))
      raster.setSample(i % w, i / w, 0, 1);
    var out = new ByteArrayOutputStream();
    ImageIO.write(im, "png", out);
    return out.toByteArray();
  }

  static StudioMotion.Rig export(
      Path game,
      NativeStudio.Draft d,
      StudioModel.Asset asset,
      Map<String, byte[]> files,
      String ns)
      throws IOException {
    return export(game,d,asset,files,ns,null);
  }
  static StudioMotion.Rig export(Path game,NativeStudio.Draft d,StudioModel.Asset asset,Map<String,byte[]> files,String ns,List<StudioMount.Entry> mounts)throws IOException {
    byte[] selection = current(file(game, d));
    if (selection == null) return null;
    var l = new StudioLayout(asset);
    var b = read(selection, l.signature);
    if(b.boxUvRevision==0)l=new StudioLayout(asset,l.tex,true);
    if (b.layers.isEmpty()&&b.placements.isEmpty()&&b.sizes.isEmpty()&&b.usageSets.isEmpty()) return null;
    validate(b, l);
    if(mounts!=null)mounts.addAll(StudioMount.entries(b));
    var all = new BitSet();
    int w = l.tex.getWidth(), h = l.tex.getHeight();
    String pre = "assets/" + ns + "/", key = d.id;
    for (var layer : b.layers)
      if (layer.mode == Mode.PAINT) {
        var pixels = marked(l, layer);
        if (all.intersects(pixels)) throw new IOException("两个命名涂装区共用纹素，请合并为一个区");
        all.or(pixels);
        files.put(
            pre + "workshop/zones/" + key + "/" + track(layer.name) + ".png", png(pixels, w, h));
      }
    if (!all.isEmpty()) {
      files.put(pre + "textures/bedrock/gun/" + key + "_paint_mask.png", png(all, w, h));
      NativeStudio.put(
          files,
          "data/" + ns + "/sbw/gun_skins/" + key + ".json",
          obj(
              "Skins",
              List.of(
                  obj(
                      "Id",
                      "workshop_custom",
                      "Name",
                      "自定义涂装",
                      "Texture",
                      ns + ":textures/bedrock/gun/" + key + ".png",
                      "Priority",
                      1))));
    }
    var manifest=JSON.toJsonTree(b).getAsJsonObject();
    if(b.usageSets.isEmpty())manifest.remove("usageSets");
    for(var entry:manifest.getAsJsonArray("layers")){var item=entry.getAsJsonObject();if(item.has("display"))item.getAsJsonObject("display").remove("png");}
    NativeStudio.put(files, pre + "workshop/parts/" + key + ".json", manifest);
    StudioMotion.Rig restRig=null;
    boolean hinges=b.layers.stream().anyMatch(layer->layer.hinge!=null);
    if(!b.placements.isEmpty()||!b.sizes.isEmpty()||hinges){
      // Motions validate against the original grouped skeleton; an intentional static move isn't a new skeleton.
      var rest=new StudioModel.Asset(asset.geo().deepCopy(),asset.png());
      var restList=rest.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
      var restBones=new LinkedHashMap<String,JsonObject>();
      for(var entry:restList){var bone=entry.getAsJsonObject();restBones.put(text(bone,"name",""),bone);}
      group(b,restBones,restList);restRig=StudioMotion.rig(rest);
      StudioSizing.bake(l.bones,b.sizes);StudioPlacement.bake(l,b.placements);
      // Resolve display corners at their new positions, with original face IDs, before cutting out groups.
      l=new StudioLayout(asset);
    }
    var geo = asset.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    group(b, l.bones, geo.getAsJsonArray("bones"));
    StudioDisplay.publish(b,l,ns,key,files);
    if(hinges){
      StudioHinge.emit(b,l.bones,geo.getAsJsonArray("bones"));
      restRig=new StudioMotion.Rig(restRig.sig(),List.copyOf(new TreeSet<>(l.bones.keySet())));
    }
    return restRig;
  }
}
