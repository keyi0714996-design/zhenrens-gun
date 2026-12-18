package dev.junran.projectiles.client;

import dev.junran.gunworkshop.studio.NativePosePatch;
import dev.junran.gunworkshop.studio.NativePosePatch.*;
import dev.junran.gunworkshop.studio.NativeStudio.HandStyle;
import dev.junran.gunworkshop.studio.ThirdMotion.Book;
import java.io.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Resource-packs follow Minecraft priority. For two exports of one author project only its top revision counts. */
public final class NativePoseLayers {
  public static final String DIR=NativePosePatch.DIR;
  private static Map<ResourceLocation,List<Patch>> layers=Map.of();
  private record Active(Book book,Float scale,HandStyle hand){}
  private static Map<ResourceLocation,Active> active=Map.of();
  private static Active compose(ResourceLocation id,Set<UUID> omit){var base=ThirdPerformance.original(id);Float scale=null;HandStyle hand=null;var chosen=new LinkedHashMap<UUID,Patch>();for(var p:layers.getOrDefault(id,List.of()))if(!omit.contains(p.series())){chosen.remove(p.series());chosen.put(p.series(),p);}
    for(var p:chosen.values())try{var next=NativePosePatch.apply(id,new Pose(base,1,HandStyle.AUTO),p);base=next.motion();if(p.scale()!=null)scale=p.scale();if(p.hand()!=null)hand=p.hand();}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("跳过与原动作不相容的角色扩展 {} / {}",id,p.series(),ex);}return new Active(base,scale,hand);}
  static void reload(ResourceManager rm){var map=new HashMap<ResourceLocation,List<Patch>>();rm.listResourceStacks(DIR,k->k.getPath().endsWith(".json")).forEach((loc,stack)->{
    var path=loc.getPath();var id=ResourceLocation.fromNamespaceAndPath(loc.getNamespace(),path.substring(DIR.length()+1,path.length()-5));var values=new ArrayList<Patch>();for(var r:stack)try(var in=r.open()){byte[] bytes=in.readNBytes(2097153);if(bytes.length>2097152)throw new IOException("扩展过大");var p=NativePosePatch.JSON.fromJson(new String(bytes,java.nio.charset.StandardCharsets.UTF_8),Patch.class);NativePosePatch.validate(p,id);values.add(p);}catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("忽略无效角色扩展 {} / {}",loc,r.sourcePackId(),ex);}map.put(id,List.copyOf(values));});layers=Map.copyOf(map);var baked=new HashMap<ResourceLocation,Active>();for(var id:map.keySet())baked.put(id,compose(id,Set.of()));active=Map.copyOf(baked);}
  public static Pose authorBase(ResourceLocation id,UUID local,float baseScale){var a=compose(id,Set.of(local));return new Pose(a.book,a.scale==null?baseScale:a.scale,a.hand==null?HandStyle.AUTO:a.hand);}
  static Book motion(ResourceLocation id,Book base){var v=active.get(id);return v==null?base:v.book;}
  static float scale(ResourceLocation id,float base){var v=active.get(id);return v==null||v.scale==null?base:v.scale;}
  static boolean single(ResourceLocation id,boolean inherited){var v=active.get(id);return v==null||v.hand==null||v.hand==HandStyle.AUTO?inherited:v.hand==HandStyle.SINGLE;}
}
