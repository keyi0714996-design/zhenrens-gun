package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import org.joml.Vector3d;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Sparse affine edits in the unrotated construction axes. Each primitive occurs exactly once. */
public final class StudioSizing {
  private StudioSizing(){}
  static final double[] ID={1,1,1,0,0,0};
  static double[] xyz(JsonElement e){var a=e.getAsJsonArray();return new double[]{a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble()};}
  static double[] point(double[] p,double[] t){return new double[]{p[0]*t[0]+t[3],p[1]*t[1]+t[4],p[2]*t[2]+t[5]};}
  static JsonArray json(double[] v){return JSON.toJsonTree(v).getAsJsonArray();}
  static double pad(JsonObject c,JsonObject b){return c.has("inflate")?c.get("inflate").getAsDouble():b.has("inflate")?b.get("inflate").getAsDouble():0;}
  static Map<String,JsonObject> bones(StudioModel.Asset asset){
    var out=new LinkedHashMap<String,JsonObject>();for(var e:asset.geo().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones")){
      var b=e.getAsJsonObject();out.put(text(b,"name",""),b);
    }return out;
  }
  static JsonObject item(Map<String,JsonObject> bones,String k){
    if(k.startsWith("b:"))return bones.get(k.substring(2));
    int cut=k.lastIndexOf("/cube/");if(!k.startsWith("c:")||cut<2)return null;
    var b=bones.get(k.substring(2,cut));if(b==null)return null;
    try{var a=arr(b,"cubes");int i=Integer.parseInt(k.substring(cut+6));return i>=0&&i<a.size()&&k.substring(cut+6).equals(""+i)?a.get(i).getAsJsonObject():null;}catch(NumberFormatException ex){return null;}
  }
  static void validate(Map<String,JsonObject> bones,Map<String,double[]> map)throws IOException{
    if(map==null||map.size()>32000)throw new IOException("模型尺寸记录过多或损坏");
    for(var e:map.entrySet()){var t=e.getValue();if(item(bones,e.getKey())==null||t==null||t.length!=6)throw new IOException("找不到已调整尺寸的零件");
      for(int i=0;i<6;i++)if(!Double.isFinite(t[i])||(i<3?(t[i]<1./4096||t[i]>4096):Math.abs(t[i])>131072))throw new IOException("累计尺寸超出模型范围");}
  }
  // The native Bedrock renderer indexes the six faces in Direction order, with reversed V on the bottom.
  static double[] boxRect(JsonObject c,JsonObject b,double[] size,int side){
    var uv=c.getAsJsonArray("uv");double x=Math.floor(size[0]),y=Math.floor(size[1]),z=Math.floor(size[2]);
    boolean m=c.has("mirror")?c.get("mirror").getAsBoolean():b.has("mirror")&&b.get("mirror").getAsBoolean();
    double[] f=switch(side){case 0->new double[]{z,z,x,y};case 1->new double[]{2*z+x,z,x,y};case 2->new double[]{m?z+x:0,z,z,y};case 3->new double[]{m?0:z+x,z,z,y};case 4->new double[]{z,0,x,z};default->new double[]{z+x,z,x,-z};};
    if(m){f[0]+=f[2];f[2]=-f[2];}f[0]+=uv.get(0).getAsDouble();f[1]+=uv.get(1).getAsDouble();
    // Per-face zero spans are culled; a box face instead samples the same texel across that axis.
    if(f[2]==0)f[2]=1e-6;if(f[3]==0)f[3]=1e-6;return f;
  }
  static JsonObject boxFaces(JsonObject c,JsonObject b,double[] size){
    var faces=new JsonObject();for(int i=0;i<FACES.size();i++){var f=boxRect(c,b,size,i);faces.add(FACES.get(i),obj("uv",new double[]{f[0],f[1]},"uv_size",new double[]{f[2],f[3]}));}return faces;
  }
  static double[][] legacyBoxUV(JsonObject c,JsonObject b,double[] size,int side,int w,int h){
    // 117 and below used the opposite east/west tiles and always took the top edge first.
    var f=boxRect(c,b,size,side==2?3:side==3?2:side);if(f[2]<0){f[0]+=f[2];f[2]=-f[2];}
    if(f[3]<0){f[1]+=f[3];f[3]=-f[3];}if(f[2]==1e-6)f[2]=0;if(f[3]==1e-6)f[3]=0;
    double u=f[0]/w,v=f[1]/h,x=(f[0]+f[2])/w,y=(f[1]+f[3])/h;return new double[][]{{u,v},{x,v},{x,y},{u,y}};
  }
  static void bake(Map<String,JsonObject> bones,Map<String,double[]> changes)throws IOException{
    validate(bones,changes);
    for(var e:changes.entrySet()){
      String k=e.getKey();var t=e.getValue();var obj=item(bones,k);
      if(k.startsWith("c:")){
        var owner=bones.get(k.substring(2,k.lastIndexOf("/cube/")));var size=vec(obj,"size");var pos=point(vec(obj,"origin"),t);
        if(obj.has("uv")&&obj.get("uv").isJsonArray())obj.add("uv",boxFaces(obj,owner,size));
        double pad=pad(obj,owner);for(int j=0;j<3;j++){pos[j]-=pad*t[j];size[j]=(size[j]+2*pad)*t[j];}
        obj.add("origin",json(pos));obj.add("size",json(size));if(pad!=0||owner.has("inflate"))obj.addProperty("inflate",0);
        if(obj.has("rotation")||obj.has("pivot"))obj.add("pivot",json(point(vec(obj,"pivot"),t)));
      }else{
        obj.add("pivot",json(point(vec(obj,"pivot"),t)));
        var mesh=obj.getAsJsonObject("poly_mesh");if(mesh!=null){var positions=arr(mesh,"positions");for(int i=0;i<positions.size();i++)positions.set(i,json(point(xyz(positions.get(i)),t)));
          if(t[0]!=t[1]||t[0]!=t[2]){var normals=arr(mesh,"normals");for(int i=0;i<normals.size();i++){var n=new Vector3d(xyz(normals.get(i))).div(t[0],t[1],t[2]);if(n.lengthSquared()>0)n.normalize();normals.set(i,json(new double[]{n.x,n.y,n.z}));}}}
        var loc=obj.getAsJsonObject("locators");if(loc!=null)for(var name:new ArrayList<>(loc.keySet())){var l=loc.get(name);
          if(l.isJsonArray())loc.add(name,json(point(xyz(l),t)));else if(l.isJsonObject()&&l.getAsJsonObject().has("offset")){var o=l.getAsJsonObject();o.add("offset",json(point(vec(o,"offset"),t)));}}
      }
    }
  }
  static StudioModel.Asset cloneAsset(StudioLayout l){return new StudioModel.Asset(l.source.geo().deepCopy(),l.source.png(),l.cubeNames,l.source.embedded());}
  public static StudioLayout layout(StudioLayout source,Map<String,double[]> changes)throws IOException{
    if(changes.isEmpty())return source;
    var a=cloneAsset(source);bake(bones(a),changes);return new StudioLayout(a,source.tex);
  }
  static Set<String> leaves(StudioLayout l,Set<String> roots){
    var r=new TreeSet<String>(roots);
    for(var en:l.bones.entrySet()){
      String n=en.getKey(),p=n;
      while(!p.isEmpty()&&!roots.contains("b:"+p))p=text(l.bones.get(p),"parent","");
      if(p.isEmpty())continue;r.add("b:"+n);
      for(int i=0;i<arr(en.getValue(),"cubes").size();i++)r.add("c:"+n+"/cube/"+i);
    }return r;
  }
  public static final class Selection{
    final StudioAreas.Editor ed;final Set<String> parts;final Map<String,double[]> shifts=new HashMap<>();
    public final BitSet selected=new BitSet();public final Set<String> hingeGroups=new HashSet<>();
    public final Vector3d dimensions,center;public final int count;
    public Selection(StudioAreas.Editor e,Set<String> selection)throws IOException{
      ed=e;Set<String> roots;if(selection.isEmpty()){roots=new HashSet<>();for(var en:e.layout.bones.entrySet())if(text(en.getValue(),"parent","").isEmpty())roots.add("b:"+en.getKey());}
      else roots=StudioPlacement.roots(e,selection);parts=leaves(e.layout,roots);count=parts.size();
      var current=e.sized();var asset=cloneAsset(current);var work=new StudioLayout(asset,current.tex);StudioPlacement.bake(work,e.book.placements);
      var lo=new Vector3d(Double.POSITIVE_INFINITY);var hi=new Vector3d(Double.NEGATIVE_INFINITY);
      for(String k:parts){var after=item(work.bones,k);String field=k.startsWith("b:")?"pivot":"origin";var d=vec(after,field);var before=vec(item(current.bones,k),field);
        for(int a=0;a<3;a++)d[a]-=before[a];shifts.put(k,d);
        if(k.startsWith("c:")){var o=vec(after,"origin");var z=vec(after,"size");var b=work.bones.get(k.substring(2,k.lastIndexOf("/cube/")));double pad=pad(after,b);
          lo.min(new Vector3d(o).sub(pad,pad,pad));hi.max(new Vector3d(o).add(new Vector3d(z)).add(pad,pad,pad));}
        else if(after.has("poly_mesh"))for(var v:arr(after.getAsJsonObject("poly_mesh"),"positions")){var p=new Vector3d(xyz(v));lo.min(p);hi.max(p);}
      }
      if(!lo.isFinite())throw new IOException("所选部件没有可调整尺寸的几何");
      dimensions=new Vector3d(hi).sub(lo);center=lo.add(hi).mul(.5);
      for(int i=0;i<e.layout.faceCount();i++)if(parts.contains("b:"+e.layout.part(i))||parts.contains(StudioHierarchy.token(e.layout,i,false)))selected.set(i);
      for(var l:e.book.layers)if(l.hinge!=null&&parts.containsAll(leaves(e.layout,StudioPlacement.roots(e,Set.of("g:"+l.anchor)))))hingeGroups.add(l.anchor);
    }
    public Map<String,double[]> resize(double[] k)throws IOException{
      for(double v:k)if(!Double.isFinite(v)||v<1./64||v>64)throw new IOException("本次比例范围为 1/64 至 64 倍");
      if(k[0]==1&&k[1]==1&&k[2]==1)return ed.book.sizes;
      var out=new TreeMap<>(ed.book.sizes);
      for(String part:parts){var old=out.getOrDefault(part,ID);var t=new double[6];var d=shifts.get(part);
        for(int j=0;j<3;j++){t[j]=old[j]*k[j];t[j+3]=k[j]*old[j+3]+(1-k[j])*(center.get(j)-d[j]);}
        if(Arrays.equals(t,ID))out.remove(part);else out.put(part,t);
      }validate(ed.layout.bones,out);return out;
    }
    public Map<String,StudioHinge> axes(double[] k)throws IOException{
      var result=new HashMap<String,StudioHinge>();for(var l:ed.book.layers)if(hingeGroups.contains(l.anchor)){
        var h=l.hinge;var a=h.start().clone();var b=h.end().clone();for(int i=0;i<3;i++){a[i]*=k[i];b[i]*=k[i];}
        var changed=new StudioHinge(a,b);changed.validate();result.put(l.anchor,changed);
      }return result;
    }
  }
}
