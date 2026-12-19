package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Compiles only new resources; referenced files are read from the owning pack before dependencies. */
final class PackCompiler {
    static final String NS="sbw_tacz"; static final Pattern INDEX=Pattern.compile("data/([a-z0-9_.-]+)/index/(guns|attachments|ammo|melee|slot_adapters)/([a-z0-9_./-]+)\\.json");
    record Ref(PackInput source,String file){}
    record Entry(PackInput pack,String kind,String id,String key,String file){}
    final Map<String,Ref> global=new HashMap<>();final List<Entry> entries=new ArrayList<>();final Map<String,Entry> attachment=new HashMap<>(),adapters=new TreeMap<>();final Set<String>written=new HashSet<>();final Map<String,JsonObject> langs=new TreeMap<>();final JsonArray items=new JsonArray(),skipped=new JsonArray();final Set<String>usedIds=new HashSet<>();final ZipOutputStream out;
    final ImportedEffects effects=new ImportedEffects();
    final MechanismRules mechanisms=new MechanismRules();
    final AnimationExtensions extensions=new AnimationExtensions();
    PackCompiler(List<PackInput> all,ZipOutputStream o){out=o;for(PackInput p:all)for(String n:p.names){global.putIfAbsent(n,new Ref(p,n));if(n.contains("/tacz_tags/attachments/")&&n.endsWith(".json"))attachmentsFor.tags.computeIfAbsent(n,k->new ArrayList<>()).add(new Ref(p,n));var m=INDEX.matcher(n);if(m.matches()){String id=m.group(1)+":"+m.group(3),kind=m.group(2),key=(kind.equals("guns")?"g/":kind.equals("ammo")?"ammo/":"a/")+m.group(1)+"/"+m.group(3);if(kind.equals("melee")){issue(p,id,"独立近战 · 需人工适配，不注册推测的枪或动作");continue;}if(!usedIds.add(key)){issue(p,id,"重复物品 ID，采用排序较前的包");continue;}var e=new Entry(p,kind,id,key,n);entries.add(e);if(kind.equals("attachments"))attachment.put(id,e);if(kind.equals("slot_adapters"))adapters.put(id,e);}}extensions.read(this,all);mechanisms.read(this,all);effects.read(this,all);}
    final AttachmentRules attachmentsFor=new AttachmentRules(this);
    final Map<String,String> displayAdapters=new HashMap<>();
    final ImportedScopeAdapters scopeAdapters=new ImportedScopeAdapters(this);
    final WorkshopImport workshop=new WorkshopImport(this);final Set<String> magTextures=new TreeSet<>();
    void issue(PackInput p,String id,String reason){skipped.add(obj("pack",p.key,"id",id,"reason",reason));}
    static JsonObject obj(Object...args){var o=new JsonObject();for(int i=0;i<args.length;i+=2)o.add((String)args[i],JSON.toJsonTree(args[i+1]));return o;}
    static String nice(String s){return s.substring(s.indexOf(':')+1).replace('_',' ');}
    static String resource(String id,String group,String ext){if(id==null||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||id.contains(".."))return "";return group.replace("%",id.substring(0,id.indexOf(':')))+id.substring(id.indexOf(':')+1)+ext;}
    Ref find(PackInput p,String path){return p.names.contains(path)?new Ref(p,path):global.get(path);}
    JsonObject read(PackInput p,String path){var f=find(p,path);return f==null?new JsonObject():f.source.obj(path);}
    void text(String n,JsonElement data)throws IOException{if(!written.add(n))return;out.putNextEntry(new ZipEntry(n));out.write(JSON.toJson(data).getBytes(StandardCharsets.UTF_8));out.closeEntry();}
    void copy(String n,Ref f)throws IOException{if(!written.add(n))return;out.putNextEntry(new ZipEntry(n));try(var in=f.source.open(f.file)){in.transferTo(out);}out.closeEntry();}
    String asset(PackInput p,String id,String in,String ending,String dst,String ext)throws IOException{var f=find(p,resource(id,in,ending));if(f==null)return "";String n=dst+"/"+f.source.key+"/"+id.replace(':','/')+ext;copy("assets/"+NS+"/"+n,f);return NS+":"+n;}
    String inventoryIcon(PackInput p,JsonObject dsp)throws IOException{
        var f=find(p,resource(str(dsp,"slot",str(dsp,"hud","")),"assets/%/textures/",".png"));if(f==null)return "minecraft:item/iron_nugget";
        String name="item/cards/"+f.source.key+"/"+f.file.substring(7,f.file.length()-4);String target="assets/"+NS+"/textures/"+name+".png";
        if(!written.contains(target)){try(var in=f.source.open(f.file);var stream=javax.imageio.ImageIO.createImageInputStream(in)){var readers=javax.imageio.ImageIO.getImageReaders(stream);if(!readers.hasNext())return "minecraft:item/iron_nugget";var reader=readers.next();try{reader.setInput(stream,true,true);int w=reader.getWidth(0),h=reader.getHeight(0);var param=reader.getDefaultReadParam();int step=Math.max(1,Math.max(w,h)/128);param.setSourceSubsampling(step,step,0,0);var image=reader.read(0,param);var dst=new java.awt.image.BufferedImage(128,128,java.awt.image.BufferedImage.TYPE_INT_ARGB);var g=dst.createGraphics();try{g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);double scale=Math.min(128.0/w,128.0/h);int dw=Math.max(1,(int)Math.round(w*scale)),dh=Math.max(1,(int)Math.round(h*scale));g.drawImage(image,(128-dw)/2,(128-dh)/2,dw,dh,null);}finally{g.dispose();}var encoded=new ByteArrayOutputStream();javax.imageio.ImageIO.write(dst,"png",encoded);out.putNextEntry(new ZipEntry(target));encoded.writeTo(out);out.closeEntry();written.add(target);}finally{reader.dispose();}}catch(javax.imageio.IIOException bad){return "minecraft:item/iron_nugget";}}
        return NS+":"+name;}
    static String slot(String s){return switch(s){case "scope"->"Scope";case "muzzle"->"Muzzle";case "grip"->"Grip";case "laser","laser_sight","tactical"->"LowerRail";case "extended_mag","magazine"->"Magazine";case "stock"->"Stock";case "charm","trinket"->"Charm"; default->"";};}
    static String mount(String s){return switch(s){case "Scope"->"scope_pos";case "Muzzle"->"muzzle_pos";case "Grip"->"grip_pos";case "LowerRail"->"lower_rail_pos";case "Stock"->"stock_pos";case "Magazine"->"magazine_pos";default->"gun";};}
    void expand(PackInput p,JsonElement data,Set<String> found,Set<String> seen){if(data==null)return;if(data.isJsonObject()){expand(p,data.getAsJsonObject().get("values"),found,seen);return;}if(data.isJsonArray()){for(var a:data.getAsJsonArray())expand(p,a,found,seen);return;}if(!data.isJsonPrimitive())return;String s=data.getAsString();if(!s.startsWith("#")){found.add(s);return;}if(!seen.add(s)||seen.size()>4096)return;String path=resource(s.substring(1),"data/%/tacz_tags/attachments/",".json");var r=find(p,path);if(r!=null)expand(r.source,r.source.json(path),found,seen);}
    static String[] category(String type){return switch(type){case "pistol","handgun"->new String[]{"Handgun","glock_17","@HandgunAmmo"};case "smg"->new String[]{"Smg","mp_5","@HandgunAmmo"};case "mg","machine_gun","lmg"->new String[]{"MachineGun","m_60","@RifleAmmo"};case "sniper","dmr"->new String[]{"Sniper","awm","@SniperAmmo"};case "shotgun"->new String[]{"Shotgun","aa_12","@ShotgunAmmo"};case "rpg","launcher"->new String[]{"DirectLauncher","rpg","superbwarfare:rpg_rocket_standard"};default->new String[]{"Rifle","ak_47","@RifleAmmo"};};}
    static final Map<String,JsonObject>builtin=new HashMap<>();static JsonObject nativeJson(String file){return builtin.computeIfAbsent(file,k->{try(var in=nativeStream(k)){if(in!=null)return object(JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)));}catch(Exception ignored){}return new JsonObject();});}
    static InputStream nativeStream(String k)throws IOException{var is=PackCompiler.class.getResourceAsStream("/"+k);if(is!=null)return is;var file=net.neoforged.fml.ModList.get().getModFileById("superbwarfare");return file==null?null:java.nio.file.Files.newInputStream(file.getFile().findResource(k));}
    final Map<String,JsonObject> translations=new HashMap<>();void language(Entry e,JsonObject index){String original=str(index,"name",e.id),ns=e.id.split(":")[0];for(String lang:new String[]{"zh_cn","en_us"}){String file="assets/"+ns+"/lang/"+lang+".json";var map=translations.computeIfAbsent(e.pack.key+"/"+file,k->read(e.pack,file));String label=str(map,original,original.indexOf('.')>=0?nice(e.id):original);langs.computeIfAbsent(lang,k->new JsonObject()).addProperty("item."+NS+"."+e.key.replace('/','.'),label.replaceAll("(?i)§[0-9a-fk-orx]",""));}}
    static String itemIcon(String s){return s.replace(":textures/",":").replaceFirst("\\.png$","");}
    void make(Entry e)throws IOException{if(e.kind.equals("ammo")){workshop.ammo(e);return;}if(e.kind.equals("slot_adapters")){scopeAdapters.make(e);return;}var p=e.pack;var idx=p.obj(e.file);String stem=e.kind.equals("guns")?"guns":"attachments";var data=read(p,resource(str(idx,"data",e.id+"_data"),"data/%/data/"+stem+"/",".json"));var dsp=read(p,resource(str(idx,"display",e.id+"_display"),"assets/%/display/"+stem+"/",".json"));if((data.size()==0&&(stem.equals("guns")||find(p,resource(str(idx,"data",e.id+"_data"),"data/%/data/attachments/",".json"))==null))||dsp.size()==0){issue(p,e.id,"缺少定义或展示资源");return;}
        String type=str(idx,"type",""),sk=slot(type);if(stem.equals("attachments")&&sk.isEmpty()){issue(p,e.id,"卓越没有等价配件槽："+type);return;}
        if(stem.equals("guns")&&!WorkshopImport.manualBlade(e.id)&&(str(data,"script","").equals("zeta:melee_logic")&&str(dsp,"state_machine","").equals("zeta:melee_state_machine")||type.equals("melee")||str(data,"ammo","").endsWith(":melee")||Set.of("exception_armorer:iron_knife_mk1","exception_armorer:paired_transonic_blades").contains(e.id))){issue(p,e.id,"近战 · 需人工适配，未生成替代动作");return;}
        JsonObject optic=null;String scopeModel="";
        if(stem.equals("attachments")&&sk.equals("Scope")){
            var f=find(p,resource(str(dsp,"model",""),"assets/%/geo_models/",".json"));
            var geo=f==null?new JsonObject():f.source.obj(f.file);
            optic=ImportedOptics.compile(dsp,geo);
            if(!geo.isEmpty()){
                var path="workshop_models/ported/"+e.key()+".geo.json";
                text("assets/"+NS+"/"+path,geo);scopeModel=NS+":"+path;
            }
        }
        String model=!scopeModel.isEmpty()?scopeModel:stem.equals("guns")?(find(p,resource(str(dsp,"model",""),"assets/%/geo_models/",".json"))!=null?NS+":workshop_models/ported/"+e.key()+".geo.json":""):asset(p,str(dsp,"model",""),"assets/%/geo_models/",".json","workshop_models/ported",".geo.json"),texture=asset(p,str(dsp,"texture",""),"assets/%/textures/",".png","textures/ported",".png"),icon=asset(p,str(dsp,"slot",str(dsp,"hud","")),"assets/%/textures/",".png","textures/ported_icons",".png");if(stem.equals("guns")&&(model.isEmpty()||texture.isEmpty())){issue(p,e.id,"未提供可读取的模型或材质");return;}
        JsonObject meta=obj("pack",p.key,"source",e.id,"key",e.key,"type",type);if(PackExperience.release(p)!=null)meta.addProperty("experienceVersion",PackExperience.version(p));String base="assets/"+NS+"/",server="data/"+NS+"/sbw/"+stem+"/"+e.key+".json";
        if(stem.equals("attachments")&&attachmentsFor.ammoOnly(type,data)){attachmentsFor.roundMods.put(e.id,data);return;}
        if(stem.equals("attachments")){var def=obj("Slot",sk,"Level",sk.equals("Magazine")?(int)Math.max(0,Math.min(3,num(data,"extended_mag_level",0))):0,"Bone",mount(sk));if(!model.isEmpty()&&!texture.isEmpty()&&!(sk.equals("Magazine")&&num(data,"extended_mag_level",0)>0)){def.addProperty("Model",model);def.addProperty("Texture",texture);}if(optic!=null)def.add("ScopeInfo",optic);var sil=object(data.get("silence"));if(!sil.isEmpty()){if(sil.has("use_silence_sound"))def.add("IsSilenced",sil.get("use_silence_sound"));else def.addProperty("IsSilenced",num(sil,"distance_addend",0)<0);def.addProperty("SoundRadiusMultiplier",Math.max(.05,1+num(sil,"distance_addend",0)/50));}if(data.has("flash_hider"))def.addProperty("MuzzleFlashScale",Math.max(0,Math.min(1,num(data,"flash_hider",1))));var mods=new JsonArray();if(data.has("weight")&&data.get("weight").isJsonPrimitive())mods.add(obj("Prop","Weight","Op","Add","Value",num(data,"weight",0)));for(var m:Map.of("weight","Weight","damage","Damage","armor_ignore","BypassesArmor","ammo_speed","Velocity","bullet_speed","Velocity").entrySet()){var prop=object(data.get(m.getKey()));double add=num(prop,"addend",0);if(add!=0)mods.add(obj("Prop",m.getValue(),"Op","Add","Value",m.getValue().equals("Velocity")?ProjectileProfile.speed(add):add));double pct=num(prop,"percent",0);if(pct!=0)mods.add(obj("Prop",m.getValue(),"Op","Mul","Value",1+pct));}PortedMelee.attachment(sk,object(data.get("melee")),def,mods);if(def.has("Override"))meta.addProperty("meleeEnd",sk);if(sk.equals("Magazine")&&num(data,"extended_mag_level",0)>0&&Collections.disjoint(data.keySet(),Set.of("damage","pierce","armor_ignore","ammo_speed","bullet_speed","head_shot","ignite","melee","explosion")))meta.addProperty("capacityUpgrade",true);attachmentsFor.modifiers(data,mods);ImportedBooks.attachment(e,data,def,meta,mods);if(!mods.isEmpty())def.add("Modifiers",mods);text(server,def);text(base+"models/item/"+e.key+".json",obj("parent","minecraft:item/generated","textures",obj("layer0",inventoryIcon(p,dsp))));}
        else {String[] c=category(type);var bullet=object(data.get("bullet"));var modes=new JsonArray();for(var x:array(data,"fire_mode")){if(x.isJsonPrimitive()){String m=switch(x.getAsString().toLowerCase(Locale.ROOT)){case "auto"->"Auto";case "burst"->"Burst";case "semi"->"Semi";default->"";};if(!m.isEmpty())modes.add(m);}}if(modes.isEmpty()){issue(p,e.id,"原作无射击模式；未把展示道具改为可射击武器");return;}
            var reload=object(data.get("reload"));var cool=object(reload.get("cooldown"));var def=obj("GunType",c[0],"AmmoType",c[2],"Magazine",Math.max(1,(int)num(data,"ammo_amount",1)),"RPM",Math.max(1,(int)num(data,"rpm",400)),"Damage",num(bullet,"damage",5),"Velocity",Math.max(0,ProjectileProfile.speed(num(bullet,"speed",5))),"DrawTime",Math.max(1,(int)Math.round(20*num(data,"draw_time",.35))),"NormalReloadTime",Math.max(1,(int)Math.round(20*num(cool,"tactical",2))),"EmptyReloadTime",Math.max(1,(int)Math.round(20*num(cool,"empty",2.5))),"AvailableFireModes",modes,"DefaultFireMode",modes.get(0).getAsString());var capacities=new JsonArray();capacities.add(Math.max(1,(int)num(data,"ammo_amount",1)));for(var x:array(data,"extended_mag_ammo_amount"))if(x.isJsonPrimitive()&&x.getAsJsonPrimitive().isNumber()&&x.getAsInt()>0)capacities.add(x.getAsInt());if(capacities.size()>1)def.add("Magazine",capacities);def.addProperty("HasBarrelBullet",str(data,"bolt","").equals("closed_bolt"));def.addProperty("Icon",Silhouettes.bake(this,e,dsp,meta,c[1]));
            meta.addProperty("model",model); var anim=MotionLibrary.build(this,e,dsp,data,c,meta);var disp=obj("Animation",anim.names(),"Model",obj("Model",model,"Texture",texture,"Animation",anim.file()));if(!icon.isEmpty())disp.addProperty("SlotIcon",icon);var nativeInfo=nativeJson("data/superbwarfare/sbw/guns/"+c[1]+".json");def.add("SoundInfo",gunSounds(p,dsp,object(nativeInfo.get("SoundInfo")),meta));var nativeD=nativeJson("assets/superbwarfare/sbw/guns/"+c[1]+".json");for(String field:List.of("EjectShell","ShellEject"))if(nativeD.has(field))disp.add(field,nativeD.get(field));if(nativeD.has("ItemDisplay"))disp.add("ItemDisplay",nativeD.get("ItemDisplay"));PortedFlash.compile(this,e,dsp,disp,meta);workshop.gun(e,data,dsp,def,meta,disp,anim);ImportedBooks.base(e,data,def,meta);var finalSlots=object(disp.get("Animation"));if(finalSlots.has("Draw"))meta.addProperty("drawClip",str(finalSlots,"Draw",""));if(finalSlots.has("Sprint"))finalSlots.add("Run",finalSlots.get("Sprint"));effects.compile(this,e,anim.fxSignature(),anim.sourceClips(),anim.sourceBones(),finalSlots);text(server,def);text(base+"sbw/guns/"+e.key+".json",disp);text(base+"models/item/"+e.key+".json",obj("parent","minecraft:builtin/entity","gui_light","front"));}
        language(e,idx);items.add(meta);if(stem.equals("attachments")){
            acceptedAttachments.add(e.key);
            String node=str(dsp,"adapter","");
            if(!node.isBlank())displayAdapters.put(NS+":"+e.key,node);
        }
    }
    String actionSound(PackInput p,String source,JsonObject meta)throws IOException{var f=find(p,resource(source,"assets/%/tacz_sounds/",".ogg"));if(f==null)return "";String k="ported/"+f.source.key+"/"+source.replace(':','/');copy("assets/"+NS+"/sounds/"+k+".ogg",f);sounds.add(k,obj("sounds",List.of(NS+":"+k)));if(!meta.has("sounds"))meta.add("sounds",new JsonArray());if(!meta.getAsJsonArray("sounds").contains(new JsonPrimitive(k)))meta.getAsJsonArray("sounds").add(k);return NS+":"+k;}
    final JsonObject sounds=new JsonObject();
    private String localSoundId(PackInput p,String key){return key.isEmpty()||key.contains(":")?key:p.ns+":"+key;}
    private boolean hasSound(PackInput p,String key){return find(p,resource(key,"assets/%/tacz_sounds/",".ogg"))!=null;}
    String fireSource(PackInput p,String raw,String sibling){
        String id=localSoundId(p,raw);
        if(id.isEmpty()||hasSound(p,id))return id;
        String missing=resource(id,"assets/%/tacz_sounds/",".ogg");
        if(missing.isEmpty())return "";
        var candidates=new LinkedHashSet<String>();
        String related=localSoundId(p,sibling);
        int slash=related.lastIndexOf('/');
        if(slash>0&&related.startsWith(p.ns+":")&&p.names.contains(resource(related,"assets/%/tacz_sounds/",".ogg"))){
            String folder=related.substring(0,slash+1);
            String name=id.substring(Math.max(id.indexOf(':'),id.lastIndexOf('/'))+1);
            candidates.add(folder+name);
            if(id.lastIndexOf('/')<0){
                String leaf=folder.substring(Math.max(folder.lastIndexOf('/',folder.length()-2),folder.indexOf(':'))+1,folder.length()-1);
                if(name.startsWith(leaf)&&name.length()>leaf.length())candidates.add(folder+name.substring(leaf.length()));
            }
        }
        // Require the match to be in this pack. A typo correction must be unique.
        int start=Math.max(id.indexOf(':'),id.lastIndexOf('/'))+1;
        char[] chars=id.toCharArray();
        for(int i=start;i+1<chars.length;i++){
            char first=chars[i],second=chars[i+1];if(first==second)continue;
            chars[i]=second;chars[i+1]=first;candidates.add(new String(chars));
            chars[i]=first;chars[i+1]=second;
        }
        candidates.removeIf(k->!p.names.contains(resource(k,"assets/%/tacz_sounds/",".ogg")));
        return candidates.size()==1?candidates.iterator().next():"";
    }
    JsonObject gunSounds(PackInput p,JsonObject display,JsonObject fallback,JsonObject meta)throws IOException{
        var use=fallback.deepCopy();var cues=object(display.get("sounds"));var resolved=new JsonObject();var corrections=new JsonObject();
        if(!meta.has("sounds"))meta.add("sounds",new JsonArray());
        for(var mapping:Map.of("shoot","Fire1P","shoot_3p","Fire3P","silence","Fire1PSilent","silence_3p","Fire3PSilent").entrySet()){
            String cue=mapping.getKey(),raw=str(cues,cue,""),other=cue.endsWith("_3p")?cue.substring(0,cue.length()-3):cue+"_3p";
            String source=fireSource(p,raw,str(cues,other,"")),target=actionSound(p,source,meta);
            if(!target.isEmpty()){
                use.addProperty(mapping.getValue(),target);resolved.addProperty(cue,target);
                if(!raw.equals(source))corrections.addProperty(cue,source);
            }
        }
        meta.add("fireSourceSounds",resolved);
        if(!corrections.isEmpty())meta.add("fireSoundCorrections",corrections);
        return use;
    }
    final Set<String>acceptedAttachments=new HashSet<>();void compile()throws IOException{entries.sort(Comparator.<Entry>comparingInt(e->e.kind.equals("guns")?1:0).thenComparing(Entry::kind).thenComparing(Entry::key));for(var e:entries){try{make(e);}catch(RuntimeException bad){issue(e.pack,e.id,bad.toString());}}workshop.finish();if(!effects.fireClocks.isEmpty())text("data/junran_gun_workshop/tags/item/mechanism_shot_clock.json",obj("replace",false,"values",effects.fireClocks));if(!magTextures.isEmpty()){var atlas=new JsonArray();for(var t:magTextures)atlas.add(obj("type","minecraft:single","resource",t));text("assets/minecraft/atlases/blocks.json",obj("sources",atlas));}for(var lang:langs.entrySet())text("assets/"+NS+"/lang/"+lang.getKey()+".json",lang.getValue());text("assets/"+NS+"/sounds.json",sounds);text("pack.mcmeta",obj("pack",obj("pack_format",34,"supported_formats",obj("min_inclusive",34,"max_inclusive",48),"description","TaCZ × 卓越")));}
}

