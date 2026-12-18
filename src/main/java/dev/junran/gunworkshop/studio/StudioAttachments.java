package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.resources.ResourceLocation;

/** Authored attachment items use the same registry and stat chain as native SBW attachments. */
public final class StudioAttachments {
  private StudioAttachments() {}

  public enum Type {
    GRIP("前握把",StudioMount.Slot.GRIP), SCOPE("瞄具",StudioMount.Slot.SCOPE),
    MUZZLE("枪口配件",StudioMount.Slot.MUZZLE), STOCK("枪托",StudioMount.Slot.STOCK),
    CHARM("挂饰",StudioMount.Slot.CHARM), MAGAZINE("弹匣升级",null),
    UPPER_RAIL("上导轨配件",StudioMount.Slot.UPPER_RAIL), LOWER_RAIL("下导轨配件",StudioMount.Slot.LOWER_RAIL),
    LEFT_RAIL("左导轨配件",StudioMount.Slot.LEFT_RAIL), RIGHT_RAIL("右导轨配件",StudioMount.Slot.RIGHT_RAIL), SUBWEAPON("下挂武器",StudioMount.Slot.SUBWEAPON);
    public final String label;
    public final StudioMount.Slot mount;
    Type(String label,StudioMount.Slot mount){this.label=label;this.mount=mount;}
    String key(){return mount==null?"Magazine":mount.type().getAttachmentName();}
  }
  public enum Stat {
    WEIGHT("重量","Weight"), SPREAD("散布","Spread"), RECOIL_X("横向后坐","RecoilX"), RECOIL_Y("纵向后坐","RecoilY"),
    ZOOM_TIME("瞄准时间","ZoomTime"), DRAW_TIME("拔枪时间","DrawTime"), RELOAD_NORMAL("有弹换弹时间","NormalReloadTime"), RELOAD_EMPTY("空仓换弹时间","EmptyReloadTime");
    public final String label;
    final String key;
    Stat(String label,String key){this.label=label;this.key=key;}
  }
  public enum Op {
    ADD("加减","Add"), MULTIPLY("倍率","Mul"), SET("设为","Set");
    public final String label;
    final String key;
    Op(String label,String key){this.label=label;this.key=key;}
  }
  public record Modifier(Stat stat,Op op,double value) {}
  public static final class Draft {
    public String pack="",id="",name="",description="",rarity="common";
    public Type type=Type.GRIP;
    public int level=0;
    public boolean scopeTube=false,silenced=false;
    public double zoom=1.25, soundScale=.6,flashScale=.35;
    public List<StudioAttachmentBehavior.OpticMode> optics=new ArrayList<>();
    public Map<String,String> opticAnchors=new LinkedHashMap<>();
    public StudioAttachmentBehavior.Swing swing;
    public String subWeapon="",subFire="";
    public List<Skin> skins=new ArrayList<>();
    public StudioAttachmentBehavior.Laser laser;
    public boolean scopeRaiser,scopeOnRaiser=true,stockAdapter=true;
    public boolean requiresRail=true,allowSharedMount;
    public Set<Type> conflicts=new LinkedHashSet<>();
    public StudioStock.Draft stock;
    public String mesh="",texture="",icon="";
    public double size=1;
    public String anchor="0, 0, 0",rotation="0, 0, 0";
    public Set<Type> extra=new LinkedHashSet<>();
    public List<Modifier> modifiers=new ArrayList<>();
    public Draft copy(){return JSON.fromJson(JSON.toJsonTree(this),Draft.class);}
    public ResourceLocation resource(){return ResourceLocation.fromNamespaceAndPath("ws_"+pack,id);}
    public boolean fits(StudioMount.Slot slot){return slot!=null&&(type.mount==slot||extra.stream().anyMatch(t->t.mount==slot));}
  }
  public static final class Skin {
    public String id="",name="",description="",mesh="",texture="";
    public String meshTexture="",anchor="";
    public StudioAttachmentPaint.Book paint;
    public Skin copy(){return JSON.fromJson(JSON.toJsonTree(this),Skin.class);}
  }
  public record Model(JsonObject geometry,byte[] texture,StudioLayout layout) {}

