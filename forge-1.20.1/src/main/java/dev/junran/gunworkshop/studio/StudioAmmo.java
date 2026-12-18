package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** A named inventory round plus the SBW consumer used when a weapon selects that round. */
public final class StudioAmmo {
  private StudioAmmo() {}
  public static final class Draft {
    public String pack="",id="",name="",description="",rarity="common",icon="";
    public int stack=64;
    public StudioShot shot=new StudioShot();
    public Draft copy(){return JSON.fromJson(JSON.toJsonTree(this),Draft.class);}
  }
  private static Path folder(Path game,String pack)throws IOException{return StudioProjects.group(game,pack,"ammunition");}
  private static Path file(Path game,String pack,String id)throws IOException{return folder(game,pack).resolve(NativeStudio.id(id)+".json");}
  static boolean exists(Path game,String pack,String id)throws IOException{return Files.isRegularFile(file(game,pack,id),LinkOption.NOFOLLOW_LINKS);}
  public static List<Draft> list(Path game,String pack)throws IOException{
    var root=folder(game,pack);if(!Files.isDirectory(root))return List.of();var out=new ArrayList<Draft>();
    try(var paths=Files.list(root)){for(var p:paths.filter(x->x.toString().endsWith(".json")&&Files.isRegularFile(x,LinkOption.NOFOLLOW_LINKS)).sorted().toList()){
      var d=JSON.fromJson(Files.readString(p),Draft.class);
      if(d==null||!pack.equals(d.pack)||!p.equals(file(game,d.pack,d.id)))throw new IOException("弹药草稿编号与位置不一致："+p.getFileName());out.add(d);
    }}return List.copyOf(out);
  }
  public static byte[] revision(Path game,Draft d)throws IOException{return Files.readAllBytes(file(game,d.pack,d.id));}
  public static void validate(Draft d)throws IOException{
    StudioAttachments.verifyName(d.name,d.description,d.rarity);
    if(d.stack<1||d.stack>64||d.shot==null)throw new IOException("弹药堆叠数量须为 1–64");
    d.shot.validate();if(d.shot.trail!=null||d.shot.stats.has("RPM"))throw new IOException("射速与飞行粒子由武器页设置");
  }
  public static void save(Path game,Draft d,byte[] original)throws IOException{
    validate(d);var path=file(game,d.pack,d.id);
    if(original==null&&Files.exists(path))throw new IOException("此弹药编号已存在");
    if(original!=null&&!Arrays.equals(original,revision(game,d)))throw new IOException("弹药已在别处修改，请重新打开");
    if(Files.exists(NativeStudio.path(game,d.pack,d.id))||StudioAttachments.list(game,d.pack).stream().anyMatch(a->a.id.equals(d.id)))throw new IOException("同包武器或配件已占用此编号");
    Files.createDirectories(path.getParent());var tmp=Files.createTempFile(path.getParent(),".ammo-",".tmp");
    try{Files.writeString(tmp,JSON.toJson(d));if(original==null)Files.move(tmp,path);else Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
    finally{Files.deleteIfExists(tmp);}
  }
  public static void icon(Path game,Draft d,String path)throws IOException{
    if(path.isBlank())throw new IOException("请选择 PNG 图标");
    d.icon=StudioAttachments.store(game,d.pack,StudioModel.png(StudioModel.bytes(Path.of(path))),".png");
  }
  static JsonObject consumer(Draft d,String ns)throws IOException{
    validate(d);var data=obj("Ammo",ns+":"+d.id,"Icon",ns+":textures/item/"+d.id+".png");var stats=new JsonObject();d.shot.write(stats);
    if(stats.has("Projectile"))data.add("Projectile",stats.remove("Projectile"));
    if(!(stats.size()==0))data.add("Override",stats);
    return data;
  }
  public static void emit(Path game,Draft d,String ns,Map<String,byte[]> files,JsonObject items,JsonObject lang)throws IOException{
    validate(d);var base="assets/"+ns+"/";
    files.put(base+"textures/item/"+d.id+".png",d.icon.isBlank()?StudioAttachments.generatedIcon(null):StudioAttachments.assetBytes(game,d.pack,d.icon,".png"));
    NativeStudio.put(files,base+"models/item/"+d.id+".json",obj("parent","minecraft:item/generated","textures",obj("layer0",ns+":item/"+d.id)));
    items.add(d.id,obj("MaxStackSize",d.stack,"Rarity",d.rarity,"ItemTabs",List.of("superbwarfare:ammo")));
    lang.addProperty("item."+ns+"."+d.id,d.name);
    if(!d.description.isBlank())lang.addProperty("workshop.description."+ns+"."+d.id,d.description);
  }
}
