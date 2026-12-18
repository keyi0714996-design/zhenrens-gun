package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.MagazineMesh.*;

/** Adds a visual continuation below a pack author's magazine, in the last segment's coordinate frame. */
final class SourceMagazineForm {
    record Part(String bone, JsonObject cube, Matrix4d frame, Vector3d origin,Vector3d size, Vector3d low,Vector3d high) {}
    record Rib(JsonObject surface,double x,double z,double width,double depth) {}
    record Profile(Part body, JsonObject trim, double floor, double length,List<Rib> ribs) {}
    static Matrix4d frame(Map<String,JsonObject> all,String n){
        var path=new ArrayDeque<JsonObject>();var seen=new HashSet<String>();
        while(all.containsKey(n)&&seen.add(n)){var b=all.get(n);path.push(b);n=str(b,"parent","");}
        var m=new Matrix4d();for(var b:path)rot(m,b);return m;
    }
    static Vector3d[] extent(Vector3d o,Vector3d s,Matrix4d m){
        var lo=new Vector3d(Double.POSITIVE_INFINITY);var hi=new Vector3d(Double.NEGATIVE_INFINITY);
        for(int i=0;i<8;i++){var v=m.transformPosition(new Vector3d(o).add((i&1)*s.x,((i>>1)&1)*s.y,(i>>2)*s.z));lo.min(v);hi.max(v);}return new Vector3d[]{lo,hi};
    }
    static Profile profile(Map<String,JsonObject> all,Map<String,JsonObject> tree){
        var parts=new ArrayList<Part>();var lo=new Vector3d(Double.POSITIVE_INFINITY);var hi=new Vector3d(Double.NEGATIVE_INFINITY);
        for(var e:tree.entrySet()){
            if(e.getValue().has("poly_mesh"))return null;
            var bone=frame(all,e.getKey());for(var el:array(e.getValue(),"cubes")){
                var c=object(el);if(!c.has("uv"))continue;var o=vec(c,"origin");var s=vec(c,"size");var m=new Matrix4d(bone);rot(m,c);var b=extent(o,s,m);
                if(!b[0].isFinite()||!b[1].isFinite())return null;lo.min(b[0]);hi.max(b[1]);parts.add(new Part(e.getKey(),c,m,o,s,b[0],b[1]));
            }
        }
        double h=hi.y-lo.y,w=hi.x-lo.x,d=hi.z-lo.z;
        if(!Double.isFinite(h)||Math.min(w,Math.min(d,h))<.02||h<.55*Math.max(w,d)||w>2*d)return null;
        double breadth=0;
        for(var p:parts)if(p.low.y<lo.y+.44*h&&p.frame.transformDirection(new Vector3d(0,1,0)).y>.50)breadth=Math.max(breadth,p.size.z);
        Part body=null;double best=Double.POSITIVE_INFINITY;
        for(var p:parts){var s=p.size;var axis=p.frame.transformDirection(new Vector3d(0,1,0));
            if(axis.y<.50||s.x<.35*w||s.z<.43*breadth||s.y<.26*Math.max(s.x,s.z)||p.low.y>lo.y+.33*h)continue;
            double score=p.low.y+.32*h*(1-Math.min(1,s.x*s.z/(w*breadth)))+.10*h*(1-Math.min(1,s.y/breadth));if(score<best){best=score;body=p;}
        }
        if(body==null)return null;var inv=new Matrix4d(body.frame).invert();double floor=body.origin.y;JsonObject trim=body.cube;double trimScore=0;
        // Only descend to a shelf actually underneath this body. A low screw on the far side must not leave an air gap.
        double cx=body.origin.x+.5*body.size.x,cz=body.origin.z+.5*body.size.z;
        for(var p:parts){var relative=new Matrix4d(inv).mul(p.frame);var b=extent(p.origin,p.size,relative);
            if(relative.transformDirection(new Vector3d(0,1,0)).y<.96||cx<b[0].x||cx>b[1].x||cz<b[0].z||cz>b[1].z)continue;
            if(b[1].y>=body.origin.y-.05*body.size.z&&b[0].y<=body.origin.y+.12*body.size.z)floor=Math.min(floor,b[0].y);
            if(p.low.y<lo.y+.22*h&&p.size.y<.5*p.size.z&&p.size.x*p.size.z>trimScore){trim=p.cube;trimScore=p.size.x*p.size.z;}}
        if(body.origin.y-floor>Math.min(.38*h,body.size.z))return null;
        var ribs=new ArrayList<Rib>();double mid=body.origin.y+body.size.y*.49;
        for(var p:parts){if(ribs.size()>=12)break;var rel=new Matrix4d(inv).mul(p.frame);
            if(rel.m00()<.999||rel.m11()<.999||rel.m22()<.999)continue;var o=rel.transformPosition(new Vector3d(p.origin));var s=p.size;
            if(o.y>mid||o.y+s.y<mid||s.y<body.size.y*.30||(s.z>body.size.z*.32&&s.x>body.size.x*.32))continue;
            double rx=o.x+s.x/2,rz=o.z+s.z/2;if(Math.abs(rx-cx)>body.size.x*.62||Math.abs(rz-cz)>body.size.z*.62)continue;
            if(o.x>=body.origin.x&&o.x+s.x<=body.origin.x+body.size.x&&o.z>=body.origin.z&&o.z+s.z<=body.origin.z+body.size.z)continue;
            ribs.add(new Rib(p.cube,rx,rz,s.x,s.z));}
        return new Profile(body,trim,floor,h,ribs);
    }
    static List<Double> v(double x,double y,double z){return List.of(x,y,z);}
    // Sample existing authored faces (including reversed UVs); never resize the gun atlas.
    static JsonObject box(JsonObject material,double x,double y,double z,double w,double h,double d){
        var m=material.deepCopy();MagazineSkins.unpackUV(m);var c=obj("origin",v(x-w/2,y-h/2,z-d/2),"size",v(w,h,d));c.add("uv",m.get("uv").deepCopy());if(m.has("mirror"))c.add("mirror",m.get("mirror").deepCopy());return c;
    }
    static void append(JsonArray list,String name,String parent,Profile profile,boolean drum,double ratio){
        var p=profile.body;var node=obj("name",name,"parent",parent);for(String k:List.of("pivot","rotation"))if(p.cube.has(k))node.add(k,p.cube.get(k).deepCopy());
        var out=new JsonArray();node.add("cubes",out);var s=p.size;double x=p.origin.x+s.x/2,z=p.origin.z+s.z/2,top=profile.floor, w=s.x,d=s.z;
        if(!drum){
            double drop=profile.length*net.minecraft.util.Mth.clamp((ratio-1)*.82,.12,.78);int steps=net.minecraft.util.Mth.clamp((int)Math.round(drop/Math.max(.02,s.y)),1,5);double step=drop/steps;
            for(int i=0;i<steps;i++){
                double y=top-i*step;out.add(box(p.cube,x,y-step*.5,z,w,step,d));
                for(var rib:profile.ribs)out.add(box(rib.surface,rib.x,y-step*.5,rib.z,rib.width,step,rib.depth));
                if(profile.trim!=p.cube&&step>d*.17)out.add(box(profile.trim,x,y-step*.72,z,w*1.055,Math.min(step*.13,d*.09),d*1.018));
            }
            double rim=Math.min(drop*.20,d*.13);out.add(box(profile.trim,x,top-drop-rim/2,z,w*1.10,rim,d*1.05));
        }else{
            double radius=Math.max(d*.82,w*.95),width=Math.max(w*1.85,d*.81),neck=d*.13,cy=top-neck-radius;
            out.add(box(p.cube,x,top-neck*.62,z,w,neck*1.24,d*.82));
            // Twelve flat facets and an inset hub. The rim, body and cap all use this same magazine's UVs.
            double a=Math.PI/12,band=radius*.30,apothem=radius*Math.cos(a),edge=2*radius*Math.sin(a);
            for(int i=0;i<12;i++){
                var c=box(profile.trim,x,cy+apothem-band/2,z,width,band,edge);c.add("pivot",JSON.toJsonTree(v(x,cy,z)));c.add("rotation",JSON.toJsonTree(v(30*i,0,0)));out.add(c);
            }
            // Stepped inner end plates close the rim without coplanar overlaps or an exposed hollow centre.
            int bands=9;double r=radius*.83,dy=2*r/bands;
            for(int i=0;i<bands;i++){double yy=-r+(i+.5)*dy;double dz=2*Math.sqrt(r*r-yy*yy);out.add(box(p.cube,x,cy+yy,z,width*1.025,dy,dz));}
            out.add(box(profile.trim,x,cy,z,width*1.065,r*.53,r*.66));
        }list.add(node);
    }
}
