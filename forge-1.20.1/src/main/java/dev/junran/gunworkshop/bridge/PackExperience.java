package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Only tested release bytes opt into a recorded clip map. Authors' files and external overrides stay authoritative. */
final class PackExperience {
    private static final Map<String,JsonObject> releases=new HashMap<>();
    private static final byte[] fingerprint;
    static {
        try(var in=Objects.requireNonNull(PackExperience.class.getResourceAsStream("/dev/junran/gunworkshop/pack-experience.json"))){
            var bytes=in.readAllBytes();fingerprint=java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            var reader=new StringReader(new String(bytes,StandardCharsets.UTF_8));
            for(var entry:JsonParser.parseReader(reader).getAsJsonArray()){
                var p=entry.getAsJsonObject();for(var sha:array(p,"digests")) if(releases.put(sha.getAsString(),p)!=null)throw new IllegalArgumentException("duplicate pack digest");
            }
        }catch(IOException ex){throw new UncheckedIOException(ex);}catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    static byte[] signature(){return fingerprint.clone();}
    private static JsonObject match(PackInput p){var r=releases.get(p.digest);return r!=null && p.ns.equals(str(r,"namespace",""))?r:null;}
    // A few verified animation routes don't certify the rest of a pack.
    static JsonObject release(PackInput p){var r=match(p);return r!=null&&!r.has("inspectOnly")?r:null;}
    static String version(PackInput p){var r=release(p);return r==null?"":str(r,"version","");}
    private static void inspectLayers(JsonObject release,JsonObject gun,JsonObject src,JsonObject record){
        if(!"inspect".equals(str(record,"inspect",""))||!"inspect_empty".equals(str(record,"inspectEmpty","inspect_empty")))return;
        var voice=object(gun.get("InspectVoice"));
        var cycle=array(voice,"cycle");
        if(!record.has("InspectVoice")&&!cycle.isEmpty()&&voice.get("draws").getAsInt()>0
                &&cycle.asList().stream().allMatch(v->v.getAsString().isEmpty()||src.has(v.getAsString())))
            record.add("InspectVoice",voice);
        if(!gun.has("InspectOffsets")||record.has("InspectOffsets"))return;
        var groups=object(release.get("inspectGripGroups"));
        var bindings=new JsonObject();
        for(var type:array(gun,"InspectOffsets")){
            String group=type.getAsString();
            var tracks=new JsonObject();
            for(String base:List.of("inspect","inspect_empty","inspect_out_of_mag","inspect_out_of_mag_empty")){
                String name=group+"_offset_"+base;
                if(src.has(base)&&src.has(name))tracks.addProperty(base,name);
            }
            if(!(tracks.size()==0))for(var id:array(groups,group))
                bindings.add(PackBridge.NS+":a/"+id.getAsString().replace(':','/'),tracks);
        }
        if(!(bindings.size()==0))record.add("InspectOffsets",bindings);
    }
    static void inspectStates(PackCompiler c,PackCompiler.Entry e,JsonObject display,JsonObject data,
                              JsonObject src,JsonObject record)throws IOException{
        var r=match(e.pack());if(r==null)return;
        var gun=object(object(r.get("guns")).get(e.id()));
        if(!gun.has("inspectScript")||record.has("InspectSingle")||record.has("InspectStance"))return;
        var digests=array(r,"inspectVariantDigests");
        if(!digests.isEmpty()&&!digests.contains(new JsonPrimitive(e.pack().digest)))return;
        // A pack may borrow a script from a different archive. Check the resolved file too.
        String path=PackCompiler.resource(str(display,"state_machine",""),"assets/%/scripts/",".lua");
        if(path.isEmpty()||!str(gun,"inspectScript","").equals(ImportedReload.digest(c.find(e.pack(),path))))return;
        var single=object(gun.get("InspectSingle"));
        if(!(single.size()==0)&&"inspect".equals(str(record,"inspect",""))&&"inspect_empty".equals(str(record,"inspectEmpty",""))
                &&single.entrySet().stream().allMatch(v->src.has(v.getValue().getAsString()))
                &&(!single.has("BURST")||object(record.get("InspectVariants")).equals(object(gun.get("InspectVariants")))))
            record.add("InspectSingle",single);
        var stances=object(gun.get("InspectStance"));
        if(!(stances.size()==0)&&str(record,"inspect","").isBlank()&&!record.has("inspectEmpty")&&!record.has("InspectByForm")
                &&stances.entrySet().stream().allMatch(mode->List.of("inspect","enter","exit","draw","idle","switch")
                    .stream().allMatch(k->src.has(str(object(mode.getValue()),k,""))))){
            int delay=ImportedReload.ticks(object(data.get("script_param")),"reload_cooldown");
            if(delay>0){
                record.add("InspectStance",stances);
                record.addProperty("inspectStanceDelay",delay);
            }
        }
    }
    static void levels(PackCompiler.Entry e,JsonObject src,JsonObject mapping,JsonObject record,Set<String> reloads){
        var r=match(e.pack());if(r==null)return;
        var gun=object(object(r.get("guns")).get(e.id()));var byBase=new JsonObject();
        if(gun.has("InspectVoice")||gun.has("InspectOffsets"))inspectLayers(r,gun,src,record);
        if(gun.has("InspectCharged")&&!record.has("InspectCharged")&&"inspect".equals(str(record,"inspect",""))){
            var rule=object(gun.get("InspectCharged"));
            if(src.has(str(rule,"clip",""))&&rule.get("minimum").getAsInt()>0)record.add("InspectCharged",rule);
        }
        var variants=object(gun.get("InspectVariants"));
        var digests=array(r,"inspectVariantDigests");
        if(!(variants.size()==0)&&!record.has("InspectVariants")&&str(record,"inspect","").equals("inspect")
                &&str(record,"inspectEmpty","inspect_empty").equals("inspect_empty")
                &&(digests.isEmpty()||digests.contains(new JsonPrimitive(e.pack().digest)))
                &&variants.entrySet().stream().allMatch(entry->{
                    var clips=object(entry.getValue());
                    return src.has(str(clips,"normal",""))&&src.has(str(clips,"empty",""));
                }))record.add("InspectVariants",variants);
        if(r.has("inspectOnly"))return;
        for(String key:List.of("ReloadNormal","ReloadEmpty")){var a=array(gun,key+"Levels");
            if(a.size()!=4||!a.get(0).getAsString().equals(str(mapping,key,"")))continue;
            if(a.asList().stream().allMatch(x->src.has(x.getAsString()))){byBase.add(a.get(0).getAsString(),a);a.forEach(x->reloads.add(x.getAsString()));}}
        if(!(byBase.size()==0))record.add("levelReloadClips",byBase);
        // An ordinary clip is also the level-zero fallback. Never replace a different
        // explicit binding or assume a sibling release ships the same state machine.
        var tested=array(r,"inspectLevelDigests");
        if(tested.isEmpty()||tested.contains(new JsonPrimitive(e.pack().digest))){
            for(String key:List.of("InspectLevels","InspectEmptyLevels")){
                var levels=array(gun,key);
                String base=str(record,key.equals("InspectLevels")?"inspect":"inspectEmpty","");
                if(!record.has(key)&&levels.size()==4&&(base.isBlank()||levels.get(0).getAsString().equals(base))
                        &&levels.asList().stream().allMatch(x->src.has(x.getAsString())))
                    record.add(key,levels);
            }
        }
        if(!str(record,"inspect","").isBlank()||record.has("inspectEmpty"))return;
        var forms=new JsonObject();
        object(gun.get("InspectByForm")).entrySet().forEach(pair->{
            if(src.has(pair.getValue().getAsString()))forms.add(pair.getKey(),pair.getValue());
        });
        if(!(forms.size()==0))record.add("InspectByForm",forms);
    }
    static String clip(PackCompiler.Entry e,String action,JsonObject available){var r=release(e.pack());if(r==null)return "";
        var gun=object(object(r.get("guns")).get(e.id()));String name=str(gun,action,"");return available.has(name)?name:"";
    }
}
