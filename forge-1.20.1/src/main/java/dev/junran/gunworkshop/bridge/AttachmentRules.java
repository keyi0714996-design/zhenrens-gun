package dev.junran.gunworkshop.bridge;
import java.io.*;import java.util.*;import com.google.gson.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;import static dev.junran.gunworkshop.bridge.PackInput.*;
/** A magazine-slot projectile modifier becomes an ordered, caliber-specific round. Allowlists never grant an entire slot. */
final class AttachmentRules {
 final PackCompiler c; AttachmentRules(PackCompiler c){this.c=c;}
 final Map<String,List<Ref>> tags=new HashMap<>(); final Map<String,JsonObject> roundMods=new HashMap<>(); final Set<String> registered=new HashSet<>();
 static final Map<String,String> scalar=Map.of("damage","Damage","head_shot","Headshot","armor_ignore","BypassesArmor","ammo_speed","Velocity","bullet_speed","Velocity","ads","ZoomTime","inaccuracy","Spread","effective_range","Range");
 boolean ammoOnly(String slot,JsonObject data){return slot.equals("extended_mag")&&!data.has("extended_mag_level")&&!data.has("melee")&&(data.has("damage")||data.has("armor_ignore")||data.has("head_shot")||data.has("ignite"));}
 void modifiers(JsonObject data,JsonArray out){scalar.forEach((key,prop)->{var d=object(data.get(key));if(d.has("multiplier"))out.add(obj("Prop",prop,"Op","Mul","Value",num(d,"multiplier",1)));if(!List.of("damage","armor_ignore","bullet_speed","ammo_speed").contains(key)&&d.has("addend"))out.add(obj("Prop",prop,"Op","Add","Value",num(d,"addend",0)));});for(var axis:List.of("pitch","yaw")){var d=object(object(data.get("recoil")).get(axis));if(d.has("multiplier"))out.add(obj("Prop",axis.equals("pitch")?"RecoilY":"RecoilX","Op","Mul","Value",num(d,"multiplier",1)));}}
 void add(JsonObject slots,String type,String id){if(type.isEmpty())return;if(!slots.has(type))slots.add(type,new JsonArray());var a=slots.getAsJsonArray(type);if(!a.contains(new JsonPrimitive(id)))a.add(id);}
 record TagValue(String value,boolean adapter){}
 Set<String> expand(JsonArray roots,boolean onlyAdapters){
  var found=new LinkedHashSet<String>();var seen=new HashSet<TagValue>();var queue=new ArrayDeque<TagValue>();
  for(var v:roots)if(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString())queue.add(new TagValue(v.getAsString(),false));
  while(!queue.isEmpty()){
   var node=queue.removeFirst();String s=node.value();
   if(!s.startsWith("#")){if(!onlyAdapters||node.adapter())found.add(s);continue;}
   boolean adapter=node.adapter()||s.substring(s.indexOf(':')+1).startsWith("adapter/");
   if(!seen.add(new TagValue(s,adapter)))continue;
   for(var ref:tags.getOrDefault(resource(s.substring(1),"data/%/tacz_tags/attachments/",".json"),List.of())){
    var parsed=ref.source().json(ref.file());if(parsed.isJsonObject())parsed=parsed.getAsJsonObject().get("values");
    if(parsed!=null&&parsed.isJsonArray())for(var v:parsed.getAsJsonArray())if(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString())queue.add(new TagValue(v.getAsString(),adapter));
   }
  }
  return found;
 }
 void apply(Entry e,JsonObject data,JsonObject def,JsonObject meta)throws IOException{
  var root=new JsonArray();root.add("#"+e.id().replace(":",":allow_attachments/"));
  var allowed=expand(root,false);var fromAdapterTags=expand(root,true);
  var manual=new LinkedHashSet<String>();for(String s:BridgeProfiles.allow(e.id()).split("[，,;\\s]+"))if(!s.isEmpty())manual.add(s);allowed.addAll(manual);
  var slots=new JsonObject();var rounds=new JsonArray();String caliber=str(data,"ammo","");if(def.has("AmmoType"))rounds.add(def.get("AmmoType").deepCopy());
  boolean scopeAllowed=!data.has("allow_attachment_types")||array(data,"allow_attachment_types").contains(new JsonPrimitive("scope"));
  for(String id:allowed){String original=id.startsWith(NS+":a/")?id.substring((NS+":a/").length()).replaceFirst("/",":"):id;
   if(c.adapters.containsKey(original)){
    if((scopeAllowed||manual.contains(id))&&(fromAdapterTags.contains(id)||manual.contains(id))&&!c.scopeAdapters.topByAdapter.containsKey(original))
     c.issue(e.pack(),e.id(),"配件白名单未找到："+id);
    continue;
   }
   var at=c.attachment.get(original);if(at==null){if(id.startsWith("superbwarfare:")&&id.matches("superbwarfare:[a-z0-9_/-]+")&&!id.contains("..")){var nativeDef=nativeJson(resource(id,"data/%/sbw/attachments/",".json"));String sl=str(nativeDef,"Slot","");if(!sl.isEmpty()){add(slots,sl,id);continue;}}c.issue(e.pack(),e.id(),"配件白名单未找到："+id);continue;}
   var idx=at.pack().obj(at.file());String type=str(idx,"type","");if(!manual.contains(id)&&data.has("allow_attachment_types")&&!array(data,"allow_attachment_types").contains(new JsonPrimitive(type)))continue;
   if(roundMods.containsKey(at.id())&&caliber.contains(":")){String key="ammo/variant/"+caliber.replace(':','/')+"/"+at.id().replace(':','/');if("revolver".equals(str(meta,"feed","")))c.workshop.tag("ammo/trachelium",key);var fx=roundMods.get(at.id());var ov=new JsonObject();scalar.forEach((k,prop)->{var v=object(fx.get(k));if(!(v.size()==0)){double base=num(def,prop,prop.equals("Headshot")?1.5:prop.equals("ZoomTime")?4:prop.equals("Spread")?num(object(data.get("inaccuracy")),"stand",1):0);if(base!=0||v.has("addend"))ov.addProperty(prop,(base+(prop.equals("Velocity")?ProjectileProfile.speed(num(v,"addend",0)):num(v,"addend",0)))*(1+num(v,"percent",0))*num(v,"multiplier",1));}});rounds.add(obj("Ammo",NS+":"+key,"Override",ov));
    if(registered.add(key)){var display=c.read(at.pack(),resource(str(idx,"display",at.id()+"_display"),"assets/%/display/attachments/",".json"));var ammo=c.entries.stream().filter(a->a.kind().equals("ammo")&&a.id().equals(caliber)).findFirst();if(ammo.isPresent()){var entry=ammo.get();var ai=entry.pack().obj(entry.file());display=c.read(entry.pack(),resource(str(ai,"display",caliber+"_display"),"assets/%/display/ammo/",".json"));}c.text("assets/"+NS+"/models/item/"+key+".json",obj("parent","minecraft:item/generated","textures",obj("layer0",c.inventoryIcon(at.pack(),display))));c.items.add(obj("key",key,"pack",at.pack().key,"source",at.id(),"stack",64,"projectile",false,"ignites",object(fx.get("ignite")).has("entity")&&object(fx.get("ignite")).get("entity").getAsBoolean()));for(String lang:List.of("zh_cn","en_us")){var tr=c.read(at.pack(),"assets/"+at.id().split(":")[0]+"/lang/"+lang+".json");String label=str(tr,str(idx,"name",""),nice(at.id()));String base=c.langs.getOrDefault(lang,new JsonObject()).has("item."+NS+".ammo."+caliber.replace(':','.'))?c.langs.get(lang).get("item."+NS+".ammo."+caliber.replace(':','.')).getAsString():nice(caliber);c.langs.computeIfAbsent(lang,k->new JsonObject()).addProperty("item."+NS+"."+key.replace('/','.'),base+" · "+label.replaceAll("(?i)§[0-9a-fk-orx]",""));}}
   }else if(c.acceptedAttachments.contains(at.key()))add(slots,slot(type),NS+":"+at.key());}
  c.scopeAdapters.attach(scopeAllowed?fromAdapterTags:Set.of(),manual,slots,meta);
  def.add("AvailableAttachments",slots);if(rounds.size()>1)def.add("AmmoType",rounds);
 }
}
