package dev.junran.gunworkshop.bridge;

import com.google.gson.*;import dev.junran.gunworkshop.studio.PartEffects.Cue;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;

/** Per-gun action selection, saved as a portable first_person extension, independent of its source. */
public final class MotionDesk {
    public static final List<String> ACTIONS=List.of("Idle","Draw","Fire","ReloadNormal","ReloadEmpty","HoldOpen","Bolt","Sprint","PutAway","Edit");
    public final String source; public final SortedMap<String,Double> clips=new TreeMap<>();public final Map<String,String> playing=new TreeMap<>();
    public final Set<String> inherited=new HashSet<>();public final SortedMap<String,String> selected=new TreeMap<>();
    public static final List<String> TARGETS=List.of("idle_view","iron_view","righthand_pos","lefthand_pos");
    public final Map<String,String> automatic=new TreeMap<>(); public final SortedMap<String,double[]> anchors=new TreeMap<>();
    public final Map<String,String> actionSounds=new TreeMap<>(), resolvedSounds=new TreeMap<>();
    public String sourceDigest="",savedDigest="", key=""; public String sourceModel="", sourceAnimation="";
    public dev.junran.gunworkshop.studio.PartLabels labels(Scene scene){
        return new dev.junran.gunworkshop.studio.PartLabels(file.getParent().getParent(),"import",source,sourceModel,sourceDigest,dev.junran.gunworkshop.studio.PartLabels.signature(scene.geo()));
    }
    public final Set<String> effectBones=new TreeSet<>();public final SortedMap<String,List<Cue>> effects=new TreeMap<>();public String effectSignature="",savedEffectSignature="";public final JsonObject effectSlots=new JsonObject();
    public boolean staleEffects(){return !effects.isEmpty()&&!effectSignature.equals(savedEffectSignature);}
    public JsonArray clipEffects=new JsonArray();
    public boolean stale(){return !anchors.isEmpty()&&!Objects.equals(savedDigest,sourceDigest);}
    static boolean validAnchors(JsonObject anchors){for(var a:anchors.entrySet()){if(!TARGETS.contains(a.getKey())||!a.getValue().isJsonArray()||a.getValue().getAsJsonArray().size()!=6)return false;for(var v:a.getValue().getAsJsonArray())if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber()||!Double.isFinite(v.getAsDouble())||Math.abs(v.getAsDouble())>512)return false;}return true;}
    static SortedMap<String,double[]> decode(JsonObject o){var m=new TreeMap<String,double[]>();for(var a:o.entrySet())m.put(a.getKey(),JSON.fromJson(a.getValue(),double[].class));return m;}
    public record Scene(JsonObject geo,JsonObject motion,String texture,Map<String,String> origins){}
    static JsonObject member(ZipFile z,String path,int max)throws IOException{var e=z.getEntry(path);if(e==null||e.getSize()<0||e.getSize()>max)throw new IOException("缺少可预览资源或文件过大："+path);try(var r=new InputStreamReader(z.getInputStream(e),StandardCharsets.UTF_8)){return JsonParser.parseReader(r).getAsJsonObject();}}
    public dev.junran.gunworkshop.studio.SourceStructure structure(Scene scene)throws IOException{
        try(var z=new ZipFile(BridgeFiles.generated.toFile())){var info=member(z,"workshop-structure/"+key+".json",12000000);return new dev.junran.gunworkshop.studio.SourceStructure(array(info,"bones"),scene.motion(),clips.keySet(),inherited);}
    }
    static String asset(String id)throws IOException{if(!id.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")||id.contains(".."))throw new IOException("预览资源编号无效");return "assets/"+id.replace(':','/');}
    public Scene scene() throws IOException {try(var z=new ZipFile(BridgeFiles.generated.toFile())){String prefix="workshop-basis/"+key;var display=member(z,"assets/sbw_tacz/sbw/guns/"+key+".json",4000000);var model=object(display.get("Model"));boolean corrected=z.getEntry(prefix+".geo.json")!=null;var geo=member(z,corrected?prefix+".geo.json":asset(str(model,"Model","")),48000000);var motion=member(z,corrected?prefix+".animation.json":asset(str(model,"Animation","")),64000000);
      var rep=member(z,"workshop-motion/"+key+".json",8000000);var origins=new LinkedHashMap<String,String>();for(var el:array(rep,"skeleton")){var n=object(el);origins.put(str(n,"name",""),str(n,"parent",""));}return new Scene(geo,object(motion.get("animations")),str(model,"Texture",""),origins);}}
    final String ns;final Path file;private byte[] opened;
    private MotionDesk(String source,Path game){this.source=source;ns="workshop_motion_"+UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8)).toString().replace("-","");file=game.resolve("sbw tacz").resolve(ns+".zip");}
    public static MotionDesk open(String source)throws IOException{
        String key=null;for(var e:BridgeFiles.items){var it=object(e);if(source.equals(str(it,"source",""))&&str(it,"key","").startsWith("g/")){key=str(it,"key","");break;}}
        if(key==null||BridgeFiles.generated==null)throw new IOException("找不到已启用的枪械");
        var desk=new MotionDesk(source,BridgeFiles.generated.getParent().getParent());
        try(var z=new ZipFile(BridgeFiles.generated.toFile())){var e=z.getEntry("workshop-motion/"+key+".json");if(e==null||e.getSize()>8000000)throw new IOException("没有可编辑的原动作清单");JsonObject report;try(var r=new InputStreamReader(z.getInputStream(e),StandardCharsets.UTF_8)){report=JsonParser.parseReader(r).getAsJsonObject();}
            for(var e2:object(report.get("source_action_sounds")).entrySet())if(e2.getValue().isJsonPrimitive())desk.actionSounds.put(e2.getKey(),e2.getValue().getAsString());for(var e2:object(report.get("resolved_clip_sounds")).entrySet())if(e2.getValue().isJsonPrimitive())desk.resolvedSounds.put(e2.getKey(),e2.getValue().getAsString());for(var b:array(report,"effect_bones"))desk.effectBones.add(b.getAsString());desk.effectSignature=str(report,"effect_signature","");desk.sourceDigest=str(report,"source_sha256","");desk.sourceAnimation=str(report,"animation_source","");desk.sourceModel=str(report,"model_source","");for(var a:object(report.get("automatic_actions")).entrySet())if(ACTIONS.contains(a.getKey()))desk.automatic.put(a.getKey(),a.getValue().getAsString());
            var fx=z.getEntry("workshop-clip-effects/"+key+".json");if(fx!=null){if(fx.getSize()<0||fx.getSize()>8000000)throw new IOException("动作视效清单过大");try(var r=new InputStreamReader(z.getInputStream(fx),StandardCharsets.UTF_8)){desk.clipEffects=JsonParser.parseReader(r).getAsJsonArray();}}
            for(var clip:object(report.get("clips")).entrySet())desk.clips.put(clip.getKey(),num(object(clip.getValue()),"seconds",0));for(var k:array(report,"inherited_clips"))desk.inherited.add(k.getAsString());
            var slots=object(member(z,"assets/sbw_tacz/sbw/guns/"+key+".json",4000000).get("Animation"));slots.entrySet().forEach(pair->desk.effectSlots.add(pair.getKey(),pair.getValue()));for(String slot:ACTIONS){String actual=slot.equals("Sprint")?"Run":slot;if(!slot.equals("PutAway")&&slots.has(actual)&&slots.get(actual).isJsonPrimitive())desk.playing.put(slot,slots.get(actual).getAsString());}}
        desk.key=key;desk.opened=desk.existing();if(desk.opened!=null)desk.read(desk.opened);return desk;
    }
    String rulePath(){return "data/"+ns+"/sbw_tacz/first_person.json";}
    static final String OWNER="workshop/motion-editor-v1.txt";
    Map<String,String> entries(Map<String,String> choices,Map<String,double[]> delta,String digest,Map<String,List<Cue>> fx,String fxSig){var guns=new JsonObject();var actions=new JsonObject();choices.forEach(actions::addProperty);var row=obj("actions",actions);if(!delta.isEmpty()){row.add("anchors",JSON.toJsonTree(delta));row.addProperty("source_sha256",digest);}if(!choices.isEmpty()||!delta.isEmpty())guns.add(source,row);var files=new TreeMap<>(Map.of(OWNER,source,"gunpack.meta.json",obj("namespace",ns).toString(),"assets/"+ns+"/gunpack_info.json",obj("name","动作校正 · "+source).toString(),rulePath(),obj("version",1,"guns",guns).toString()));if(!fx.isEmpty()){var targets=new JsonObject();targets.add(source,obj("signature",fxSig,"clips",new TreeMap<>(fx)));files.put(ImportedEffects.path(ns),obj("version",1,"guns",targets).toString());}return files;}
    byte[] existing()throws IOException{if(Files.isSymbolicLink(file))throw new IOException("同名文件是链接，未更改");if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS))return null;if(!Files.isRegularFile(file)||Files.size(file)>2097152)throw new IOException("同名文件不是本编辑器的扩展");return Files.readAllBytes(file);}
    void read(byte[] bytes)throws IOException{var input=new HashMap<String,String>();try(var z=new ZipInputStream(new ByteArrayInputStream(bytes))){ZipEntry e;while((e=z.getNextEntry())!=null){var b=z.readNBytes(1048577);if(b.length>1048576||input.size()>=5||input.put(e.getName(),new String(b,StandardCharsets.UTF_8))!=null)throw new IOException("扩展已被外部修改");}}
        try{if(input.containsKey(ImportedEffects.path(ns))){var row=JsonParser.parseString(input.get(ImportedEffects.path(ns))).getAsJsonObject().getAsJsonObject("guns").getAsJsonObject(source);savedEffectSignature=str(row,"signature","");effects.putAll(ImportedEffects.decode(row.getAsJsonObject("clips")));}if(!source.equals(input.get(OWNER)))throw new IOException("同名扩展不属于本枪；保留原文件");var rules=JsonParser.parseString(input.get(rulePath())).getAsJsonObject().getAsJsonObject("guns");var row=object(rules.get(source));var delta=object(row.get("anchors"));if(!validAnchors(delta))throw new IOException("定位校正无效");anchors.putAll(decode(delta));savedDigest=str(row,"source_sha256","");for(var e:object(row.get("actions")).entrySet())selected.put(e.getKey(),e.getValue().getAsString());if(!ACTIONS.containsAll(selected.keySet())||!entries(selected,anchors,savedDigest,effects,savedEffectSignature).equals(input))throw new IOException("扩展含手工内容，请使用独立名称；保留原文件");}catch(RuntimeException e){throw new IOException("无法读取既有扩展；保留原件",e);}}
    public void validateEffects(Map<String,List<Cue>> cues,JsonObject sourceClips,Map<String,String> choices)throws IOException{
        var slots=effectSlots.deepCopy();for(String k:ACTIONS){boolean changed=!Objects.equals(selected.get(k),choices.get(k));if(!changed)continue;
            String mapping=choices.getOrDefault(k,automatic.get(k));String slot=k.equals("Sprint")?"Run":k;
            if(mapping!=null){slots.addProperty(slot,mapping);if(k.equals("Sprint"))slots.addProperty(k,mapping);}else {slots.remove(slot);slots.remove(k);}}
        ImportedEffects.plan(cues,sourceClips,effectBones,slots);
    }
    public synchronized void save(Map<String,String> choices)throws IOException{save(choices,anchors);}
    public synchronized void save(Map<String,String> choices,Map<String,double[]> delta)throws IOException{save(choices,delta,effects);}
    public synchronized void save(Map<String,String> choices,Map<String,double[]> delta,Map<String,List<Cue>> staged)throws IOException{var fx=new TreeMap<String,List<Cue>>();staged.forEach((k,v)->fx.put(k,List.copyOf(v)));if(!fx.isEmpty()){
        if(staleEffects()||!effectSignature.matches("[0-9a-f]{64}"))throw new IOException("视效针对旧版原包，请先清除旧视效并保存");if(!clips.keySet().containsAll(fx.keySet())||fx.size()>64)throw new IOException("只可编辑已读取的原片段，最多 64 段");validateEffects(fx,scene().motion(),choices);
        if(JSON.toJson(fx).getBytes(StandardCharsets.UTF_8).length>950000)throw new IOException("扩展视效轨过大");}
        var next=new TreeMap<String,double[]>();for(var e:delta.entrySet()){if(!TARGETS.contains(e.getKey())||e.getValue()==null||e.getValue().length!=6||Arrays.stream(e.getValue()).anyMatch(v->!Double.isFinite(v)||Math.abs(v)>512))throw new IOException("定位需要六个有效数值，范围 ±512");if(Arrays.stream(e.getValue()).anyMatch(v->v!=0))next.put(e.getKey(),e.getValue().clone());}
        if(!next.isEmpty()&&(stale()||!sourceDigest.matches("[0-9a-f]{64}")))throw new IOException("原包版本已改变；先清除旧定位校正，保存后重新对照");
        var clean=new TreeMap<>(choices);clean.values().removeIf(String::isEmpty);if(!ACTIONS.containsAll(clean.keySet())||!clips.keySet().containsAll(clean.values()))throw new IOException("原包没有选中的动作");if(!Arrays.equals(opened,existing()))throw new IOException("扩展在打开之后改变，请重新打开");if(clean.equals(selected)&&JSON.toJsonTree(next).equals(JSON.toJsonTree(anchors))&&fx.equals(effects))return;
        var tmp=Files.createTempFile(file.getParent(),".workshop-draft-",".tmp");try{try(var out=new ZipOutputStream(Files.newOutputStream(tmp))){for(var e:new TreeMap<>(entries(clean,next,sourceDigest,fx,effectSignature)).entrySet()){var entry=new ZipEntry(e.getKey());entry.setTime(0);out.putNextEntry(entry);out.write(e.getValue().getBytes(StandardCharsets.UTF_8));out.closeEntry();}}
            var updated=Files.readAllBytes(tmp);if(opened==null)Files.move(tmp,file);else BridgeFiles.atomic(tmp,file);selected.clear();selected.putAll(clean);anchors.clear();anchors.putAll(next);savedDigest=next.isEmpty()?"":sourceDigest;effects.clear();effects.putAll(fx);savedEffectSignature=fx.isEmpty()?"":effectSignature;opened=updated;
        }finally{Files.deleteIfExists(tmp);}}
}
