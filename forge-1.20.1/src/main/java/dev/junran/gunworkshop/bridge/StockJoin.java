package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.MagazineMesh.vec;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Preserve the inner part of a hidden TaCZ mesh, up to the visible SBW mesh.
 * All coordinates are Bedrock pixels. Never change either model's locator. */
final class StockJoin {
    private StockJoin(){}

    static double edge(JsonObject model){
        double first=Double.POSITIVE_INFINITY,centre=Double.POSITIVE_INFINITY;
        for(var bone:WorkshopImport.bones(model).values())for(var el:array(bone,"cubes")){
            var c=object(el);
            var o=vec(c,"origin");var s=vec(c,"size");var r=vec(c,"rotation");
            // Ignore floating trim, side knobs and zero-area decoration.
            if(!c.has("uv")||Math.abs(r.x)>10||Math.abs(r.y)>10||s.z<=0||s.x*s.y<.05)continue;
            if(o.x>.25||o.x+s.x<-.25||o.y>.4||o.y+s.y<-.4)continue;
            double start=o.z-num(c,"inflate",0);
            first=Math.min(first,start);
            if(o.x<=.15&&o.x+s.x>=-.15&&o.y<=.15&&o.y+s.y>=-.15)
                centre=Math.min(centre,start);
        }
        // Skip a projecting lip if there is a central face just behind it.
        // Hollow meshes need the rim, not the far wall of the opening.
        return centre-first<=.75?centre:first;
    }

    static void bake(JsonArray list,Map<String,JsonObject> bones,JsonObject rules,Map<String,Double> edges){
        var marker=bones.get("stock_pos");
        if(marker==null||array(marker,"pivot").size()!=3||!aligned(bones,"stock_pos"))return;
        var p=vec(marker,"pivot");
        var sources=new ArrayList<JsonObject>();
        var dedicated=new ArrayList<JsonObject>();
        for(var name:array(rules,"STOCK")){
            String part=name.getAsString();
            if(!aligned(bones,part))continue;
            for(var el:array(bones.get(part),"cubes")){
                var cube=object(el);var o=vec(cube,"origin");var s=vec(cube,"size");
                if(!cube.has("uv")||s.z<=0||o.z>=p.z||o.y+s.y<p.y-3||o.y>p.y+2.5)continue;
                sources.add(cube);
                if(part.matches("(?i)(buffer_tube|stock_tube|stock_adapter|stock_connector)"))dedicated.add(cube);
            }
        }
        if(!dedicated.isEmpty())sources=dedicated;
        if(sources.isEmpty())return;
        var joins=new JsonObject();
        var variants=new HashMap<Double,String>();
        for(var entry:edges.entrySet()){
            // Share nearly identical cuts. A small overlap keeps oblique edges closed.
            double end=p.z+Math.ceil(entry.getValue()*16)/16+.04;
            String name=variants.get(end);
            if(name==null){
                var clipped=new JsonArray();
                for(var source:sources){
                    var piece=clip(source,end);
                    if(piece!=null)clipped.add(piece);
                }
                if(clipped.isEmpty())continue;
                name="jr_stock_join_"+variants.size();
                if(bones.containsKey(name))continue;
                var node=obj("name",name,"parent","stock_pos","pivot",marker.get("pivot"),"cubes",clipped);
                list.add(node);bones.put(name,node);variants.put(end,name);
            }
            joins.addProperty(entry.getKey(),name);
        }
        if(!(joins.size()==0))rules.add("stockJoins",joins);
    }

    private static boolean aligned(Map<String,JsonObject> bones,String name){
        var seen=new HashSet<String>();
        while(bones.containsKey(name)){
            var bone=bones.get(name);
            if(!seen.add(name)||vec(bone,"rotation").lengthSquared()>1e-6)return false;
            name=str(bone,"parent","");
        }
        return true;
    }

    private static JsonObject clip(JsonObject source,double end){
        double depth=vec(source,"size").z,keep=end-vec(source,"origin").z;
        if(keep<=.01)return null;
        if(keep>=depth)return source;
        var r=vec(source,"rotation");
        if(Math.abs(r.x)+Math.abs(r.y)>1e-5)return null;
        var c=source.deepCopy();
        MagazineSkins.unpackUV(c);
        array(c,"size").set(2,new JsonPrimitive(keep));
        // Crop the long faces, maintaining the atlas scale and mirrored UVs.
        for(String side:List.of("east","west","up","down")){
            var face=object(object(c.get("uv")).get(side));
            var uv=array(face,"uv");var extent=array(face,"uv_size");
            if(uv.size()!=2||extent.size()!=2)continue;
            int axis=side.equals("east")||side.equals("west")?0:1;
            double full=extent.get(axis).getAsDouble(),shorter=full*keep/depth;
            if(side.equals("east")||side.equals("up"))
                uv.set(axis,new JsonPrimitive(uv.get(axis).getAsDouble()+full-shorter));
            extent.set(axis,new JsonPrimitive(shorter));
        }
        return c;
    }
}
