package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Native resource-only add-on, registered by SBW's own META-INF/sbw/registry.json loader. */
public final class NativeStudio {
  public enum Kind {
    Handgun,
    Smg,
    Rifle,
    Shotgun,
    Sniper,
    MachineGun, DirectLauncher, CurvedLauncher, Special
  }

  public static final class Draft {
    public String pack = "my_pack",
        id = "first",
        name = "新武器",
        model = "",
        texture = "",
        animation = "",
        grip = "",
        support = "",
        muzzle = "",
        clips = "",
        gripPos = "",
        supportPos = "",
        muzzlePos = "",thirdGrip="",thirdGripPos="",thirdSupport="",thirdSupportPos="",thirdGripFace="",thirdSupportFace="";
    public Kind kind = Kind.Handgun;
    /** Null: untouched/all; empty: author explicitly chose geometry only. */
    public List<String> embeddedSelection;
    public Map<String,Integer> embeddedRates;
    public HandStyle handStyle = HandStyle.AUTO;
    public double thirdScale = 1;
    public ThirdMotion.Book thirdMotion=new ThirdMotion.Book();
    public StudioProjects.Family authorFamily;
    public StudioProjects.Feed feed;
    public StudioReticle.Book reticle;
    public StudioHud.Book hud;
    public JsonObject muzzleEffects;
    public StudioEffectArt.Book effectArt;
    public StudioShot shot;
    public boolean keepDefaultAmmo=true, componentOnly, awaitingModel;
    public List<String> ammunition=new ArrayList<>(),magazineUpgrades=new ArrayList<>();
    public String factoryMagazine="";
    public String subtype="", description="", fontId="minecraft:default", descColor="#aaaaaa", rarity="common";
    public int capacity = 7;
    public transient boolean feedEdited,capacityEdited;
    public double flash = .7, scale = 1;
  }

  public enum HandStyle { AUTO("随装备"), SINGLE("单手手枪"), TWO("双手手枪");
    public final String label; HandStyle(String label){this.label=label;}
  }

  public static String family(Kind kind){
    return switch(kind){case Handgun->"sidearm";case Smg->"compact";case Rifle->"rifle";case Shotgun->"shotgun";case Sniper->"precision";case MachineGun->"support";case DirectLauncher,CurvedLauncher,Special->"special";};
  }

  public static byte[] draftBytes(Path game,Draft d)throws IOException{return Files.readAllBytes(path(game,d.pack,d.id));}

