package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/** Read-only views over authors' packs. Never extract an author-controlled path. */
final class PackInput implements AutoCloseable {
    static final Gson JSON=new GsonBuilder().disableHtmlEscaping().create();
    final Map<String,String> overlay=new HashMap<>();
    static final long LIMIT=96L<<20;
    final Path path; final ZipFile zip; final String prefix;
    final SortedSet<String> names=new TreeSet<>(); String ns,title,key,digest;
    PackInput(Path source)throws Exception{
        path=source;zip=Files.isDirectory(path)?null:new ZipFile(path.toFile());
        try {
            TreeSet<String>raw=new TreeSet<>();var md=MessageDigest.getInstance("SHA-256");
            if(zip!=null){try(var stream=Files.newInputStream(path)){stream.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(),md));}zip.stream().filter(e->!e.isDirectory()).forEach(e->raw.add(e.getName()));}
            else {try(var fs=Files.walk(path)){for(Path p:fs.filter(x->Files.isRegularFile(x,LinkOption.NOFOLLOW_LINKS)).sorted(Comparator.comparing(x->path.relativize(x).toString().replace((char)92,'/'))).toList()){String n=path.relativize(p).toString().replace('\\','/');raw.add(n);md.update(n.getBytes(StandardCharsets.UTF_8));md.update((byte)0);try(var in=Files.newInputStream(p)){var content=MessageDigest.getInstance("SHA-256");in.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(),content));md.update(content.digest());}}}}
            digest=HexFormat.of().formatHex(md.digest());String meta=raw.stream().filter(n->n.equals("gunpack.meta.json")||n.endsWith("/gunpack.meta.json")&&!n.startsWith("__MACOSX/")).min(Comparator.comparingInt(String::length)).orElseThrow(()->new IOException("no gunpack.meta.json"));prefix=meta.substring(0,meta.length()-17);
            for(String n:raw)if(n.startsWith(prefix)){String v=n.substring(prefix.length());if(!v.contains("\\")&&!v.contains(":")&&!Arrays.asList(v.split("/")).contains(".."))names.add(v);}
            ns=str(obj("gunpack.meta.json"),"namespace","");if(!ns.matches("[a-z0-9_.-]+"))throw new IOException("invalid namespace");key=ns;
            for(var entry:array(object(obj("gunpack.meta.json").get("overlays")),"entries")){var o=object(entry);String dir=str(o,"directory","");if(!dir.matches("[a-zA-Z0-9_-]+"))continue;try{var range=org.apache.maven.artifact.versioning.VersionRange.createFromVersionSpec(str(o,"minecraft",""));if(!range.containsVersion(new org.apache.maven.artifact.versioning.DefaultArtifactVersion("1.20.1")))continue;}catch(Exception invalid){continue;}for(String n:new ArrayList<>(names))if(n.startsWith(dir+"/assets/")||n.startsWith(dir+"/data/")){String logical=n.substring(dir.length()+1);overlay.put(logical,n);names.add(logical);}}
            title=path.getFileName().toString().replaceFirst("(?i)\\.(zip|jar|tacz)$","");JsonObject info=obj("assets/"+ns+"/gunpack_info.json");String label=str(info,"name","");JsonObject zh=obj("assets/"+ns+"/lang/zh_cn.json");String display=str(zh,label,label.contains(".")?"":label);if(!display.isBlank()) title=display;
        }catch(Exception e){if(zip!=null)zip.close();throw e;}
    }
    InputStream open(String n)throws IOException{if(!names.contains(n))throw new FileNotFoundException(n);n=overlay.getOrDefault(n,n);if(zip==null){Path p=path.resolve(prefix+n);if(!p.toRealPath().startsWith(path.toRealPath())||Files.size(p)>LIMIT)throw new IOException(n);return Files.newInputStream(p);}var e=zip.getEntry(prefix+n);if(e.getSize()>LIMIT||e.getSize()<0)throw new IOException(n);return zip.getInputStream(e);}
    JsonElement json(String n){if(!names.contains(n))return JsonNull.INSTANCE;try(var in=open(n);var r=new InputStreamReader(in,StandardCharsets.UTF_8)){return JsonParser.parseReader(r);}catch(Exception e){return JsonNull.INSTANCE;}}
    JsonObject obj(String n){return object(json(n));}
    static JsonObject object(JsonElement e){return e!=null&&e.isJsonObject()?e.getAsJsonObject():new JsonObject();}
    static JsonArray array(JsonObject o,String k){var e=o.get(k);return e!=null&&e.isJsonArray()?e.getAsJsonArray():new JsonArray();}
    static String str(JsonObject o,String k,String d){var e=o.get(k);return e!=null&&e.isJsonPrimitive()?e.getAsString():d;}
    static double num(JsonObject o,String k,double d){try{double n=o.get(k).getAsDouble();return Double.isFinite(n)?n:d;}catch(Exception e){return d;}}
    public void close()throws IOException{if(zip!=null)zip.close();}
}
