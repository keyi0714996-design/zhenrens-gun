package dev.junran.gunworkshop.studio;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Gun-specific authored parts hidden only while their replacement slot is occupied. */
public final class StudioMountVisibility {
  public static final String DIR="workshop_mount_visibility";
  private StudioMountVisibility(){}
  public static List<String> candidates(JsonObject geo){
    return List.copyOf(meshBranches(geometry(geo)));
  }
  private static Set<String> meshBranches(Map<String,JsonObject> bones){
    var candidates=new TreeSet<String>();
    for(var en:bones.entrySet())if(hasMesh(en.getValue())){
      String name=en.getKey();
      while(!name.isEmpty()&&bones.containsKey(name)&&candidates.add(name))name=text(bones.get(name),"parent","");
    }
    return candidates;
  }
  private static boolean hasMesh(JsonObject bone){return !arr(bone,"cubes").isEmpty()||bone.has("poly_mesh");}
  private static Map<String,JsonObject> geometry(JsonObject geo){
    var map=new LinkedHashMap<String,JsonObject>();
    for(var b:arr(arr(geo,"minecraft:geometry").get(0).getAsJsonObject(),"bones")){
      var bone=b.getAsJsonObject();map.put(text(bone,"name",""),bone);
    }
    return map;
  }
  public static List<String> hidden(JsonObject geo,Set<String> selected)throws IOException{
    if(selected.isEmpty())return List.of();
    var bones=geometry(geo);
    var branches=meshBranches(bones);
    for(String k:selected)if(!branches.contains(k))throw new IOException("原装件显隐引用了不存在或没有模型的分件："+k);
    var out=new TreeSet<String>();
    for(var e:bones.entrySet())if(hasMesh(e.getValue())){
      String k=e.getKey();var visited=new HashSet<String>();
      while(!k.isEmpty()&&bones.containsKey(k)&&visited.add(k)){
        if(selected.contains(k)){out.add(e.getKey());break;}
        k=text(bones.get(k),"parent","");
      }
    }
    return List.copyOf(out);
  }
  static JsonObject publish(JsonObject geo,List<StudioMount.Entry> mounts)throws IOException{
    var out=new JsonObject();
    for(var entry:mounts){
      var hidden=hidden(geo,entry.spec().hideMounted);
      if(!hidden.isEmpty())out.add(entry.slot().name(),JSON.toJsonTree(hidden));
    }
    return out;
  }
}
