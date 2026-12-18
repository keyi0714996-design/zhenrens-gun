package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Source snapshots use pack-relative references; the actual importers determine dependencies. */
public final class StudioSource {
  private static final String PREFIX="@project/";
  private static final long MAX_BUNDLE=128L*1024*1024;
  public record Fields(String model,String texture,String animation) {
    public void apply(NativeStudio.Draft d){d.model=model;d.texture=texture;d.animation=animation;}
  }
  @FunctionalInterface interface Reader {byte[] read(Path path)throws IOException;}

  private static Path project(Path game,String pack)throws IOException{
    return NativeStudio.path(game,pack,"sources").getParent().toAbsolutePath().normalize();
  }
  public static boolean stored(String spec){return spec.startsWith(PREFIX);}
  private static boolean external(String spec){return !spec.isBlank()&&!stored(spec);}
  static boolean external(NativeStudio.Draft d){return external(d.model)||external(d.texture)||external(d.animation);}
  private static String key(Path relative){return relative.toString().replace('\\','/');}
  private static String leaf(Path path){return path.getFileName().toString();}
  private static Path path(Path game,String pack,String spec)throws IOException{
    if(spec.isBlank())return null;
    if(!stored(spec))return Path.of(spec).toAbsolutePath().normalize();
    var elements=spec.substring(PREFIX.length()).split("/",-1);
    if(elements.length!=2||!elements[0].matches("[0-9a-f]{64}")||elements[1].isBlank()
        ||elements[1].equals(".")||elements[1].equals("..")||elements[1].matches(".*[:\\\\].*"))
      throw new IOException("工程素材引用无效，请在模型页重新选择文件");
    return project(game,pack).resolve("sources").resolve(elements[0]).resolve(elements[1]);
  }
  private static byte[] checked(Path project,Path bundle,Path file)throws IOException{
    file=file.toAbsolutePath().normalize();
    if(!file.startsWith(bundle))throw new IOException("工程素材必须在归档目录中："+leaf(file));
    if(!Files.isRegularFile(file))throw new IOException("缺少工程素材「"+key(bundle.relativize(file))+"」，请恢复工程 sources 目录，或在模型页重新导入");
    var actualRoot=project.toRealPath();var actualBundle=bundle.toRealPath();
    if(!actualBundle.startsWith(actualRoot)||!file.toRealPath().startsWith(actualBundle))
      throw new IOException("工程素材不能指向工程外部："+leaf(file));
    return StudioModel.bytes(file);
  }
  private static String text(Path path){return path==null?"":path.toString();}

  static StudioModel.Asset model(Path game,String pack,String id,String model,String texture,boolean externalAnimation,double scale)throws IOException{
    var m=path(game,pack,model);var t=path(game,pack,texture);var p=project(game,pack);
    Reader reader=f->{
      Path input=f.toAbsolutePath().normalize();
      if(input.equals(t))return stored(texture)?checked(p,t.getParent(),input):StudioModel.bytes(input);
      if(stored(model))return checked(p,m.getParent(),input);
      return StudioModel.bytes(f);
    };
    return StudioModel.read(id,text(m),text(t),externalAnimation,scale,reader);
  }
  public static byte[] animation(Path game,String pack,String spec)throws IOException{
    Path file=path(game,pack,spec);
    return stored(spec)?checked(project(game,pack),file.getParent(),file):StudioModel.bytes(file);
  }
  public static Fields archive(Path game,NativeStudio.Draft d)throws IOException{
    String model=d.model,texture=d.texture,animation=d.animation;
    if(!external(d))return new Fields(model,texture,animation);
    Path p=project(game,d.pack);
    if(external(model)){
      var file=path(game,d.pack,model);var base=file.getParent();
      var files=new TreeMap<String,byte[]>();
      var override=path(game,d.pack,texture);
      Reader capture=input->{
        var normalized=input.toAbsolutePath().normalize();
        if(override!=null&&override.equals(normalized))
          return stored(d.texture)?checked(p,override.getParent(),normalized):StudioModel.bytes(normalized);
        return capture(base,normalized,files);
      };
      StudioModel.read(d.id,text(file),text(override),!animation.isBlank(),d.scale,capture);
      // An explicit PNG may have replaced missing original materials. Retain the originals
      // when readable so clearing the override later also works without the import folder.
      if(override!=null&&(model.toLowerCase(Locale.ROOT).endsWith(".obj")||model.toLowerCase(Locale.ROOT).endsWith(".bbmodel"))){
        var optional=new TreeMap<String,byte[]>(files);
        try{
          StudioModel.read(d.id,text(file),"",true,d.scale,input->capture(base,input,optional));
          files.putAll(optional);
        }catch(IOException|RuntimeException ignored){}
      }
      model=write(p,leaf(file),files);
    }
    if(external(texture)){
      var file=path(game,d.pack,texture);
      texture=write(p,leaf(file),Map.of(leaf(file),StudioModel.png(StudioModel.bytes(file))));
    }
    if(external(animation)){
      var file=path(game,d.pack,animation);
      byte[] raw=StudioModel.bytes(file);
      NativeStudio.parseAnimation(raw);
      animation=write(p,leaf(file),Map.of(leaf(file),raw));
    }
    return new Fields(model,texture,animation);
  }
  private static byte[] capture(Path base,Path file,Map<String,byte[]> files)throws IOException{
    file=file.toAbsolutePath().normalize();
    if(!file.startsWith(base))throw new IOException("请将模型依赖放在模型目录内："+leaf(file));
    var name=key(base.relativize(file));var existing=files.get(name);
    if(existing!=null)return existing;
    if(files.size()>=256)throw new IOException("模型素材超过 256 个文件");
    byte[] data=StudioModel.bytes(file);
    if(data.length+files.values().stream().mapToLong(b->b.length).sum()>MAX_BUNDLE)
      throw new IOException("模型及其依赖超过 128 MiB");
    files.put(name,data);
    return data;
  }
  private static String write(Path project,String main,Map<String,byte[]> files)throws IOException{
    if(!files.containsKey(main))throw new IOException("未捕获主要素材："+main);
    MessageDigest digest;
    try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    var sorted=new TreeMap<>(files);
    for(var entry:sorted.entrySet()){
      byte[] name=entry.getKey().getBytes(StandardCharsets.UTF_8),data=entry.getValue();
      digest.update(java.nio.ByteBuffer.allocate(8).putInt(name.length).putInt(data.length).array());
      digest.update(name);digest.update(data);
    }
    String hash=HexFormat.of().formatHex(digest.digest());
    Path bundle=project.resolve("sources").resolve(hash);
    Files.createDirectories(project);
    var realProject=project.toRealPath();
    for(var e:sorted.entrySet()){
      var file=bundle.resolve(e.getKey()).normalize();
      if(!file.startsWith(bundle))throw new IOException("素材归档路径无效");
      Files.createDirectories(file.getParent());
      if(!file.getParent().toRealPath().startsWith(realProject))throw new IOException("素材目录不能指向工程外部");
      if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
        var tmp=Files.createTempFile(file.getParent(),".source-",".tmp");
        try{
          Files.write(tmp,e.getValue());
          try{Files.move(tmp,file);}catch(FileAlreadyExistsException concurrent){}
        }finally{Files.deleteIfExists(tmp);}
      }
      if(!Arrays.equals(e.getValue(),checked(project,bundle,file)))throw new IOException("归档素材被外部修改："+e.getKey());
    }
    return PREFIX+hash+"/"+main;
  }
}
