package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import org.joml.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Static model-space translations. Keys refer to the artist's original geometry, never to cut indices. */
public final class StudioPlacement {
  private StudioPlacement(){}
  private static String parent(StudioLayout l,String bone){return text(l.bones.get(bone),"parent","");}
  private static String bone(String ref){return ref.startsWith("b:")?ref.substring(2):ref.substring(2,ref.lastIndexOf("/cube/"));}
  public static Map<String,double[]> copy(Map<String,double[]> edits){
    var out=new TreeMap<String,double[]>();edits.forEach((k,v)->out.put(k,v.clone()));return out;
  }
  private static boolean exists(StudioLayout l,String ref){
    if(ref.startsWith("b:"))return l.bones.containsKey(ref.substring(2));
    if(!ref.startsWith("c:")||ref.lastIndexOf("/cube/")<2)return false;
    var b=l.bones.get(bone(ref));if(b==null)return false;
    try{int i=Integer.parseInt(ref.substring(ref.lastIndexOf('/')+1));return i>=0&&i<arr(b,"cubes").size()&&ref.equals("c:"+bone(ref)+"/cube/"+i);}catch(NumberFormatException e){return false;}
  }
  static void validate(StudioLayout l,Map<String,double[]> edits)throws IOException{
    if(edits==null||edits.size()>32000)throw new IOException("摆位记录数量无效");
    for(var e:edits.entrySet()){var v=e.getValue();if(!exists(l,e.getKey())||v==null||v.length!=3||Arrays.stream(v).anyMatch(a->!Double.isFinite(a)||java.lang.Math.abs(a)>8192))throw new IOException("找不到原零件或位移超出范围："+e.getKey());}
  }
  private static void expand(StudioAreas.Book b,String ref,Set<String> roots,Set<String> visited)throws IOException{
    if(!ref.startsWith("g:")){roots.add(ref);return;}
    if(!visited.add(ref))return;
    var layer=StudioHierarchy.find(b,ref.substring(2));if(layer==null)throw new IOException("原结构已不存在");
    for(String s:layer.members)expand(b,layer.mode==StudioAreas.Mode.STRUCTURE?s:(layer.mode==StudioAreas.Mode.CUBES?"c:":"b:")+s,roots,visited);
  }
  public static Set<String> roots(StudioAreas.Editor ed,Set<String> selection)throws IOException{
    var all=new TreeSet<String>();var visited=new HashSet<String>();
    for(String s:selection)expand(ed.book,s,all,visited);
    var roots=new TreeSet<>(all);
    for(String s:all){
      if(!exists(ed.layout,s))throw new IOException("原零件已不存在："+s);
      for(String p=s.startsWith("b:")?parent(ed.layout,bone(s)):bone(s);!p.isEmpty();p=parent(ed.layout,p))
        if(all.contains("b:"+p)){roots.remove(s);break;}
    }
    if(roots.isEmpty())throw new IOException("先选中要移动的零件");return roots;
  }
  public static Map<String,double[]> translated(StudioLayout l,Map<String,double[]> before,Set<String> roots,double[] shift)throws IOException{
    var out=new TreeMap<>(before);
    for(String k:roots){var v=before.getOrDefault(k,new double[3]).clone();boolean zero=true;for(int i=0;i<3;i++){v[i]+=shift[i];if(java.lang.Math.abs(v[i])<1e-9)v[i]=0;zero&=v[i]==0;}if(zero)out.remove(k);else out.put(k,v);}
    validate(l,out);return out;
  }
  public static Map<String,double[]> cleared(StudioLayout l,Map<String,double[]> before,Set<String> roots){
    var out=new TreeMap<>(before);
    out.keySet().removeIf(key->{
      if(roots.contains(key))return true;
      for(String n=bone(key);!n.isEmpty();n=parent(l,n))if(roots.contains("b:"+n))return true;
      return false;
    });
    return out;
  }
  private static Vector3d value(Map<String,double[]> edits,String key){var v=edits.get(key);return v==null?new Vector3d():new Vector3d(v[0],v[1],v[2]);}
  private static Vector3d inherited(StudioLayout l,Map<String,double[]> edits,String n,Map<String,Vector3d> cache,boolean local){
    if(n.isEmpty())return new Vector3d();var found=cache.get(n);if(found!=null)return found;
    String p=parent(l,n);var shift=value(edits,"b:"+n);
    if(local&&!p.isEmpty())new Matrix4d(l.frames.get(p)).invertAffine().transformDirection(shift);
    shift.add(inherited(l,edits,p,cache,local));cache.put(n,shift);return shift;
  }
  /** Reuse source face IDs and UVs so tree picks and paint/display selections do not change. */
  public static StudioLayout preview(StudioLayout l,Map<String,double[]> edits,StudioLayout camera){
    if(edits.isEmpty()&&camera==null)return l;
    var out=new StudioLayout(l);var inherited=new HashMap<String,Vector3d>();
    for(var f:l.faces){
      String cube=StudioAreas.member(StudioAreas.Mode.CUBES,f);var delta=value(edits,"c:"+cube).add(inherited(l,edits,f.part(),inherited,false));
      if(delta.lengthSquared()==0){out.faces.add(f);if(camera==null)for(var p:f.v()){out.lo.min(p);out.hi.max(p);}}
      else {var pts=new Vector3d[f.v().length];for(int i=0;i<pts.length;i++){var p=pts[i]=new Vector3d(f.v()[i]).add(delta);if(camera==null){out.lo.min(p);out.hi.max(p);}}
        out.faces.add(new StudioLayout.Face(f.part(),f.key(),pts,f.uv(),f.color()));}
    }
    if(camera!=null){out.lo.set(camera.lo);out.hi.set(camera.hi);}return out;
  }
  private static JsonArray plus(double[] v,Vector3d offset){return JSON.toJsonTree(new double[]{v[0]+offset.x,v[1]+offset.y,v[2]+offset.z}).getAsJsonArray();}
  private static void move(JsonObject obj,String field,Vector3d delta){obj.add(field,plus(vec(obj,field),delta));}
  /** Bedrock pivots and vertices are absolute in the unrotated bind model, even below another bone. */
  static void bake(StudioLayout l,Map<String,double[]> edits){
    var cache=new HashMap<String,Vector3d>();
    for(var entry:l.bones.entrySet()){
      String n=entry.getKey();var obj=entry.getValue();var subtree=inherited(l,edits,n,cache,true);
      if(subtree.lengthSquared()!=0){
        move(obj,"pivot",subtree);
        if(obj.has("poly_mesh")){var ps=arr(obj.getAsJsonObject("poly_mesh"),"positions");for(int i=0;i<ps.size();i++){var a=ps.get(i).getAsJsonArray();ps.set(i,plus(new double[]{a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble()},subtree));}}
      }
      var cubes=arr(obj,"cubes");for(int i=0;i<cubes.size();i++){
        var d=value(edits,"c:"+n+"/cube/"+i);
        if(d.lengthSquared()!=0)new Matrix4d(l.frames.get(n)).invertAffine().transformDirection(d);
        d.add(subtree);if(d.lengthSquared()==0)continue;
        var c=cubes.get(i).getAsJsonObject();move(c,"origin",d);if(c.has("pivot")||c.has("rotation"))move(c,"pivot",d);
      }
    }
  }
}
