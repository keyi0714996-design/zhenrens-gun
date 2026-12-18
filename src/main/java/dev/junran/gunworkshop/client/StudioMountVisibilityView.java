package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.google.gson.*;
import dev.junran.gunworkshop.studio.StudioMountVisibility;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.item.ItemStack;

public final class StudioMountVisibilityView {
  private StudioMountVisibilityView(){}
  private record Adapter(AttachmentType slot,Map<ResourceLocation,String> ids,String initial){}
  private record Rules(Map<AttachmentType,List<String>> hidden,Map<ResourceLocation,String> joins,Set<String> variants,
                       Map<String,List<String>> groups,List<Adapter> choices){}
  private static volatile Map<ResourceLocation,Rules> rules=Map.of();
  public static final ResourceManagerReloadListener RELOAD=manager->{
    var built=new HashMap<ResourceLocation,Rules>();
    String dir=StudioMountVisibility.DIR;
    manager.listResources(dir,id->id.getPath().endsWith(".json")).forEach((id,value)->{
      try(var reader=value.openAsReader()){
        var parsed=JsonParser.parseReader(reader).getAsJsonObject();
        var set=new EnumMap<AttachmentType,List<String>>(AttachmentType.class);
        var joins=new HashMap<ResourceLocation,String>();
        var groups=new HashMap<String,List<String>>();
        var choices=new ArrayList<Adapter>();
        if(parsed.has("adapterGroups")){
          for(var e:parsed.remove("adapterGroups").getAsJsonObject().entrySet())
            groups.put(e.getKey(),e.getValue().getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList());
          for(var e:parsed.remove("adapterChoices").getAsJsonObject().entrySet()){
            var slot=Arrays.stream(AttachmentType.values()).filter(s->s.getAttachmentName().equals(e.getKey())).findFirst().orElseThrow();
            var ids=new HashMap<ResourceLocation,String>();
            var initial=e.getValue().getAsJsonObject().remove("default");
            for(var pair:e.getValue().getAsJsonObject().entrySet())ids.put(ResourceLocation.parse(pair.getKey()),pair.getValue().getAsString());
            choices.add(new Adapter(slot,Map.copyOf(ids),initial==null?null:initial.getAsString()));
          }
        }
        if(parsed.has("stockJoins")){
          var variants=parsed.remove("stockJoins").getAsJsonObject();
          for(var join:variants.entrySet())joins.put(ResourceLocation.parse(join.getKey()),join.getValue().getAsString());
        }
        for(var e:parsed.entrySet()){
          var names=e.getValue().getAsJsonArray();
          if(names.size()>2048)throw new IllegalArgumentException("too many hidden parts");
          set.put(AttachmentType.valueOf(e.getKey()),names.asList().stream().map(JsonElement::getAsString).toList());
        }
        built.put(id.withPath(id.getPath().substring(dir.length()+1,id.getPath().length()-5)),
                new Rules(Map.copyOf(set),Map.copyOf(joins),Set.copyOf(joins.values()),Map.copyOf(groups),List.copyOf(choices)));
      }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Invalid attachment visibility {}",id,e);}
    });
    rules=Map.copyOf(built);
  };
  public static void draw(ItemStack stack,GeoGunModel model,Runnable render){
    if(stack.isEmpty()){render.run();return;}
    var config=rules.get(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
    if(config==null){render.run();return;}
    var data=GunData.from(stack);
    var hidden=new ArrayList<String>();
    config.hidden.forEach((type,names)->{if(data.attachment.has(type))hidden.addAll(names);});
    if(!config.variants.isEmpty()){
      var id=data.attachment.id(AttachmentType.STOCK);
      String selected=id==null?null:config.joins.get(id);
      for(String variant:config.variants)if(!variant.equals(selected))hidden.add(variant);
    }
    if(config.groups.isEmpty()){draw(model,hidden,render);return;}
    var selected=new HashSet<String>();
    for(var choice:config.choices){
      var id=data.attachment.id(choice.slot);
      String node=id==null?choice.initial:choice.ids.get(id);
      if(node==null)continue;
      selected.add(node);
      if(id==null)hidden.addAll(config.hidden.getOrDefault(choice.slot,List.of()));
    }
    var shown=new ArrayList<String>();
    if(!selected.isEmpty())shown.add("attachment_adapter");
    config.groups.forEach((name,nodes)->(selected.contains(name)?shown:hidden).addAll(nodes));
    draw(model,hidden,shown,render);
  }
  public static void draw(GeoGunModel model,Collection<String> names,Runnable render){
    draw(model,names,List.of(),render);
  }
  private static void draw(GeoGunModel model,Collection<String> names,Collection<String> shown,Runnable render){
    if(names.isEmpty()&&shown.isEmpty()){render.run();return;}
    var restore=new ArrayList<Runnable>();var seen=new HashSet<String>();
    try{
      for(var name:shown)if(seen.add(name)){
        var bone=model.getBone(name);
        if(bone!=null&&!bone.visible){bone.visible=true;restore.add(()->bone.visible=false);}
      }
      for(var name:names)if(seen.add(name)){
        var bone=model.getBone(name);
        if(bone!=null&&bone.visible){bone.visible=false;restore.add(()->bone.visible=true);}
      }
      render.run();
    }finally{for(var fn:restore)fn.run();}
  }
}
