package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import org.joml.Vector3d;

/** One native scope rail. Source-space points are expressed before the parent's bind rotation. */
public final class StudioRail {
  public String parent = "", front = "", rear = "";
  public double home = .5;
  public TreeMap<String, String> scopes =
      new TreeMap<>(); // explicit IDs and their authored locator names

  public double length() throws IOException {
    return new Vector3d(NativeStudio.position(front))
        .distance(new Vector3d(NativeStudio.position(rear)));
  }

  public double offset(double u) throws IOException {
    return (u - home) * length();
  }

  public void check() throws IOException {
    if (parent == null
        || parent.isBlank()
        || front == null
        || rear == null
        || !Double.isFinite(home)
        || home < 0
        || home > 1
        || scopes == null
        || scopes.isEmpty()
        || scopes.size() > 128) throw new IOException("选择父结构和至少一件允许安装的瞄具");
    double len = length();
    if (len < .05 || len > 128) throw new IOException("前后端必须分开，行程范围为 0.05–128 个模型像素");
    for (var e : scopes.entrySet())
      if (net.minecraft.resources.ResourceLocation.tryParse(e.getKey()) == null
          || e.getValue() == null
          || e.getValue().isBlank()) throw new IOException("无效瞄具或安装位置：" + e.getKey());
  }

  public void bake(JsonObject geo, JsonObject clips) throws IOException {
    check();
    var a = arr(arr(geo, "minecraft:geometry").get(0).getAsJsonObject(), "bones");
    var parts = new LinkedHashMap<String, JsonObject>();
    for (var v : a) {
      var b = v.getAsJsonObject();
      parts.put(text(b, "name", ""), b);
    }
    if (!parts.containsKey(parent)) throw new IOException("父结构不存在：" + parent);
    var targets = new TreeSet<>(scopes.values());
    targets.add("scope_pos");
    var pa = new Vector3d(NativeStudio.position(front));
    var pb = new Vector3d(NativeStudio.position(rear));
    var dir = new Vector3d(pb).sub(pa);
    var p = pa.lerp(pb, home);
    double[] rot = {
      Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z))),
      Math.toDegrees(Math.atan2(dir.x, dir.z)),
      0
    };
    for (String name : targets) {
      var visited = new HashSet<String>();
      String n = parent;
      while (!n.isBlank()) {
        if (!visited.add(n) || n.equals(name)) throw new IOException("挂点不能作为自己的父结构：" + name);
        var b = parts.get(n);
        if (b == null) throw new IOException("缺少父结构：" + n);
        n = text(b, "parent", "");
      }
      if (structural(parts, name)
          || (parts.containsKey(name) && parts.get(name).has("locators"))
          || List.of(
                  "thirdperson_hand",
                  "idle_view",
                  "iron_view",
                  "lefthand_pos",
                  "righthand_pos",
                  "flare",
                  "muzzle_pos")
              .contains(name)) throw new IOException("挂点被已有结构、镜头或握点占用：" + name);
      for (var clip : clips.entrySet()) {
        var bones = clip.getValue().getAsJsonObject().getAsJsonObject("bones");
        if (bones != null && bones.has(name)) throw new IOException("挂点已有动画，请保留作者轨道：" + name);
      }
    }
    for (String name : targets) {
      var b = parts.get(name);
      if (b == null) {
        b = new JsonObject();
        b.addProperty("name", name);
        a.add(b);
      }
      b.addProperty("parent", parent);
      b.add("pivot", JSON.toJsonTree(new double[] {p.x, p.y, p.z}));
      b.add("rotation", JSON.toJsonTree(rot));
    }
  }

  public void publish(JsonObject gun) throws IOException {
    StudioMount.section(gun,"RailInfo").add("Scope",JSON.toJsonTree(List.of(offset(0),offset(1))));
    StudioMount.section(gun,"AvailableAttachments").add("Scope",JSON.toJsonTree(scopes.keySet()));
  }
}
