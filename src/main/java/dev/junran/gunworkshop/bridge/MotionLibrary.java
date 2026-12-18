package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

final class MotionLibrary {
    // Repair separators only. A repaired id still has to resolve in the actual pack index.
    private static String soundPath(String raw){
        String id=raw.strip().replace('\\','/');
        int first=id.indexOf(':'),last=id.lastIndexOf(':');
        if(first>0&&last>first){
            String ns=id.substring(0,first+1);
            int repeated=id.lastIndexOf("/"+ns);
            if(repeated>first&&id.substring(repeated+1).startsWith(id.substring(0,repeated+1)))
                id=id.substring(repeated+1);
            else id=ns+id.substring(first+1).replace(':','/');
        }
        return id;
    }
    record Track(String file,JsonObject names,JsonObject clips,String fxSignature,JsonObject sourceClips,Set<String> sourceBones){}
    static final String[][] ACTIONS={{"Idle","static_idle","idle"},{"Draw","draw"},{"Fire","shoot","shoot_semi","shoot_auto"},{"ReloadEmpty","reload_empty","reload"},{"ReloadNormal","reload_tactical","reload_normal","reload"},{"HoldOpen","static_bolt_caught"},{"Bolt","bolt"},{"Sprint","run","run_hold"},{"PutAway","put_away"}};
    static Track build(PackCompiler c,Entry e,JsonObject d,JsonObject data,String[] family,JsonObject record)throws IOException{
        String id=str(d,"animation",e.id());var ar=c.find(e.pack(),resource(id,"assets/%/animations/",".animation.json"));JsonObject src=ar==null?new JsonObject():object(ar.source().obj(ar.file()).get("animations"));var glNotes=new JsonArray();String format=ar==null?"missing":"bedrock";if(ar==null){var gl=c.find(e.pack(),resource(id,"assets/%/animations/",".gltf"));if(gl!=null){ar=gl;format="gltf";try{src=new GltfTracks(gl).convert(glNotes);}catch(Exception ex){glNotes.add(ex.toString());}}}var inherited=new JsonArray();String defaults=str(d,"default_animation","");
        if(ar!=null){JsonObject defaultsDoc=new JsonObject();
            if(!defaults.isEmpty())defaultsDoc=c.read(e.pack(),resource(defaults,"assets/%/animations/",".animation.json"));
            else{String legacy=str(d,"use_default_animation","");if(Set.of("pistol","rifle").contains(legacy)){
                defaults="tacz:"+legacy+"_default";
                try(var in=MotionLibrary.class.getResourceAsStream("/dev/junran/gunworkshop/tacz-defaults/"+legacy+"_default.animation.json")){
                    if(in!=null)defaultsDoc=object(JsonParser.parseReader(new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)));}
            }}
            var missing=object(defaultsDoc.get("animations"));if(!defaults.isEmpty()&&missing.isEmpty())glNotes.add("缺少作者指定的缺省动作："+defaults);
            for(var entry:missing.entrySet())if(!src.has(entry.getKey())){src.add(entry.getKey(),entry.getValue().deepCopy());inherited.add(entry.getKey());}
        }else glNotes.add("未找到原动作文件；未生成替代手臂动作");
        var dest=new JsonObject();var report=new JsonObject();var actionMap=new JsonObject();
        for(var pair:src.entrySet()){dest.add(pair.getKey(),pair.getValue());var clip=object(pair.getValue());var tracks=object(clip.get("bones"));List<String>left=new ArrayList<>(),right=new ArrayList<>(),moving=new ArrayList<>();for(String name:tracks.keySet()){String k=name.toLowerCase(Locale.ROOT);if(k.contains("lefthand")||k.contains("left_arm")||k.contains("left_hand"))left.add(name);else if(k.contains("righthand")||k.contains("right_arm")||k.contains("right_hand"))right.add(name);else moving.add(name);}report.add(pair.getKey(),obj("seconds",num(clip,"animation_length",0),"left",left,"right",right,"other",moving));}
        var soundMap=new TreeMap<String,String>();
        var effectEvents=ClipEffects.link(c,e,ar==null?e.pack():ar.source(),src,inherited,defaults);
        if(!effectEvents.isEmpty())c.text("workshop-clip-effects/"+e.key()+".json",effectEvents);
        for(var clip:src.entrySet()){
            var events=object(object(clip.getValue()).get("sound_effects"));
            for(var it=events.entrySet().iterator();it.hasNext();){
                var cue=it.next();var mark=object(cue.getValue());String soundId=str(mark,"effect","");
                if(!mark.has("effect"))continue;
                if(!soundMap.containsKey(soundId))soundMap.put(soundId,c.actionSound(e.pack(),soundPath(soundId),record));
                String port=soundMap.get(soundId);
                if(!port.isEmpty())mark.addProperty("effect",port);
                else if(resource(soundId,"assets/%/tacz_sounds/",".ogg").isEmpty()){
                    glNotes.add("无效音效，保留动作："+clip.getKey()+" @ "+cue.getKey()+" = "+soundId);
                    it.remove();
                }
            }
        }
        for(var en:object(d.get("sounds")).entrySet())if(en.getValue().isJsonPrimitive()&&en.getValue().getAsJsonPrimitive().isString()){String id2=en.getValue().getAsString();if(id2.matches("[a-z0-9_.-]+:[a-z0-9_/.-]+")&&!id2.contains("..")&&!soundMap.containsKey(id2))soundMap.put(id2,c.actionSound(e.pack(),id2,record));}
        record.add("animationSoundMap",JSON.toJsonTree(soundMap));
        boolean manual=WorkshopImport.manualBlade(e.id());var nativeDisp=nativeJson("assets/superbwarfare/sbw/guns/"+family[1]+".json");var template=nativeJson("assets/"+str(object(nativeDisp.get("Model")),"Animation","").replace(':','/'));var nativeClips=object(template.get("animations"));var nativeMap=object(nativeJson("assets/superbwarfare/sbw/guns/"+family[1]+".json").get("Animation"));for(String[] row:ACTIONS){String name=PackExperience.clip(e,row[0],dest);if(name.isEmpty())for(int i=1;i<row.length;i++)if(dest.has(row[i])){name=row[i];break;}if(!name.isEmpty())actionMap.addProperty(row[0],name);}
        // Workshop-only melee can use its fallback when the source provides no strike; never replace an authored one.
        var strikes=new ArrayList<String>();for(String n:src.keySet())if(n.matches("melee_(stock|push|bayonet)(_[123])?"))strikes.add(n);
        var nativeStrikes=strikes.stream().filter(n->!inherited.contains(new JsonPrimitive(n))).toList();
        record.add("meleeClips",JSON.toJsonTree(nativeStrikes.isEmpty()?strikes:nativeStrikes));
        if(!manual&&!dest.has("workshop_bash"))dest.add("workshop_bash",obj("animation_length",.55,"bones",obj("gun",obj("rotation",obj("0.0",List.of(0,0,0),"0.12",List.of(-8,12,3),"0.22",List.of(6,-17,-5),"0.55",List.of(0,0,0))))));
        for(String n:new ArrayList<>(dest.keySet()))if(n.equals("workshop_bash")||n.matches("melee_(stock|push|bayonet)(_[123])?"))dest.add("animation.workshop."+n,dest.get(n));
        if(!manual)MeleeTracks.map(c,e,d,data,dest,inherited,record);
        // SBW only enters its melee animation state if the client also declares Animation.Melee.
        // Server MeleeActions alone applies damage without ever asking the player to play that clip.
        String melee=str(object(object(data.get("melee")).get("default")),"animation_type","melee_push");
        if(!dest.has("animation.workshop."+melee))melee=manual&&!strikes.isEmpty()?strikes.getFirst():"workshop_bash";
        if(dest.has("animation.workshop."+melee))actionMap.addProperty("Melee","animation.workshop."+melee);
        String edit=str(nativeMap,"Edit","");if(src.has("edit")){actionMap.addProperty("Edit","edit");}else if(!manual&&src.has("static_idle")&&nativeClips.has(edit)){var pose=object(nativeClips.get(edit)).deepCopy();var skeleton=object(pose.get("bones"));skeleton.keySet().removeIf(n->!n.equals("root"));var idle=object(object(src.get("static_idle")).get("bones"));for(var t:idle.entrySet())if(!skeleton.has(t.getKey()))skeleton.add(t.getKey(),t.getValue().deepCopy());dest.add("workshop_type_edit",pose);actionMap.addProperty("Edit","workshop_type_edit");}else if(dest.has("edit"))actionMap.addProperty("Edit","edit");
        String inspect=src.has("inspect")?"inspect":src.has("inspect_special")?"inspect_special":src.has("inspect_empty")?"inspect_empty":"";record.addProperty("inspect",inspect);if(src.has("inspect_empty"))record.addProperty("inspectEmpty","inspect_empty");record.addProperty("firstPersonSource","author");
        var geo=c.find(e.pack(),resource(str(d,"model",""),"assets/%/geo_models/",".json"));var bones=new JsonArray();if(geo!=null){for(var g:array(geo.source().obj(geo.file()),"minecraft:geometry"))for(var b:array(object(g),"bones")){var bone=object(b);var out=new JsonObject();for(String k:List.of("name","parent","pivot","rotation","locators"))if(bone.has(k))out.add(k,bone.get(k));bones.add(out);}}
        if(geo!=null)c.text("workshop-structure/"+e.key()+".json",obj("source",geo.file(),"bones",dev.junran.gunworkshop.studio.SourceStructure.describe(geo.source().obj(geo.file()))));
        var rig=geo==null?Map.<String,JsonObject>of():WorkshopImport.bones(geo.source().obj(geo.file()));
        boolean loaderRig="pistol".equals(str(record,"type",""))&&(int)num(data,"ammo_amount",0)==6&&
            !WorkshopImport.first(rig,"cylinder","revolver_cylinder","cylinder_main","drum_cylinder").isEmpty()&&rig.containsKey("reloader_main")&&
            java.util.stream.IntStream.rangeClosed(1,12).allMatch(i->rig.containsKey("bullet_"+i));
        var automaticActions=actionMap.deepCopy();
        c.extensions.apply(c,e,src,dest,actionMap,record,loaderRig);
        var reloads=new LinkedHashSet<String>();for(String k:List.of("ReloadNormal","ReloadEmpty")){String n=str(actionMap,k,"");if(src.has(n))reloads.add(n);if(src.has(n+"_xmag"))reloads.add(n+"_xmag");}
        PackExperience.levels(e,src,actionMap,record,reloads);
        PackExperience.inspectStates(c,e,d,data,src,record);
        record.add("authoredReloads",JSON.toJsonTree(reloads));
        var spare=new JsonArray();for(var clip:dest.entrySet())if(object(object(clip.getValue()).get("bones")).has("additional_magazine"))spare.add(clip.getKey());if(!spare.isEmpty())record.add("additionalMagazineClips",spare);
        if(!glNotes.isEmpty())record.add("motionDiagnostics",glNotes);
        var lib=obj("pack",e.pack().key,"gun",e.id(),"weapon_type",family[0],"category",str(record,"type",""),"model_source",geo==null?"":geo.file(),"source_format",format,"conversion_notes",glNotes,"animation_source",ar==null?"":ar.file(),"authored_animation_id",id,"declared_defaults",defaults,"inherited_clips",inherited,"edit_template",actionMap.has("Edit")&&"workshop_type_edit".equals(str(actionMap,"Edit",""))?family[1]:"","skeleton",bones,"clips",report,"mapped_actions",actionMap,"automatic_actions",automaticActions,"source_sha256",e.pack().digest);lib.add("source_action_sounds",object(d.get("sounds")).deepCopy());lib.add("resolved_clip_sounds",JSON.toJsonTree(soundMap));for(String k:List.of("transform","offhand_show","hotbar_show","third_person_animation","player_animator_3rd","use_default_animation","state_machine"))if(d.has(k))lib.add(k,d.get(k));
        var defaultResource=c.find(e.pack(),resource(defaults,"assets/%/animations/",".animation.json"));
        var fxBones=new TreeSet<String>();var seenNames=new HashSet<String>();var ambiguous=new HashSet<String>();if(geo!=null){int index=0;for(var g:array(geo.source().obj(geo.file()),"minecraft:geometry")){for(var b:array(object(g),"bones")){String name=str(object(b),"name","");if(!seenNames.add(name))ambiguous.add(name);if(index==0&&!name.isEmpty())fxBones.add(name);}index++;}fxBones.removeAll(ambiguous);}lib.add("effect_bones",JSON.toJsonTree(fxBones));
        String fxSignature=dev.junran.gunworkshop.studio.StudioAreas.hash(JSON.toJson(List.of(e.pack().digest, geo==null?"":geo.source().digest+geo.file(), ar==null?"":ar.source().digest+ar.file(),defaultResource==null?defaults:defaultResource.source().digest+defaultResource.file())).getBytes(java.nio.charset.StandardCharsets.UTF_8));lib.addProperty("effect_signature",fxSignature);
        String clipPath="workshop_clips/ported/"+e.key()+".animation.json";c.text("workshop-motion/"+e.key()+".json",lib);return new Track(NS+":"+clipPath,actionMap,dest,fxSignature,src,Set.copyOf(fxBones));
    }
}
