package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** A readout is a named structure's selected surface, not a camera or hand locator. */
public final class StudioDisplay {
  public enum Source {
    AMMO("枪内余弹"),
    RESERVE("备用弹量"),
    RELOAD("换弹状态 · 0 / 1"), CAPACITY("当前弹容量"), FUEL("背罐燃料"), AMMO_PERCENT("枪内余量 %"), FUEL_PERCENT("背罐余量 %");
    public final String label;

    Source(String s) {
      label = s;
    }
  }

  public static class Spec {
    public String face = "", color = "93F2CB", warning = "FF965E", png = "";
    public Source source = Source.AMMO;
    public boolean glow = true;
    public int low = 3, turn = 0;
    // Absent on legacy drafts. Keep the original representation if there are no rules.
    public List<Picture> pictures;
    public DisplayWindow.Rect window;
    public DisplayGauge.Style gauge;
    public String gaugeMask, gaugePlate;
    public DisplaySymbol.MapSpec symbol;
    public String symbolPng;
    public DisplayLayers.Stack<DisplayLayers.Draft> symbolStack;

    public Spec copy() {
      return JSON.fromJson(JSON.toJson(this), Spec.class);
    }

    public int tint(int value) {
      return 0xff000000
          | Integer.parseInt(source != Source.RELOAD && value <= low ? warning : color, 16);
    }
  }

  public static final int MAX_PICTURES = 12;

  public interface Condition {
    Source input();
    int min();
    int max();
  }

  public record Picture(String name, Source input, int min, int max, String png) implements Condition {}
  public record Tile(String name, Source input, int min, int max, String texture, float aspect)
      implements Condition {}

  /** Unknown readings are negative and never satisfy a rule, including a zero test. */
  public static <T extends Condition> T match(List<T> rules, java.util.function.ToIntFunction<Source> read) {
    if (rules != null) for (var rule : rules) {
      int v = read.applyAsInt(rule.input());
      if (v >= 0 && v >= rule.min() && v <= rule.max()) return rule;
    }
    return null;
  }

  public static void bounds(String name, Source input, int min, int max) throws IOException {
    if (name == null || name.isBlank() || name.length() > 48) throw new IOException("请给状态图填写名称（最多 48 字）");
    if (input == null || min < 0 || min > max || max > (input == Source.RELOAD ? 1 : input==Source.AMMO_PERCENT||input==Source.FUEL_PERCENT ? 100 : 99999999))
      throw new IOException("请填写有效区间；百分比为 0–100，换弹状态为 0 或 1");
  }

  public static BufferedImage picture(String png) throws IOException {
    if (png == null || png.isEmpty() || png.length() > 262144) throw new IOException("请导入或绘制状态图");
    try { return decode(Base64.getDecoder().decode(png), false); }
    catch (IllegalArgumentException e) { throw new IOException("状态图损坏", e); }
  }

  public static BufferedImage importPicture(Path p) throws IOException {
    if (!Files.isRegularFile(p) || Files.size(p) > 196608) throw new IOException("PNG 不能超过 192 KiB");
    return decode(Files.readAllBytes(p), false);
  }

  public record Surface(
      String bone,
      double[][] corners,
      Source source,
      String color,
      String warning,
      int low,
      boolean glow,
      String texture,
      float aspect, List<Tile> pictures, DisplayGauge.Style gauge,String mask,float maskAspect,String plate,float plateAspect, DisplaySymbol.MapSpec symbol,String symbolTexture,float symbolAspect,DisplayLayers.Stack<DisplayLayers.Sprite> symbolStack) {}

  private static final String[] DIGITS = {
    "111101101101111",
    "010110010010111",
    "111001111100111",
    "111001111001111",
    "101101111001001",
    "111100111001111",
    "111100111101111",
    "111001010010010",
    "111101111101111",
    "111101111001111"
  };

  public static BufferedImage builtin() {
    var image = new BufferedImage(50, 7, BufferedImage.TYPE_INT_ARGB);
    for (int d = 0; d < 10; d++)
      for (int i = 0; i < 15; i++)
        if (DIGITS[d].charAt(i) == '1') image.setRGB(d * 5 + 1 + i % 3, 1 + i / 3, 0xffffffff);
    return image;
  }

  static byte[] encode(BufferedImage i) throws IOException {
    var b = new ByteArrayOutputStream();
    ImageIO.write(i, "png", b);
    return b.toByteArray();
  }

  private static BufferedImage decode(byte[] bytes, boolean strip) throws IOException {
    if (bytes.length < 33
        || bytes.length > 196608
        || java.nio.ByteBuffer.wrap(bytes).getLong() != 0x89504e470d0a1a0aL)
      throw new IOException("请选择 192 KiB 以内的 PNG");
    try (var s = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      var rs = ImageIO.getImageReaders(s);
      if (!rs.hasNext()) throw new IOException("无法读取 PNG");
      var r = rs.next();
      try {
        r.setInput(s);
        int w = r.getWidth(0), h = r.getHeight(0);
        if (w < 1 || (strip ? (w % 10 != 0 || w > 2560) : w > 256) || h < 1 || h > 256)
          throw new IOException(strip ? "PNG 应从左到右排列 0–9，十格等宽，每格最大 256 × 256" : "PNG 宽高须在 1–256 像素内");
        return r.read(0);
      } finally {
        r.dispose();
      }
    }
  }

