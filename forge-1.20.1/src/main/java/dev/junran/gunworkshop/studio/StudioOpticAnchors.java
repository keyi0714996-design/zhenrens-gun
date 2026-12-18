package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.util.*;
import org.joml.Vector3d;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Explicit offsets in the unscaled model. Native names are emitted only into the published copy. */
public final class StudioOpticAnchors {
  public static final String STACK="scope_pos",BASE="scope_view";
  private StudioOpticAnchors(){}
  public static String eye(int group){return group==0?BASE:BASE+"_"+group;}
  public static String coordinates(Vector3d p){return StudioLayout.format(p);}
  public static Vector3d vector(String value)throws IOException{return new Vector3d(NativeStudio.position(value));}
  static void validate(StudioAttachments.Draft d)throws IOException{
    var points=d.opticAnchors;
    if(points==null||points.size()>101)throw new IOException("瞄具定位数据损坏");
    for(var e:points.entrySet()){
      String k=e.getKey(),v=e.getValue();
      if(k==null||!k.matches("scope_pos|scope_view(?:_[1-9][0-9]?)?")||v==null)
        throw new IOException("无效的瞄具定位项");
      try{vector(v);}catch(IllegalArgumentException ex){throw new IOException("无效的瞄具定位坐标："+k,ex);}
    }
  }

  public static List<String> keys(StudioAttachments.Draft d){
    var active=new LinkedHashSet<String>();
    for(var mode:d.optics)if(mode.group>=0&&mode.group<=99)active.add(eye(mode.group));
    if(active.isEmpty())active.add(BASE);
    if(d.scopeRaiser)active.add(STACK);
    return List.copyOf(active);
  }

  public static Vector3d inherited(StudioLayout layout,String key){
    try{return layout.bonePosition(key);}
    catch(IOException absent){return layout.center();}
  }

  static void prepare(StudioAttachments.Draft d,StudioModel.Asset asset,boolean ownSkin)throws IOException{
    if(d.type!=StudioAttachments.Type.SCOPE||d.opticAnchors.isEmpty())return;
    validate(d);
    var active=keys(d);if(active.stream().noneMatch(d.opticAnchors::containsKey))return;
    var bones=StudioSizing.bones(asset);
    var source=new StudioLayout(asset);
    var list=arr(arr(asset.geo(),"minecraft:geometry").get(0).getAsJsonObject(),"bones");
    for(String key:active){
      var spec=d.opticAnchors.get(key);
      if(spec==null)continue;
      var previous=bones.get(key);
      // A different skin may already declare its own eye positions. Retain them.
      if(ownSkin&&previous!=null)continue;
      var p=vector(spec);
      if(previous==null){
        list.add(obj("name",key,"pivot",new double[]{p.x,p.y,p.z}));
      }else{
        if(!arr(previous,"cubes").isEmpty()||previous.has("poly_mesh")||previous.has("locators")
            ||bones.values().stream().anyMatch(b->key.equals(text(b,"parent",""))))
          throw new IOException("「"+key+"」含模型、定位器或子件。保留原定位，或在源模型副本拆出独立定位骨。");
        var parent=text(previous,"parent","");
        if(!parent.isEmpty())source.frame(parent,new HashSet<>()).invert().transformPosition(p);
        previous.add("pivot",JSON.toJsonTree(new double[]{p.x,p.y,p.z}));
      }
    }
  }
}
