package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;
import net.minecraft.resources.ResourceLocation;
import static dev.junran.gunworkshop.studio.ThirdMotion.*;
import static dev.junran.gunworkshop.studio.NativeStudio.HandStyle;

/** Independent client artwork for a registered item. Each revision contains only changed tracks. */
public final class NativePosePatch {
  public static final String DIR="workshop_native_poses";
  public static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
  public record Change(Integer end,Map<Track,TreeMap<Integer,Key>> tracks,Set<Track> removed){}
  public record Patch(int version,UUID series,String target,Float scale,HandStyle hand,Map<State,Change> states){
    public boolean empty(){return scale==null&&hand==null&&states.isEmpty();}
  }
  public record Pose(Book motion,float scale,HandStyle hand){}
  public static Patch diff(UUID series,ResourceLocation id,Pose base,Pose next)throws IOException{
    base.motion.validate();next.motion.validate();var states=new EnumMap<State,Change>(State.class);
    for(var state:State.values()){
      var a=base.motion.clips.get(state);var b=next.motion.clips.get(state);if(a==null&&b==null)continue;
      var changed=new EnumMap<Track,TreeMap<Integer,Key>>(Track.class);var removed=EnumSet.noneOf(Track.class);
      for(var t:Track.values()){var old=a==null?Collections.emptyNavigableMap():a.keys(t);var val=b==null?Collections.<Integer,Key>emptyNavigableMap():b.keys(t);if(old.equals(val))continue;if(val.isEmpty())removed.add(t);else changed.put(t,new TreeMap<>(val));}
      Integer end=b!=null&&!b.tracks.isEmpty()&&b.end!=base.motion.end(state)?b.end:null;
      if(end!=null||!changed.isEmpty()||!removed.isEmpty())states.put(state,new Change(end,changed,removed));
    }var out=new Patch(1,series,id.toString(),Float.compare(base.scale,next.scale)==0?null:next.scale,base.hand==next.hand?null:next.hand,states);validate(out,id);return out;
  }
  public static void validate(Patch p,ResourceLocation id)throws IOException{
    if(p==null||p.version!=1||p.series==null||!id.toString().equals(p.target)||p.states==null||p.scale!=null&&(!Float.isFinite(p.scale)||p.scale<.5||p.scale>2))throw new IOException("扩展版本、目标或比例无效");int count=0;
    for(var en:p.states.entrySet()){var c=en.getValue();if(en.getKey()==null||c==null||c.tracks==null||c.removed==null||c.removed.stream().anyMatch(Objects::isNull)||c.end!=null&&(c.end<1||c.end>3600))throw new IOException("无效状态片段");
      for(var t:c.tracks.entrySet()){if(t.getKey()==null||t.getValue()==null||t.getValue().isEmpty()||c.removed.contains(t.getKey()))throw new IOException("轨道为空或有冲突");for(var k:t.getValue().entrySet()){if(k.getKey()==null)throw new IOException("关键帧缺少时间");if(++count>8192)throw new IOException("关键帧超过上限");ThirdMotion.validateKey(t.getKey(),k.getKey(),k.getValue(),c.end==null?3600:c.end);}}}
  }
  public static Pose apply(ResourceLocation id,Pose base,Patch p)throws IOException{
    validate(p,id);var book=base.motion.copy();for(var e:p.states.entrySet()){var c=book.edit(e.getKey());var ch=e.getValue();if(ch.end!=null)c.end=ch.end;ch.removed.forEach(c.tracks::remove);ch.tracks.forEach((k,v)->c.tracks.put(k,new TreeMap<>(v)));if(c.tracks.isEmpty())book.clips.remove(e.getKey());}book.validate();return new Pose(book,p.scale==null?base.scale:p.scale,p.hand==null?base.hand:p.hand);
  }
  static String safeKey(ResourceLocation id){return UUID.nameUUIDFromBytes(id.toString().getBytes(StandardCharsets.UTF_8)).toString();}
  static byte[] current(Path file)throws IOException{if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return null;if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>2*1024*1024)throw new IOException("无法识别该工程文件");return Files.readAllBytes(file);}
  public static final class Session {
    public final ResourceLocation target;public final Path game;final Path file;final byte[] opened;public final UUID series;public final Patch saved;
    public Session(Path game,ResourceLocation id)throws IOException{this.game=game;target=id;file=NativeStudio.root(game).resolve("native-poses").resolve(safeKey(id)+".json");opened=current(file);saved=opened==null?null:JSON.fromJson(new String(opened,StandardCharsets.UTF_8),Patch.class);if(opened!=null)validate(saved,id);series=saved==null?UUID.randomUUID():saved.series;}
    public Path publish(Pose base,Pose next)throws IOException{
      var p=diff(series,target,base,next);if(p.empty()&&saved==null)throw new IOException("还没有修改可导出");byte[] body=JSON.toJson(p).getBytes(StandardCharsets.UTF_8);
      return publishArtwork(game,target,file,opened,body,DIR,"pose","第三人称");
    }
  }
  static Path publishArtwork(Path game,ResourceLocation target,Path file,byte[] opened,byte[] body,String folder,String prefix,String title)throws IOException{
      if(!Arrays.equals(opened,current(file)))throw new IOException("工程已在别处修改，请重新打开");String shortHash;
      try{shortHash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body),0,8);}catch(NoSuchAlgorithmException ex){throw new AssertionError(ex);}
      var dest=game.resolve("resourcepacks");Files.createDirectories(dest);Files.createDirectories(file.getParent());String slug=target.getPath().replace('/','_');slug=slug.substring(0,Math.min(32,slug.length()));var out=dest.resolve("workshop-"+prefix+"-"+slug+"-"+shortHash+".zip");var tmp=Files.createTempFile(dest,".pose-",".tmp");var draft=Files.createTempFile(file.getParent(),".pose-",".tmp");try{
        try(var z=new ZipOutputStream(Files.newOutputStream(tmp))){var meta=new JsonObject();var info=new JsonObject();info.addProperty("pack_format",15);info.addProperty("description","工坊"+title+" · "+target+" · "+shortHash.substring(0,6));meta.add("pack",info);entry(z,"pack.mcmeta",JSON.toJson(meta).getBytes(StandardCharsets.UTF_8));entry(z,"assets/"+target.getNamespace()+"/"+folder+"/"+target.getPath()+".json",body);}
        Files.write(draft,body);boolean fresh=!Files.exists(out,LinkOption.NOFOLLOW_LINKS);if(fresh)Files.move(tmp,out);else if(!Files.isRegularFile(out,LinkOption.NOFOLLOW_LINKS)||Files.mismatch(tmp,out)!=-1)throw new IOException("已有同名资源包但内容不同，保留原文件");try{Files.move(draft,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(IOException ex){if(fresh)Files.deleteIfExists(out);throw ex;}return out;
      }finally{Files.deleteIfExists(tmp);Files.deleteIfExists(draft);}
    }
    private static void entry(ZipOutputStream z,String n,byte[] v)throws IOException{var e=new ZipEntry(n);e.setTime(0);z.putNextEntry(e);z.write(v);z.closeEntry();}
}
