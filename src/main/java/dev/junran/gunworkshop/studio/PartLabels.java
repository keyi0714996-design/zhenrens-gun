package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Editor-only metadata. No aliases are ever passed to model, animation, or gameplay readers. */
public final class PartLabels {
    public record Entry(String name,List<String> tags) {
        public Entry { tags=List.copyOf(tags); }
    }
    public static final Entry EMPTY=new Entry("",List.of());
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final JsonObject TERMS;
    static {
        try(var in=PartLabels.class.getResourceAsStream("/dev/junran/gunworkshop/part-terms-zh.json");
            var r=new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8)){
            TERMS=JsonParser.parseReader(r).getAsJsonObject();
        }catch(IOException e){throw new ExceptionInInitializerError(e);}
    }
    public static List<String> terms(String type,String id){
        var e=TERMS.getAsJsonObject(type).get(id.toLowerCase(Locale.ROOT));
        return e==null?List.of():e.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList();
    }
    public static String clip(String id){
        var ts=terms("clip",id);return ts.isEmpty()?id:ts.getFirst()+" · "+id;
    }
    public static String signature(JsonObject geo){
        var bones=new JsonArray();for(var g:geo.getAsJsonArray("minecraft:geometry"))bones.add(g.getAsJsonObject().get("bones"));
        return StudioAreas.hash(bones.toString().getBytes(StandardCharsets.UTF_8));
    }
    public static PartLabels draft(Path game,NativeStudio.Draft d,String signature)throws IOException{
        Path legacy=legacyFile(game,"project",d.pack,d.id,signature);
        Path local=StudioProjects.folder(game,d.pack).resolve("labels").resolve(legacy.getFileName());
        return new PartLabels(local,legacy);
    }
    private final Path file,fallback;
    private Map<String,Entry> rows=Map.of();
    public String issue="";
    private static Path legacyFile(Path game,String... scope){
        String fingerprint=StudioAreas.hash(JSON.toJson(scope).getBytes(StandardCharsets.UTF_8));
        return NativeStudio.root(game).resolve("part-labels").resolve(fingerprint+".json");
    }
    public PartLabels(Path game,String... scope){this(legacyFile(game,scope),(Path)null);}
    private PartLabels(Path file,Path fallback){this.file=file;this.fallback=fallback;reload();}
    public Path backupFile(){return Files.exists(file,LinkOption.NOFOLLOW_LINKS)||fallback==null?file:fallback;}
    private Map<String,Entry> read() throws IOException {
        Path file=backupFile();
        if(Files.notExists(file))return new TreeMap<>();
        if(Files.size(file)>8_000_000)throw new IOException("标注文件过大");
        try(var r=Files.newBufferedReader(file)){
            var doc=JsonParser.parseReader(r).getAsJsonObject();if(doc.get("version").getAsInt()!=1)throw new IOException("不支持的标注版本");
            var result=new TreeMap<String,Entry>();for(var e:doc.getAsJsonObject("parts").entrySet()){
                var v=e.getValue().getAsJsonObject();var ts=v.getAsJsonArray("tags").asList().stream().map(JsonElement::getAsString).toList();
                result.put(e.getKey(),new Entry(v.get("name").getAsString(),ts));
            }return result;
        }catch(RuntimeException ex){throw new IOException("无法读取部件标注，原文件保留",ex);}
    }
    public void reload(){try{rows=read();issue="";}catch(IOException ex){issue=ex.getMessage();}}
    public Entry get(String key){return rows.getOrDefault(key,EMPTY);}
    public String title(String key,String id){
        String name=get(key).name();var ts=terms("part",id);
        if(name.isEmpty()&&!ts.isEmpty())name=ts.getFirst();
        return name.isEmpty()||name.equals(id)?id:name+" · "+id;
    }
    public boolean matches(String key,String id,String query){
        var row=get(key);return (id+" "+row.name()+" "+String.join(" ",row.tags())+" "+String.join(" ",terms("part",id))).toLowerCase(Locale.ROOT).contains(query.strip().toLowerCase(Locale.ROOT));
    }
    public static Entry parse(String name,String tags)throws IOException{
        name=name.strip();if(name.length()>64||name.chars().anyMatch(Character::isISOControl))throw new IOException("名称最多 64 字，不能含控制字符");
        var seen=new LinkedHashMap<String,String>();for(String raw:tags.split("[，,、;；\\n]")){
            String t=raw.strip();if(t.isEmpty())continue;
            if(t.length()>32||t.chars().anyMatch(Character::isISOControl))throw new IOException("每个标签最多 32 字，不能含控制字符");
            seen.putIfAbsent(t.toLowerCase(Locale.ROOT),t);
        }
        if(seen.size()>12)throw new IOException("每个部件最多 12 个标签");
        return new Entry(name,List.copyOf(seen.values()));
    }
    /** Compare the selected row with the edit dialog's original value, merge other windows' rows. */
    public void save(String key,Entry before,Entry after)throws IOException {
        synchronized(PartLabels.class){
            var latest=read();if(!Objects.equals(latest.getOrDefault(key,EMPTY),before))throw new IOException("这个部件已在别处修改，请取消后重开标注");
            if(!before.equals(after)){
                if(after.equals(EMPTY))latest.remove(key);else latest.put(key,after);
                var doc=new JsonObject();doc.addProperty("version",1);doc.add("parts",JSON.toJsonTree(latest));
                Files.createDirectories(file.getParent());var temp=Files.createTempFile(file.getParent(),".part-label-",".tmp");
                try{Files.writeString(temp,JSON.toJson(doc));Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                finally{Files.deleteIfExists(temp);}
            }rows=latest;issue="";
        }
    }
}
