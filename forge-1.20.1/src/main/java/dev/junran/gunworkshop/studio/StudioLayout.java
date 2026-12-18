package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Orthographic layout of the source bind pose, shared by all three socket views. */
public final class StudioLayout {
  public record Face(String part, String key, Vector3d[] v, double[][] uv, int color) {}

  final String signature;

  public int faceCount() {
    return faces.size();
  }

  public Vector3d center() {
    return new Vector3d(lo).add(hi).mul(.5);
  }

  public Vector3d extent() {
    return new Vector3d(hi).sub(lo);
  }

  /** Frame the visible source faces; camera helpers and unmounted variants do not contribute. */
  public Vector3d[] visibleBounds(Set<String> hiddenTrees,Set<String> helperFaces){
    var low=new Vector3d(Double.POSITIVE_INFINITY);var high=new Vector3d(Double.NEGATIVE_INFINITY);var visible=new HashSet<String>();
    for(String name:bones.keySet()){if(helperFaces.contains(name))continue;String b=name;while(!b.isEmpty()&&!hiddenTrees.contains(b))b=text(bones.get(b),"parent","");if(b.isEmpty())visible.add(name);}
    for(var f:faces)if(visible.contains(f.part))for(var v:f.v){low.min(v);high.max(v);}if(!low.isFinite())return new Vector3d[]{center(),extent()};return new Vector3d[]{new Vector3d(low).add(high).mul(.5),high.sub(low)};
  }
  public String part(int face) {
    return faces.get(face).part();
  }

  public String faceKey(int face) {
    return faces.get(face).key();
  }

  public String member(StudioAreas.Mode mode, int face) {
    return StudioAreas.member(mode, faces.get(face));
  }

  final List<Face> faces = new ArrayList<>();
  private Map<String,List<Face>> contactFaces;
  public List<Face> facesOf(String part){if(contactFaces==null){contactFaces=new HashMap<>();for(var f:faces)contactFaces.computeIfAbsent(f.part,k->new ArrayList<>()).add(f);}return contactFaces.getOrDefault(part,List.of());}
  final Map<String, Matrix4d> frames = new HashMap<>();
  final Map<String, JsonObject> bones = new LinkedHashMap<>();
  final Map<String,String> cubeNames;
  public Map<String,JsonObject> sourceBones(){return Collections.unmodifiableMap(bones);}
  public String cubeName(String key,String fallback){return cubeNames.getOrDefault(key,fallback);}
  public Matrix4d bindFrame(String part){var frame=frames.get(part);return frame==null?null:new Matrix4d(frame);}

  final Vector3d lo = new Vector3d(Double.POSITIVE_INFINITY),
      hi = new Vector3d(Double.NEGATIVE_INFINITY);
  final BufferedImage tex;
  final StudioModel.Asset source;
  final int tw, th;

  static Matrix4d rotate(Matrix4d m, JsonObject o) {
    var p = vec(o, "pivot");
    var r = vec(o, "rotation");
    return m.translate(p[0], p[1], p[2])
        .rotateZYX(Math.toRadians(-r[2]), Math.toRadians(r[1]), Math.toRadians(-r[0]))
        .translate(-p[0], -p[1], -p[2]);
  }

  Matrix4d frame(String name, Set<String> history) throws IOException {
    if (frames.containsKey(name)) return frames.get(name);
    if (!history.add(name) || history.size() > 128) throw new IOException("骨架循环或过深");
    var b = bones.get(name);
    if (b == null) throw new IOException("找不到分件：" + name);
    var parent = text(b, "parent", "");
    var m = parent.isBlank() ? new Matrix4d() : new Matrix4d(frame(parent, history));
    rotate(m, b);
    frames.put(name, m);
    return m;
  }

  public static StudioLayout read(String model, String texture, String animation, double scale)
      throws IOException {
    return new StudioLayout(
        StudioModel.read("layout", model, texture, !animation.isBlank(), scale));
  }

  public static StudioLayout read(java.nio.file.Path game,String pack,String model,String texture,String animation,double scale)throws IOException{
    return new StudioLayout(StudioSource.model(game,pack,"layout",model,texture,!animation.isBlank(),scale));
  }

