package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** Translates pack semantics into SBW resources; never executes content-pack scripts. */
final class WorkshopImport {
    final PackCompiler c;
    final Map<String,List<String>> tags=new TreeMap<>();
    final Set<String> mags=new HashSet<>(),ammunition=new HashSet<>(),projectiles=new HashSet<>(),customMeshes=new HashSet<>();
    WorkshopImport(PackCompiler c){this.c=c;}
    static boolean manualBlade(String id){return Set.of("cyber_armorer:mantis_blade","cyber_armorer:mantis_blade_maxtac").contains(id);}
    void tag(String name,String id){var values=tags.computeIfAbsent(name,k->new ArrayList<>());if(!values.contains(NS+":"+id))values.add(NS+":"+id);}
    void finish() throws IOException {for(var t:tags.entrySet())c.text("data/junran_gun_workshop/tags/items/"+t.getKey()+".json",obj("replace",false,"values",t.getValue()));}
    static String first(Map<String,?> m,String... keys){for(var k:keys)if(m.containsKey(k))return k;return "";}
    static Map<String,JsonObject> bones(JsonObject geo){var map=new LinkedHashMap<String,JsonObject>();for(var g:array(geo,"minecraft:geometry"))for(var b:array(object(g),"bones"))map.put(str(object(b),"name",""),object(b));return map;}
    static boolean under(Map<String,JsonObject> b,String name,String ancestor){var seen=new HashSet<String>();while(b.containsKey(name)&&seen.add(name)){if(name.equals(ancestor))return true;name=str(b.get(name),"parent","");}return false;}
    // Find the smallest rigid assembly containing both contacts and the rear mesh.
    // Never measure an animation root that also contains the player's arms.
    static String bodyRoot(Map<String,JsonObject> bones,String main,String support,String stock){
        if(bones.containsKey("gun"))return "gun";
        var seen=new HashSet<String>();
        for(String n=main;bones.containsKey(n)&&seen.add(n);n=str(bones.get(n),"parent","")){
            if(n.equals("root")||under(bones,"righthand_pos",n)||under(bones,"lefthand_pos",n))break;
            if(!support.isEmpty()&&under(bones,support,n)&&!stock.isEmpty()&&under(bones,stock,n))return n;
        }
        return "";
    }
    static boolean texturedShell(Map<String,JsonObject> bones,String root){
        for(var bone:MagazineSkins.tree(bones,root).values())for(var el:array(bone,"cubes")){
            var cube=object(el);var uv=cube.get("uv");var size=MagazineMesh.vec(cube,"size");
            if(!size.isFinite()||Math.max(Math.max(size.x*size.y,size.y*size.z),size.x*size.z)<=0||uv==null)continue;
            if(uv.isJsonArray()&&uv.getAsJsonArray().size()==2)return true;
            if(uv.isJsonObject())for(var side:List.of("up","down","north","south","east","west")){
                var f=object(uv.getAsJsonObject().get(side));var span=array(f,"uv_size");
                if(array(f,"uv").size()==2&&span.size()==2&&Math.abs(span.get(0).getAsDouble()*span.get(1).getAsDouble())>0)return true;
            }
        }
        return false;
    }
    static String seatedMagazine(Map<String,JsonObject> b){for(String key:List.of("mag_standard","magazine_standard","magazine","mag","clip"))if(b.containsKey(key)&&java.util.stream.Stream.of("additional_magazine","spare_magazine","extra_magazine","reload_magazine","reloader").noneMatch(a->under(b,key,a))&&texturedShell(b,key))return key;return "";}
    // Some six-shot packs call the hand-held loader mag_standard. Verify its independent six-round sibling assembly.
    record LoaderRig(String pivot,List<String> rounds){}
    static LoaderRig loaderRig(Map<String,JsonObject> b){
        if(!b.containsKey("additional_magazine")||!under(b,"mag_standard","additional_magazine"))return null;
        String carrier=str(b.get("additional_magazine"),"parent","");if(carrier.isEmpty()||Set.of("root","gun").contains(carrier))return null;
        for(var ent:b.entrySet()){
            String name=ent.getKey();if(!name.matches("(?:ammo|bullet|round)[_0-9]*")||under(b,name,"additional_magazine")||!under(b,name,carrier))continue;
            var order=new TreeMap<Integer,String>();String stem=null;boolean bad=false;
            for(var part:b.entrySet()){if(!str(part.getValue(),"parent","").equals(name)||array(part.getValue(),"cubes").isEmpty())continue;
                var m=java.util.regex.Pattern.compile("([a-zA-Z_]+)0*([1-6])").matcher(part.getKey());if(!m.matches()||stem!=null&&!stem.equals(m.group(1))){bad=true;break;}
                stem=m.group(1);if(order.put(Integer.parseInt(m.group(2)),part.getKey())!=null){bad=true;break;}}
            if(!bad&&order.size()==6)return new LoaderRig(carrier,List.copyOf(order.values()));
        }return null;
    }
    static String alias(JsonArray list,Map<String,JsonObject> b,String name,String... sources){if(b.containsKey(name))return name;String orig=first(b,sources);if(orig.isEmpty())return "";var node=obj("name",name,"parent",orig);if(b.get(orig).has("pivot"))node.add("pivot",b.get(orig).get("pivot").deepCopy());list.add(node);b.put(name,node);return name;}
    JsonObject geometry(Entry e,JsonObject display)throws IOException {String id=str(display,"model","");var ref=c.find(e.pack(),resource(id,"assets/%/geo_models/",".json"));if(ref==null)return new JsonObject();var geo=ref.source().obj(ref.file()).deepCopy();var gs=array(geo,"minecraft:geometry");if(gs.isEmpty())return new JsonObject();var list=array(object(gs.get(0)),"bones");var b=bones(geo);for(String hand:List.of("righthand_pos","lefthand_pos")){var n=b.get(hand);if(n!=null){n.remove("cubes");n.remove("poly_mesh");}}
        if(!b.containsKey("magazine_pos")){String root=seatedMagazine(b);if(!root.isEmpty()){var src=b.get(root);String parent=str(src,"parent","");var marker=obj("name","magazine_pos");if(!parent.isEmpty())marker.addProperty("parent",parent);if(src.has("pivot"))marker.add("pivot",src.get("pivot").deepCopy());list.add(marker);b.put("magazine_pos",marker);for(String name:List.of(root,"mag_extended_1","mag_extended_2","mag_extended_3"))if(b.containsKey(name)&&str(b.get(name),"parent","").equals(parent))b.get(name).addProperty("parent","magazine_pos");}}
        alias(list,b,"muzzle_pos","attachment_muzzle","muzzle_mount","muzzle_flash");alias(list,b,"scope_pos","attachment_scope","scope_mount","rail_scope","sight_pos");alias(list,b,"lower_rail_pos","laser_pos","tactical_pos");alias(list,b,"stock_pos","custom_stock_adapter","stock_mount");alias(list,b,"grip_pos","foregrip_pos","vertical_grip_pos");for(var entry:BridgeMounts.gun(e.id()).entrySet()){String slot=entry.getKey();if(!Set.of("scope_pos","muzzle_pos","grip_pos","stock_pos","lower_rail_pos","magazine_pos","upper_rail_pos","left_rail_pos","right_rail_pos","charm_pos","sub_weapon_pos","custom_stock_adapter").contains(slot))continue;var override=object(entry.getValue());String parent=str(override,"parent","");var chain=new HashSet<String>();String node=parent;while(b.containsKey(node)&&chain.add(node))node=str(b.get(node),"parent","");if(!b.containsKey(parent)||chain.contains(slot))continue;var mark=b.get(slot);if(mark==null){mark=obj("name",slot);list.add(mark);b.put(slot,mark);}mark.addProperty("parent",parent);for(String prop:List.of("pivot","rotation")){var vec=array(override,prop);if(vec.size()==3&&java.util.stream.StreamSupport.stream(vec.spliterator(),false).allMatch(v->v.isJsonPrimitive()&&v.getAsJsonPrimitive().isNumber()&&Math.abs(v.getAsDouble())<1e4))mark.add(prop,vec.deepCopy());else if(prop.equals("pivot")&&b.get(parent).has(prop))mark.add(prop,b.get(parent).get(prop).deepCopy());}}
        return geo;}
    final Map<String,Integer> ammoColors=new HashMap<>();
    void ammo(Entry e)throws IOException {
        var pack=e.pack();var idx=pack.obj(e.file());
        var d=c.read(pack,resource(str(idx,"display",e.id()+"_display"),"assets/%/display/ammo/",".json"));
        if((d.size()==0))return;
        ammoColors.put(e.id(),ProjectileProfile.color(str(d,"tracer_color",""),0xffffff));
        String key=e.key();var entity=object(d.get("entity"));
        var meta=obj("key",key,"pack",pack.key,"source",e.id(),"stack",net.minecraft.util.Mth.clamp((int)num(idx,"stack_size",64),1,99));
        boolean ballistic=!(entity.size()==0)||d.has("shell")||d.has("tracer_color")||d.has("model")&&e.id().substring(e.id().indexOf(':')+1).startsWith("bullet_");
        meta.addProperty("projectile",ballistic);
        if(ballistic)projectiles.add(e.id());
        if(!(entity.size()==0)){
            var view=entity;
            String modelId=str(view,"model",""),textureId=str(view,"texture","");
            if(c.find(pack,resource(modelId,"assets/%/geo_models/",".json"))==null||c.find(pack,resource(textureId,"assets/%/textures/",".png"))==null){
                // The optional TaCZ model can be absent in standalone SBW. Use the
                // source pack's mesh and atlas for the same round, when provided.
                modelId=str(d,"model","");textureId=str(d,"texture","");
                meta.addProperty("projectileArtBasis","pack_ammo_fallback");
            }
            String model=c.asset(pack,modelId,"assets/%/geo_models/",".json","models/bedrock/projectile/ported",".geo.json");
            String tex=c.asset(pack,textureId,"assets/%/textures/",".png","textures/ported",".png");
            if(!model.isEmpty()&&!tex.isEmpty()){customMeshes.add(e.id());meta.addProperty("projectileModel",model);meta.addProperty("projectileTexture",tex);}
        }
        c.text("assets/"+NS+"/models/item/"+key+".json",obj("parent","minecraft:item/generated","textures",obj("layer0",c.inventoryIcon(pack,d))));
        c.items.add(meta);c.language(e,idx);ammunition.add(e.id());
    }
    static String family(String type){return switch(type.toLowerCase(Locale.ROOT)){case "pistol","handgun"->"sidearm";case "smg"->"compact";case "mg","lmg","machine_gun"->"support";case "sniper","dmr"->"precision";case "shotgun"->"shotgun";case "rpg","launcher"->"handheld_launcher";default->"rifle";};}
    void gun(Entry e,JsonObject d,JsonObject display,JsonObject def,JsonObject meta,JsonObject client,MotionLibrary.Track track)throws IOException{
        var id=e.id();String path=id.replace(':','/'),gun=e.key();String ammo=str(d,"ammo","");var geo=c.read(e.pack(),resource(str(display,"model",""),"assets/%/geo_models/",".json"));var b=bones(geo);boolean blade=manualBlade(id);int cap=(int)num(d,"ammo_amount",1);String fam=family(str(meta,"type",""));String cyl=first(b,"cylinder","revolver_cylinder","cylinder_main","drum_cylinder");String mag=seatedMagazine(b);LoaderRig loader=fam.equals("sidearm")&&cap==6&&mag.isEmpty()?loaderRig(b):null;
        boolean specialSix=fam.equals("sidearm")&&cap==6&&!cyl.isEmpty()&&(b.containsKey("bullet_6")||b.containsKey("chamber_6")||b.containsKey("reloader"));
        if(loader!=null){cyl=loader.pivot();specialSix=true;}
        var twinTube=ImportedReload.twinTube(c,e,d,display,track.sourceClips());
        String authoredRounds=ImportedReload.authoredRounds(c,e,d,display,track.sourceClips());
        var sourceTube=TubeReload.discover(c,e,d,display,track.sourceClips());
        var sourceInternal=InternalReload.discover(c,e,d,display,track.sourceClips());
        boolean tube=twinTube!=null||sourceTube!=null||ImportedReload.shotgun(c,e,d,display), source943=ImportedReload.cylinderLoop(c,e,d,display,track.clips());
        if(!blade&&!tube&&!source943&&sourceInternal==null&&authoredRounds.isEmpty()&&!meta.has("looseCylinder")&&!meta.has("sourceNoReload"))
            sourceInternal=SourceStages.discover(c,e,d,display,track.sourceClips(),object(client.get("Animation")));
        boolean structural=loader!=null||!cyl.isEmpty()&&(b.keySet().stream().anyMatch(n->n.matches("(?:round|bullet|chamber)_?[0-9]+")&&under(b,n,first(b,"cylinder","revolver_cylinder","cylinder_main","drum_cylinder")))||specialSix);
        if(authoredRounds.equals("gate_shared")&&b.getOrDefault("bulletnest",new JsonObject()).size()>0&&under(b,"bullet","bulletnest")){
            cyl="bulletnest";structural=true; // Keep the author's own cylinder animation; the native masked loader is a different rig.
        }
        String declared=str(object(d.get("reload")),"type","unspecified");boolean autoBox=sourceInternal==null&&authoredRounds.isEmpty()&&!tube&&!source943&&!blade&&!structural&&declared.equals("magazine")&&!mag.isEmpty()&&!str(d,"script","").contains("carnage");
        var params=object(d.get("script_param"));boolean originIndividual=sourceInternal!=null||!authoredRounds.isEmpty()||tube||source943||meta.has("looseCylinder");var seq=object(meta.get("cylinderSequence"));
        String originalSupply=declared.equals("inventory")?"inventory":autoBox?"box":"internal";
        var base=obj("capacity",Math.max(1,cap),"structure",structural?"cylinder":blade?"other":"unspecified","supply",originalSupply,"settlement",originIndividual?"individual":"whole");
        var cr=track.clips();var evidenceClips=new ArrayList<String>(cr.keySet());evidenceClips.removeIf(k->k.startsWith("workshop.")||k.startsWith("workshop_")||k.startsWith("animation.workshop."));
        var phases=List.of("Prepare","Iterative","Finish");
        var names=sourceInternal!=null?List.of(str(sourceInternal,"open",""),str(sourceInternal,"loop",""),str(sourceInternal,"finish","")):
            authoredRounds.equals("tube_by_mode")?List.of("reload_intro_right","reload_loop_right","reload_end_right"):
            !authoredRounds.isEmpty()?List.of("reload_start","reload_loop","reload_end"):List.of("reload_intro","reload_loop","reload_end");
        for(int ix=0;ix<3;ix++)base.addProperty(phases.get(ix),cr.has(names.get(ix))?names.get(ix):"");
        if(sourceTube!=null)base.add("PrepareLoad",sourceTube.get("empty"));
        boolean split=meta.has("looseCylinder"),sourceStages=sourceInternal!=null||tube||source943||!authoredRounds.isEmpty();
        int open=sourceStages?ImportedReload.ticks(params,authoredRounds.equals("tube_by_mode")?"intro_right":"intro"):split?(int)num(seq,"open",5):5;
        int loop=sourceStages?ImportedReload.ticks(params,"loop"):split?(int)num(seq,"press",12):12;
        int seat=sourceStages?ImportedReload.ticks(params,"loop_feed"):split?loop-(int)num(seq,"remaining",1):loop-1;
        int close=sourceStages?ImportedReload.ticks(params,"ending"):split?(int)num(seq,"close",5):5;
        if(sourceInternal!=null&&sourceInternal.has("openTicks")){
            open=sourceInternal.get("openTicks").getAsInt();loop=sourceInternal.get("loopTicks").getAsInt();
            seat=sourceInternal.get("seatTick").getAsInt();close=sourceInternal.get("closeTicks").getAsInt();
        }
        base.addProperty("openTicks",open);base.addProperty("loopTicks",loop);base.addProperty("seatTick",seat);base.addProperty("closeTicks",close);
        var index=e.pack().obj(e.file());var report=obj("gun",id,"sourceData",str(index,"data",id+"_data"),"sourceModel",str(display,"model",""),"sourceAnimation",str(display,"animation",id),"fingerprint",MechanismRules.fingerprint(c,e,d,display),"declaration",obj("category",str(meta,"type",""),"capacity",d.get("ammo_amount"),"reload",declared,"ammo",ammo,"feed",object(object(d.get("reload")).get("feed")),"cooldown",object(object(d.get("reload")).get("cooldown")),"logic",str(d,"script",""),"view",str(display,"state_machine","")),"cylinderCandidate",cyl,"boxBone",structural&&mag.equals(str(b.getOrDefault(cyl,new JsonObject()),"parent",""))?"":mag,"clips",evidenceClips,"auto",base);
        if(source943)report.addProperty("unloadTick",ImportedReload.ticks(params,"unload_time"));
        String sourceFeed=blade?"melee":autoBox?"box":specialSix?"revolver":"direct";
        var sourceClock=InterruptedReload.discover(c,e,d,display,track.sourceClips(),meta,object(client.get("Animation")));
        if(sourceClock==null)sourceClock=ImportedReload.sourceClock(c,e,d,display,sourceFeed);
        // Basis of each default, independent of the loaded output and any pack-author override.
        var basis=new JsonObject();
        basis.addProperty("structure",blade?"manual":structural?"model_pattern":"unknown");
        basis.addProperty("capacity",d.has("ammo_amount")&&d.get("ammo_amount").isJsonPrimitive()&&d.getAsJsonPrimitive("ammo_amount").isNumber()&&d.get("ammo_amount").getAsDouble()==Math.max(1,cap)?"declared":"fallback");
        basis.addProperty("supply",declared.equals("inventory")?"declared":autoBox?"model_and_declaration":"fallback");
        String timing=sourceStages?"known_script":split?"derived_clip":"preset";
        basis.addProperty("settlement",declared.equals("inventory")?"not_applicable":sourceStages?"known_script":split?"derived_clip":sourceClock.has("reloadFeedTicks")?"source_clock":"fallback");
        for(String field:List.of("openTicks","loopTicks","seatTick","closeTicks"))basis.addProperty(field,timing);
        for(String phase:phases)basis.addProperty(phase,str(base,phase,"").isEmpty()?"unknown":"clip_present");
        report.add("decisionBasis",basis);
        if(!originIndividual&&!declared.equals("inventory"))WholeEvents.describe(report,sourceClock,meta,client,cr);
        var set=blade?Map.<String,String>of():c.mechanisms.select(c,e,report);String structure=MechanismRules.field(set,base,"structure"),supply=MechanismRules.field(set,base,"supply"),settlement=MechanismRules.field(set,base,"settlement");
        cap=Integer.parseInt(MechanismRules.field(set,base,"capacity"));if(set.containsKey("capacity")){var sizes=def.get("Magazine");if(sizes.isJsonArray()){var a=sizes.getAsJsonArray();a.set(0,new JsonPrimitive(cap));}else def.addProperty("Magazine",cap);}
        boolean revolver=specialSix&&cap==6&&supply.equals("internal");boolean boxes=supply.equals("box"),noReload=supply.equals("inventory")||supply.equals("none");
        if(!revolver){meta.remove("looseCylinder");meta.remove("authoredHandLoader");}else if(loader!=null)meta.addProperty("authoredHandLoader",true);
        String feed=blade?"melee":noReload?supply:boxes?"box":revolver?"revolver":"direct";meta.addProperty("feed",feed);
        if(noReload||boxes||settlement.equals("whole"))meta.remove("looseCylinder");
        var pose=BridgeProfiles.value(id);String handling=switch(pose){case SINGLE,TWO->"sidearm";case COMPACT->"compact";case RIFLE->"rifle";case AUTO->fam;};if(!blade){tag("handling/"+handling,gun);if(handling.equals("sidearm")){tag("handling/one_handed",gun);tag("handling/dual_eligible",gun);String declaredHold=str(display,"third_person_animation","");
            boolean declaredSingle=Set.of("single_hand","single_handed","one_hand","one_handed").contains(declaredHold);
            boolean one=pose==BridgeProfiles.Pose.SINGLE||pose==BridgeProfiles.Pose.AUTO&&declaredSingle;
            tag(one?"handling/prefer_single":"handling/prefer_two",gun);meta.addProperty("defaultHold",one?"single":"two");}}if(revolver)tag("handling/revolver",gun);
        boolean grouped=revolver&&meta.has("cylinderSequence")&&b.containsKey("reloader_main")&&java.util.stream.IntStream.rangeClosed(1,12).allMatch(i->b.containsKey("bullet_"+i));if(grouped)meta.addProperty("authoredCylinderLoader",true);
        boolean adapted=grouped&&meta.has("looseCylinder");
        meta.addProperty("mechanism",structure);
        String authoredReload=str(object(d.get("reload")),"type","unspecified");
        meta.addProperty("reloadMethod",adapted||tube?"individual":grouped||loader!=null?"grouped_cylinder":boxes?"detachable_magazine":feed.equals("direct")&&authoredReload.equals("magazine")?"direct":authoredReload);
        if(sourceInternal!=null&&settlement.equals("individual")&&!noReload)InternalReload.apply(d,sourceInternal,def,meta,client);
        else if(!authoredRounds.isEmpty()&&settlement.equals("individual")&&!noReload)ImportedReload.applyAuthoredRounds(authoredRounds,d,def,meta,client);
        else if(twinTube!=null&&settlement.equals("individual")&&!noReload)ImportedReload.applyTwinTube(d,twinTube,def,meta,client);
        else if(sourceTube!=null&&settlement.equals("individual")&&!noReload)TubeReload.apply(d,sourceTube,def,meta,client);
        else if(tube&&settlement.equals("individual")&&!noReload)ImportedReload.tube(d,def,meta,client);else if(source943&&settlement.equals("individual")&&!noReload)ImportedReload.cylinder(d,def,meta,client);else if(!adapted&&!noReload)ImportedReload.applySource(sourceClock,def,meta);
        String factory=str(object(d.get("builtin_attachments")),"scope","");var builtin=c.attachment.get(factory);if(builtin!=null&&c.acceptedAttachments.contains(builtin.key()))meta.addProperty("factoryScope",NS+":"+builtin.key());
        if(boxes)meta.addProperty("magBone",mag);var props=new ArrayList<String>();for(String k:List.of("reloader","additional_magazine","spare_magazine","extra_magazine","reload_magazine"))if(b.containsKey(k))props.add(k);meta.add("reloadProps",JSON.toJsonTree(props));var transform=object(object(display.get("transform")).get("scale"));var item=object(client.get("ItemDisplay"));if(transform.has("thirdperson")){for(String side:List.of("righthand","lefthand")){var key="thirdperson_"+side;var part=object(item.get(key));part.add("scale",transform.get("thirdperson").deepCopy());item.add(key,part);}client.add("ItemDisplay",item);}
        var bullet=object(d.get("bullet"));var extra=object(bullet.get("extra_damage"));if(extra.has("armor_ignore"))def.addProperty("BypassesArmor",num(extra,"armor_ignore",0));if(extra.has("head_shot_multiplier"))def.addProperty("Headshot",num(extra,"head_shot_multiplier",1.5));def.addProperty("ProjectileAmount",Math.max(1,(int)num(bullet,"bullet_amount",1)));if(bullet.has("life"))def.addProperty("ProjectileLife",Math.max(1,Math.round(num(bullet,"life",1)*20)));if(bullet.has("gravity"))def.addProperty("Gravity",num(bullet,"gravity",0));if(display.has("iron_zoom"))def.addProperty("DefaultZoom",num(display,"iron_zoom",1));String round=str(def,"AmmoType","");if(!blade&&ammunition.contains(ammo)){round=NS+":ammo/"+ammo.replace(':','/');def.addProperty("AmmoType",round);if(customMeshes.contains(ammo))def.addProperty("Projectile",NS+":p/"+ammo.replace(':','/'));if(revolver)tag("ammo/trachelium",round.substring(NS.length()+1));}
        var spread=object(d.get("inaccuracy"));
        if(!blade&&(fam.equals("shotgun")||num(bullet,"bullet_amount",1)>1)&&spread.has("stand")){
            def.addProperty("Spread",net.minecraft.util.Mth.clamp(num(spread,"stand",1),0,45));
            meta.add("sourceInaccuracy",spread.deepCopy());
        }
        var laser=blade?null:ImportedLaserSpec.source(d,display);
        if(laser!=null&&num(bullet,"bullet_amount",1)>1){
            var script=c.find(e.pack(),resource(str(d,"script",""),"data/%/scripts/",".lua"));
            if(script!=null)try(var in=script.source().open(script.file())){
                byte[] text=in.readNBytes(65537);
                if(text.length<=65536)laser=ImportedLaserSpec.source(d,display,new String(text,java.nio.charset.StandardCharsets.UTF_8));
            }catch(IOException ignored){ /* Keep the declarative scatter when an optional script cannot be read. */ }
        }
        if(!blade&&!(bullet.size()==0)&&!ammo.endsWith(":melee")){
            def.addProperty("Gravity",Math.max(0,num(bullet,"gravity",0)));
            def.addProperty("ProjectileLife",Math.max(1,(int)(num(bullet,"life",10)*20)));
            def.addProperty("Knockback",num(bullet,"knockback",0));
            int color=ProjectileProfile.color(str(object(display.get("ammo")),"tracer_color",""),ammoColors.getOrDefault(ammo,0xffffff));
            var fc=object(d.get("tacz_fire_control_extension:fire_control_system"));
            var guidance=ImportedFireControl.declaration(c,e,d);
            double cone=net.minecraft.util.Mth.clamp(num(fc,"aim_cone_angle",0),0,180);
            var tiers=array(extra,"damage_adjust");double range=tiers.isEmpty()?1024:num(object(tiers.get(0)),"distance",1024);
            meta.add("flight",obj("drag",net.minecraft.util.Mth.clamp(num(bullet,"friction",.01),0,1),"interval",Math.max(-1,(int)num(bullet,"tracer_count_interval",-1)),"color",color,"cone",cone,"range",net.minecraft.util.Mth.clamp(range,0,1024)));
            if(guidance!=null){var flight=meta.getAsJsonObject("flight");flight.addProperty("cone",guidance.get("cone").getAsDouble());flight.addProperty("range",guidance.get("range").getAsDouble());flight.add("guidance",guidance);}
            var angleOnly=object(object(d.get("gunsmithlib_extension")).get("fire_control"));
            if(guidance==null&&cone<.5&&num(angleOnly,"angular_range",0)>=.5){
                cone=net.minecraft.util.Mth.clamp(num(angleOnly,"angular_range",0),.5,89);
                var flight=meta.getAsJsonObject("flight");flight.addProperty("cone",cone);
                flight.addProperty("range",net.minecraft.util.Mth.clamp(num(angleOnly,"range_override",Math.min(range,128)),1,128));
                flight.addProperty("angularAssistOnly",true);
            }
            meta.addProperty("smart",cone>=.5||guidance!=null);
            // Shell art and tracer colours do not override SBW's default projectile.
            // Keep registered IDs for saves and select custom behaviour per gun, not per shared ammo.
            String special=projectiles.contains(ammo)?NS+":p/"+ammo.replace(':','/'):NS+":kinetic";
            if(meta.get("smart").getAsBoolean())def.addProperty("Projectile",special);
            var blast=object(bullet.get("explosion"));
            if("true".equals(str(blast,"explode",""))&&num(blast,"damage",0)>0&&num(blast,"radius",0)>0){
                def.addProperty("Projectile",special);
                int fuse=(int)Math.ceil(net.minecraft.util.Mth.clamp(num(blast,"delay",0),0,120)*20);
                boolean destroy="true".equals(str(blast,"destroy_block",""));
                def.addProperty("ExplosionDamage",net.minecraft.util.Mth.clamp(num(blast,"damage",0),0,4096));
                def.addProperty("ExplosionRadius",net.minecraft.util.Mth.clamp(num(blast,"radius",0),0,48));
                def.addProperty("ExplosionDestroy",destroy);
                var program=c.find(e.pack(),resource(str(d,"script",""),"data/%/scripts/",".lua"));
                String logic=program==null?"":ImportedFireControl.script(c,e,str(d,"script",""),"data/%/scripts/");
                boolean rangeFuse=logic.contains("gunsmith_getEstimatedRange")&&logic.contains("explosion_delay");
                boolean charge=logic.contains("cache.procd")&&logic.contains("cache.overCharge")&&logic.contains("api:getShootInterval()");
                meta.add("explosivePayload",obj("trigger",rangeFuse?"script_range_fuse":charge?"script_charge":"impact_or_declared_fuse",
                        "fuseTicks",fuse,"scriptBurstUnverified",rangeFuse,"scriptChargeUnverified",charge));
                ImportedPayload.compile(ImportedReload.digest(program),d,def,meta.getAsJsonObject("explosivePayload"),meta,client,track.clips());
                if(str(meta.getAsJsonObject("explosivePayload"),"adaptation","").equals("core_and_fragments")&&projectiles.contains(ammo))
                    def.addProperty("Projectile",NS+":p/"+ammo.replace(':','/'));
                report.add("explosivePayload",meta.get("explosivePayload").deepCopy());
            }
            if(laser!=null){
                meta.add("laserShot",laser.save());
                def.addProperty("Projectile",NS+":kinetic");
                meta.getAsJsonObject("flight").addProperty("interval",-1);
                var sounds=object(display.get("sounds"));
                var fire=object(def.get("SoundInfo"));
                if(str(sounds,"shoot","").isEmpty()&&!str(sounds,"shoot_3p","").isEmpty()
                        &&str(fire,"Fire3P","").startsWith(NS+":"))fire.add("Fire1P",fire.get("Fire3P").deepCopy());
                client.remove("EjectShell");
                client.remove("ShellEject");
            }
        }
        c.attachmentsFor.apply(e,d,def,meta);
        var rig=geometry(e,display);
        // SBW adds a locator's bind angles to the view on every frame. An isolated
        // TaCZ camera is a reference pose; keep its pivot and animation deltas.
        var nodes=bones(rig);
        var camera=nodes.get("camera");
        if(camera!=null&&str(camera,"parent","").isEmpty()&&!camera.has("poly_mesh")
                &&array(camera,"cubes").isEmpty()
                &&nodes.values().stream().noneMatch(node->"camera".equals(str(node,"parent","")))){
            var angles=camera.remove("rotation");
            if(angles!=null)meta.add("cameraBindAngles",angles);
        }
        if(!blade&&!noReload&&(laser==null||laser.heat()==null)&&!mag.isEmpty()&&(boxes||(!set.containsKey("supply")&&!structural&&sourceInternal==null&&!tube&&!source943&&!array(d,"extended_mag_ammo_amount").isEmpty()))){
            var skins=MagazineSkins.compile(rig,d,meta,mag,fam,cap);
            var keys=new JsonArray();var sameShell=new HashMap<String,String>();if(boxes)for(var skin:skins){int capacity=skin.capacity();String k="mag/"+path+"/"+capacity;if(capacity<1||capacity>512){keys.add("");continue;}String known=sameShell.get(capacity+"/"+skin.bone());if(known!=null){keys.add(known);continue;}if(!mags.add(k)){k+="_l"+keys.size();mags.add(k);}keys.add(k);sameShell.put(capacity+"/"+skin.bone(),k);
                c.items.add(obj("key",k,"pack",e.pack().key,"weapon",NS+":"+gun,"round",round,"capacity",capacity,"shellBone",skin.bone(),"shellSource",skin.source()));
                MagazineMesh.write(c,k,rig,skin.bone(),str(object(client.get("Model")),"Texture",""));}if(boxes)meta.add("magazineItems",keys);
        }
        var animation=track.clips();
        if(meta.has("anchorDelta")){
            try {
                var nextRig=rig.deepCopy();var nextAnim=animation.deepCopy();
                var book=new dev.junran.gunworkshop.studio.StudioMotion.Book();
                MotionDesk.decode(object(meta.get("anchorDelta"))).forEach(book::eye);
                dev.junran.gunworkshop.studio.StudioMotion.applyCameras(nextRig,nextAnim,book);
                c.text("workshop-basis/"+e.key()+".geo.json",rig);
                c.text("workshop-basis/"+e.key()+".animation.json",obj("animations",animation));
                rig=nextRig;animation=nextAnim;
            }catch(IOException|NoSuchElementException ex){meta.remove("anchorDelta");c.issue(e.pack(),e.id(),"骨架不支持指定定位校正，保留原位："+ex.getMessage());}
        }
        c.text("assets/"+NS+"/"+track.file().split(":",2)[1],obj("format_version","1.8.0","animations",animation));
        if(revolver){var times=object(meta.get("cylinderSequence"));def.addProperty("HasBarrelBullet",false);if(adapted){def.add("ReloadTypes",JSON.toJsonTree(List.of("Iterative")));int prepare=times.get("open").getAsInt();def.addProperty("PrepareTime",prepare);def.addProperty("PrepareEmptyTime",prepare);def.addProperty("PrepareLoadTime",0);def.addProperty("IterativeTime",times.get("press").getAsInt());def.addProperty("IterativeAmmoLoadTime",times.get("remaining").getAsInt());def.addProperty("FinishTime",times.get("close").getAsInt());var a=object(client.get("Animation"));a.addProperty("Prepare",LooseCylinder.OPEN);a.addProperty("Iterative",LooseCylinder.PRESS);a.addProperty("Finish",LooseCylinder.CLOSE);}String carrier=str(b.get(cyl),"parent","");if(!carrier.isEmpty()&&b.containsKey("bullets")&&str(b.get("bullets"),"parent","").equals(carrier)){meta.addProperty("spinBone",carrier);String swing=str(b.get(carrier),"parent","");if(b.containsKey(swing)&&swing.equals("mab"))meta.addProperty("swingBone",swing);}}
        var melee=object(object(d.get("melee")).get("default"));if(!blade){PortedMelee.gun(c,e,d,display,def,meta);}else{double dmg=blade?num(bullet,"damage",8):num(melee,"damage",4);int duration=(int)net.minecraft.util.Mth.clamp(Math.round(20*num(object(d.get("melee")),"cooldown",.6)),3,100);def.addProperty("MeleeDamage",dmg);def.addProperty("MeleeDuration",duration);def.addProperty("MeleeRange",num(melee,"distance",2));def.add("MeleeHitbox",obj("Type","Box","Range",0,"Width",1.25,"Height",1.35,"Occlusion",true));var acts=new JsonArray();var clips=object(c.read(e.pack(),resource(str(display,"animation",id),"assets/%/animations/",".animation.json")).get("animations"));for(var n:array(meta,"meleeClips"))acts.add(obj("Animation",n.getAsString(),"Duration",duration,"HitTime",net.minecraft.util.Mth.clamp((int)Math.round(num(melee,"prep",.15)*20),1,duration-1),"Knockback",num(melee,"knockback",.2)));if(acts.isEmpty())acts.add(obj("Animation","workshop_bash","Duration",duration,"HitTime",net.minecraft.util.Mth.clamp((int)Math.round(num(melee,"prep",.15)*20),1,duration-1),"Knockback",num(melee,"knockback",.2)));for(var el:acts){var action=el.getAsJsonObject();String clip=action.get("Animation").getAsString();action.addProperty("Animation","animation.workshop."+clip);var authored=object(clips.get(clip));var sounds=object(authored.get("sound_effects"));if(!(sounds.size()==0)){var first=sounds.entrySet().iterator().next();String sound=str(object(first.getValue()),"effect","");String imported=c.actionSound(e.pack(),sound,meta);if(!imported.isEmpty())action.addProperty("Swing",imported);}if(blade&&authored.has("animation_length"))action.addProperty("Duration",Math.max(3,Math.round(20*num(authored,"animation_length",.6))));}def.add("MeleeActions",acts);if(blade){def.addProperty("GunType","Melee");def.addProperty("Projectile","@melee");def.addProperty("MeleeDamage",dmg);def.remove("AmmoType");}}
        MechanismRules.applyFlow(set,report,def,meta,client);
        if(sourceInternal!=null&&sourceInternal.has("openTicks")){
            if(!settlement.equals("individual")||noReload||boxes)meta.remove("sourceInternalReload");
            else{
                if(set.containsKey("closeTicks"))sourceInternal.remove("emptyFinishTime");
                if(set.containsKey("loopTicks")||set.containsKey("seatTick")){
                    sourceInternal.remove("emptyLoopSeat");sourceInternal.remove("emptyLoopTime");
                }
            }
        }
        if(set.containsKey("openTicks"))meta.remove("sourceGateAlternateOpen");
        if(laser!=null&&laser.heat()!=null){
            var sourceCooldown=object(object(d.get("reload")).get("cooldown"));
            def.addProperty("Magazine",1);
            def.addProperty("AmmoCostPerShoot",0);
            def.addProperty("HeatPerShoot",laser.heat().perShot());
            def.addProperty("NaturalCooldown",0);
            def.addProperty("TacticalReload",true);
            def.addProperty("HasBarrelBullet",false);
            def.add("ReloadTypes",JSON.toJsonTree(List.of("Magazine")));
            def.addProperty("NormalReloadTime",1+Math.max(laser.heat().warmFeed(),ImportedLaserSpec.ticks(num(params,"reload_cooldown",num(sourceCooldown,"tactical",2)))));
            def.addProperty("EmptyReloadTime",1+Math.max(laser.heat().lockedFeed(),ImportedLaserSpec.ticks(num(params,"empty_cooldown",num(sourceCooldown,"empty",2)))));
            for(var key:List.of("reloadFeedTicks","reloadTimerTotals","magazineItems","magBone"))meta.remove(key);
            meta.addProperty("feed","direct");
            report.add("laserShot",laser.save());
        }
        if(!blade){String method=noReload?supply:settlement.equals("individual")?"individual":boxes?"detachable_magazine":grouped||loader!=null&&revolver?"grouped_cylinder":str(meta,"reloadMethod","direct");if(set.containsKey("settlement")&&settlement.equals("whole")&&!boxes&&!grouped&&!noReload)method="direct";meta.addProperty("reloadMethod",method);}
        ImportedPayload.noManualReload(ImportedReload.digest(c.find(e.pack(),resource(str(d,"script",""),"data/%/scripts/",".lua"))),d,def,client,track.clips(),meta);
        boolean sourceNoReload=meta.has("sourceNoReload");
        if(!blade){
            var builtins=object(d.get("builtin_attachments"));
            NativeAttachments.merge(c,e,rig,def,builtins);
            NativeAttachments.initialOptions(c,def,builtins,meta);
        }
        c.text("assets/"+NS+"/workshop_models/ported/"+e.key()+".geo.json",rig);
        var live=obj("structure",structure,"capacity",def.get("Magazine"),"supply",sourceNoReload?"none":supply,"settlement",sourceNoReload||noReload?"none":settlement);
        var nativeSlots=object(client.get("Animation"));for(String slot:List.of("Prepare","Iterative","Finish","ReloadNormal","ReloadEmpty","PrepareLoad"))if(nativeSlots.has(slot))live.add(slot,nativeSlots.get(slot));
        for(String k:List.of("PrepareTime","PrepareEmptyTime","PrepareLoadTime","PrepareAmmoLoadTime","IterativeTime","IterativeAmmoLoadTime","FinishTime","NormalReloadTime","EmptyReloadTime"))if(def.has(k))live.add(k,def.get(k));
        if(meta.has("reloadFeedTicks"))WholeEvents.describe(live,meta,meta,client,cr);
        if(boxes&&meta.has("reloadFeedTicks"))ImportedMagazineMotion.index(meta,live,animation,bones(rig));
        if(meta.has("reloadFeedTicks"))live.add("transferTicks",meta.get("reloadFeedTicks"));if(meta.has("sourceUnload"))live.add("unload",meta.get("sourceUnload"));if(meta.has("reloadDiagnostic"))report.add("diagnostic",meta.get("reloadDiagnostic"));report.add("runtime",live);c.text("workshop-mechanism/"+gun+".json",report);
        String grip=first(b,"grip","handle","gun");
        if(grip.isEmpty()&&handling.equals("handheld_launcher"))grip=first(b,"thirdperson_hand","root");
        if(!grip.isEmpty()){
            String support=handling.equals("sidearm")?grip:first(b,"handguard","foregrip","lower","gun");
            String stock=first(b,"oem_stock_standard","recoil_pad","buttstock","stock","stock_default","qiangtuo","tuo");
            String body=bodyRoot(b,grip,support,stock);
            String template=handling.equals("sidearm")?"pistol":handling.equals("compact")?"smg":"rifle";
            boolean paired=!body.isEmpty()&&!support.equals(grip)&&under(b,stock,body)&&under(b,support,body)
                    &&under(b,grip,body)&&b.keySet().containsAll(List.of("thirdperson_hand","righthand_pos","lefthand_pos","iron_view"))
                    &&texturedShell(b,stock)&&texturedShell(b,grip)&&texturedShell(b,support);
            if(paired&&handling.equals("rifle"))template="rifle_cradle";
            if(paired&&handling.equals("precision"))template="dmr".equalsIgnoreCase(str(meta,"type",""))?"marksman_cradle":"sniper_cradle";
            var gripProfile=obj("main",grip,"support",support,"poseTemplate",template,
                    "hinge",meta.has("swingBone")?meta.get("swingBone").getAsString():cyl,
                    "rounds",loader!=null&&revolver?loader.rounds():revolver?List.of("bullet_1","bullet_2","bullet_3","bullet_4","bullet_5","bullet_6"):List.of());
            if(!body.isEmpty())gripProfile.addProperty("sizeBone",body);
            if(paired)gripProfile.addProperty("stock",stock);
            // A generic named grip can be a vertical FRONT handle on a heavy weapon.
            // If its pivot is demonstrably ahead of the original third-person hand marker,
            // never use it for the rear hand. Preserve the authored markers and their roles.
            if(handling.equals("handheld_launcher")||handling.equals("support")){
                String fore=first(b,"foregrip","vertical_grip","front_handle","grip","grip_pos","daogui_shoubing");
                var back=array(b.getOrDefault("thirdperson_hand",new JsonObject()),"pivot");
                var front=array(b.getOrDefault(fore,new JsonObject()),"pivot");
                var tip=array(b.getOrDefault(first(b,"muzzle_pos","muzzle_flash"),new JsonObject()),"pivot");
                var sight=array(b.getOrDefault("iron_view",new JsonObject()),"pivot");
                // Launcher + offset irons identify the face beside the receiver. A
                // centered sight or a short underbarrel gun keeps the existing carry.
                if(handling.equals("handheld_launcher")&&back.size()==3&&tip.size()==3&&sight.size()==3
                        &&Math.abs(sight.get(0).getAsDouble()-tip.get(0).getAsDouble())>=2d
                        &&Math.abs(tip.get(2).getAsDouble()-back.get(2).getAsDouble())>=5d){
                    gripProfile.addProperty("sizeClass","shoulder_launcher");
                    meta.addProperty("worldHold","shoulder_launcher");
                    gripProfile.addProperty("main","thirdperson_hand");
                    gripProfile.add("mainPoint",JSON.toJsonTree(new float[]{0,0,0}));
                }
                if(back.size()==3&&front.size()==3&&tip.size()==3){
                    double z=back.get(2).getAsDouble(), direction=Math.signum(tip.get(2).getAsDouble()-z);
                    if((front.get(2).getAsDouble()-z)*direction>=3){
                        gripProfile.addProperty("main","thirdperson_hand");
                        gripProfile.add("mainPoint",JSON.toJsonTree(new float[]{0,0,0}));
                        gripProfile.addProperty("support",fore);
                        gripProfile.add("supportPoint",JSON.toJsonTree(new float[]{0,.075f,0}));
                    }
                }
            }
            c.text("assets/"+NS+"/workshop_grips/"+gun+".json",gripProfile);
        }
    }
}
