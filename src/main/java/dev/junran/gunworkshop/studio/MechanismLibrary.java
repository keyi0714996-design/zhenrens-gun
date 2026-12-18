package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.JSON;

import com.google.gson.*;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Personal mechanism assets: publish the motion and its independent library copy at one recoverable
 * save boundary.
 */
public final class MechanismLibrary {
  public record Part(String key, String name, String role) {}

  public record Asset(
      String uid,
      String pack,
      String gun,
      String weapon,
      String family,
      List<Part> parts,
      StudioMotion.Clip motion) {
    public String label() {
      return motion.libraryTitle == null || motion.libraryTitle.isBlank()
          ? motion.id
          : motion.libraryTitle;
    }

    public String origin() {
      return pack + " / " + weapon;
    }
  }

  public record Catalog(List<Asset> assets, List<String> problems) {}

  static final class Shelf {
    int version = 1;
    String motionHash = "";
    TreeMap<String, Asset> assets = new TreeMap<>();
  }

  static Path dir(Path game) {
    return NativeStudio.root(game).resolve("library/mechanisms");
  }

  static boolean reserved(String key) {
    if(key.startsWith("ws_axis_basis_")||key.startsWith("ws_axis_return_"))return true;
    String s = key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    return s.equals("thirdpersonhand") || s.equals("camera")
        || s.equals("idleview")
        || s.equals("ironview")
        || s.contains("lefthand")
        || s.contains("righthand")
        || s.contains("leftarm")
        || s.contains("rightarm");
  }

  public static List<Part> targets(StudioMotion.Editor e) {
    var out = new ArrayList<Part>();
    for (var id : e.bones)
      if (!reserved(id)) out.add(e.structureParts.getOrDefault(id, new Part(id, id, "")));
    out.sort(
        Comparator.comparing((Part p) -> p.role.isEmpty())
            .thenComparing(Part::name)
            .thenComparing(Part::key));
    return out;
  }

  static boolean eligible(StudioMotion.Clip c, Map<String, Part> roles) {
    return c != null
        && c.template == null
        && c.palms.isEmpty()
        && (c.mechanism || !c.bones.isEmpty() && roles.keySet().containsAll(c.bones.keySet()))
        && PartEffects.parts(c).stream().noneMatch(MechanismLibrary::reserved);
  }

  public static boolean recordable(StudioMotion.Editor e, StudioMotion.Clip c) {
    return eligible(c, e.structureParts);
  }

  static String uid(StudioMotion.Clip c) {
    return c.mechanismId == null || c.mechanismId.isEmpty() ? "legacy_" + c.id : c.mechanismId;
  }

  static Asset snapshot(StudioMotion.Editor e, StudioMotion.Clip c) {
    var copy = JSON.fromJson(JSON.toJsonTree(c), StudioMotion.Clip.class);
    copy.follows.clear(); // A personal mechanism asset contains part motion, not a hand/attachment from the source gun.
    String key = uid(c);
    var list =
        PartEffects.parts(c).stream()
            .map(n -> e.structureParts.getOrDefault(n, new Part(n, n, "")))
            .toList();
    return new Asset(
        key,
        e.d.pack,
        e.d.id,
        e.d.name,
        e.d.authorFamily == null ? e.d.kind.name() : e.d.authorFamily.label,
        list,
        copy);
  }

  static String text(byte[] data) {
    return new String(data, StandardCharsets.UTF_8);
  }

  public static byte[] bytes(Object o) {
    return JSON.toJson(o).getBytes(StandardCharsets.UTF_8);
  }

