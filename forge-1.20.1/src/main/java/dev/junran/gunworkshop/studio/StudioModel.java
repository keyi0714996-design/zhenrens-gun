package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/**
 * Convert author coordinates once; the hierarchy and per-face UVs remain independent of gameplay
 * settings.
 */
public final class StudioModel {
  static boolean structural(Map<String, JsonObject> bones, String name) {
    var b = bones.get(name);
    return b != null
        && (!arr(b, "cubes").isEmpty()
            || b.has("poly_mesh")
            || Arrays.stream(vec(b, "rotation")).anyMatch(v -> v != 0)
            || bones.values().stream().anyMatch(child -> name.equals(text(child, "parent", ""))));
  }

  public static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
  static final List<String> FACES = List.of("north", "south", "east", "west", "up", "down");

  public record Asset(JsonObject geo, byte[] png, Map<String,String> cubeNames, EmbeddedClips.Catalog embedded) {
    Asset(JsonObject geo,byte[] png){this(geo,png,Map.of());}
    Asset(JsonObject geo,byte[] png,Map<String,String> cubeNames){this(geo,png,cubeNames,EmbeddedClips.EMPTY);}
  }

  public static JsonObject obj(Object... pairs) {
    var o = new JsonObject();
    for (int i = 0; i < pairs.length; i += 2)
      o.add((String) pairs[i], JSON.toJsonTree(pairs[i + 1]));
    return o;
  }

  public static String text(JsonObject o, String k, String d) {
    return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : d;
  }

  public static JsonArray arr(JsonObject o, String k) {
    return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
  }

  static double[] vec(JsonObject o, String k) {
    var a = arr(o, k);
    if (a.isEmpty()) return new double[3];
    if (a.size() != 3) throw new IllegalArgumentException(k + " 不是三维坐标");
    var p = new double[3];
    for (int i = 0; i < 3; i++) {
      p[i] = a.get(i).getAsDouble();
      if (!Double.isFinite(p[i]) || Math.abs(p[i]) > 100000)
        throw new IllegalArgumentException(k + " 坐标超出范围");
    }
    return p;
  }

  static byte[] bytes(Path p) throws IOException {
    if (!Files.isRegularFile(p) || Files.size(p) > 32L * 1024 * 1024)
      throw new IOException("文件不存在或超过 32 MiB：" + p.getFileName());
    return Files.readAllBytes(p);
  }

  static byte[] png(byte[] data) throws IOException {
    if (data.length < 24 || java.nio.ByteBuffer.wrap(data).getLong() != 0x89504e470d0a1a0aL)
      throw new IOException("请选择 PNG 贴图");
    var h = java.nio.ByteBuffer.wrap(data);
    int w = h.getInt(16), t = h.getInt(20);
    if (w < 1 || t < 1 || w > 8192 || t > 8192 || (long) w * t > 16777216)
      throw new IOException("贴图尺寸超过限制");
    if (ImageIO.read(new ByteArrayInputStream(data)) == null) throw new IOException("PNG 无法解码");
    return data;
  }