  public static String importPng(Path p) throws IOException {
    if (!Files.isRegularFile(p) || Files.size(p) > 196608)
      throw new IOException("数字带须为 192 KiB 以内的 PNG 文件");
    var b = Files.readAllBytes(p);
    decode(b, true);
    return Base64.getEncoder().encodeToString(b);
  }

  public static BufferedImage atlas(Spec s) throws IOException {
    if (s.png == null || s.png.length() > 262144) throw new IOException("无效的数字带");
    try {
      return s.png.isEmpty() ? builtin() : decode(Base64.getDecoder().decode(s.png), true);
    } catch (IllegalArgumentException ex) {
      throw new IOException("数字带损坏", ex);
    }
  }

  public static String store(BufferedImage atlas) throws IOException {
    var bytes = encode(atlas);
    if (bytes.length > 196608) throw new IOException("图集超过 192 KiB，请减小图案");
    return Base64.getEncoder().encodeToString(bytes);
  }

  public static BufferedImage replaceDigit(BufferedImage atlas, int digit, Path p)
      throws IOException {
    if (digit < 0 || digit > 9 || !Files.isRegularFile(p) || Files.size(p) > 196608)
      throw new IOException("单字 PNG 最大 256 × 256，192 KiB");
    var glyph = decode(Files.readAllBytes(p), false);
    int cw = atlas.getWidth() / 10, ch = atlas.getHeight();
    double scale =
        Math.min(
            Math.min(256d / cw, 256d / ch),
            Math.max(1, Math.max((double) glyph.getWidth() / cw, (double) glyph.getHeight() / ch)));
    int w = net.minecraft.util.Mth.clamp((int) Math.round(cw * scale), 1, 256),
        h = net.minecraft.util.Mth.clamp((int) Math.round(ch * scale), 1, 256);
    var output = new BufferedImage(10 * w, h, BufferedImage.TYPE_INT_ARGB);
    var g = output.createGraphics();
    try {
      g.setRenderingHint(
          java.awt.RenderingHints.KEY_INTERPOLATION,
          java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
      g.drawImage(atlas, 0, 0, w * 10, h, null);
      g.setComposite(java.awt.AlphaComposite.Clear);
      g.fillRect(digit * w, 0, w, h);
      g.setComposite(java.awt.AlphaComposite.Src);
      double fit = Math.min((double) w / glyph.getWidth(), (double) h / glyph.getHeight());
      int gw = Math.max(1, (int) Math.round(glyph.getWidth() * fit)),
          gh = Math.max(1, (int) Math.round(glyph.getHeight() * fit));
      g.drawImage(glyph, digit * w + (w - gw) / 2, (h - gh) / 2, gw, gh, null);
    } finally {
      g.dispose();
    }
    return output;
  }

  public static String digits(int value) {
    return Integer.toString(Math.max(0, value));
  }

  public static int faceIndex(StudioLayout l, String key) {
    for (int i = 0; i < l.faceCount(); i++) if (l.faceKey(i).equals(key)) return i;
    return -1;
  }

  public static void check(StudioAreas.Book b, StudioAreas.Layer layer, StudioLayout l, Spec s)
      throws IOException {
    if (s == null
        || s.source == null
        || s.color == null
        || !s.color.matches("[0-9A-Fa-f]{6}")
        || s.warning == null
        || !s.warning.matches("[0-9A-Fa-f]{6}")
        || s.low < 0
        || s.low > 9999
        || s.turn < 0
        || s.turn > 3) throw new IOException("颜色须为六位 RGB，低量阈值为 0–9999");
    int i = faceIndex(l, s.face);
    if (i < 0
        || layer.mode != StudioAreas.Mode.STRUCTURE
        || !StudioHierarchy.covers(b, l, "g:" + layer.anchor, i))
      throw new IOException("请点选该结构上的显示表面");
    var v = l.faces.get(i).v();
    if (v.length != 4
        || new Vector3d(v[0]).sub(v[1]).add(v[2]).sub(v[3]).length() > 1e-5
        || new Vector3d(v[1]).sub(v[0]).cross(new Vector3d(v[3]).sub(v[0])).length() < 1e-7)
      throw new IOException("请选择方块面或平行四边形网格面");
    atlas(s);
    if(s.gauge!=null){DisplayGauge.check(s.gauge);if(s.gaugeMask!=null&&!s.gaugeMask.isEmpty())picture(s.gaugeMask);if(s.gaugePlate!=null&&!s.gaugePlate.isEmpty())picture(s.gaugePlate);}
    if(s.symbolStack!=null){if(s.gauge==null||s.symbol!=null)throw new IOException("图层需要比例映射，不能同时设置旧图标");DisplayLayers.check(s.symbolStack);}
    if(s.symbol!=null){if(s.gauge==null)throw new IOException("图标需要比例映射");DisplaySymbol.check(s.symbol);picture(s.symbolPng);}
    if (s.window != null && !s.window.valid()) throw new IOException("显示区域须在面内，并且有宽度和高度");
    if (s.pictures != null) {
      if (s.pictures.size() > MAX_PICTURES) throw new IOException("一个显示面最多 12 条状态图规则");
      for (var pic : s.pictures) {
        if (pic == null) throw new IOException("缺少状态图规则");
        bounds(pic.name, pic.input, pic.min, pic.max);
        picture(pic.png);
      }
    }
  }

  static void publish(
      StudioAreas.Book b, StudioLayout l, String ns, String gun, Map<String, byte[]> files)
      throws IOException {
    var defs = new ArrayList<Surface>();
    for (var layer : b.layers) {
      var s = layer.display;
      if (s == null) continue;
      check(b, layer, l, s);
      int index = faceIndex(l, s.face);
      var face = l.faces.get(index);
      String cube = l.member(StudioAreas.Mode.CUBES, index), target = face.part();
      if (!cube.isEmpty()) {
        String owner = StudioHierarchy.owner(b, "c:" + cube);
        if (!owner.isEmpty()) target = owner;
        else
          for (var legacy : b.layers)
            if (legacy.mode == StudioAreas.Mode.CUBES && legacy.members.contains(cube))
              target = StudioHierarchy.key(legacy);
      }
      // Unwind the authored bind pose. Generated cube groups have an identity bind rotation, and
      // their pivot is expressed in the same model space.
      var inv = new Matrix4d(l.frames.get(face.part())).invert();
      var piv = vec(l.bones.get(target), "pivot");
      var points = new Vector3d[4];
      for (int j = 0; j < 4; j++) {
        var pt = inv.transformPosition(new Vector3d(face.v()[j]));
        points[j] = new Vector3d((piv[0] - pt.x) / 16, (pt.y - piv[1]) / 16, (pt.z - piv[2]) / 16);
      }
      double[][] c = DisplayWindow.corners(points, DisplayWindow.order(face.v()), s.window, s.turn);
      var image = atlas(s);
      var bytes = encode(image);
      String path =
          "textures/workshop/readouts/" + StudioAreas.hash(bytes).substring(0, 32) + ".png";
      files.putIfAbsent("assets/" + ns + "/" + path, bytes);
      var tiles = new ArrayList<Tile>();
      if (s.pictures != null) for (var pic : s.pictures) {
        var img = picture(pic.png);
        var data = encode(img);
        String loc = "textures/workshop/readouts/" + StudioAreas.hash(data).substring(0, 32) + ".png";
        files.putIfAbsent("assets/" + ns + "/" + loc, data);
        tiles.add(new Tile(pic.name, pic.input, pic.min, pic.max, ns + ":" + loc, img.getWidth() / (float)img.getHeight()));
      }
      String mask=null;float maskAspect=0;
      if(s.gauge!=null){BufferedImage m;if(s.gaugeMask==null||s.gaugeMask.isEmpty()){m=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);m.setRGB(0,0,-1);}else{m=picture(s.gaugeMask);maskAspect=(float)m.getWidth()/m.getHeight();}
        var data=encode(m);String loc="textures/workshop/readouts/"+StudioAreas.hash(data).substring(0,32)+".png";files.putIfAbsent("assets/"+ns+"/"+loc,data);mask=ns+":"+loc;}
      String plate=null;float plateAspect=0;
      if(s.gauge!=null&&s.gaugePlate!=null&&!s.gaugePlate.isEmpty()){var img=picture(s.gaugePlate);var data=encode(img);String loc="textures/workshop/readouts/"+StudioAreas.hash(data).substring(0,32)+".png";files.putIfAbsent("assets/"+ns+"/"+loc,data);plate=ns+":"+loc;plateAspect=(float)img.getWidth()/img.getHeight();}
      String symbolPath=null;float symbolAspect=0;
      if(s.symbol!=null){var img=picture(s.symbolPng);var data=encode(img);String loc="textures/workshop/readouts/"+StudioAreas.hash(data).substring(0,32)+".png";files.putIfAbsent("assets/"+ns+"/"+loc,data);symbolPath=ns+":"+loc;symbolAspect=img.getWidth()/(float)img.getHeight();}
      defs.add(
          new Surface(
              target,
              c,
              s.source,
              s.color,
              s.warning,
              s.low,
              s.glow,
              ns + ":" + path,
              (float) image.getWidth() / 10 / image.getHeight(), tiles.isEmpty() ? null : tiles,s.gauge,mask,maskAspect,plate,plateAspect,s.symbol,symbolPath,symbolAspect,DisplayLayers.publish(s.symbolStack,ns,files)));
    }
    if (!defs.isEmpty())
      NativeStudio.put(files, "assets/" + ns + "/workshop_displays/" + gun + ".json", defs);
  }
}