  static Shelf shelf(Path f) throws IOException {
    if (!Files.exists(f, LinkOption.NOFOLLOW_LINKS)) return new Shelf();
    if (!Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS) || Files.size(f) > 32L * 1024 * 1024)
      throw new IOException("无法读取动作库：" + f.getFileName());
    try {
      var b = JSON.fromJson(Files.readString(f), Shelf.class);
      if (b == null
          || b.version != 1
          || b.assets == null
          || b.assets.size() > 512
          || b.motionHash == null
          || !b.motionHash.matches("[0-9a-f]{64}"))
        throw new IOException("动作库格式无效：" + f.getFileName());
      for (var entry : b.assets.entrySet()) {
        var a = entry.getValue();
        if (a == null
            || !entry.getKey().equals(a.uid)
            || a.parts == null
            || a.motion == null
            || a.motion.bones == null
            || a.parts.size() != PartEffects.parts(a.motion).size()
            || a.weapon == null
            || a.family == null
            || a.motion.id == null
            || a.parts.stream()
                .anyMatch(
                    p ->
                        p == null
                            || p.key == null
                            || p.name == null
                            || p.role == null
                            || !PartEffects.parts(a.motion).contains(p.key)))
          throw new IOException("动作库包含无效片段");
        NativeStudio.id(a.pack);
        NativeStudio.id(a.gun);
      }
      return b;
    } catch (RuntimeException ex) {
      throw new IOException("动作库已损坏，保留原件：" + f.getFileName(), ex);
    }
  }

  static void move(Path a, Path b) throws IOException {
    try {
      Files.move(a, b, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException ex) {
      Files.move(a, b, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  public static void write(Path path, byte[] b) throws IOException {
    Files.createDirectories(path.getParent());
    var tmp = Files.createTempFile(path.getParent(), ".work-", ".tmp");
    try {
      Files.write(tmp, b);
      move(tmp, path);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  // Journal contains the complete shelf. A crash before the motion commit discards it; after the
  // commit it is promoted, even after restarting the client.
  static void recover(Path motion, Path pending, Path saved) throws IOException {
    if (!Files.exists(pending)) return;
    var queued = shelf(pending);
    byte[] cur = StudioAreas.current(motion);
    if (cur != null && queued.motionHash.equals(StudioAreas.hash(cur))) move(pending, saved);
    else Files.delete(pending);
  }

  static Path sibling(Path p, String suffix) {
    return p.resolveSibling(p.getFileName().toString().replaceFirst("\\.json$", suffix));
  }

  public static void writeMotion(StudioMotion.Editor e) throws IOException {
    if (bytes(e.book).length > 8 * 1024 * 1024) throw new IOException("动作草稿超过 8 MiB");
    var clips = e.book.clips.stream().filter(c -> eligible(c, e.structureParts)).toList();
    Path saved = dir(e.game).resolve(e.d.pack).resolve(e.d.id + ".json"),
        pending = sibling(saved, ".pending");
    Files.createDirectories(saved.getParent());
    try (var ch =
            FileChannel.open(
                sibling(saved, ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        var lock = ch.tryLock()) {
      if (lock == null) throw new IOException("另一个窗口正在保存同一把武器");
      recover(e.file, pending, saved);
      if (!Arrays.equals(e.opened, StudioAreas.current(e.file)))
        throw new IOException("动作已在别处更改，请重开");
      if (clips.isEmpty()) {
        write(e.file, bytes(e.book));
        return;
      }
      var sh = shelf(saved);
      var seen = new HashSet<String>();
      for (var c : clips) {
        if (c.mechanismId == null || c.mechanismId.isBlank()) c.mechanismId = uid(c);
        if (!seen.add(c.mechanismId)) throw new IOException("机构片段的资产编号重复");
        var a = snapshot(e, c);
        sh.assets.put(a.uid, a);
      }
      byte[] motion = bytes(e.book);
      if (motion.length > 8 * 1024 * 1024) throw new IOException("动作草稿超过 8 MiB");
      sh.motionHash = StudioAreas.hash(motion);
      var encoded = bytes(sh);
      if (sh.assets.size() > 512 || encoded.length > 32 * 1024 * 1024)
        throw new IOException("该武器的个人动作库已满");
      write(pending, encoded);
      try {
        write(e.file, motion);
      } catch (IOException ex) {
        Files.deleteIfExists(pending);
        throw ex;
      }
      move(pending, saved);
    } catch (OverlappingFileLockException ex) {
      throw new IOException("同一武器正在保存", ex);
    }
  }

  // A v110/111 project may have no personal shelf. Read its saved tracks and original role labels
  // without rebuilding the model or touching the old draft.
  static void earlier(Path game, List<Asset> out, List<String> errors) throws IOException {
    Path projects = NativeStudio.root(game).resolve("projects");
    if (!Files.isDirectory(projects)) return;
    var sources = new HashSet<String>();
    out.forEach(a -> sources.add(a.pack + ":" + a.gun));
    try (var packs = Files.newDirectoryStream(projects)) {
      for (var p : packs) {
        Path folder = p.resolve("motions");
        if (!Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)
            || !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) continue;
        try (var guns = Files.newDirectoryStream(folder, "*.json")) {
          for (var f : guns)
            try {
              String pack = p.getFileName().toString(),
                  gun = f.getFileName().toString().replaceFirst("\\.json$", "");
              if (sources.contains(pack + ":" + gun)) continue;
              var draft = NativeStudio.path(game, pack, gun);
              if (!Files.isRegularFile(draft, LinkOption.NOFOLLOW_LINKS)) continue;
              var bytes = StudioAreas.current(f);
              var d = JSON.fromJson(text(StudioAreas.current(draft)), NativeStudio.Draft.class);
              var book = JSON.fromJson(text(bytes), StudioMotion.Book.class);
              if (book == null || book.clips == null || book.clips.size() > 64)
                throw new IOException("旧稿格式无效");
              var parts = new LinkedHashMap<String, Part>();
              var sel = StudioAreas.current(StudioAreas.file(game, d));
              if (sel != null) {
                var b = JSON.fromJson(text(sel), StudioAreas.Book.class);
                for (var l : b.layers)
                  if (StudioHierarchy.rigged(l)) {
                    String k = StudioHierarchy.key(l);
                    parts.put(k, new Part(k, l.name, l.role));
                  }
              }
              for (var c : book.clips)
                if (eligible(c, parts)) {
                  String k = uid(c);
                  out.add(
                      new Asset(
                          k,
                          pack,
                          gun,
                          d.name,
                          d.authorFamily == null ? d.kind.name() : d.authorFamily.label,
                          c.bones.keySet().stream()
                              .map(n -> parts.getOrDefault(n, new Part(n, n, "")))
                              .toList(),
                          c));
                }
            } catch (Exception ex) {
              errors.add(f.getFileName() + "：无法读取旧稿");
            }
        }
      }
    }
  }

  public static Catalog browse(StudioMotion.Editor e) throws IOException {
    var found = new ArrayList<Asset>();
    var problems = new ArrayList<String>();
    Path root = dir(e.game);
    if (Files.isDirectory(root)) {
      List<Path> all;
      try (var walk = Files.walk(root, 2)) {
        all =
            walk.filter(
                    p ->
                        p.getNameCount() == root.getNameCount() + 2
                            && (p.toString().endsWith(".json")
                                || p.toString().endsWith(".pending")))
                .map(
                    p ->
                        p.toString().endsWith(".pending")
                            ? p.resolveSibling(
                                p.getFileName().toString().replaceFirst("\\.pending$", ".json"))
                            : p)
                .distinct()
                .sorted()
                .toList();
      }
      for (var path : all) {
        try {
          String pack = path.getParent().getFileName().toString(),
              gun = path.getFileName().toString().replaceFirst("\\.json$", "");
          var motion =
              NativeStudio.path(e.game, pack, gun)
                  .getParent()
                  .resolve("motions")
                  .resolve(gun + ".json");
          var pending = sibling(path, ".pending");
          if (Files.exists(pending))
            try (var f =
                    FileChannel.open(
                        sibling(path, ".lock"),
                        StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE);
                var lock = f.tryLock()) {
              if (lock != null) recover(motion, pending, path);
            } catch (OverlappingFileLockException ignored) {
            }
          var src = shelf(path);
          found.addAll(src.assets.values());
        } catch (Exception ex) {
          problems.add(path.getFileName() + "：" + ex.getMessage());
        }
      }
    }
    earlier(e.game, found, problems);
    found.sort(
        Comparator.comparing(Asset::pack).thenComparing(Asset::gun).thenComparing(Asset::label));
    return new Catalog(List.copyOf(found), List.copyOf(problems));
  }

  static boolean useful(String role) {
    return !role.isBlank() && !Set.of("外壳", "自定义", "其他").contains(role);
  }

  static boolean compatible(Part a, Part b) {
    if(a.key.startsWith("ws_axis_drive_")!=b.key.startsWith("ws_axis_drive_"))return false;
    return !useful(a.role) || !useful(b.role) || a.role.equals(b.role);
  }

  /**
   * Each tier resolves only unique one-to-one matches. Two anonymous magazines are never assigned
   * by list order.
   */
  public static Map<String, String> suggest(Asset a, StudioMotion.Editor e) {
    var dest = targets(e);
    var map = new LinkedHashMap<String, String>();
    for (int tier = 0; tier < 3; tier++) {
      var choices = new LinkedHashMap<String, List<String>>();
      var frequency = new HashMap<String, Integer>();
      for (var p : a.parts) {
        if (map.containsKey(p.key)) continue;
        var list = new ArrayList<String>();
        for (var t : dest) {
          if (map.containsValue(t.key) || !compatible(p, t)) continue;
          boolean yes =
              switch (tier) {
                case 0 -> p.key.equals(t.key);
                case 1 -> p.name.equals(t.name);
                default -> useful(p.role) && p.role.equals(t.role);
              };
          if (yes) {
            list.add(t.key);
            frequency.merge(t.key, 1, Integer::sum);
          }
        }
        choices.put(p.key, list);
      }
      choices.forEach(
          (k, v) -> {
            if (v.size() == 1 && frequency.get(v.getFirst()) == 1) map.put(k, v.getFirst());
          });
    }
    return map;
  }

  public static StudioMotion.Clip preview(
      Asset asset, StudioMotion.Editor e, Map<String, String> binding) throws IOException {
    if (asset.motion.template != null
        || !asset.motion.palms.isEmpty()
        || asset.parts.size() != binding.size()
        || new HashSet<>(binding.values()).size() != binding.size())
      throw new IOException("请给每条机构轨指定不同的目标部件");
    var c = JSON.fromJson(JSON.toJsonTree(asset.motion), StudioMotion.Clip.class);
    c.follows.clear();
    c.bones.clear();
    c.effects=new ArrayList<>();for(var cue:asset.motion.effects)c.effects.add(cue.bind(binding.get(cue.bone())));
    c.thirdHidden.clear();
    c.slot = "";
    c.mechanism = true;
    c.mechanismId = null;
    c.attribution = asset.pack + ":" + asset.gun + " / " + asset.motion.id;
    for (var p : asset.parts) {
      String b = binding.get(p.key);
      if (b == null || !e.bones.contains(b) || reserved(b))
        throw new IOException("请选择目标：" + p.name);
      if(p.key.startsWith("ws_axis_drive_")!=b.startsWith("ws_axis_drive_"))throw new IOException("转轴轨须对应目标枪自己的转轴");
      if(asset.motion.thirdHidden.contains(p.key))c.thirdHidden.add(b);
      if(!asset.motion.bones.containsKey(p.key))continue;
      for (var curve : asset.motion.bones.get(p.key).entrySet())
        for (var frame : curve.getValue().entrySet())
          c.key(b, curve.getKey(), frame.getKey(), frame.getValue());
    }
    String base = c.id;
    var taken = new HashSet<>(e.original.keySet());
    e.book.clips.forEach(o -> taken.add(o.name()));
    for (int i = 2; taken.contains(c.name()); i++) {
      String suffix = "_" + i;
      c.id = base.substring(0, Math.min(base.length(), 48 - suffix.length())) + suffix;
    }
    var trial = new StudioMotion.Book();
    trial.clips.add(c);
    StudioMotion.validate(trial, e.rig, e.original);
    return c;
  }

  public static StudioMotion.Clip apply(Asset a, StudioMotion.Editor e, Map<String, String> binding)
      throws IOException {
    if (e.book.clips.size() >= 64) throw new IOException("当前武器已有 64 个片段");
    var c = preview(a, e, binding);
    c.mechanismId = UUID.randomUUID().toString();
    var trial = new StudioMotion.Book();
    trial.clips.addAll(e.book.clips);
    trial.clips.add(c);
    StudioMotion.validate(trial, e.rig, e.original);
    e.book.clips.add(c);
    return c;
  }
}