  void face(String part, String key, Vector3d[] verts, double[][] uv) throws IOException {
    if (faces.size() > 180000) throw new IOException("模型太大，不能预览");
    boolean surface = false;
    for (int i = 1; i + 1 < verts.length; i++)
      if (new Vector3d(verts[i])
              .sub(verts[0])
              .cross(new Vector3d(verts[i + 1]).sub(verts[0]))
              .lengthSquared()
          > 1e-22) {
        surface = true;
        break;
      }
    if (!surface) return;
    for (var v : verts) {
      if (!v.isFinite()) throw new IOException("分件坐标无效");
      lo.min(v);
      hi.max(v);
    }
    double u = 0, t = 0;
    for (var p : uv) {
      if (!Double.isFinite(p[0]) || !Double.isFinite(p[1])) throw new IOException("模型 UV 无效");
      u += p[0];
      t += p[1];
    }
    faces.add(new Face(part, key, verts, uv, color(u / uv.length, t / uv.length)));
  }

  int color(double u, double v) {
    return tex.getRGB(
            net.minecraft.util.Mth.clamp((int) (u * tex.getWidth()), 0, tex.getWidth() - 1),
            net.minecraft.util.Mth.clamp((int) (v * tex.getHeight()), 0, tex.getHeight() - 1))
        & 0xffffff;
  }

  public static StudioLayout attachment(JsonObject model,byte[] png)throws IOException{return new StudioLayout(new StudioModel.Asset(model,png));}
  // Lightweight projected view. Its source face identities and camera are independent of grouping.
  StudioLayout(StudioLayout source){tex=source.tex;tw=source.tw;th=source.th;signature=source.signature;cubeNames=source.cubeNames;this.source=source.source;}
  public StudioLayout compareBounds(StudioLayout other,boolean original){
    var view=new StudioLayout(this);view.faces.addAll(original?faces:other.faces);
    view.lo.set(lo).min(other.lo);view.hi.set(hi).max(other.hi);return view;
  }
  public double[] dragDelta(int view,int w,int h,double dx,double dy){
    var a=axes(view);double s=extent(view,w,h);var v=new double[3];v[a[0]]=(view>=3?-dx:dx)/s;v[a[1]]=-dy/s;return v;
  }