  static byte[] defaultTexture() throws IOException {
    var img = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < 32; y++)
      for (int x = 0; x < 64; x++)
        img.setRGB(
            x,
            y,
            y >= 17 && x < 20 ? 0xff795b43 : ((x / 5 + y / 4) % 6 == 0 ? 0xffa9b8c1 : 0xff536675));
    var b = new ByteArrayOutputStream();
    ImageIO.write(img, "png", b);
    return b.toByteArray();
  }

  static JsonObject geo(String id, int w, int h, JsonArray bones) {
    return obj(
        "format_version",
        "1.12.0",
        "minecraft:geometry",
        List.of(
            obj(
                "description",
                obj(
                    "identifier",
                    "geometry." + id,
                    "texture_width",
                    w,
                    "texture_height",
                    h,
                    "visible_bounds_width",
                    8,
                    "visible_bounds_height",
                    8,
                    "visible_bounds_offset",
                    List.of(0, 0, 0)),
                "bones",
                bones)));
  }

  static JsonObject cube(int[] o, int[] s, int[] uv) {
    return obj("origin", o, "size", s, "uv", uv);
  }

  static Asset starter(String id) throws IOException {
    var bones = new JsonArray();
    bones.add(obj("name", "gun", "pivot", new int[3]));
    bones.add(
        obj(
            "name",
            "body",
            "parent",
            "gun",
            "pivot",
            new int[3],
            "cubes",
            List.of(cube(new int[] {-1, 2, -9}, new int[] {2, 3, 11}, new int[] {0, 0}))));
    bones.add(
        obj(
            "name",
            "grip",
            "parent",
            "gun",
            "pivot",
            new int[3],
            "cubes",
            List.of(cube(new int[] {-1, -3, 0}, new int[] {2, 5, 3}, new int[] {0, 17}))));
    bones.add(
        obj(
            "name",
            "slide",
            "parent",
            "gun",
            "pivot",
            new int[] {0, 4, 0},
            "cubes",
            List.of(cube(new int[] {-1, 5, -8}, new int[] {2, 1, 9}, new int[] {30, 0}))));
    return new Asset(geo(id, 64, 32, bones), defaultTexture());
  }

  static Asset read(String id, String model, String texture, boolean externalAnim, double objScale)
      throws IOException {
    return read(id,model,texture,externalAnim,objScale,StudioModel::bytes);
  }

  static Asset read(String id,String model,String texture,boolean externalAnim,double objScale,
      StudioSource.Reader reader)throws IOException {
    if (model.isBlank()) {
      var a = starter(id);
      return texture.isBlank() ? a : new Asset(a.geo, png(reader.read(Path.of(texture))));
    }
    Path p = Path.of(model);
    var n = p.getFileName().toString().toLowerCase(Locale.ROOT);
    if (n.endsWith(".obj")) return StudioObj.read(id, p, texture, objScale,reader);
    var o =
        JsonParser.parseString(new String(reader.read(p), java.nio.charset.StandardCharsets.UTF_8))
            .getAsJsonObject();
    byte[] tex = null;
    JsonObject g;
    Map<String,String> cubeNames=Map.of();
    var embedded=EmbeddedClips.EMPTY;
    if (n.endsWith(".bbmodel")) {
      var bb = new BB(o);
      var atlas=arr(o,"textures").size()>1?new StudioBlockbenchAtlas(o,p,reader):null;
      g = bb.convert(id,atlas);
      cubeNames=Map.copyOf(bb.cubeNames);
      if(!externalAnim) embedded=EmbeddedClips.inspect(o,bb.boneIds);
      if(atlas!=null)return new Asset(g,atlas.texture(texture,reader),cubeNames,embedded);
      if(texture.isBlank())tex=bbTexture(bb.texture,p,reader);
    } else if (n.endsWith(".geo.json")) {
      g = o;
      if (arr(g, "minecraft:geometry").size() != 1) throw new IOException("请导出单一 Bedrock 几何体");
    } else throw new IOException("支持 .bbmodel、.geo.json 和 .obj");
    if (!texture.isBlank()) tex = png(reader.read(Path.of(texture)));
    if (tex == null) throw new IOException("请选择模型对应的 PNG");
    return new Asset(g, tex, cubeNames,embedded);
  }

  static byte[] bbTexture(JsonObject t,Path model,StudioSource.Reader reader)throws IOException{
    String name=text(t,"name","未命名贴图"),v=text(t,"source","");
    try{
      if(v.startsWith("data:image/png;base64,"))return png(Base64.getDecoder().decode(v.substring(v.indexOf(',')+1)));
      String relative=text(t,"relative_path","");
      if(relative.isBlank()||Path.of(relative).isAbsolute())throw new IOException("请把 PNG 放在模型目录并在 Blockbench 保存为相对路径，或内嵌到模型");
      var folder=model.toAbsolutePath().normalize().getParent();
      var linked=folder.resolve(relative).normalize();
      if(!linked.startsWith(folder))throw new IOException("外链 PNG 必须位于模型目录内");
      return png(reader.read(linked));
    }catch(IOException|IllegalArgumentException e){
      throw new IOException("无法读取 Blockbench 贴图「"+name+"」："+Objects.toString(e.getMessage(),"格式错误"),e);
    }
  }

  static class BB {
    final JsonObject project, texture;
    final Map<String, JsonObject> elems = new LinkedHashMap<>(), groups = new HashMap<>();
    final Set<String> visited = new HashSet<>(), names = new HashSet<>();
    final JsonArray bones = new JsonArray();
    final Map<String,String> cubeNames=new HashMap<>();
    final Map<String,String> boneIds=new HashMap<>();
    int serial;

    BB(JsonObject p) throws IOException {
      project = p;
      var t = arr(p, "textures");
      if (t.isEmpty()) throw new IOException("Blockbench 模型缺少贴图");
      texture = t.get(0).getAsJsonObject();
      for (var v : arr(p, "elements")) put(elems, v.getAsJsonObject());
      for (var v : arr(p, "groups")) put(groups, v.getAsJsonObject());
    }

    void put(Map<String, JsonObject> m, JsonObject o) throws IOException {
      String k = text(o, "uuid", "");
      if (k.isBlank() || m.put(k, o) != null) throw new IOException("模型含缺失或重复的 UUID");
    }

    String boneName(String n) throws IOException {
      if (n.isBlank() || n.length() > 120 || !names.add(n)) throw new IOException("骨骼名为空或重复：" + n);
      return n;
    }

    JsonObject bone(String name, String parent, JsonObject o) throws IOException {
      var piv = vec(o, "origin");
      piv[0] *= -1;
      var rot = vec(o, "rotation");
      rot[0] *= -1;
      rot[1] *= -1;
      var b = obj("name", boneName(name), "pivot", piv, "rotation", rot, "cubes", new JsonArray());
      if (parent != null) b.addProperty("parent", parent);
      bones.add(b);
      return b;
    }

    JsonObject convert(String id,StudioBlockbenchAtlas atlas) throws IOException {
      var r = project.getAsJsonObject("resolution");
      int
          w =
              atlas!=null?atlas.width:texture.has("uv_width")
                  ? texture.get("uv_width").getAsInt()
                  : r.get("width").getAsInt(),
          h =
              atlas!=null?atlas.height:texture.has("uv_height")
                  ? texture.get("uv_height").getAsInt()
                  : r.get("height").getAsInt();
      if (w < 1 || h < 1) throw new IOException("无效 UV 尺寸");
      JsonObject loose = null;
      for (var v : arr(project, "outliner")) {
        if (v.isJsonPrimitive() && loose == null)
          loose = bone("workshop_loose", null, new JsonObject());
        visit(v, v.isJsonPrimitive() ? loose : null, 0,atlas);
      }
      if (!visited.containsAll(elems.keySet())) throw new IOException("有未归入骨架的元素");
      return geo(id, w, h, bones);
    }

    void visit(JsonElement el, JsonObject parent, int depth,StudioBlockbenchAtlas atlas) throws IOException {
      if (depth > 128) throw new IOException("模型骨架过深");
      if (el.isJsonObject()) {
        var node = el.getAsJsonObject();
        String key = text(node, "uuid", "");
        if (!visited.add(key)) throw new IOException("骨架重复引用 " + key);
        var data = groups.getOrDefault(key, node);
        if (data.has("export") && !data.get("export").getAsBoolean())
          throw new IOException("请先从副本移除不导出的组");
        var b =
            bone(
                text(data, "name", "group_" + (++serial)),
                parent == null ? null : text(parent, "name", ""),
                data);
        boneIds.put(key,text(b,"name",""));
        for (var c : arr(node, "children")) visit(c, b, depth + 1,atlas);
        return;
      }
      var k = el.getAsString();
      var o = elems.get(k);
      if (o == null || !visited.add(k)) throw new IOException("元素缺失或重复：" + k);
      if (o.has("export") && !o.get("export").getAsBoolean()) return;
      String type = text(o, "type", "cube");
      if (type.equals("locator")) {
        var loc = o.deepCopy();
        loc.add("origin", JSON.toJsonTree(vec(o, "position")));
        bone(text(o, "name", "locator_" + (++serial)), text(parent, "name", ""), loc);
        return;
      }
      if (!type.equals("cube")) throw new IOException("BB 元素类型 " + type + "：请将网格导出为 OBJ，避免丢面");
      var from = vec(o, "from");
      var to = vec(o, "to");
      var s = new double[] {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
      from[0] = -to[0];
      var rot = vec(o, "rotation");
      rot[0] *= -1;
      rot[1] *= -1;
      var piv = vec(o, "origin");
      piv[0] *= -1;
      var c = obj("origin", from, "size", s, "pivot", piv, "rotation", rot);
      if (o.has("inflate")) c.add("inflate", o.get("inflate"));
      if (o.has("mirror_uv")) c.add("mirror", o.get("mirror_uv"));
      var meta=project.getAsJsonObject("meta");
      boolean box=o.has("box_uv")?o.get("box_uv").getAsBoolean():
          project.has("box_uv")?project.get("box_uv").getAsBoolean():
          meta!=null&&meta.has("box_uv")&&meta.get("box_uv").getAsBoolean();
      var raw=o.getAsJsonObject("faces");
      String displayName=text(o,"name","");
      if (box) {
        c.add("uv", o.has("uv_offset") ? o.get("uv_offset") : JSON.toJsonTree(new int[] {0, 0}));
        if(atlas!=null){
          var faces=StudioSizing.boxFaces(c,parent,s);
          for(String f:FACES){
            var source=raw==null?null:raw.getAsJsonObject(f);
            if(source!=null&&source.has("texture")&&source.get("texture").isJsonNull())faces.remove(f);
            else atlas.map(faces.getAsJsonObject(f),source,displayName,f);
          }
          c.add("uv",faces);
          c.remove("mirror"); // Box expansion already incorporated mirroring.
        }
      } else {
        var faces = new JsonObject();
        for (String f : FACES) {
          if (raw == null || !raw.has(f)) continue;
          var face = raw.getAsJsonObject(f);
          if (face.has("texture") && face.get("texture").isJsonNull()) continue;
          var u = arr(face, "uv");
          if (u.size() != 4) throw new IOException("方块面缺少 UV");
          double x = u.get(0).getAsDouble(),
              y = u.get(1).getAsDouble(),
              dx = u.get(2).getAsDouble() - x,
              dy = u.get(3).getAsDouble() - y;
          if (f.equals("up") || f.equals("down")) {
            x += dx;
            y += dy;
            dx = -dx;
            dy = -dy;
          }
          var dst = obj("uv", new double[] {x, y}, "uv_size", new double[] {dx, dy});
          if (face.has("rotation")) dst.add("uv_rotation", face.get("rotation"));
          if(atlas!=null)atlas.map(dst,face,displayName,f);
          faces.add(f, dst);
        }
        c.add("uv", faces);
      }
      var members=parent.getAsJsonArray("cubes");
      if(!displayName.isBlank())cubeNames.put("c:"+text(parent,"name","")+"/cube/"+members.size(),displayName);
      members.add(c);
    }
  }
}