  public static Draft load(Path game,Draft d)throws IOException{return JSON.fromJson(new String(draftBytes(game,d),StandardCharsets.UTF_8),Draft.class);}
  public static Draft copy(Draft d){return JSON.fromJson(JSON.toJsonTree(d),Draft.class);}
  public static void saveThird(Path game,Draft d,byte[] opened,HandStyle style,double scale)throws IOException{
    var bytes=draftBytes(game,d);
    if(!Arrays.equals(opened,bytes))throw new IOException("草稿已在别处修改，请重新打开");
    var fresh=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),Draft.class);
    fresh.handStyle=fresh.kind==Kind.Handgun?style:HandStyle.AUTO;fresh.thirdScale=scale;
    fresh.thirdMotion=d.thirdMotion.copy();fresh.thirdGrip=d.thirdGrip;fresh.thirdGripPos=d.thirdGripPos;fresh.thirdSupport=d.thirdSupport;fresh.thirdSupportPos=d.thirdSupportPos;fresh.thirdGripFace=d.thirdGripFace;fresh.thirdSupportFace=d.thirdSupportFace;
    save(game,fresh,false);d.handStyle=fresh.handStyle;d.thirdScale=scale;
  }

  public static String id(String s) throws IOException {
    if (s == null || !s.matches("[a-z][a-z0-9_]{0,29}"))
      throw new IOException("编号须为 1–30 位小写字母、数字或下划线，以字母开头");
    return s;
  }

  public static Path root(Path game) {
    return game.resolve("gun-workshop");
  }

  public static Path path(Path game, String pack, String key) throws IOException {
    return root(game).resolve("projects").resolve(id(pack)).resolve(id(key) + ".json");
  }

  public static List<Draft> list(Path game) throws IOException {
    Path p = root(game).resolve("projects");
    var models = new ArrayList<Draft>();
    if (!Files.isDirectory(p)) return models;
    try (var paths = Files.walk(p, 2)) {
      for (var f :
          paths
              .sorted()
              .filter(
                  x ->
                      x.getNameCount() == p.getNameCount() + 2
                          && x.toString().endsWith(".json")
                          && Files.isRegularFile(x, LinkOption.NOFOLLOW_LINKS))
              .toList()) {
        var d = JSON.fromJson(Files.readString(f), Draft.class);
        if (!f.equals(path(game, d.pack, d.id)))
          throw new IOException("草稿编号与位置不一致：" + f.getFileName());
        models.add(d);
      }
    }
    return models;
  }

  public static void save(Path game, Draft d, boolean create) throws IOException {
    StudioProjects.validate(d);
    if(d.reticle!=null)d.reticle.validate();
    if(d.hud!=null)d.hud.validate();
    if(d.effectArt!=null)d.effectArt.validate();
    if(d.shot!=null)d.shot.validate();
    if(d.ammunition==null||d.magazineUpgrades==null||d.ammunition.size()>20||d.magazineUpgrades.size()>20)throw new IOException("弹种或弹匣白名单过长");
    for(var list:List.of(d.ammunition,d.magazineUpgrades)){if(new HashSet<>(list).size()!=list.size())throw new IOException("白名单存在重复项");for(var id:list)NativeStudio.id(id);}
    if(d.factoryMagazine==null||!d.factoryMagazine.isEmpty()&&!d.magazineUpgrades.contains(d.factoryMagazine))
      throw new IOException("出厂弹匣升级须选自此枪的白名单");
    if(d.componentOnly&&d.feed==StudioProjects.Feed.NONE)throw new IOException("下挂数据模板必须能使用弹药");
    if(!d.keepDefaultAmmo&&d.ammunition.isEmpty())throw new IOException("停用默认弹药前先为武器选择一种弹药");
    if(d.muzzleEffects!=null)StudioMuzzle.recipe(d.muzzleEffects);
    if(d.thirdMotion==null)throw new IOException("第三人称动作损坏");d.thirdMotion.validate();
    Path f = path(game, d.pack, d.id);
    if (d.name == null
        || d.name.isBlank()
        || d.name.length() > 100
        || d.kind == null
        || d.handStyle == null || !Double.isFinite(d.thirdScale) || d.thirdScale < .5 || d.thirdScale > 2
        || d.capacity < 1
        || d.capacity > 2000
        || !Double.isFinite(d.scale)
        || d.scale <= 0
        || d.scale > 256
        || !Double.isFinite(d.flash)
        || d.flash < 0
        || d.flash > 5) throw new IOException("检查名称、模型比例、焰光长度或容量");
    Files.createDirectories(f.getParent());
    if (create && Files.exists(f)) throw new IOException("此枪已经存在，请打开原草稿");
    if (create && (StudioAmmo.exists(game,d.pack,d.id)||StudioAttachments.list(game,d.pack).stream().anyMatch(a->a.id.equals(d.id))))throw new IOException("同包弹药或配件已占用此编号");
    var sources=StudioSource.archive(game,d);
    var stored=copy(d);sources.apply(stored);
    Path tmp = Files.createTempFile(f.getParent(), ".draft-", ".tmp");
    try {
      Files.writeString(tmp, JSON.toJson(stored));
      if (create) Files.move(tmp, f);
      else Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
      sources.apply(d);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  public static void put(Map<String, byte[]> files, String key, Object value) {
    files.put(key, JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
  }

  public static boolean hasExternalSources(Draft d){return StudioSource.external(d);}
  public static Asset model(Path game,Draft d)throws IOException{
    return StudioSource.model(game,d.pack,d.id,d.model,d.texture,!d.animation.isBlank(),d.scale);
  }

  public static List<String> bones(Path game,String pack,String model,String texture,String animation,double scale)
      throws IOException {
    var a = StudioSource.model(game,pack,"preview",model,texture,!animation.isBlank(),scale);
    var g = a.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    return arr(g, "bones").asList().stream()
        .map(e -> text(e.getAsJsonObject(), "name", ""))
        .sorted()
        .toList();
  }

  public static double[] position(String v) throws IOException {
    String[] s = v.strip().split("[,，\\s]+");
    if (s.length != 3) throw new IOException("定位坐标需要 X、Y、Z 三个数");
    double[] out = new double[3];
    for (int i = 0; i < 3; i++) {
      out[i] = Double.parseDouble(s[i]);
      if (!Double.isFinite(out[i]) || Math.abs(out[i]) > 100000) throw new IOException("定位超出范围");
    }
    return out;
  }

  static String prepareLocators(Asset a, Draft d) throws IOException {
    var geo = a.geo();
    var g = geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
    var bones = arr(g, "bones");
    var parts = new LinkedHashMap<String, JsonObject>();
    for (var n : bones) {
      var b = n.getAsJsonObject();
      String k = text(b, "name", "");
      if (k.isBlank() || parts.put(k, b) != null) throw new IOException("模型分组为空或重名：" + k);
    }
    if (parts.isEmpty() || parts.size() > 2048) throw new IOException("模型骨架为空或过大");
    for (var b : parts.values()) {
      var seen = new HashSet<String>();
      String name = text(b, "name", "");
      while (parts.containsKey(name)) {
        if (!seen.add(name)) throw new IOException("骨架含循环：" + name);
        name = text(parts.get(name), "parent", "");
      }
      if (!name.isEmpty()) throw new IOException("缺父骨：" + name);
    }
    String root =
        parts.containsKey("gun")
            ? "gun"
            : parts.values().stream()
                .filter(b -> !b.has("parent"))
                .map(b -> text(b, "name", ""))
                .findFirst()
                .orElseThrow();
    String[] keys = {
      "thirdperson_hand",
      "righthand_pos",
      "lefthand_pos",
      "muzzle_pos",
      "flare",
      "idle_view",
      "iron_view"
    };
    String[] anchors = {d.grip, d.grip, d.support, d.muzzle, d.muzzle, "", ""};
    int[][] defaults = {
      {0, 0, 1}, {0, 0, 1}, {0, 1, -3}, {0, 4, -9}, {0, 4, -9}, {1, 6, 14}, {0, 6, 12}
    };
    for (int i = 0; i < keys.length; i++) {
      String k = keys[i],
          target = anchors[i].strip(),
          coord = i < 2 ? d.gripPos : i == 2 ? d.supportPos : i <= 4 ? d.muzzlePos : "";
      if (!target.isEmpty() && !parts.containsKey(target)) throw new IOException("分件不存在：" + target);
      if (parts.containsKey(k)) {
        if (coord.isBlank() && (target.isEmpty() || target.equals(k))) continue;
        if (StudioModel.structural(parts, k))
          throw new IOException("定位骨 " + k + " 带几何、旋转或子件，请先在源工程副本调整");
        var locator = parts.get(k);
        if (!target.isEmpty() && !target.equals(k)) {
          locator.addProperty("parent", target);
          if (coord.isBlank())
            locator.add("pivot", JSON.toJsonTree(vec(parts.get(target), "pivot")));
        }
        if (!coord.isBlank()) locator.add("pivot", JSON.toJsonTree(position(coord)));
        continue;
      }
      var pivot =
          !coord.isBlank()
              ? JSON.toJsonTree(position(coord))
              : target.isEmpty()
                  ? JSON.toJsonTree(defaults[i])
                  : JSON.toJsonTree(vec(parts.get(target), "pivot"));
      bones.add(obj("name", k, "parent", target.isEmpty() ? root : target, "pivot", pivot));
    }
    return root;
  }

  /** Same base/author RPM for the timeline and the published, unmodified item. */
  public static int baseRpm(Draft d){return d.shot!=null && d.shot.stats.has("RPM")?d.shot.stats.get("RPM").getAsInt():switch(d.kind){case Smg,Rifle,MachineGun->540;default->300;};}

  public static void add(
      Path game,
      Draft d,
      String ns,
      Map<String, byte[]> files,
      JsonObject registry,
      JsonObject lang)
      throws IOException {
    var a = model(game,d);
    StudioReticle.publish(d.reticle,ns,d.id,files);
    var mounts=new ArrayList<StudioMount.Entry>();
    var rest = StudioAreas.export(game, d, a, files, ns,mounts);
    StudioHud.publish(d.hud,ns,d.id,a,files);
    var motionRig = rest==null?StudioMotion.rig(a):rest;
    var motion = StudioMotion.publishing(game, d, motionRig);
    var originalBones=arr(a.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject(),"bones")
        .asList().stream().map(b->text(b.getAsJsonObject(),"name","")).toList();
    // Preserve native arm-origin conventions when supplied by an artist. Locators we
    // generate (or an author explicitly rebinds) designate the palm contact itself.
    var contact=new JsonObject();
    for(boolean support:new boolean[]{false,true}){
      String hand=support?"lefthand_pos":"righthand_pos", target=(support?d.support:d.grip).strip();
      String pos=support?d.supportPos:d.gripPos;
      if(!originalBones.contains(hand)||!pos.isBlank()||(!target.isEmpty()&&!target.equals(hand))){
        contact.addProperty(support?"supportContact":"mainContact",true);
        if(!target.isEmpty())contact.addProperty(support?"support":"main",target);
      }
      String part=support?d.thirdSupport:d.thirdGrip, custom=support?d.thirdSupportPos:d.thirdGripPos;
      if(!part.isEmpty()||!custom.isEmpty()){
        if(!originalBones.contains(part)||custom.isBlank())throw new IOException("第三人称握点的分件已改变，请重新选择表面");
        String key=support?"support":"main";contact.addProperty(key,part);contact.addProperty(key+"Contact",true);
        // Store the mesh-local offset from its pivot, in Bedrock units; preserve the first-person locators.
        var parent=arr(arr(a.geo(),"minecraft:geometry").get(0).getAsJsonObject(),"bones").asList().stream()
            .map(JsonElement::getAsJsonObject).filter(b->text(b,"name","").equals(part)).findFirst().orElseThrow();
        var pivot=vec(parent,"pivot");var pt=position(custom);
        contact.add(key+"Point",JSON.toJsonTree(new double[]{(pivot[0]-pt[0])/16,(pt[1]-pivot[1])/16,(pt[2]-pivot[2])/16}));
      }
    }
    String root = prepareLocators(a, d);
    var geo = a.geo();
    var anim = animation(game,d,root,a.embedded());
    var clips = anim.getAsJsonObject("animations");
    if (clips == null || (clips.size()==0)) throw new IOException("动画文件没有 clips");
    var mapping = ClipSlots.automatic(clips);
    StudioMotion.append(motion, d, motionRig, clips, mapping);
    ClipSlots.apply(d.clips,clips,mapping);
    if(motion!=null && motion.fireCycle!=null && !motion.fireCycle.isEmpty()){
      var compiled=StudioCycle.plan(motion.clips,motion.fireCycle,baseRpm(d)).motion();
      if(clips.has(compiled.name()))throw new IOException("循环输出编号被占用："+compiled.name());
      // This book was freshly read for this export. Never add the generated clip to an author draft.
      motion.clips.add(compiled);clips.add(compiled.name(),compiled.data());mapping.addProperty("Fire",compiled.name());
    }
    if (motion != null) StudioMotion.applyCameras(geo, clips, motion);
    StudioPalm.bake(geo, clips, motion);
    String key = d.id,
        as = "assets/" + ns + "/",
        data = "data/" + ns + "/",
        model = "models/bedrock/gun/" + key + ".geo.json",
        texture = "textures/bedrock/gun/" + key + ".png",
        animation = "animations/bedrock/gun/" + key + ".animation.json";
    var authored=StudioAttachments.list(game,d.pack);
    StudioMount.validateCompanions(mounts,"ws_"+d.pack,authored);
    StudioMount.bake(mounts,geo,clips,motion==null?null:motion.scopeRail);
    if(motion!=null && motion.scopeRail!=null)motion.scopeRail.bake(geo,clips);
    var handRules=HandBinding.bake(geo,clips,motion);
    if(motion!=null&&motion.balance!=null)put(files,as+StudioBalance.DIRECTORY+"/"+key+".json",motion.balance);
    if(!handRules.isEmpty())put(files,as+"workshop_hand_contacts/"+key+".json",handRules);
    put(files, as + model, geo);
    if(!(contact.size()==0))put(files,as+"workshop_grips/"+key+".json",contact);
    if(motion!=null&&!motion.pendants.isEmpty())put(files,as+"workshop_pendants/"+key+".json",motion.pendants);
    files.put(as + texture, a.png());
    put(files, as + animation, anim);
    put(files, as + "models/item/" + key + ".json", obj("parent", "minecraft:builtin/entity"));
    String ammo =
        switch (d.kind) {
          case Handgun, Smg -> "@HandgunAmmo";
          case Shotgun -> "@ShotgunAmmo";
          case Sniper -> "@SniperAmmo";
          default -> "@RifleAmmo";
        };
    boolean auto = d.kind == Kind.Smg || d.kind == Kind.MachineGun || d.kind == Kind.Rifle;
    var gameData =
        obj(
            "GunType",
            d.kind.name(),
            "Magazine",
            d.capacity,
            "Damage",
            3,
            "Velocity",
            10,
            "RPM",
            baseRpm(d),
            "AmmoType",
            ammo,
            "AvailableFireModes",
            auto ? List.of("Semi", "Auto") : List.of("Semi"),
            "DefaultFireMode",
            auto ? "Auto" : "Semi",
            "NormalReloadTime",
            35,
            "EmptyReloadTime",
            42);
    if(d.shot!=null){d.shot.write(gameData);if(d.shot.trail!=null)put(files,as+StudioShot.DIR+"/"+key+".json",d.shot.trail);}
    if (motion != null && !motion.flow.nodes.isEmpty()) {
      var lengths=StudioFlow.lengths(clips);motion.flow.publish(lengths, mapping, gameData);
      if(motion.flow.get(motion.flow.entry).kind==StudioFlow.Kind.GATE && d.feed!=null && d.feed!=StudioProjects.Feed.BOX)throw new IOException("整装流程需要弹匣换弹；请核对基本资料的供弹方式");
      var events=motion.flow.eventResource(lengths);if(!(events.size()==0)){String file=NativeReloadEvents.DIR+"/"+key+".json";put(files,data+file,events);put(files,as+file,events);}
      put(
          files,
          as + "workshop/flows/" + key + ".json",
          JSON.toJsonTree(motion.flow).getAsJsonObject());
    }
    if(d.feed==StudioProjects.Feed.BOX&&(motion==null||motion.flow.nodes.isEmpty()))ClipSlots.bindBoxReload(mapping,clips,gameData);
    if(motion!=null){var effects=PartEffects.publish(motion,mapping);if(!effects.isEmpty())put(files,as+PartEffects.DIR+"/"+key+".json",effects);var world=WorldMechanism.publish(motion,mapping);
      if(!world.isEmpty())put(files,as+"workshop_mechanisms/"+key+".json",world);}
    if(d.feed!=null){
      if(motion!=null&&!motion.flow.nodes.isEmpty()&&gameData.has("ReloadTypes")&&gameData.get("ReloadTypes").toString().contains("Iterative")&&d.feed!=StudioProjects.Feed.ROUND)throw new IOException("逐发装填流程与基本资料的供弹方式不一致");
      switch(d.feed){
        case BOX->gameData.add("ReloadTypes",JSON.toJsonTree(List.of("Magazine")));
        case ROUND->{gameData.add("ReloadTypes",JSON.toJsonTree(List.of("Iterative")));if(!gameData.has("IterativeTime")){gameData.addProperty("PrepareTime",5);gameData.addProperty("PrepareEmptyTime",5);gameData.addProperty("PrepareLoadTime",0);gameData.addProperty("PrepareAmmoLoadTime",-1);gameData.addProperty("FinishTime",5);gameData.addProperty("IterativeTime",12);gameData.addProperty("IterativeAmmoLoadTime",1);gameData.addProperty("IterativeLoadAmount",1);}}
        case BACKPACK,NONE->{gameData.addProperty("Magazine",0);gameData.add("ReloadTypes",new JsonArray());if(d.feed==StudioProjects.Feed.NONE)gameData.addProperty("AmmoCostPerShoot",0);}
      }
    }
    if(d.authorFamily==StudioProjects.Family.Bow||d.authorFamily==StudioProjects.Family.Crossbow)gameData.addProperty("AmmoType","minecraft:arrow");
    if(d.authorFamily==StudioProjects.Family.Bow){gameData.addProperty("DefaultFireMode","Charge");gameData.add("AvailableFireModes",JSON.toJsonTree(List.of(obj("Mode","Charge","Name","HoldManual","Charge",obj("Duration",10,"Trigger","OnRelease","PowerMode","Current","MinPower",.5)))));}
    if(motion!=null && motion.scopeRail!=null)motion.scopeRail.publish(gameData);
    HandBinding.allowGrips(handRules,gameData);
    StudioMount.publish(mounts,gameData);
    var providers=new TreeSet<String>();
    var factory=StudioFactoryParts.publish(mounts,authored,d,providers);
    if(!(factory.size()==0))put(files,StudioFactoryParts.MARKERS+key+".json",factory);
    if(!providers.isEmpty())put(files,StudioFactoryParts.REQUIREMENTS+key+".json",providers);
    var mountVisibility=StudioMountVisibility.publish(a.geo(),mounts);
    if(!(mountVisibility.size()==0))put(files,as+StudioMountVisibility.DIR+"/"+key+".json",mountVisibility);
    if(!d.magazineUpgrades.isEmpty()){
      if(d.feed!=null&&d.feed!=StudioProjects.Feed.BOX)throw new IOException("只有弹匣供弹武器可装弹匣升级");
      var allowed=new ArrayList<String>();
      for(var id:d.magazineUpgrades){var piece=authored.stream().filter(attachment->attachment.id.equals(id)).findFirst().orElse(null);
        if(piece==null||piece.type!=StudioAttachments.Type.MAGAZINE)throw new IOException("找不到同包弹匣升级："+id);
        if(piece.level<1||piece.level>2)throw new IOException("自制武器的弹匣升级档位只能是 1 或 2："+id);
        allowed.add(ns+":"+id);
      }
      gameData.add("Magazine",JSON.toJsonTree(List.of(d.capacity,Math.min(2000,(int)Math.ceil(d.capacity*1.5)),Math.min(2000,d.capacity*2))));
      StudioMount.section(gameData,"AvailableAttachments").add("Magazine",JSON.toJsonTree(allowed));
    }
    if(!d.ammunition.isEmpty()){
      if(d.feed==StudioProjects.Feed.NONE)throw new IOException("无弹药武器不能选择弹种");
      var consumers=new JsonArray();if(d.keepDefaultAmmo)consumers.add(gameData.get("AmmoType"));
      var rounds=StudioAmmo.list(game,d.pack);
      for(var id:d.ammunition){var round=rounds.stream().filter(ammoDraft->ammoDraft.id.equals(id)).findFirst().orElseThrow(()->new IOException("找不到同包弹药："+id));consumers.add(StudioAmmo.consumer(round,ns));}
      gameData.add("AmmoType",consumers);
    }
    put(files, data + "sbw/guns/" + key + ".json", gameData);
    if(mapping.has("Draw")||mapping.has("PutAway")){
      var transition=new JsonObject();
      if(mapping.has("Draw"))transition.add("clip",mapping.get("Draw")); // legacy draw-only packs
      if(mapping.has("PutAway"))transition.add("put_away",mapping.remove("PutAway"));
      put(files,as+ClipSlots.DRAW_DIR+"/"+key+".json",transition);
    }
    if(mapping.has("Sprint"))mapping.add("Run",mapping.remove("Sprint"));
    var display = obj(
            "Model",
            obj(
                "Model",
                ns + ":" + model,
                "Texture",
                ns + ":" + texture,
                "Animation",
                ns + ":" + animation),
            "Animation",
            mapping,
            "MuzzleFx",
            obj("Trigger", "shot", "Flash", obj("Length", d.flash, "Duration", .06)));
    if(d.muzzleEffects!=null)StudioMuzzle.publish(display,d.muzzleEffects);
    StudioEffectArt.publish(d.effectArt,ns,key,display,files);
    put(files,as+"sbw/guns/"+key+".json",display);
    registry.add(key, obj("ItemTabs", List.of("superbwarfare:guns"), "MaxStackSize", 1,"Rarity",d.rarity));
    if(!d.description.isBlank()){String prefix="workshop.description."+ns+"."+key;lang.addProperty(prefix,d.description);lang.addProperty(prefix+".font",d.fontId);lang.addProperty(prefix+".color",d.descColor);}
    lang.addProperty("item." + ns + "." + key, d.name);
  }

  public record ThirdAsset(JsonObject geometry,byte[] texture,String idleName,JsonObject idle,JsonObject contacts,StudioProjects.Family family,WorldMechanism.Rule pull,JsonObject pullKeys){}
  public static StudioLayout thirdLayout(Path game,Draft d)throws IOException{
    var a=model(game,d);
    StudioAreas.export(game,d,a,new HashMap<>(),"preview");
    return new StudioLayout(a);
  }
  /** Compile a single draft exactly like an export, but keep all output in memory. */
  public static ThirdAsset thirdAsset(Path game,Draft d)throws IOException{
    String ns="ws_"+d.pack,base="assets/"+ns+"/",key=d.id;
    var files=new HashMap<String,byte[]>();add(game,d,ns,files,new JsonObject(),new JsonObject());
    java.util.function.Function<String,JsonObject> json=path->JsonParser.parseString(new String(files.get(base+path),StandardCharsets.UTF_8)).getAsJsonObject();
    var display=json.apply("sbw/guns/"+key+".json");var paths=display.getAsJsonObject("Model");
    String geometry=text(paths,"Model","").substring(ns.length()+1),texture=text(paths,"Texture","").substring(ns.length()+1),animation=text(paths,"Animation","").substring(ns.length()+1);
    var clips=json.apply(animation).getAsJsonObject("animations");String idle=text(display.getAsJsonObject("Animation"),"Idle","");
    if(!clips.has(idle)||!clips.get(idle).isJsonObject())throw new IOException("导出模型缺少所选待机动作，请先绑定待机动作。");
    WorldMechanism.Rule pull=null;JsonObject pullKeys=null;String world="workshop_mechanisms/"+key+".json";
    if(files.containsKey(base+world)){var channels=json.apply(world);if(channels.has("Charge")){
      pull=JSON.fromJson(channels.get("Charge"),WorldMechanism.Rule.class);if(!pull.channels().isEmpty())pullKeys=clips.getAsJsonObject(pull.clip());}}
    String grip="workshop_grips/"+key+".json";return new ThirdAsset(json.apply(geometry),files.get(base+texture),idle,clips.getAsJsonObject(idle),files.containsKey(base+grip)?json.apply(grip):new JsonObject(),StudioProjects.Family.of(d),pull,pullKeys);
  }

  static JsonObject animation(Path game,Draft d,String root)throws IOException {
    var catalog=d.animation.isBlank()&&d.model.toLowerCase(Locale.ROOT).endsWith(".bbmodel")
        ?model(game,d).embedded():EmbeddedClips.EMPTY;
    return animation(game,d,root,catalog);
  }
  static JsonObject animation(Path game,Draft d,String root,EmbeddedClips.Catalog catalog)throws IOException {
    if(d.animation.isBlank()){
      var selected=catalog.select(d.embeddedSelection,d.embeddedRates);
      if(!(selected.size()==0))return obj("format_version","1.8.0","animations",selected);
    }
    var a =
        d.animation.isBlank()
            ? obj(
                "format_version",
                "1.8.0",
                "animations",
                obj(
                    "studio.idle",
                    obj(
                        "loop",
                        true,
                        "animation_length",
                        1,
                        "bones",
                        obj(root, obj("rotation", new int[3])))))
            : parseAnimation(StudioSource.animation(game,d.pack,d.animation));
    return a;
  }
  public static JsonObject parseAnimation(byte[] bytes)throws IOException{
    var json=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8));
    if(!json.isJsonObject())throw new IOException("动画文件需要 Bedrock 动画对象");
    var a=json.getAsJsonObject();
    if (!a.has("animations")
        || !a.get("animations").isJsonObject()
        || (a.getAsJsonObject("animations").size()==0)) throw new IOException("动画文件没有片段");
    return a;
  }

}
