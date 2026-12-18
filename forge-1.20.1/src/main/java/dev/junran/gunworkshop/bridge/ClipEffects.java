package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Resolve only explicitly bound Bedrock animation cues. Generated IDs are isolated by definition and texture provider. */
final class ClipEffects {
    static String string(JsonElement v){return v instanceof JsonPrimitive p&&p.isString()?p.getAsString():"";}
    static JsonArray link(PackCompiler c,Entry e,PackInput owner,JsonObject clips,JsonArray inherited,String defaults)throws IOException{
        var rows=new JsonArray();var fallback=c.find(e.pack(),resource(defaults,"assets/%/animations/",".animation.json"));
        for(var pair:clips.entrySet()){
            boolean common=inherited.contains(new JsonPrimitive(pair.getKey()));var provider=common&&fallback!=null?fallback.source():owner;
            for(var key:object(object(pair.getValue()).get("particle_effects")).entrySet()){
                var raw=key.getValue();if(raw.isJsonArray()){for(var v:raw.getAsJsonArray())report(c,provider,rows,pair.getKey(),key.getKey(),v,common,true);}
                else report(c,provider,rows,pair.getKey(),key.getKey(),raw,common,false);
            }
        }
        return rows;
    }
    static void report(PackCompiler c,PackInput pack,JsonArray rows,String clip,String time,JsonElement v,boolean common,boolean array)throws IOException{
        var cue=object(v);String id=(cue.size()==0)?string(v):string(cue.get("effect"));
        var row=obj("clip",clip,"time",time,"effect",id,"locator",string(cue.get("locator")),"inherited",common);rows.add(row);
        if(array||!v.isJsonObject()){row.addProperty("state","unsupported-form");return;}
        try{if(!Double.isFinite(Double.parseDouble(time))||Double.parseDouble(time)<0)throw new NumberFormatException();}
        catch(NumberFormatException ex){row.addProperty("state","invalid-time");return;}
        String exact=resource(id,"assets/%/particle_definitions/",".json");if(exact.isEmpty()){row.addProperty("state","invalid-id");return;}
        // The native loader first resolves a filename (without .json), then an internal identifier.
        var ref=c.find(pack,exact);boolean byFile=ref!=null;
        if(ref==null)ref=c.find(pack,resource(id,"assets/%/particle_definitions/",".particle.json"));
        if(ref==null){row.addProperty("state","not-resolved");return;}
        var doc=ref.source().obj(ref.file());var effect=object(doc.get("particle_effect"));var desc=object(effect.get("description"));var render=object(desc.get("basic_render_parameters"));String internal=string(desc.get("identifier")),tex=string(render.get("texture"));
        row.addProperty("provider",ref.source().title);row.addProperty("definition",ref.file());row.addProperty("identifier",internal);
        if(!byFile&&!id.equals(internal)){row.addProperty("state","id-mismatch");return;}
        if(internal.isBlank()||object(effect.get("components")).size()==0||tex.isBlank()||string(render.get("material")).isBlank()){row.addProperty("state","invalid-definition");return;}
        if(effect.has("events")){row.addProperty("state","nested-events");return;}
        var texture=c.find(ref.source(),resource(tex,"assets/%/textures/",".png"));
        if(texture==null){row.addProperty("state","missing-texture");return;}
        row.addProperty("textureProvider",texture.source().title);row.addProperty("texture",texture.file());
        String defKey=ref.file().substring(7,ref.file().length()-5);
        String stem="ported_clip/"+ref.source().key+"/"+texture.source().key+"/"+defKey;
        String texPath="ported_clip/"+texture.source().key+"/"+tex.replace(':','/');
        var result=doc.deepCopy();var display=result.getAsJsonObject("particle_effect").getAsJsonObject("description");
        String resolved=NS+":"+stem;display.addProperty("identifier",resolved);display.getAsJsonObject("basic_render_parameters").addProperty("texture",NS+":"+texPath);
        c.copy("assets/"+NS+"/textures/"+texPath+".png",texture);c.text("assets/"+NS+"/particle_definitions/"+stem+".json",result);
        cue.addProperty("effect",resolved);row.addProperty("target",resolved);row.addProperty("state","linked");
    }
}
