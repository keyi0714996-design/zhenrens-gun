package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** An oriented line relative to an authored group's unmodified rest center and its parent's basis. */
public record StudioHinge(double[] start,double[] end) {
  public static String driver(String group){return "ws_axis_drive_"+group.substring("ws_group_".length());}
  static String helper(String group,String kind){return "ws_axis_"+kind+"_"+group.substring("ws_group_".length());}
  public void validate()throws IOException{
    for(var v:new double[][]{start,end})if(v==null||v.length!=3||Arrays.stream(v).anyMatch(x->!Double.isFinite(x)||Math.abs(x)>16384))throw new IOException("转轴两点的坐标无效");
    if(new Vector3d(start).distanceSquared(new Vector3d(end))<.0001)throw new IOException("轴心和轴向点至少相距 0.01 模型像素");
  }
  /** Resolve existing groups before adding any axis bones. Input is the current unsaved structure book. */
  public static final class Frame {
    final Matrix4d world; final Vector3d center;
    public final StudioLayout camera;public final BitSet selected=new BitSet();
    public Frame(StudioAreas.Editor e,StudioAreas.Layer layer)throws IOException{
      if(layer==null||layer.mode!=StudioAreas.Mode.STRUCTURE)throw new IOException("先选一个已命名的结构");
      var list=new JsonArray();for(var b:e.sized().bones.values())list.add(b.deepCopy());
      var l=new StudioLayout(e.sized());for(var b:list){var o=b.getAsJsonObject();l.bones.put(text(o,"name",""),o);}
      for(String k:l.bones.keySet())l.frame(k,new HashSet<>());
      StudioPlacement.bake(l,e.book.placements);StudioAreas.group(e.book,l.bones,list);l.frames.clear();
      world=new Matrix4d(l.frame(layer.anchor,new HashSet<>()));center=new Vector3d(vec(l.bones.get(layer.anchor),"pivot"));
      camera=StudioPlacement.preview(e.sized(),e.book.placements,null);
      for(int i=0;i<e.layout.faceCount();i++)if(StudioHierarchy.covers(e.book,e.layout,"g:"+layer.anchor,i))selected.set(i);
    }
    double[] local(Vector3d p){var v=new Matrix4d(world).invertAffine().transformPosition(new Vector3d(p)).sub(center);return new double[]{v.x,v.y,v.z};}
    public Vector3d absolute(double[] p){return world.transformPosition(new Vector3d(p).add(center));}
    public StudioHinge spec(Vector3d a,Vector3d b)throws IOException{var h=new StudioHinge(local(a),local(b));h.validate();return h;}
    public double[] project(Vector3d p,int view,int w,int h){return camera.screen(p,view,w,h);}
    public Vector3d pick(Vector3d current,int view,int w,int h,double x,double y){
      var prev=project(current,view,w,h);var d=camera.dragDelta(view,w,h,x-prev[0],y-prev[1]);return new Vector3d(current).add(d[0],d[1],d[2]);
    }
    /** Click in one projection retains depth; change view for the third coordinate. */
    public StudioLayout swing(Vector3d a,Vector3d b,double degrees){
      if(degrees==0)return camera;
      var axis=new Vector3d(b).sub(a).normalize();
      var m=new Matrix4d().translate(a).rotate(Math.toRadians(degrees),axis).translate(-a.x,-a.y,-a.z);
      var l=new StudioLayout(camera);l.lo.set(camera.lo);l.hi.set(camera.hi);
      for(int i=0;i<camera.faces.size();i++){var f=camera.faces.get(i);if(!selected.get(i)){l.faces.add(f);continue;}
        var pts=new Vector3d[f.v().length];for(int j=0;j<pts.length;j++)pts[j]=m.transformPosition(new Vector3d(f.v()[j]));l.faces.add(new StudioLayout.Face(f.part(),f.key(),pts,f.uv(),f.color()));}
      return l;
    }
  }
  static double[] bedrock(Quaterniond q){
    // ZYX, including vertical axes (Euler extraction near +/-90° has no unique roll).
    var m=new Matrix4d().rotation(q);double y=Math.asin(net.minecraft.util.Mth.clamp(-m.m02(),-1.,1.));
    double x,z;if(Math.abs(Math.cos(y))>1e-7){x=Math.atan2(m.m12(),m.m22());z=Math.atan2(m.m01(),m.m00());}
    else{x=0;z=Math.atan2(-m.m10(),m.m11());}
    return new double[]{-Math.toDegrees(x),Math.toDegrees(y),-Math.toDegrees(z)};
  }
  static void emit(StudioAreas.Book book,Map<String,JsonObject> bones,JsonArray list)throws IOException{
    for(var l:book.layers)if(l.hinge!=null){
      l.hinge.validate();var g=bones.get(l.anchor);if(g==null||l.mode!=StudioAreas.Mode.STRUCTURE)throw new IOException("转轴必须属于命名结构");
      var a=new Vector3d(l.hinge.start);var d=new Vector3d(l.hinge.end).sub(a).normalize();
      var q=new Quaterniond().rotationTo(0,0,1,d.x,d.y,d.z);
      var p=a.add(new Vector3d(vec(g,"pivot")));double[] pivot={p.x,p.y,p.z};
      String up=text(g,"parent",""),drive=driver(l.anchor),align=helper(l.anchor,"basis"),undo=helper(l.anchor,"return");
      for(String name:new String[]{align,drive,undo})if(bones.containsKey(name))throw new IOException("转轴骨重名："+name);
      var before=obj("name",align,"pivot",pivot,"rotation",bedrock(q));if(!up.isEmpty())before.addProperty("parent",up);
      var hinge=obj("name",drive,"parent",align,"pivot",pivot);
      var after=obj("name",undo,"parent",drive,"pivot",pivot,"rotation",bedrock(q.conjugate()));
      for(var bone:List.of(before,hinge,after)){list.add(bone);bones.put(text(bone,"name",""),bone);}
      g.addProperty("parent",undo);
    }
    if(bones.size()>2048)throw new IOException("结构与转轴合计超过 2048 根模型骨");
  }
}
