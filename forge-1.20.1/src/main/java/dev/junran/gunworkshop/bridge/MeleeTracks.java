package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** Read only unambiguous constant calls in TaCZ's three melee input branches. Never evaluate pack Lua. */
final class MeleeTracks {
    private static final Pattern BRANCH=Pattern.compile("(?m)^\\s*(?:if|elseif)\\s*\\(?\\s*input\\s*==\\s*INPUT_BAYONET_(PUSH|STOCK|MUZZLE)\\s*\\)?\\s*then\\s+context:runAnimation\\(\\s*(['\"])([a-zA-Z0-9_.-]{1,96})\\2\\s*,[^\\n]*\\)\\s*(?:return\\b[^\\n]*\\s*)?end\\b");
    static Map<String,String> direct(String script){var out=new HashMap<String,String>();var ambiguous=new HashSet<String>();if(script.contains("[=[")||script.contains("[==["))return out;script=script.replaceAll("(?s)\\[\\[.*?\\]\\]"," ").replaceAll("--[^\\n]*","");var matcher=BRANCH.matcher(script);while(matcher.find()){var key=matcher.group(1);var n=matcher.group(3);var was=out.put(key,n);if(was!=null&&!was.equals(n))ambiguous.add(key);}ambiguous.forEach(out::remove);return out;}
    static void map(PackCompiler c,Entry e,JsonObject display,JsonObject data,JsonObject dest,JsonArray inherited,JsonObject meta)throws IOException{
        String machine=str(display,"state_machine","");var f=c.find(e.pack(),resource(machine,"assets/%/scripts/",".lua"));Map<String,String> calls=Map.of();if(f!=null)try(var in=f.source().open(f.file())){var bytes=in.readNBytes(512*1024+1);if(bytes.length<=512*1024)calls=direct(new String(bytes,StandardCharsets.UTF_8).replace("\r",""));}
        var report=new JsonObject();String declared=str(object(object(data.get("melee")).get("default")),"animation_type","melee_push");
        for(var pair:List.of(List.of("PUSH","melee_push"),List.of("STOCK","melee_stock"),List.of("MUZZLE","melee_bayonet"))){String input=pair.get(0),base=pair.get(1);int count=input.equals("MUZZLE")?3:1;
            for(int i=1;i<=count;i++){String key=count==1?base:base+"_"+i;var options=new LinkedHashSet<String>();String direct=calls.get(input);if(direct!=null)options.add(direct);if(input.equals("PUSH")&&!declared.equals("melee_stock"))options.add(declared);options.add(key);options.add(count==1?base+"_1":base);if(count>1)options.add(base+"_1");String pick=options.stream().filter(n->dest.has(n)&&!inherited.contains(new JsonPrimitive(n))).findFirst().orElseGet(()->options.stream().filter(dest::has).findFirst().orElse(""));if(pick.isEmpty())continue;
                // The attachment selects a stable slot action. Each weapon binds its own author clip to that action.
                dest.add("animation.workshop."+key,dest.get(pick));if(!key.equals(pick)&&!dest.has("animation.workshop."+pick))dest.add("animation.workshop."+pick,dest.get(pick));report.add(key,obj("clip",pick,"origin",inherited.contains(new JsonPrimitive(pick))?"declared_default":"author","binding",pick.equals(direct)?"state_machine":"clip"));
            }
        }meta.add("meleeBindings",report);
        // Nested state-machine branches cannot be inferred from a single direct call.
        // Keep both source clips intact. One native runner then owns both cue cursors.
        var release=PackExperience.release(e.pack());
        if(release==null||!declared.equals("melee_stock"))return;
        var rule=object(object(release.get("guns")).get(e.id()));
        String part=str(rule,"StockSoundPart","");
        String base=PackExperience.clip(e,"StockMotion",dest);
        String layer=PackExperience.clip(e,"StockSoundTrack",dest);
        if(part.isEmpty()||base.isEmpty()||layer.isEmpty())return;
        var cues=object(object(dest.get(layer)).get("sound_effects"));
        if((cues.size()==0))return;
        var variants=obj("part",part);
        for(String key:List.of("StockMotion","StockMotionReload")){
            String clip=PackExperience.clip(e,key,dest);
            if(clip.isEmpty())continue;
            String mixed="animation.workshop."+clip+"_with_sound";
            if(dest.has(mixed))continue;
            var copy=object(dest.get(clip)).deepCopy();
            var events=object(copy.get("sound_effects"));
            if(!Collections.disjoint(events.keySet(),cues.keySet()))continue;
            cues.entrySet().forEach(cue->events.add(cue.getKey(),cue.getValue().deepCopy()));
            copy.add("sound_effects",events);
            dest.add(mixed,copy);
            variants.add(key,obj("plain",clip,"mixed",mixed));
        }
        if(variants.has("StockMotion"))meta.add("stockMotionVariants",variants);
    }
}
