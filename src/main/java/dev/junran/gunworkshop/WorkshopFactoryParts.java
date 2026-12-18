package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.data.gun.subdata.Attachment;
import com.atsuishio.superbwarfare.init.ModDataComponents;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.google.gson.JsonParser;
import dev.junran.gunworkshop.studio.StudioFactoryParts;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Materializes the authored parts solely in the stack's fresh-construction path. */
public final class WorkshopFactoryParts {
  private WorkshopFactoryParts(){}
  private static final Map<ResourceLocation,Optional<CompoundTag>> PRESETS=new ConcurrentHashMap<>();

  public static void initialize(ItemStack stack){
    if(!(stack.getItem() instanceof GunItem)||stack.isEmpty())return;
    var id=stack.getItem().builtInRegistryHolder().unwrapKey().map(k->k.location()).orElse(null);
    if(id==null||!id.getNamespace().startsWith("ws_")||!id.getPath().matches("[a-z][a-z0-9_]{0,29}"))return;
    if(!ModDataComponents.ITEM_TAG.isBound()||ModList.get()==null)return;
    var component=ModDataComponents.ITEM_TAG.get();
    if(stack.has(component))return;
    var preset=PRESETS.computeIfAbsent(id,WorkshopFactoryParts::read).orElse(null);
    if(preset==null)return;
    var root=preset.copy();var parts=root.getCompound("Attachments");
    for(var slot:List.copyOf(parts.getAllKeys())){
      var part=parts.getCompound(slot);
      if(!registered(part)){parts.remove(slot);continue;}
      if(part.contains(Attachment.NESTED_KEY)&&!registered(part.getCompound(Attachment.NESTED_KEY)))part.remove(Attachment.NESTED_KEY);
    }
    if(!parts.isEmpty())stack.set(component,new ModDataComponents.ItemTag(root,root.copy()));
  }
  private static Optional<CompoundTag> read(ResourceLocation id){
    var mod=ModList.get().getModFileById(id.getNamespace());
    if(mod==null)return Optional.empty();
    var path=mod.getFile().findResource(StudioFactoryParts.MARKERS+id.getPath()+".json");
    try{
      if(!Files.isRegularFile(path)||Files.size(path)>4096)return Optional.empty();
      var data=JsonParser.parseString(Files.readString(path)).getAsJsonObject();
      var mounts=new CompoundTag();
      for(var e:data.entrySet()){
        var type=Arrays.stream(AttachmentType.values()).filter(s->s.getAttachmentName().equals(e.getKey())).findFirst().orElseThrow();
        var value=e.getValue();
        if(value.isJsonArray()){
          var layers=value.getAsJsonArray();
          if(type!=AttachmentType.SCOPE||layers.size()!=2)throw new IllegalArgumentException("invalid initial scope stack");
          var base=item(layers.get(0));base.put(Attachment.NESTED_KEY,item(layers.get(1)));
          mounts.put(e.getKey(),base);
        }else mounts.put(e.getKey(),item(value));
      }
      if(!mounts.isEmpty()){var root=new CompoundTag();root.put("Attachments",mounts);return Optional.of(root);}
    }catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Invalid workshop factory attachments {}",id,e);}
    return Optional.empty();
  }
  private static CompoundTag item(com.google.gson.JsonElement value){
    if(!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString())throw new IllegalArgumentException("invalid initial attachment item");
    var part=ResourceLocation.parse(value.getAsString());
    var tag=new CompoundTag();tag.putString("Id",part.toString());return tag;
  }
  private static boolean registered(CompoundTag tag){
    var item=ResourceLocation.tryParse(tag.getString("Id"));
    return item!=null&&StudioFactoryParts.registeredPart(item);
  }
}