  private static Path folder(Path game,String pack)throws IOException{
    return StudioProjects.group(game,pack,"attachments");
  }
  private static Path file(Path game,Draft d)throws IOException{return folder(game,d.pack).resolve(NativeStudio.id(d.id)+".json");}
  public static List<Draft> list(Path game,String pack)throws IOException{
    var dir=folder(game,pack);if(!Files.isDirectory(dir))return List.of();
    var result=new ArrayList<Draft>();
    try(var paths=Files.list(dir)){
      for(var path:paths.filter(p->p.toString().endsWith(".json")&&Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).sorted().toList()){
        var d=JSON.fromJson(Files.readString(path),Draft.class);
        if(d==null||!pack.equals(d.pack)||!path.equals(file(game,d)))throw new IOException("配件草稿编号与位置不一致："+path.getFileName());
        result.add(d);
      }
    }
    return List.copyOf(result);
  }
  public static byte[] revision(Path game,Draft d)throws IOException{return Files.readAllBytes(file(game,d));}
  public static void save(Path game,Draft d,byte[] original)throws IOException{
    var path=file(game,d);
    if(original==null&&Files.exists(path))throw new IOException("此配件编号已存在");
    if(original!=null&&!Arrays.equals(original,revision(game,d)))throw new IOException("配件已在别处修改，请重新打开");
    if(Files.exists(NativeStudio.path(game,d.pack,d.id))||StudioAmmo.exists(game,d.pack,d.id))throw new IOException("同包武器或弹药已占用此编号");
    validate(game,d,true);
    Files.createDirectories(path.getParent());
    var tmp=Files.createTempFile(path.getParent(),".attachment-",".tmp");
    try{Files.writeString(tmp,JSON.toJson(d));if(original==null)Files.move(tmp,path);else Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
    finally{Files.deleteIfExists(tmp);}
  }
  static void verifyName(String name,String description,String rarity)throws IOException{
    if(name==null||name.isBlank()||name.length()>100||description==null||description.length()>1000||!StudioProjects.GRADES.contains(rarity))throw new IOException("名称、说明或稀有度无效");
  }
  static void range(double v,double low,double high,String label)throws IOException{
    if(!Double.isFinite(v)||v<low||v>high)throw new IOException(label+"须在 "+low+"–"+high+" 范围内");
  }
  public static void validate(Path game,Draft d,boolean draft)throws IOException{
    verifyName(d.name,d.description,d.rarity);
    if(d.type==null||d.extra==null||d.extra.contains(null)||d.extra.contains(d.type)||d.extra.contains(Type.MAGAZINE)||d.type==Type.MAGAZINE&&!d.extra.isEmpty()||(d.extra.contains(Type.SCOPE)||d.extra.contains(Type.SUBWEAPON)))throw new IOException("安装类型不兼容");
    if(d.conflicts==null||d.conflicts.contains(null)||d.conflicts.contains(d.type)||d.conflicts.stream().anyMatch(d.extra::contains))
      throw new IOException("互斥项不能是这件配件自己的适用槽");
    StudioAttachmentBehavior.validate(d);
    if(d.level<0||d.level>20)throw new IOException("配件等级须在 0–20 范围内");
    if(d.type==Type.MAGAZINE&&(d.level<1||d.level>2))throw new IOException("弹匣升级请选择档位 1 或 2");
    range(d.size,.01,32,"配件比例");range(d.zoom,1,32,"瞄具倍率");range(d.soundScale,0,1,"枪声范围倍率");range(d.flashScale,0,5,"枪口焰光倍率");
    NativeStudio.position(d.anchor);for(double v:NativeStudio.position(d.rotation))range(v,-360,360,"安装旋转");
    if(d.modifiers==null||d.modifiers.size()>24)throw new IOException("最多可设置 24 条属性");
    for(var m:d.modifiers){if(m==null||m.op()==null||m.stat()==null)throw new IOException("存在无效的属性规则");range(m.value(),-1000,1000,"属性数值");}
    if(d.mesh.isBlank()!=d.texture.isBlank())throw new IOException("模型和贴图需一起导入");
    if(!d.mesh.isBlank()){assetPath(game,d.pack,d.mesh,".json");assetPath(game,d.pack,d.texture,".png");}
    if(!d.icon.isBlank())assetPath(game,d.pack,d.icon,".png");
    if(d.skins==null||d.skins.size()>16)throw new IOException("每个配件最多制作 16 套外观");
    var skinIds=new HashSet<String>();
    for(var skin:d.skins){
      if(skin==null||Set.of("default","vanilla").contains(skin.id)||!skinIds.add(NativeStudio.id(skin.id)))throw new IOException("外观编号重复或保留");
      verifyName(skin.name,skin.description,"common");
      if(skin.mesh.isBlank()&&skin.texture.isBlank()&&!StudioAttachmentPaint.active(skin.paint))throw new IOException("外观 "+skin.name+" 需要替换模型、贴图或添加涂装区");
      StudioAttachmentPaint.validate(skin.paint,paintMesh(d,skin));
      if(!skin.mesh.isBlank())assetPath(game,d.pack,skin.mesh,".json");
      if(!skin.texture.isBlank())assetPath(game,d.pack,skin.texture,".png");
      if(!skin.meshTexture.isBlank())assetPath(game,d.pack,skin.meshTexture,".png");
      if(skin.mesh.isBlank()&&(!skin.meshTexture.isBlank()||!skin.anchor.isBlank()))
        throw new IOException("外观 "+skin.name+" 没有替换模型，不能保存独立贴图来源或贴合点");
      if(!skin.anchor.isBlank())NativeStudio.position(skin.anchor);
    }
    if(d.type==Type.MAGAZINE&&!d.skins.isEmpty())throw new IOException("原生弹匣升级用的是枪身网格，不能添加配件皮肤");
    if(!draft&&d.type!=Type.MAGAZINE&&d.mesh.isBlank())throw new IOException("请导入配件模型和贴图，或选择原枪模型驱动的弹匣升级");
  }
  private static Path assetPath(Path game,String pack,String hash,String extension)throws IOException{
    if(hash==null||!hash.matches("[a-f0-9]{64}"))throw new IOException("项目素材编号损坏");
    return folder(game,pack).resolve("assets").resolve(hash+extension);
  }
  public static byte[] assetBytes(Path game,String pack,String hash,String ext)throws IOException{
    var bytes=StudioModel.bytes(assetPath(game,pack,hash,ext));
    if(!hash(bytes).equals(hash))throw new IOException("项目素材已损坏："+hash.substring(0,12));
    return bytes;
  }
  static String store(Path game,String pack,byte[] payload,String extension)throws IOException{
    String hash=hash(payload);var path=assetPath(game,pack,hash,extension);Files.createDirectories(path.getParent());
    if(Files.exists(path)){assetBytes(game,pack,hash,extension);return hash;}
    var tmp=Files.createTempFile(path.getParent(),".stage-",".tmp");
    try{Files.write(tmp,payload);try{Files.move(tmp,path);}catch(FileAlreadyExistsException ex){assetBytes(game,pack,hash,extension);}}
    finally{Files.deleteIfExists(tmp);}
    return hash;
  }
  private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
  public static void importModel(Path game,Draft d,String model,String texture,double objScale)throws IOException{
    if(model.isBlank())throw new IOException("请选择配件模型");
    range(objScale,.01,256,"OBJ 导入倍率");var a=StudioModel.read("workshop_attachment",model,texture,true,objScale);
    if(new StudioLayout(a).faceCount()==0)throw new IOException("模型没有可显示的面");
    String mesh=store(game,d.pack,JSON.toJson(a.geo()).getBytes(java.nio.charset.StandardCharsets.UTF_8),".json");
    if(!d.mesh.equals(mesh)&&d.skins.stream().anyMatch(s->s.mesh.isBlank()&&StudioAttachmentPaint.active(s.paint)))
      throw new IOException("有外观的涂装区使用基础模型，请先移除对应选区");
    String image=store(game,d.pack,a.png(),".png");d.mesh=mesh;d.texture=image;
  }
  public static void importIcon(Path game,Draft d,String path)throws IOException{
    if(path.isBlank())throw new IOException("请选择透明 PNG 图标");
    d.icon=store(game,d.pack,StudioModel.png(StudioModel.bytes(Path.of(path))),".png");
  }
  public static void importSkinTexture(Path game,Draft d,Skin skin,String path)throws IOException{
    if(path.isBlank())throw new IOException("请选择外观 PNG");
    var data=StudioModel.png(StudioModel.bytes(Path.of(path)));
    if(!skin.meshTexture.isBlank()){
      var base=java.nio.ByteBuffer.wrap(assetBytes(game,d.pack,skin.meshTexture,".png"));
      var actual=java.nio.ByteBuffer.wrap(data);
      if(actual.getLong(16)!=base.getLong(16))
        throw new IOException("替换 PNG 必须使用模型图集的 "+base.getInt(16)+" × "+base.getInt(20)+" 像素版式");
    }
    skin.texture=store(game,d.pack,data,".png");
  }
  public static void importSkinMesh(Path game,Draft d,Skin skin,String source,double objScale)throws IOException{
    importSkinMesh(game,d,skin,source,objScale,false);
  }
  public static void importSkinMesh(Path game,Draft d,Skin skin,String source,double objScale,boolean keepMaterials)throws IOException{
    if(source.isBlank())throw new IOException("请选择外观模型");
    if(d.texture.isBlank())throw new IOException("请先导入配件的基础模型和贴图");
    range(objScale,.01,256,"OBJ 导入倍率");
    String tex=skin.texture.isBlank()?d.texture:skin.texture;
    var asset=StudioModel.read("workshop_skin",source,keepMaterials?"":assetPath(game,d.pack,tex,".png").toString(),true,objScale);
    if(new StudioLayout(asset).faceCount()==0)throw new IOException("外观模型没有可显示的面");
    var mesh=store(game,d.pack,JSON.toJson(asset.geo()).getBytes(java.nio.charset.StandardCharsets.UTF_8),".json");
    StudioAttachmentPaint.validate(skin.paint,mesh);
    String materials=keepMaterials?store(game,d.pack,asset.png(),".png"):"";
    if(!skin.mesh.equals(mesh))skin.anchor="";
    skin.mesh=mesh;skin.meshTexture=materials;
    if(keepMaterials)skin.texture="";
  }
  public static void clearSkinMesh(Draft d,Skin skin)throws IOException{
    StudioAttachmentPaint.validate(skin.paint,d.mesh);
    // An explicit override for the replacement layout doesn't belong on the base model.
    if(!skin.meshTexture.isBlank())skin.texture="";
    skin.mesh=skin.meshTexture=skin.anchor="";
  }
  public static Model model(Path game,Draft d)throws IOException{return model(game,d,null);}
  public static Model model(Path game,Draft d,Skin skin)throws IOException{
    Model base=paintCanvas(game,d,skin);
    if(skin==null||!StudioAttachmentPaint.active(skin.paint))return base;
    byte[] painted=StudioAttachmentPaint.bake(base.layout,paintMesh(d,skin),skin.paint);
    return new Model(base.geometry,painted,new StudioLayout(new StudioModel.Asset(base.geometry,painted)));
  }
  public static StudioLayout fittingSource(Path game,Draft d)throws IOException{
    return fittingSource(game,d,null);
  }
  public static StudioLayout fittingSource(Path game,Draft d,Skin skin)throws IOException{
    return new StudioLayout(source(game,d,skin));
  }
  public static String paintMesh(Draft d,Skin skin){return skin==null||skin.mesh.isBlank()?d.mesh:skin.mesh;}
  private static StudioModel.Asset source(Path game,Draft d,Skin skin)throws IOException{
    String mesh=paintMesh(d,skin);
    String texture=skin==null?d.texture:!skin.texture.isBlank()?skin.texture:!skin.meshTexture.isBlank()?skin.meshTexture:d.texture;
    var geo=JsonParser.parseString(new String(assetBytes(game,d.pack,mesh,".json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    return new StudioModel.Asset(geo,assetBytes(game,d.pack,texture,".png"));
  }
  public static Model paintCanvas(Path game,Draft d,Skin skin)throws IOException{
    double[] origin=NativeStudio.position(d.anchor);range(d.size,.01,32,"配件比例");
    var asset=source(game,d,skin);
    // Align the replacement to the base coordinates before applying inherited eye/emitter points.
    // Locators supplied by the replacement model move with its geometry.
    if(skin!=null&&!skin.anchor.isBlank()){
      if(skin.mesh.isBlank())throw new IOException("请先导入替换模型再调整外观贴合点");
      double[] fit=NativeStudio.position(skin.anchor);
      transform(asset,1,origin[0]-fit[0],origin[1]-fit[1],origin[2]-fit[2]);
    }
    StudioOpticAnchors.prepare(d,asset,skin!=null&&!skin.mesh.isBlank()&&(!skin.mesh.equals(d.mesh)||!skin.anchor.isBlank()));
    StudioAttachmentBehavior.prepareLaser(d,asset);
    transform(asset,d.size,-origin[0]*d.size,-origin[1]*d.size,-origin[2]*d.size);
    return new Model(asset.geo(),asset.png(),new StudioLayout(asset));
  }
  private static void transform(StudioModel.Asset asset,double size,double x,double y,double z)throws IOException{
    if(size==1&&x==0&&y==0&&z==0)return;
    var bones=StudioSizing.bones(asset);var map=new LinkedHashMap<String,double[]>();
    var t=new double[]{size,size,size,x,y,z};
    for(var en:bones.entrySet()){
      map.put("b:"+en.getKey(),t);
      for(int i=0;i<arr(en.getValue(),"cubes").size();i++)map.put("c:"+en.getKey()+"/cube/"+i,t);
    }
    StudioSizing.bake(bones,map);
  }
  static byte[] generatedIcon(Model model)throws IOException{
    var image=new java.awt.image.BufferedImage(48,48,java.awt.image.BufferedImage.TYPE_INT_ARGB);
    if(model!=null)image.setRGB(0,0,48,48,model.layout.icon(0,48,48),0,48);
    else{var g=image.createGraphics();try{g.setColor(new java.awt.Color(0x253341));g.fillRect(17,7,14,33);g.setColor(new java.awt.Color(0x9ab5c5));g.fillRect(18,9,4,28);g.fillRect(15,38,18,4);}finally{g.dispose();}}
    var out=new ByteArrayOutputStream();ImageIO.write(image,"PNG",out);return out.toByteArray();
  }
  public static double[] rotation(Draft d)throws IOException{return NativeStudio.position(d.rotation);}
  public static void emit(Path game,Draft d,String ns,Map<String,byte[]> files,JsonObject registry,JsonObject lang)throws IOException{
    validate(game,d,false);
    var base="assets/"+ns+"/";String key=d.id;
    var def=obj("Slot",d.type.key(),"Level",d.level);
    if(d.type==Type.SCOPE&&!d.requiresRail)def.addProperty("RequiresRail",false);
    if(d.allowSharedMount)def.addProperty("AllowSharedMount",true);
    if(!d.conflicts.isEmpty())def.add("ConflictsWith",JSON.toJsonTree(d.conflicts.stream().map(Type::key).sorted().toList()));
    if(!d.extra.isEmpty())def.add("ExtraSlots",JSON.toJsonTree(d.extra.stream().map(Type::key).sorted().toList()));
    var r=rotation(d);if(Arrays.stream(r).anyMatch(v->v!=0))def.add("Rotation",obj("X",r[0],"Y",r[1],"Z",r[2]));
    var modifiers=new JsonArray();for(var m:d.modifiers)modifiers.add(obj("Prop",m.stat.key,"Op",m.op.key,"Value",m.value));
    if(!modifiers.isEmpty())def.add("Modifiers",modifiers);
    if(d.type==Type.MUZZLE&&d.silenced){def.addProperty("IsSilenced",true);def.addProperty("SoundRadiusMultiplier",d.soundScale);def.addProperty("MuzzleFlashScale",d.flashScale);}
    Model part=null;
    if(d.type!=Type.MAGAZINE){
      part=model(game,d);
      String model="models/bedrock/attachment/"+key+".geo.json",texture="textures/bedrock/attachment/"+key+".png";
      NativeStudio.put(files,base+model,part.geometry);files.put(base+texture,part.texture);
      def.addProperty("Model",ns+":"+model);def.addProperty("Texture",ns+":"+texture);
    }
    StudioAttachmentBehavior.emit(game,d,ns,part,def,files);
    if(!d.skins.isEmpty()){
      var variants=new JsonArray();int order=d.skins.size();
      for(var skin:d.skins){
        Model variant;
        try{variant=model(game,d,skin);StudioAttachmentBehavior.validateModel(d,variant);}
        catch(Exception e){throw new IOException("外观 "+skin.name+"："+e.getMessage(),e);}
        var entry=obj("Id",skin.id,"Name",skin.name,"Description",skin.description,"Priority",order--);
        String resource=key+"/"+skin.id;
        if(!skin.mesh.isBlank()){
          String geo="models/bedrock/attachment/skins/"+resource+".geo.json";
          NativeStudio.put(files,base+geo,variant.geometry);entry.addProperty("Model",ns+":"+geo);
        }
        if(!skin.texture.isBlank()||!skin.meshTexture.isBlank()||StudioAttachmentPaint.active(skin.paint)){
          String png="textures/bedrock/attachment/skins/"+resource+".png";
          files.put(base+png,variant.texture);entry.addProperty("Texture",ns+":"+png);
        }
        variants.add(entry);
      }
      def.add("Skins",variants);
    }
    NativeStudio.put(files,"data/"+ns+"/sbw/attachments/"+key+".json",def);
    files.put(base+"textures/item/"+key+".png",d.icon.isBlank()?generatedIcon(part):assetBytes(game,d.pack,d.icon,".png"));
    NativeStudio.put(files,base+"models/item/"+key+".json",obj("parent","minecraft:item/generated","textures",obj("layer0",ns+":item/"+key)));
    registry.add(key,obj("MaxStackSize",1,"Rarity",d.rarity,"ItemTabs",List.of("superbwarfare:attachment")));
    lang.addProperty("item."+ns+"."+key,d.name);
    if(!d.description.isBlank())lang.addProperty("workshop.description."+ns+"."+key,d.description);
  }
}
