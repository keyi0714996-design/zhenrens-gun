package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;

/** Compile the display metadata and the detached copy of the model as one optic. */
final class ImportedOptics {
    private ImportedOptics(){}
    private static String name(JsonObject o,String key){
        var v=o.get(key);return v!=null&&v.isJsonPrimitive()?v.getAsString():"";
    }
    private static boolean unrotated(JsonObject body){
        if(!body.has("rotation"))return true;
        var r=body.get("rotation");if(!r.isJsonArray())return false;
        for(var v:r.getAsJsonArray())if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber()||v.getAsDouble()!=0)return false;
        return true;
    }
    static JsonObject compile(JsonObject display,JsonObject model){
        var bones=new HashMap<String,JsonObject>();
        var geometry=model.get("minecraft:geometry");
        if(geometry!=null&&geometry.isJsonArray()&&!geometry.getAsJsonArray().isEmpty()){
            var first=geometry.getAsJsonArray().get(0);
            var list=first.isJsonObject()?first.getAsJsonObject().get("bones"):null;
            if(list!=null&&list.isJsonArray())for(var b:list.getAsJsonArray())if(b.isJsonObject())
                bones.put(name(b.getAsJsonObject(),"name"),b.getAsJsonObject());
        }
        boolean eye=bones.keySet().stream().anyMatch(k->k.matches("ocular(_scope|_sight)?(_[0-9]+)?"));
        boolean scope=Boolean.parseBoolean(name(display,"scope"));
        boolean sight=Boolean.parseBoolean(name(display,"sight"));
        var zoom=display.get("zoom");var values=new JsonArray();
        if(zoom!=null&&zoom.isJsonArray())values=zoom.getAsJsonArray();else if(zoom!=null)values.add(zoom);
        double lo=Double.POSITIVE_INFINITY,hi=0;
        for(var v:values)if(v.isJsonPrimitive()&&v.getAsJsonPrimitive().isNumber()){
            double z=v.getAsDouble();if(z>=1&&z<=100){lo=Math.min(lo,z);hi=Math.max(hi,z);}
        }
        if(hi==0){if(!scope&&!sight&&!eye)return null;lo=hi=1;}
        scope|=!sight&&(hi>1.6||bones.containsKey("ocular_scope")||eye&&bones.containsKey("lens"));
        // SBW stencils scope_body, then renders all remaining roots unmasked. A sibling lens
        // would fill the aperture a second time. Never move a red dot, reticle or rotated rig.
        if(scope&&eye)for(var entry:bones.entrySet()){
            String key=entry.getKey();if(!key.matches("lens(_[0-9]+)?"))continue;
            var lens=entry.getValue();String parent="scope_body"+key.substring(4);
            var body=bones.getOrDefault(parent,bones.get("scope_body"));
            if(body!=null&&unrotated(body)&&name(body,"parent").equals(name(lens,"parent")))
                lens.addProperty("parent",name(body,"name"));
        }
        var range=new JsonObject();range.addProperty("Min",lo);range.addProperty("Max",hi);
        range.addProperty("Default",lo);range.addProperty("Step",.25);
        var result=new JsonObject();result.addProperty("Type",scope?"Scope":"Sight");result.add("Zoom",range);return result;
    }
}
