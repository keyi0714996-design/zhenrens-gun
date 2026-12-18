package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Grouped Wavefront geometry. Pack original material images side by side at native resolution. */
final class StudioObj {
  record Face(String mat, List<int[]> corners) {}

  static int idx(String s, int n) throws IOException {
    int i = Integer.parseInt(s);
    i = i < 0 ? n + i : i - 1;
    if (i < 0 || i >= n) throw new IOException("OBJ 顶点/贴图索引越界");
    return i;
  }

  static Path relative(Path base, String name) throws IOException {
    Path p = base.resolve(name).normalize();
    if (!p.startsWith(base) || Path.of(name).isAbsolute())
      throw new IOException("请将 MTL 和贴图放在模型目录内");
    return p;
  }

  static double[] coordinates(String[] f, int n) throws IOException {
    if (f.length < n + 1) throw new IOException("OBJ 坐标不完整");
    double[] out = new double[n];
    for (int i = 0; i < n; i++) {
      out[i] = Double.parseDouble(f[i + 1]);
      if (!Double.isFinite(out[i]) || Math.abs(out[i]) > 100000)
        throw new IOException("OBJ 坐标超出范围");
    }
    return out;
  }

  static StudioModel.Asset read(String id,Path model,String override,double scale,StudioSource.Reader reader)
      throws IOException {
    Path base = model.toAbsolutePath().normalize().getParent();
    var positions = new ArrayList<double[]>();
    var normals = new ArrayList<double[]>();
    var uv = new ArrayList<double[]>();
    var groups = new LinkedHashMap<String, List<Face>>();
    var parents = new LinkedHashMap<String, String>();
    var matFiles = new HashMap<String, Path>();
    String group = "model", part = "", material = "";
    var used = new TreeSet<String>();
    int nfaces = 0;
    for (String l :
        new String(reader.read(model), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
      l = l.split("#", 2)[0].strip();
      if (l.isEmpty()) continue;
      var f = l.split("\\s+");
      var rest = l.substring(f[0].length()).strip();
      switch (f[0]) {
        case "v" -> {
          var v = coordinates(f, 3);
          for (int i = 0; i < 3; i++) v[i] *= scale;
          positions.add(v);
        }
        case "vn" -> normals.add(coordinates(f, 3));
        case "vt" -> uv.add(coordinates(f, 2));
        case "o" -> {
          part = rest;
          group = rest;
          if (!part.isEmpty()) {
            if (parents.containsKey(part) && !parents.get(part).isEmpty())
              throw new IOException("对象与子组重名：" + part);
            parents.put(part, "");
          }
        }
        case "g" -> {
          group = rest.isBlank() ? part : rest;
          if (!group.isBlank() && !group.equals(part)) {
            if (parents.containsKey(group) && !parents.get(group).equals(part))
              group = part + "__" + group;
            if (parents.containsKey(group) && !parents.get(group).equals(part))
              throw new IOException("组名冲突：" + group);
            parents.put(group, part);
          }
        }
        case "usemtl" -> material = rest;
        case "mtllib" -> {
          if (override.isBlank()) {
            Path mtl = relative(base, rest);
            String mat = "";
            for (String raw :
                new String(reader.read(mtl), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
              String line = raw.split("#", 2)[0].strip();
              String[] cmd = line.split("\\s+", 2);
              if (cmd.length != 2) continue;
              if (cmd[0].equals("newmtl")) mat = cmd[1];
              if (cmd[0].equals("map_Kd")) {
                if (cmd[1].startsWith("-")) throw new IOException("请先烘焙 MTL 的贴图变换");
                matFiles.put(mat, relative(mtl.getParent(), cmd[1]));
              }
            }
          }
        }
        case "f" -> {
          if (f.length < 4 || f.length > 5) throw new IOException("请先在建模工具把多边面分成三角面或四边面");
          var face = new ArrayList<int[]>();
          for (int j = 1; j < f.length; j++) {
            String[] c = f[j].split("/", -1);
            if (c.length < 2 || c[1].isBlank()) throw new IOException("OBJ 的面缺少 UV");
            face.add(
                new int[] {
                  idx(c[0], positions.size()),
                  idx(c[1], uv.size()),
                  c.length > 2 && !c[2].isBlank() ? idx(c[2], normals.size()) : -1
                });
          }
          groups
              .computeIfAbsent(group.isBlank() ? "model" : group, k -> new ArrayList<>())
              .add(new Face(material, face));
          used.add(material);
          if (++nfaces > 150000) throw new IOException("单个模型面数超过 150000");
        }
        case "l", "p", "surf", "curv" -> throw new IOException("OBJ 含未烘焙的曲线或非表面元素");
        default -> {}
      }
    }
    if (groups.isEmpty() || groups.size() > 256) throw new IOException("没有可导入的组或超出 256 组");
    if (!override.isBlank() && used.size() > 1)
      throw new IOException("此模型用了多种材质，请留空 PNG，并保留原 MTL 的各张贴图");
    var images = new LinkedHashMap<String, BufferedImage>();
    var offset = new HashMap<String, Integer>();
    int width = 0, height = 0;
    for (String mat : used) {
      var path = override.isBlank() ? matFiles.get(mat) : Path.of(override);
      if (path == null) throw new IOException("请为材质选择 PNG 或在 MTL 中声明 map_Kd：" + mat);
      var image = ImageIO.read(new ByteArrayInputStream(png(reader.read(path))));
      offset.put(mat, width);
      width += image.getWidth();
      height = Math.max(height, image.getHeight());
      if (width > 8192 || (long) width * height > 16777216) throw new IOException("原分辨率图集合并后过大");
      images.put(mat, image);
    }
    var atlas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    var graphics = atlas.createGraphics();
    try {
      graphics.setComposite(java.awt.AlphaComposite.Src);
      for (var en : images.entrySet())
        graphics.drawImage(en.getValue(), offset.get(en.getKey()), 0, null);
    } finally {
      graphics.dispose();
    }
    var out = new ByteArrayOutputStream();
    ImageIO.write(atlas, "png", out);
    var bones = new JsonArray();
    for (var groupName : parents.keySet())
      if (!groups.containsKey(groupName)) {
        var bone = obj("name", groupName, "pivot", new int[3]);
        if (!parents.get(groupName).isEmpty()) bone.addProperty("parent", parents.get(groupName));
        bones.add(bone);
      }
    for (var entry : groups.entrySet()) {
      var verts = new ArrayList<double[]>();
      var nrms = new ArrayList<double[]>();
      var uvs = new ArrayList<double[]>();
      var polys = new JsonArray();
      for (var f : entry.getValue()) {
        var poly = new JsonArray();
        var a = positions.get(f.corners.get(0)[0]);
        var b = positions.get(f.corners.get(1)[0]);
        var c = positions.get(f.corners.get(2)[0]);
        double x = b[0] - a[0],
            y = b[1] - a[1],
            z = b[2] - a[2],
            u = c[0] - a[0],
            v = c[1] - a[1],
            w = c[2] - a[2];
        var normal = new double[] {y * w - z * v, z * u - x * w, x * v - y * u};
        double len = Math.hypot(Math.hypot(normal[0], normal[1]), normal[2]);
        if (len < 1e-12) throw new IOException("OBJ 有退化面");
        for (int i = 0; i < 3; i++) normal[i] /= len;
        for (var p : f.corners) {
          int idx = verts.size();
          verts.add(positions.get(p[0]));
          nrms.add(p[2] < 0 ? normal : normals.get(p[2]));
          var uvp = uv.get(p[1]);
          var im = images.get(f.mat);
          if (used.size() > 1 && (uvp[0] < 0 || uvp[0] > 1 || uvp[1] < 0 || uvp[1] > 1))
            throw new IOException("多材质平铺 UV 请先烘焙为独立区域");
          uvs.add(
              new double[] {
                (offset.get(f.mat) + uvp[0] * im.getWidth()) / width,
                1 - (1 - uvp[1]) * im.getHeight() / height
              });
          poly.add(JSON.toJsonTree(new int[] {idx, idx, idx}));
        }
        polys.add(poly);
      }
      bones.add(
          obj(
              "name",
              entry.getKey(),
              "pivot",
              new int[3],
              "poly_mesh",
              obj(
                  "normalized_uvs",
                  true,
                  "positions",
                  verts,
                  "normals",
                  nrms,
                  "uvs",
                  uvs,
                  "polys",
                  polys)));
      if (!parents.getOrDefault(entry.getKey(), "").isBlank())
        bones
            .get(bones.size() - 1)
            .getAsJsonObject()
            .addProperty("parent", parents.get(entry.getKey()));
    }
    return new Asset(geo(id, width, height, bones), out.toByteArray());
  }
}
