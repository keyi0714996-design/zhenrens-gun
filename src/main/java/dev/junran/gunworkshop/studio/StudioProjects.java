package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** A project is its own directory. Legacy directories need no migration to be opened. */
public final class StudioProjects {
  public record Pack(String id,String title){}
  public static final String MANIFEST="project.metadata";
  public static final String LAYOUT="project.layout";
  static final String LOCAL="1";
  public static Path folder(Path game,String pack)throws IOException{return NativeStudio.root(game).resolve("projects").resolve(NativeStudio.id(pack));}
  static Path legacyGroup(Path game,String pack,String group)throws IOException{return NativeStudio.root(game).resolve(group).resolve(NativeStudio.id(pack));}
  public static Path group(Path game,String pack,String group)throws IOException{
    Path base=folder(game,pack),marker=base.resolve(LAYOUT);
    if(!Files.exists(marker,LinkOption.NOFOLLOW_LINKS))return legacyGroup(game,pack,group);
    if(!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||Files.size(marker)>8||!Files.readString(marker).equals(LOCAL))
      throw new IOException("无法识别工程目录格式："+pack);
    return base.resolve(group);
  }
  public static List<Pack> packs(Path game)throws IOException {
    var root=NativeStudio.root(game).resolve("projects");if(!Files.isDirectory(root))return List.of();
    List<Pack> out=new ArrayList<>();try(var dirs=Files.list(root)){
      for(Path p:dirs.sorted().toList()){
        String id=p.getFileName().toString();if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)||!id.matches("[a-z][a-z0-9_]{0,29}"))continue;
        Path f=p.resolve(MANIFEST);String title=id;
        if(Files.exists(f,LinkOption.NOFOLLOW_LINKS)){var b=StudioAreas.current(f);try{title=Objects.requireNonNull(JSON.fromJson(new String(b,java.nio.charset.StandardCharsets.UTF_8),Pack.class)).title();if(title==null||title.isBlank())throw new IllegalArgumentException();}catch(RuntimeException ex){throw new IOException("包信息损坏："+id,ex);}}
        out.add(new Pack(id,title));
      }
    }return List.copyOf(out);
  }
  public static Pack create(Path game,String id,String title)throws IOException {
    NativeStudio.id(id);title=title.strip();if(title.isEmpty()||title.length()>100)throw new IOException("请填写包名称（最多 100 字）");
    var root=NativeStudio.root(game).resolve("projects");Files.createDirectories(root);var dir=root.resolve(id);var p=new Pack(id,title);
    checkVacant(game,id);
    Files.createDirectory(dir);
    try{
      Files.writeString(dir.resolve(MANIFEST),JSON.toJson(p),StandardOpenOption.CREATE_NEW);
      Files.writeString(dir.resolve(LAYOUT),LOCAL,StandardOpenOption.CREATE_NEW);
    }catch(IOException ex){
      try{Files.deleteIfExists(dir.resolve(LAYOUT));Files.deleteIfExists(dir.resolve(MANIFEST));Files.delete(dir);}
      catch(IOException suppressed){ex.addSuppressed(suppressed);}throw ex;
    }
    return p;
  }
  public static void checkVacant(Path game,String pack)throws IOException{
    if(Files.exists(folder(game,pack),LinkOption.NOFOLLOW_LINKS)
        ||Files.exists(legacyGroup(game,pack,"attachments"),LinkOption.NOFOLLOW_LINKS)
        ||Files.exists(legacyGroup(game,pack,"ammunition"),LinkOption.NOFOLLOW_LINKS))
      throw new IOException("已存在同编号工程："+pack+"。原稿保留；如需恢复，请导入另一套工坊。");
  }
  public enum Feed { BOX("弹匣换弹"),ROUND("逐发装填"),BACKPACK("背包供弹"),NONE("无需子弹");public final String label;Feed(String v){label=v;} }
  public enum Family {
    Handgun("手枪","半自动手枪","左轮手枪","自动手枪"),Smg("冲锋枪","常规冲锋枪","紧凑冲锋枪"),Rifle("步枪","突击步枪","栓动步枪","杠杆步枪"),Shotgun("霰弹枪","泵动","半自动","折开式"),Sniper("精确步枪","栓动","半自动"),MachineGun("机枪","轻机枪","重机枪","转管"),Launcher("发射器","直射","曲射"),Bow("弓","反曲弓","复合弓"),Crossbow("弩","单发弩","连发弩"),Special("特殊装备","持续喷射","能量工具"),Other("其他","其他"),Custom("自定义","自定义");
    public final String label;public final List<String> sub; Family(String name,String...k){label=name;sub=List.of(k);}
    public NativeStudio.Kind runtime(String subtype){return switch(this){case Launcher->subtype.equals("曲射")?NativeStudio.Kind.CurvedLauncher:NativeStudio.Kind.DirectLauncher;case Bow,Crossbow,Special,Other,Custom->NativeStudio.Kind.Special;default->NativeStudio.Kind.valueOf(name());};}
    public static Family of(NativeStudio.Draft d){if(d.authorFamily!=null)return d.authorFamily;return switch(d.kind){case Special->Special;case DirectLauncher,CurvedLauncher->Launcher;default->valueOf(d.kind.name());};}
  }
  public static final List<String> GRADES=List.of("common","uncommon","rare","epic","legendary");
  public static void validate(NativeStudio.Draft d)throws IOException{
    if(d.description==null||d.description.length()>1000||d.subtype==null||d.subtype.length()>64||d.authorFamily!=null&&d.subtype.isBlank()||d.fontId==null||!d.fontId.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")||d.descColor==null||!d.descColor.matches("#[a-fA-F0-9]{6}")||!GRADES.contains(d.rarity))throw new IOException("检查子类型、说明、字体资源名、颜色（#RRGGBB）及稀有度");
  }
  public static void update(Path game,NativeStudio.Draft d,byte[] original)throws IOException{
    if(!Arrays.equals(original,NativeStudio.draftBytes(game,d)))throw new IOException("草稿已在别处修改，请重新打开");NativeStudio.save(game,d,false);
  }
}
