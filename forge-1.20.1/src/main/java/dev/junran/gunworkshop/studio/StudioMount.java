package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;
import com.atsuishio.superbwarfare.data.attachment.*;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import org.joml.Vector3d;

/** Native SBW attachment declarations; positions are offsets from the named structure's pivot. */
public final class StudioMount {
  public enum Slot {
    GRIP("前握把",true,"grip_pos"), UPPER_RAIL("上导轨",true,"upper_rail_pos"), LOWER_RAIL("下导轨",true,"lower_rail_pos"),
    LEFT_RAIL("左导轨",true,"left_rail_pos"), RIGHT_RAIL("右导轨",true,"right_rail_pos"), SCOPE("瞄具",true,"scope_pos"),
    STOCK("枪托",false,"custom_stock_adapter"), CHARM("挂饰",false,"charm_pos"), SUBWEAPON("下挂武器",false,"sub_weapon_pos"), MUZZLE("枪口配件",false,"muzzle_pos");
    public final String label, fallback; public final boolean sliding;
    Slot(String label,boolean sliding,String fallback){this.label=label;this.sliding=sliding;this.fallback=fallback;}
    public AttachmentType type(){return AttachmentType.valueOf(name());}
    public String socket(AttachmentDefinition d){return this==STOCK?fallback:AttachmentSlots.mountBoneOf(AttachmentSlots.of(type()),d);}
    public List<ResourceLocation> items(){return AttachmentSlots.registeredIds(type()).stream().filter(i->{var d=AttachmentDefinition.from(i);return d!=null&&d.getAcceptedSlots().contains(type());}).toList();}
  }
  public double[] a={0,0,0}, b={0,0,4}; public double home=.5;
  public List<String> rules=new ArrayList<>();
  public Set<Slot> conflicts=new LinkedHashSet<>();
  public Set<String> hideMounted=new LinkedHashSet<>();
  public String factoryItem="";
  public String factoryTop="";
  public StudioMount copy(){return JSON.fromJson(JSON.toJsonTree(this),StudioMount.class);}
  static ResourceLocation key(String s){String id=s.replaceFirst("^!?#?","");return id.contains(":")?ResourceLocation.tryParse(id):null;}
  public boolean allows(ResourceLocation item){boolean yes=false;for(String raw:rules){var id=key(raw);if(id==null)continue;boolean hit=raw.contains("#")?BuiltInRegistries.ITEM.get(item).builtInRegistryHolder().is(ItemTags.create(id)):item.equals(id);if(hit){if(raw.startsWith("!"))return false;yes=true;}}return yes;}
  void check()throws IOException{
    if(a==null||b==null||a.length!=3||b.length!=3||!Double.isFinite(home)||home<0||home>1)throw new IOException("安装坐标或默认位置无效");
    for(var xyz:List.of(a,b))for(double n:xyz)if(!Double.isFinite(n)||Math.abs(n)>100000)throw new IOException("安装坐标超出范围");
    if(length()<.05||length()>128)throw new IOException("A、B 需相距 0.05–128 像素");
    if(rules==null||rules.size()>128||rules.stream().noneMatch(s->s!=null&&!s.startsWith("!")))throw new IOException("至少允许一项物品或标签");
    if(conflicts==null||conflicts.contains(null)||hideMounted==null||hideMounted.size()>64||
        hideMounted.stream().anyMatch(s->s==null||s.isBlank()||s.length()>128))throw new IOException("槽位互斥或显隐设置无效");
    if(factoryItem==null||!factoryItem.isBlank()&&(!factoryItem.contains(":")||ResourceLocation.tryParse(factoryItem)==null))
      throw new IOException("出厂配件必须是具体物品编号");
    if(factoryTop==null||!factoryTop.isBlank()&&(factoryItem.isBlank()||!factoryTop.contains(":")||ResourceLocation.tryParse(factoryTop)==null))
      throw new IOException("先选出厂底座，再选择具体上层瞄具");
    var seen=new HashSet<String>();for(String raw:rules)if(raw==null||key(raw)==null||!seen.add(raw))throw new IOException("重复或无效的物品／标签："+raw);
  }
  public double length(){return new Vector3d(a).distance(new Vector3d(b));}
  public double offset(Slot slot,double u){return slot.sliding?(u-home)*length():0;}
  public String position(StudioLayout layout,String parent,boolean end)throws IOException{return StudioLayout.format(new Vector3d(NativeStudio.position(layout.coordinate(parent,"",0))).add(new Vector3d(end?b:a)));}
  public void place(StudioLayout layout,String parent,boolean end,String pos)throws IOException{var v=new Vector3d(NativeStudio.position(pos)).sub(new Vector3d(NativeStudio.position(layout.coordinate(parent,"",0))));if(end)b=new double[]{v.x,v.y,v.z};else a=new double[]{v.x,v.y,v.z};}
  public record Entry(String parent,Slot slot,StudioMount spec){}
  public static List<Entry> entries(StudioAreas.Book book)throws IOException{
    var out=new ArrayList<Entry>();var used=EnumSet.noneOf(Slot.class);
    for(var l:book.layers){if(l.mounts==null)throw new IOException("安装位清单损坏");for(var en:l.mounts.entrySet()){
      if(l.mode!=StudioAreas.Mode.STRUCTURE||en.getKey()==null||en.getValue()==null||!used.add(en.getKey()))throw new IOException("每种原生配件槽只能归属一个命名结构");
      en.getValue().check();if(en.getValue().conflicts.contains(en.getKey()))throw new IOException("槽位不能与自身互斥");
      if(en.getKey()!=Slot.SCOPE&&!en.getValue().factoryTop.isBlank())throw new IOException("只有瞄具槽能叠装出厂配件");
      out.add(new Entry(l.anchor,en.getKey(),en.getValue()));}}
    return out;
  }
  static void validateCompanions(List<Entry> entries,String namespace,List<StudioAttachments.Draft> authored)throws IOException {
    for(var entry:entries)for(var raw:entry.spec.rules){
      if(raw.startsWith("!")||raw.contains("#"))continue;
      var id=key(raw);if(id==null)continue;
      if(!id.getNamespace().equals(namespace)){
        var installed=AttachmentDefinition.from(id);
        if(installed!=null&&StudioFactoryParts.registeredPart(id)&&!installed.getAcceptedSlots().contains(entry.slot.type()))
          throw new IOException(id+" 不适合 "+entry.slot.label);
        continue;
      }
      var local=authored.stream().filter(d->d.id.equals(id.getPath())).findFirst().orElse(null);
      if(local!=null&&!local.fits(entry.slot))throw new IOException("配件 "+local.name+" 不适合 "+entry.slot.label);
      if(local==null)throw new IOException("找不到同包配件："+id);
    }
  }
  public static List<String> absentOptions(List<Entry> entries,String pack){
    var absent=new TreeSet<String>();
    for(var entry:entries)for(var raw:entry.spec.rules){
      if(raw.startsWith("!"))continue;
      var id=key(raw);if(id==null||StudioFactoryParts.externalSource(id,pack).isBlank())continue;
      if(raw.startsWith("#")?BuiltInRegistries.ITEM.getTag(ItemTags.create(id)).isEmpty():!StudioFactoryParts.registeredPart(id))
        absent.add(raw);
    }
    return List.copyOf(absent);
  }
  public static void bake(List<Entry> entries,JsonObject geo,JsonObject clips,StudioRail old)throws IOException{
    if(entries.isEmpty())return;
    var list=geo.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");var bones=new HashMap<String,JsonObject>();for(var v:list){var j=v.getAsJsonObject();bones.put(text(j,"name",""),j);}
    var occupied=new HashSet<String>(List.of("thirdperson_hand","idle_view","iron_view","lefthand_pos","righthand_pos","flare"));if(old!=null){occupied.add("scope_pos");occupied.addAll(old.scopes.values());}
    var replacements=new LinkedHashMap<String,JsonObject>();
    for(var en:entries){var s=en.slot;var m=en.spec;m.check();String parent=en.parent;if(!bones.containsKey(parent))throw new IOException("安装位父结构不存在："+parent);
      var targets=new TreeSet<String>();targets.add(s.fallback);for(var id:s.items())if(m.allows(id)){var d=AttachmentDefinition.from(id);String target=s.socket(d);if(target!=null&&!target.isBlank())targets.add(target);}
      var dir=new Vector3d(m.b).sub(new Vector3d(m.a));var p=new Vector3d(vec(bones.get(parent),"pivot")).add(new Vector3d(m.a)).fma(s.sliding?m.home:0,dir);
      var rot=new double[]{Math.toDegrees(Math.atan2(dir.y,Math.hypot(dir.x,dir.z))),Math.toDegrees(Math.atan2(dir.x,dir.z)),0};
      for(String target:targets){if(!occupied.add(target)||target.equals("muzzle_pos")&&s!=Slot.MUZZLE||structural(bones,target)||bones.containsKey(target)&&bones.get(target).has("locators"))throw new IOException("安装骨已被结构或另一槽位使用："+target);
        for(String n=parent;!n.isEmpty();n=text(bones.get(n),"parent",""))if(target.equals(n))throw new IOException("安装位不能包含父结构");
        for(var clip:clips.entrySet()){var t=clip.getValue().getAsJsonObject().getAsJsonObject("bones");if(t!=null&&t.has(target))throw new IOException("已有动作驱动安装骨："+target);}
        replacements.put(target,obj("name",target,"parent",parent,"pivot",new double[]{p.x,p.y,p.z},"rotation",rot));}}
    for(var r:replacements.entrySet()){var v=bones.get(r.getKey());if(v==null)list.add(r.getValue());else for(var e:r.getValue().entrySet())v.add(e.getKey(),e.getValue());}
  }
  static JsonObject section(JsonObject gun,String key){if(!gun.has(key))gun.add(key,new JsonObject());return gun.getAsJsonObject(key);}
  static void publish(List<Entry> entries,JsonObject gun){for(var en:entries){String key=en.slot.type().getAttachmentName();var m=en.spec;section(gun,"AvailableAttachments").add(key,JSON.toJsonTree(m.rules));if(en.slot.sliding)section(gun,"RailInfo").add(key,JSON.toJsonTree(List.of(m.offset(en.slot,0),m.offset(en.slot,1))));
    if(!m.conflicts.isEmpty())section(gun,"AttachmentConflicts").add(key,JSON.toJsonTree(m.conflicts.stream().map(s->s.type().getAttachmentName()).sorted().toList()));}}
}
