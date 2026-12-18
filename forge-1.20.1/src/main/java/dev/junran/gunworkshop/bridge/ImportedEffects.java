package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import dev.junran.gunworkshop.studio.*;
import dev.junran.gunworkshop.studio.PartEffects.*;
import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** Sidecar tracks reference source clip names. Original Bedrock channels are never patched. */
final class ImportedEffects {
    record Rule(PackInput owner,String signature,Map<String,List<Cue>> clips){}
    final Map<String,Rule> rules=new HashMap<>();
    final SortedSet<String> fireClocks=new TreeSet<>();
    static String path(String ns){return "data/"+ns+"/sbw_tacz/part_effects.json";}
    static Map<String,List<Cue>> decode(JsonObject o)throws IOException{
        if(o.size()>64)throw new IOException("每把枪最多 64 个视效片段");
        var result=new TreeMap<String,List<Cue>>();
        for(var e:o.entrySet()){
            if(e.getKey().isBlank()||e.getKey().length()>256||!(e.getValue() instanceof JsonArray list)||list.isEmpty()||list.size()>128)throw new IOException("片段或视效事件数量无效");
            var rows=new ArrayList<Cue>();for(var v:list){
                if(!(v instanceof JsonObject cue)||!cue.keySet().equals(Set.of("frame","bone","effect","view","duration")))throw new IOException("视效事件字段不完整");
                var decoded=JSON.fromJson(cue,Cue.class);if(!JSON.toJsonTree(decoded).equals(cue))throw new IOException("视效事件字段类型无效");
                rows.add(decoded);
            }
            PartEffects.check(rows,3600,null);result.put(e.getKey(),List.copyOf(rows));
        }
        return result;
    }
    void read(PackCompiler c,List<PackInput> packs){
        var targets=new HashSet<String>();for(var e:c.entries)if(e.kind().equals("guns"))targets.add(e.id());
        var conflicts=new HashSet<String>();
        for(var p:packs){var path=path(p.ns);if(!p.names.contains(path))continue;
            var root=p.obj(path);if(!new JsonPrimitive(1).equals(root.get("version"))||!(root.get("guns") instanceof JsonObject guns)){c.issue(p,path,"视效扩展格式无效");continue;}
            for(var e:guns.entrySet())try{
                var id=e.getKey();var row=object(e.getValue());String sig=str(row,"signature","");
                if(!targets.contains(id)||!sig.matches("[0-9a-f]{64}")||!(row.get("clips") instanceof JsonObject clips)||(clips.size()==0))throw new IOException("视效扩展的目标、版本或片段无效");
                var r=new Rule(p,sig,decode(clips));var prior=rules.remove(id);
                if(prior!=null){conflicts.add(id);c.issue(prior.owner,id,"多个视效扩展修改同一把枪，均未应用");}
                if(conflicts.contains(id))throw new IOException("多个视效扩展修改同一把枪，均未应用");rules.put(id,r);
            }catch(Exception ex){c.issue(p,e.getKey(),"视效扩展未应用："+ex.getMessage());}
        }
    }
    record Manifest(Map<String,Track> tracks,Map<String,WorldMechanism.Rule> world){}
    static Manifest plan(Map<String,List<Cue>> cues,JsonObject source,Collection<String> names,JsonObject slots)throws IOException{
        var tracks=new TreeMap<String,Track>();var world=new TreeMap<String,WorldMechanism.Rule>();var lengths=StudioFlow.lengths(source);
        for(var e:cues.entrySet()){
            String k=e.getKey();int end=lengths.getOrDefault(k,0);if(end<1||end>3600)throw new IOException("片段不存在或长度不在 1–3600 帧内："+k);
            PartEffects.check(e.getValue(),end,names);var loopValue=source.getAsJsonObject(k).get("loop");
            boolean loop=loopValue instanceof JsonPrimitive v&&v.isBoolean()&&v.getAsBoolean();
            tracks.put(k,new Track(k,end,loop,List.copyOf(e.getValue())));
            if(e.getValue().stream().anyMatch(v->v.view().shows(false))){
                boolean mapped=false;for(var s:slots.entrySet())if(s.getValue() instanceof JsonPrimitive p&&p.isString()&&k.equals(p.getAsString())){
                    String slot="Run".equals(s.getKey())?"Sprint":s.getKey();if(!WorldMechanism.SLOTS.contains(slot))continue;
                    world.put(slot,new WorldMechanism.Rule(k,loop,end,Map.of(),true));mapped=true;
                }if(!mapped)throw new IOException(k+" 没有对应第三人称时钟，请选「仅第一人称」");
            }
        }return new Manifest(tracks,world);
    }
    void compile(PackCompiler c,Entry e,String sig,JsonObject source,Collection<String> bones,JsonObject slots)throws IOException{
        var r=rules.get(e.id());if(r==null)return;
        if(!sig.equals(r.signature)){c.issue(r.owner,e.id(),"原模型或动作来源已变，未应用视效扩展");return;}
        Manifest m;try{m=plan(r.clips,source,bones,slots);}catch(IOException ex){c.issue(r.owner,e.id(),ex.getMessage());return;}
        String base="assets/"+NS+"/";c.text(base+PartEffects.DIR+"/"+e.key()+".json",JSON.toJsonTree(m.tracks));
        if(!m.world.isEmpty())c.text(base+"workshop_mechanisms/"+e.key()+".json",JSON.toJsonTree(m.world));
        if(m.world.containsKey("Fire"))fireClocks.add(NS+":"+e.key());
    }
}
