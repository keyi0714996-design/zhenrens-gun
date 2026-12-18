package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** A private intermediate hand bone isolates a per-clip palm offset from the author's keys and from props. */
public final class StudioPalm {
  private StudioPalm(){}
  public static final List<String> HANDS=List.of("righthand_pos","lefthand_pos");
  static String basis(String hand){return "ws_palm_basis_"+hand;}
  static String offset(String hand){return "ws_palm_offset_"+hand;}
  public static String skinMarker(String hand){return "ws_skin_palm_"+hand;}
  // SBW hides the locator carrying the player's skin by its original name at draw time.
  static void keepLocatorGeometry(String name,JsonObject original,JsonObject locator){
    if(!HANDS.contains(name))return;
    for(String key:List.of("cubes","poly_mesh","texture_meshes"))
      if(original.has(key))locator.add(key,original.remove(key));
  }
  public record Fit(String part,String face,double[] point,int frame,double[] shift,double[] reference,double[] wrist){
    /** Reference-pose marks are not mesh faces and must not be offered as picked surfaces. */
    public static final String POSE="@original_idle";
    public boolean onMesh(){return !POSE.equals(face);}
    public Fit(String part,String face,double[] point,int frame,double[] shift){this(part,face,point,frame,shift,null,null);}
    public void check()throws IOException{if(part==null||part.isBlank()||face==null||face.isBlank()||frame<0||frame>StudioMotion.MAX_FRAME||!vector(point)||!vector(shift)
        ||reference!=null&&(!vector(reference)||Arrays.stream(reference).anyMatch(v->Math.abs(v)>4))||wrist!=null&&(reference==null||!vector(wrist)||Arrays.stream(wrist).anyMatch(v->Math.abs(v)>180)))throw new IOException("掌心校正无效，请重新选择表面");}
    private static boolean vector(double[] a){return a!=null&&a.length==3&&Arrays.stream(a).allMatch(x->Double.isFinite(x)&&Math.abs(x)<=1024);}
    public Fit turn(double[] angles){return new Fit(part,face,point,frame,shift,reference,angles.clone());}
    public org.joml.Quaternionf rotation(){return wrist==null?new org.joml.Quaternionf():new org.joml.Quaternionf().rotationZYX(rad(wrist[2]),rad(wrist[1]),rad(wrist[0]));}
    private static float rad(double v){return (float)Math.toRadians(v);}
    public org.joml.Vector3f offset(){return new org.joml.Vector3f((float)-shift[0]/16,(float)shift[1]/16,(float)shift[2]/16);}
  }
  public static void check(Map<String,Fit> fits,List<String> names,int end)throws IOException{
    if(fits==null||fits.size()>2||!HANDS.containsAll(fits.keySet()))throw new IOException("掌心侧别无效");
    for(var e:fits.entrySet()){var f=e.getValue();if(f==null)throw new IOException("缺少握点");f.check();if(!names.contains(f.part)||f.frame>end)throw new IOException("握点结构或参考帧已改变");}
  }
  public static void bake(JsonObject geo,JsonObject clips,StudioMotion.Book book)throws IOException{
    if(book==null)return;var a=arr(arr(geo,"minecraft:geometry").get(0).getAsJsonObject(),"bones");
    for(String hand:HANDS){if(book.clips.stream().noneMatch(c->c.palms.containsKey(hand)))continue;
      String base=basis(hand),step=offset(hand);JsonObject old=null;for(var j:a){var b=j.getAsJsonObject();String name=text(b,"name","");if(name.equals(base)||name.equals(step))throw new IOException("掌心辅助骨重名："+name);if(name.equals(hand))old=b;}
      if(old==null)throw new IOException("缺少手部定位："+hand);
      for(var j:a){var b=j.getAsJsonObject();if(text(b,"parent","").equals(hand))b.addProperty("parent",base);}old.addProperty("name",base);double[] pivot=vec(old,"pivot");
      a.add(obj("name",step,"parent",base,"pivot",pivot));
      var locator=obj("name",hand,"parent",step,"pivot",pivot);keepLocatorGeometry(hand,old,locator);a.add(locator);
      for(var entry:clips.entrySet()){var b=entry.getValue().getAsJsonObject().getAsJsonObject("bones");if(b==null)continue;if(b.has(base)||b.has(step))throw new IOException("动作占用了掌心辅助轨："+entry.getKey());if(b.has(hand))b.add(base,b.remove(hand));}
      String marker=skinMarker(hand);boolean dynamic=book.clips.stream().anyMatch(c->c.palms.containsKey(hand)&&c.palms.get(hand).reference!=null);
      if(dynamic){if(a.asList().stream().anyMatch(v->marker.equals(text(v.getAsJsonObject(),"name","")))||clips.entrySet().stream().anyMatch(e->{var tracks=e.getValue().getAsJsonObject().getAsJsonObject("bones");return tracks!=null&&tracks.has(marker);}))throw new IOException("皮肤掌心辅助骨重名："+marker);a.add(obj("name",marker,"parent",hand,"pivot",pivot));}
      for(var c:book.clips){var f=c.palms.get(hand);if(f==null)continue;f.check();var tracks=clips.getAsJsonObject(c.name()).getAsJsonObject("bones");tracks.add(step,obj("position",f.shift));
        if(f.reference!=null){var r=f.reference;var cue=obj("position",new double[]{-16*r[0],16*r[1],16*r[2]},"scale",new int[]{2,1,1});
          if(f.wrist!=null)cue.add("rotation",JSON.toJsonTree(new double[]{-f.wrist[0],-f.wrist[1],f.wrist[2]}));tracks.add(marker,cue);}}
    }
  }
}
