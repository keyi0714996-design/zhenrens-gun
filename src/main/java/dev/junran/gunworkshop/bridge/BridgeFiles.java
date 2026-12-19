package dev.junran.gunworkshop.bridge;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import com.google.gson.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;

public final class BridgeFiles {
    public record Choice(String id,String name,String file,String version){}
    public static final List<Choice> choices=new ArrayList<>(); public static final Set<String> disabled=new TreeSet<>();public static boolean enabled=true;
    static Path prefs;static Path generated;static JsonArray items=new JsonArray(); static final String SCHEMA="bridge-4.10.17";
    static void atomic(Path tmp,Path dst)throws IOException{try{Files.move(tmp,dst,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException x){Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);}}
    public static synchronized void setting(String pack,boolean yes){boolean prev=enabled;var prior=new TreeSet<>(disabled);if(pack==null)enabled=yes;else if(yes)disabled.remove(pack);else disabled.add(pack);try{Files.createDirectories(prefs.getParent());Path tmp=Files.createTempFile(prefs.getParent(),"sbw-settings-",".tmp");Files.writeString(tmp,JSON.toJson(obj("enabled",enabled,"disabled",disabled)));atomic(tmp,prefs);}catch(IOException e){disabled.clear();disabled.addAll(prior);enabled=prev;throw new UncheckedIOException(e);}}
    private static Path input,rescan;
    private static int scanErrors;
    public static Path inputDirectory(){return input;}
    public static int scanErrors(){return scanErrors;}
    public static int registeredCount(){
        int count=0;
        for(var entry:items){
            var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(PackBridge.NS,entry.getAsJsonObject().get("key").getAsString());
            if(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id))count++;
        }
        return count;
    }
    public static synchronized void requestRescan(){try{Files.writeString(rescan,"rescan");}catch(IOException x){throw new UncheckedIOException(x);}}
    static void prepare(Path game)throws Exception{BridgeProfiles.load(game);BridgeMounts.load(game);input=game.resolve("sbw tacz").toAbsolutePath().normalize();Path cache=game.resolve(".sbw-tacz-cache");Files.createDirectories(input);Files.createDirectories(cache);rescan=cache.resolve("rescan-next-start");prefs=game.resolve("config/sbw-tacz.json");if(Files.isRegularFile(prefs)){var c=JsonParser.parseString(Files.readString(prefs)).getAsJsonObject();enabled=!c.has("enabled")||c.get("enabled").getAsBoolean();for(var x:array(c,"disabled"))disabled.add(x.getAsString());}
        List<PackInput> scans=new ArrayList<>();JsonArray errors=new JsonArray();try{try(var list=Files.list(input)){for(Path p:list.sorted().toList()){String n=p.getFileName().toString().toLowerCase(Locale.ROOT);if(!(Files.isDirectory(p)||n.endsWith(".zip")||n.endsWith(".jar")||n.endsWith(".tacz")))continue;try{scans.add(new PackInput(p));}catch(Exception x){errors.add(obj("file",n,"error",x.toString()));}}}
        scanErrors=errors.size();
        scans.sort(Comparator.<PackInput>comparingInt(p->(int)-p.names.stream().filter(n->PackCompiler.INDEX.matcher(n).matches()).count()).thenComparing(p->p.path.getFileName().toString()));var dupe=new HashMap<String,Integer>();var unique=new HashSet<String>();var packs=new ArrayList<PackInput>();for(var p:scans)if(unique.add(p.digest)){packs.add(p);dupe.merge(p.ns,1,Integer::sum);}
        for(var p:packs){if(dupe.get(p.ns)>1){String signature=p.title+"\n"+p.names.stream().filter(n->PackCompiler.INDEX.matcher(n).matches()||n.contains("/index/melee/")||n.contains("/index/throwable/")).findFirst().orElse(p.title);p.key=p.ns+"_"+UUID.nameUUIDFromBytes(signature.getBytes(StandardCharsets.UTF_8)).toString().substring(0,8);}choices.add(new Choice(p.key,p.title,p.path.getFileName().toString(),PackExperience.version(p)));}Files.writeString(cache.resolve("discovery.json"),JSON.toJson(obj("packs",choices,"experience",packs.stream().map(p->obj("id",p.key,"mode",PackExperience.release(p)==null?"recognize":"known","version",PackExperience.version(p),"sha256",p.digest)).toList(),"errors",errors)));if(!enabled){items=new JsonArray();generated=null;Files.writeString(cache.resolve("active.json"),JSON.toJson(obj("enabled",false,"registered",0)));return;}
        packs.removeIf(p->disabled.contains(p.key));var md=MessageDigest.getInstance("SHA-256");md.update(SCHEMA.getBytes(StandardCharsets.UTF_8));md.update(PackExperience.signature());md.update(BridgeProfiles.signature());md.update(BridgeMounts.signature());md.update(NativeAttachments.signature());for(var p:packs){md.update(p.key.getBytes(StandardCharsets.UTF_8));md.update(p.digest.getBytes(StandardCharsets.UTF_8));}String sig=HexFormat.of().formatHex(md.digest()).substring(0,24);Path zip=cache.resolve(sig+".zip"),manifest=cache.resolve(sig+".json");if(Files.exists(rescan)||!Files.isRegularFile(zip)||!Files.isRegularFile(manifest)){var tmp=Files.createTempFile(cache,"converting-",".tmp");var meta=Files.createTempFile(cache,"index-",".tmp");try{try(var out=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp),1<<18))){out.setLevel(1);var compiler=new PackCompiler(packs,out);compiler.compile();Files.writeString(meta,JSON.toJson(obj("schema",SCHEMA,"items",compiler.items,"skipped",compiler.skipped)));}atomic(tmp,zip);atomic(meta,manifest);}finally{Files.deleteIfExists(tmp);Files.deleteIfExists(meta);}}
        var m=JsonParser.parseString(Files.readString(manifest)).getAsJsonObject();items=array(m,"items");generated=zip;Files.writeString(cache.resolve("active.json"),JSON.toJson(obj("archive",zip.getFileName().toString(),"index",manifest.getFileName().toString(),"registered",items.size())));Files.deleteIfExists(rescan);
        }finally{for(var p:scans)p.close();}}
}
