package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;

/** A portable, per-source patch. Omitted fields inherit; the original pack is never opened for writing. */
public final class MechanismDesk {
    public static final List<String> FIELDS=List.of("structure","capacity","supply","settlement","openTicks","loopTicks","seatTick","closeTicks","Prepare","Iterative","Finish");
    public static final Map<String,List<String>> OPTIONS=Map.of("structure",List.of("cylinder","other","unspecified"),"supply",List.of("internal","box","inventory","none"),"settlement",List.of("whole","individual"));
    static final String OWNER="workshop/mechanism-editor-v1.txt";
    public final String gun, digest;
    public final Path file;
    public final JsonObject report;
    public final SortedMap<String,String> saved=new TreeMap<>();
    private byte[] opened;
    private String savedDigest="";
    private final String ns;
    MechanismDesk(String gun,String digest,Path game,JsonObject report)throws IOException{
        this.gun=gun;this.digest=digest;this.report=report;
        ns="workshop_mechanics_"+UUID.nameUUIDFromBytes(gun.getBytes(StandardCharsets.UTF_8)).toString().replace("-","");
        file=game.resolve("sbw tacz").resolve(ns+".zip");opened=existing();if(opened!=null)read(opened);
    }
    public static MechanismDesk open(MotionDesk d)throws IOException{
        try(var z=new ZipFile(BridgeFiles.generated.toFile())){var r=MotionDesk.member(z,"workshop-mechanism/"+d.key+".json",1500000);return new MechanismDesk(d.source,str(r,"fingerprint",""),BridgeFiles.generated.getParent().getParent(),r);}
    }
    public boolean stale(){return !saved.isEmpty()&&!digest.equals(savedDigest);}
    static String path(String ns){return "data/"+ns+"/sbw_tacz/mechanisms.json";}
    Map<String,String> entries(Map<String,String> values,String hash){var guns=new JsonObject();if(!values.isEmpty())guns.add(gun,obj("source_sha256",hash,"set",new TreeMap<>(values)));return Map.of(OWNER,gun,"gunpack.meta.json",obj("namespace",ns).toString(),"assets/"+ns+"/gunpack_info.json",obj("name","机构校正 · "+gun).toString(),path(ns),obj("version",1,"guns",guns).toString());}
    byte[] existing()throws IOException{if(Files.isSymbolicLink(file))throw new IOException("同名文件是链接");if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return null;if(!Files.isRegularFile(file)||Files.size(file)>131072)throw new IOException("同名文件不是工坊扩展");return Files.readAllBytes(file);}
    static SortedMap<String,String> values(JsonObject data)throws IOException{var result=new TreeMap<String,String>();for(var e:data.entrySet()){if(!e.getValue().isJsonPrimitive()||!e.getValue().getAsJsonPrimitive().isString())throw new IOException("字段必须为文本");result.put(e.getKey(),e.getValue().getAsString());}return result;}
    void read(byte[] bytes)throws IOException{var files=new TreeMap<String,String>();try(var z=new ZipInputStream(new ByteArrayInputStream(bytes))){ZipEntry e;while((e=z.getNextEntry())!=null){byte[] b=z.readNBytes(32769);if(files.size()>=4||b.length>32768||files.put(e.getName(),new String(b,StandardCharsets.UTF_8))!=null)throw new IOException("同名扩展含其他内容，已保留");}}
        try{var guns=JsonParser.parseString(files.get(path(ns))).getAsJsonObject().getAsJsonObject("guns");var row=object(guns.get(gun));saved.putAll(values(object(row.get("set"))));savedDigest=str(row,"source_sha256","");if(!entries(saved,savedDigest).equals(files))throw new IOException("同名扩展含手工改动，已保留");}catch(RuntimeException ex){throw new IOException("既有扩展无法读取，已保留",ex);}}
    public synchronized void save(Map<String,String> fields)throws IOException{var next=new TreeMap<>(fields);if(!next.isEmpty()){if(stale())throw new IOException("来源已更新，先清除旧校正并保存");MechanismRules.validate(next,report);if(!digest.matches("[0-9a-f]{64}"))throw new IOException("缺少原包指纹");}if(!Arrays.equals(opened,existing()))throw new IOException("扩展已在其他窗口修改，请重新打开");if(next.equals(saved))return;
        var tmp=Files.createTempFile(file.getParent(),".mechanism-",".tmp");try{try(var z=new ZipOutputStream(Files.newOutputStream(tmp))){for(var e:new TreeMap<>(entries(next,digest)).entrySet()){var ze=new ZipEntry(e.getKey());ze.setTime(0);z.putNextEntry(ze);z.write(e.getValue().getBytes(StandardCharsets.UTF_8));z.closeEntry();}}var contents=Files.readAllBytes(tmp);if(opened==null)Files.move(tmp,file);else BridgeFiles.atomic(tmp,file);opened=contents;saved.clear();saved.putAll(next);savedDigest=next.isEmpty()?"":digest;}finally{Files.deleteIfExists(tmp);}}
}