  StudioLayout(StudioModel.Asset a) throws IOException {
    this(a, ImageIO.read(new ByteArrayInputStream(a.png())));
  }
  StudioLayout(StudioModel.Asset a, BufferedImage tex) throws IOException {
    this(a,tex,false);
  }
  StudioLayout(StudioModel.Asset a, BufferedImage tex,boolean legacyBoxUv) throws IOException {
    source=a;
    cubeNames=a.cubeNames();
    this.tex=tex;
    var g = a.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    var desc = g.getAsJsonObject("description");
    tw = desc.get("texture_width").getAsInt();
    th = desc.get("texture_height").getAsInt();
    signature =
        StudioAreas.hash(
            (tw + "/" + th + "/" + tex.getWidth() + "/" + tex.getHeight() + "/" + arr(g, "bones"))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    for (var be : arr(g, "bones")) {
      var b = be.getAsJsonObject();
      if (bones.put(text(b, "name", ""), b) != null) throw new IOException("重名分件");
    }
    for (String name : bones.keySet()) {
      var b = bones.get(name);
      var m = frame(name, new HashSet<>());
      int cubeIndex = -1;
      for (var ce : arr(b, "cubes")) {
        cubeIndex++;
        var c = ce.getAsJsonObject();
        var o = vec(c, "origin");
        var z = vec(c, "size");
        var cm = rotate(new Matrix4d(m), c);
        var vs = new Vector3d[8];
        double pad = c.has("inflate") ? c.get("inflate").getAsDouble() : b.has("inflate")?b.get("inflate").getAsDouble():0;
        for (int i = 0; i < 8; i++)
          vs[i] =
              cm.transformPosition(
                  new Vector3d(
                      o[0] + ((i & 1) == 0 ? -pad : z[0] + pad),
                      o[1] + ((i & 2) == 0 ? -pad : z[1] + pad),
                      o[2] + ((i & 4) == 0 ? -pad : z[2] + pad)));
        int[][] sides = {
          {0, 2, 3, 1}, {4, 5, 7, 6}, {1, 3, 7, 5}, {0, 4, 6, 2}, {2, 6, 7, 3}, {0, 1, 5, 4}
        };
        for (int i = 0; i < 6; i++) {
          var uv = legacyBoxUv && c.has("uv") && c.get("uv").isJsonArray()
            ? StudioSizing.legacyBoxUV(c,b,z,i,tw,th) : StudioAreas.cubeUV(c, b, z, i, tw, th);
          if (uv == null) continue;
          var f = new Vector3d[4];
          for (int h = 0; h < 4; h++) f[h] = vs[sides[i][h]];
          face(name, name + "/cube/" + cubeIndex + "/" + FACES.get(i), f, uv);
        }
      }
      var mesh = b.getAsJsonObject("poly_mesh");
      if (mesh != null) {
        var positions = arr(mesh, "positions");
        var uv = arr(mesh, "uvs");
        var polys = mesh.get("polys");
        if (polys == null || !polys.isJsonArray()) throw new IOException("此网格使用特殊索引格式，无法预览");
        int polyIndex = -1;
        for (var pe : polys.getAsJsonArray()) {
          polyIndex++;
          var poly = pe.getAsJsonArray();
          var f = new Vector3d[poly.size()];
          var mapped = new double[poly.size()][2];
          boolean norm = mesh.has("normalized_uvs") && mesh.get("normalized_uvs").getAsBoolean();
          for (int i = 0; i < f.length; i++) {
            var indices = poly.get(i).getAsJsonArray();
            var pos = positions.get(indices.get(0).getAsInt()).getAsJsonArray();
            f[i] =
                m.transformPosition(
                    new Vector3d(
                        pos.get(0).getAsDouble(),
                        pos.get(1).getAsDouble(),
                        pos.get(2).getAsDouble()));
            var t = uv.get(indices.get(2).getAsInt()).getAsJsonArray();
            mapped[i][0] = t.get(0).getAsDouble() / (norm ? 1 : tw);
            mapped[i][1] = 1 - t.get(1).getAsDouble() / (norm ? 1 : th);
          }
          face(name, name + "/mesh/" + polyIndex, f, mapped);
        }
      }
    }
    if (faces.isEmpty()) throw new IOException("没有可预览的面");
  }

  public String coordinate(String target, String stored, int slot) throws IOException {
    if (!stored.isBlank()) return stored;
    String[] defaults = {"righthand_pos", "lefthand_pos", "flare"};
    if (target.isBlank()) target = defaults[slot];
    if (!bones.containsKey(target)) return new String[] {"0,0,1", "0,1,-3", "0,4,-9"}[slot];
    var p = vec(bones.get(target), "pivot");
    return format(new Vector3d(p[0], p[1], p[2]));
  }

  public static String format(Vector3d v) {
    return String.format(Locale.ROOT, "%.3f,%.3f,%.3f", v.x, v.y, v.z);
  }

  Matrix4d port(String target, int slot) throws IOException {
    if (target.isBlank()) {
      String k = new String[] {"righthand_pos", "lefthand_pos", "flare"}[slot];
      if (bones.containsKey(k)) target = k;
      else
        target =
            bones.containsKey("gun")
                ? "gun"
                : bones.keySet().stream()
                    .filter(n -> !bones.get(n).has("parent"))
                    .findFirst()
                    .orElseThrow();
    }
    return frame(target, new HashSet<>());
  }

  static int[] axes(int view) {
    return switch (view % 3) {
      case 0 -> new int[] {2, 1, 0};
      case 1 -> new int[] {0, 1, 2};
      default -> new int[] {0, 2, 1};
    };
  }

  double extent(int view, int w, int h) {
    int[] a = axes(view);
    return Math.min(
        (w - 16d) / Math.max(1, hi.get(a[0]) - lo.get(a[0])),
        (h - 16d) / Math.max(1, hi.get(a[1]) - lo.get(a[1])));
  }

  public double[] screen(Vector3d p, int view, int w, int h) {
    int[] a = axes(view);
    double s = extent(view, w, h);
    return new double[] {
      w * .5 + (view >= 3 ? -1 : 1) * (p.get(a[0]) - (hi.get(a[0]) + lo.get(a[0])) * .5) * s,
      h * .5 - (p.get(a[1]) - (hi.get(a[1]) + lo.get(a[1])) * .5) * s
    };
  }

  /** Inverse orthographic projection on the plane through the current marker. */
  public Vector3d atDepth(Vector3d previous,int view,int w,int h,double x,double y){
    var a=axes(view);var result=new Vector3d(previous);double scale=extent(view,w,h);
    result.setComponent(a[0],(view>=3?-1:1)*(x-w*.5)/scale+(lo.get(a[0])+hi.get(a[0]))*.5);
    result.setComponent(a[1],(h*.5-y)/scale+(lo.get(a[1])+hi.get(a[1]))*.5);
    return result;
  }

  public Vector3d bonePosition(String bone)throws IOException{
    return frame(bone,new HashSet<>()).transformPosition(new Vector3d(pivot(bone)));
  }

  public double[] mark(String target, String coordinate, int slot, int view, int w, int h)
      throws IOException {
    double[] p = NativeStudio.position(coordinate);
    return screen(port(target, slot).transformPosition(new Vector3d(p[0], p[1], p[2])), view, w, h);
  }

  public String at(
      String target, String coordinate, int slot, int view, int w, int h, double x, double y)
      throws IOException {
    int[] a = axes(view);
    var matrix = port(target, slot);
    var orig = NativeStudio.position(coordinate);
    var p = matrix.transformPosition(new Vector3d(orig[0], orig[1], orig[2]));
    double s = extent(view, w, h);
    p.setComponent(
        a[0], (view >= 3 ? -1 : 1) * (x - w * .5) / s + (hi.get(a[0]) + lo.get(a[0])) * .5);
    p.setComponent(a[1], (h * .5 - y) / s + (hi.get(a[1]) + lo.get(a[1])) * .5);
    return format(new Matrix4d(matrix).invert().transformPosition(p));
  }

  public String rootPart() { return bones.containsKey("gun")?"gun":bones.keySet().stream().filter(n->!bones.get(n).has("parent")).findFirst().orElseThrow(); }

  public String reparent(String from,String to,String point) throws IOException {
    var world=port(from,0).transformPosition(new Vector3d(NativeStudio.position(point)));
    return format(new Matrix4d(port(to,0)).invert().transformPosition(world));
  }

  /** Pick the foremost surface, then undo its bind transform so a contact follows the animated part. */
  public record Surface(String part,String face,double[] point){}
  public Vector3d modelPoint(Surface s) { return frames.get(s.part()).transformPosition(new Vector3d(s.point())); }
  public Surface surface(int view,int w,int h,double x,double y)throws IOException{
    int depth=axes(view)[2]; double best=Double.NEGATIVE_INFINITY; Face selected=null; Vector3d point=null;
    for(var f:faces)for(int i=1;i+1<f.v.length;i++){
      var va=f.v[0];var vb=f.v[i];var vc=f.v[i+1];var a=screen(va,view,w,h);var b=screen(vb,view,w,h);var c=screen(vc,view,w,h);
      double bx=b[0]-a[0],by=b[1]-a[1],cx=c[0]-a[0],cy=c[1]-a[1],det=bx*cy-by*cx;if(Math.abs(det)<1e-8)continue;
      double u=((x-a[0])*cy-(y-a[1])*cx)/det,v=(bx*(y-a[1])-by*(x-a[0]))/det;
      if(u < -1e-7||v < -1e-7||u+v>1+1e-7)continue;
      var q=new Vector3d(va).mul(1-u-v).fma(u,vb).fma(v,vc);double z=view>=3?-q.get(depth):q.get(depth);if(z>=best){selected=f;best=z;point=q;}
    }
    if(selected==null)throw new IOException("请点在模型表面，空白处不能作为握点");
    new Matrix4d(frames.get(selected.part)).invert().transformPosition(point);
    return new Surface(selected.part,selected.key,new double[]{point.x,point.y,point.z});
  }
  public double[] pivot(String bone)throws IOException{if(!bones.containsKey(bone))throw new IOException("找不到表面分件："+bone);return vec(bones.get(bone),"pivot");}
  public boolean authored(int slot) {
    return structural(bones, new String[] {"righthand_pos", "lefthand_pos", "flare"}[slot])
        || slot == 0 && structural(bones, "thirdperson_hand")
        || slot == 2 && structural(bones, "muzzle_pos");
  }

  public int[] draw(int view, int w, int h) { return draw(view,w,h,false); }

  public int[] icon(int view, int w, int h) { return draw(view,w,h,true); }

  private int[] draw(int view, int w, int h, boolean transparent) {
    int axis = axes(view)[2];
    var sorted = new ArrayList<>(faces);
    sorted.sort(
        Comparator.comparingDouble(
            f -> {
              double n = 0;
              for (var p : f.v) n += p.get(axis);
              return (view>=3?-n:n) / f.v.length;
            }));
    var img = new BufferedImage(w, h, transparent?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
    var g = img.createGraphics();
    try {
      if(!transparent){
      g.setColor(new Color(0x17232a));
      g.fillRect(0, 0, w, h);
      g.setColor(new Color(0x24353e));
      for (int i = 0; i < w; i += 16) g.drawLine(i, 0, i, h);
      for (int i = 0; i < h; i += 16) g.drawLine(0, i, w, i);
      }
      g.setStroke(new BasicStroke(1));
      for (var f : sorted) {
        var poly = new Polygon();
        for (var v : f.v) {
          var p = screen(v, view, w, h);
          poly.addPoint((int) Math.round(p[0]), (int) Math.round(p[1]));
        }
        g.setColor(new Color(f.color));
        g.fillPolygon(poly);
        if(!transparent){g.setColor(new Color(0x34434b));g.drawPolygon(poly);}
      }
    } finally {
      g.dispose();
    }
    return img.getRGB(0, 0, w, h, null, 0, w);
  }
}
