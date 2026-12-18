package dev.junran.gunworkshop.studio;

import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.attachment.AttachmentSlots;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.attachment.AttachmentProvider;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/** Resolves exact, compatible items at publish time, without inventing inventory contents. */
public final class StudioFactoryParts {
  private StudioFactoryParts(){}
  public static final String MARKERS="META-INF/junran-gun-workshop/factory-attachments/";
  public static final String REQUIREMENTS="META-INF/junran-gun-workshop/factory-dependencies/";
  private static final Set<String> CORE=Set.of("superbwarfare","junran_gun_workshop");
  public static String externalSource(ResourceLocation item,String pack){
    String namespace=item.getNamespace();
    return namespace.equals("ws_"+pack)||CORE.contains(namespace)?"":namespace;
  }
  public static boolean registeredPart(ResourceLocation id){
    return BuiltInRegistries.ITEM.containsKey(id)
        &&BuiltInRegistries.ITEM.get(id) instanceof AttachmentProvider p
        &&id.toString().equals(p.getAttachmentId());
  }
  private record Pick(AttachmentType slot, StudioMount.Entry entry, ResourceLocation item, AttachmentDefinition nativeDefinition, StudioAttachments.Draft draft){
    boolean shared(){return draft!=null?draft.allowSharedMount:nativeDefinition.getAllowSharedMount();}
    boolean hostExcludes(Pick other){return entry!=null&&other.entry!=null&&entry.spec().conflicts.contains(other.entry.slot());}
    Set<AttachmentType> excludes(){
      var set=new HashSet<>(AttachmentSlots.declaredConflicts(slot(),nativeDefinition));
      if(draft!=null)for(var conflict:draft.conflicts)set.add(conflict.mount==null?AttachmentType.MAGAZINE:conflict.mount.type());
      return set;
    }
  }
  static JsonObject publish(List<StudioMount.Entry> entries,List<StudioAttachments.Draft> authored,NativeStudio.Draft weapon,Set<String> providers)throws IOException{
    var out=new JsonObject();var picks=new ArrayList<Pick>();
    for(var e:entries){
      String value=e.spec().factoryItem;if(value.isBlank())continue;
      var base=pick(e,value,authored,weapon,providers);
      picks.add(base);
      if(e.spec().factoryTop.isBlank())out.addProperty(base.slot().getAttachmentName(),value);
      else{
        var upper=pick(e,e.spec().factoryTop,authored,weapon,providers);
        if(base.slot()!=AttachmentType.SCOPE||!canCarryOptic(base.draft(),base.item())||!canMountAbove(upper.draft(),upper.item()))
          throw new IOException("出厂瞄具叠装不兼容："+base.item()+" / "+upper.item());
        picks.add(upper);
        var chain=new JsonArray();chain.add(value);chain.add(upper.item().toString());
        out.add(base.slot().getAttachmentName(),chain);
      }
    }
    if(!weapon.factoryMagazine.isEmpty()){
      if(weapon.componentOnly||weapon.feed!=null&&weapon.feed!=StudioProjects.Feed.BOX||!weapon.magazineUpgrades.contains(weapon.factoryMagazine))
        throw new IOException("仅支持对白名单中的弹匣供弹升级设置出厂件");
      var part=authored.stream().filter(d->d.id.equals(weapon.factoryMagazine)&&d.type==StudioAttachments.Type.MAGAZINE&&d.level>=1&&d.level<=2).findFirst()
          .orElseThrow(()->new IOException("找不到同包出厂弹匣升级："+weapon.factoryMagazine));
      picks.add(new Pick(AttachmentType.MAGAZINE,null,part.resource(),null,part));
      out.addProperty(AttachmentType.MAGAZINE.getAttachmentName(),part.resource().toString());
    }
    for(int i=0;i<picks.size();i++)for(int j=0;j<i;j++){
      var a=picks.get(i);var b=picks.get(j);
      if(a.slot()==b.slot()||a.shared()||b.shared())continue;
      if(a.hostExcludes(b)||b.hostExcludes(a)||
          a.excludes().contains(b.slot())||b.excludes().contains(a.slot())||
          AttachmentSlots.mountOf(a.slot(),a.nativeDefinition).equals(AttachmentSlots.mountOf(b.slot(),b.nativeDefinition)))
        throw new IOException("出厂配件不能共装："+a.item+" / "+b.item);
    }
    return out;
  }
  private static Pick pick(StudioMount.Entry e,String value,List<StudioAttachments.Draft> authored,NativeStudio.Draft weapon,Set<String> providers)throws IOException{
    if(weapon.componentOnly)throw new IOException("仅供下挂的数据模板不能预装独立配件");
    var id=new ResourceLocation(value);
    var local=authored.stream().filter(d->d.resource().equals(id)).findFirst().orElse(null);
    if(local==null&&id.getNamespace().equals("ws_"+weapon.pack))throw new IOException("找不到同包出厂配件："+id);
    var installed=local==null?AttachmentDefinition.from(id):null;
    if(!e.spec().allows(id)||!allowed(e.slot(),local,installed,id))
      throw new IOException(e.slot().label+" 的出厂配件未列入白名单或不适用："+value);
    String source=externalSource(id,weapon.pack);
    if(!source.isBlank()){
      // Native registrations expose IDs, not the owner of an arbitrary dynamic namespace.
      if(!source.matches("[a-z][a-z0-9_]{1,63}")||ModList.get()==null||!ModList.get().isLoaded(source))
        throw new IOException("无法确认出厂配件 "+id+" 的来源模组；可保留在可选白名单，或预装有独立模组编号的配件");
      providers.add(source);
    }
    return new Pick(e.slot().type(),e,id,installed,local);
  }
  public static boolean canCarryOptic(StudioAttachments.Draft draft,ResourceLocation id){
    if(draft!=null)return draft.scopeRaiser;
    var def=AttachmentDefinition.from(id);
    return def!=null&&def.getAcceptsScope();
  }
  public static boolean canMountAbove(StudioAttachments.Draft draft,ResourceLocation id){
    if(draft!=null)return draft.scopeOnRaiser;
    var def=AttachmentDefinition.from(id);
    return def!=null&&def.getCanMountOnRaiser();
  }
  public static boolean requiresCombinations(JsonObject out){
    var scope=out.get(AttachmentType.SCOPE.getAttachmentName());
    return scope!=null&&scope.isJsonArray()||out.has(AttachmentType.MAGAZINE.getAttachmentName());
  }
  private static boolean allowed(StudioMount.Slot slot,StudioAttachments.Draft local,AttachmentDefinition installed,ResourceLocation id){
    return local!=null?local.fits(slot):installed!=null&&registeredPart(id)&&installed.getAcceptedSlots().contains(slot.type());
  }
}
