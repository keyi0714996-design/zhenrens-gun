package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.util.zip.ZipEntry;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Source-pack flash recipes. Never interprets script/MoLang from an author as Java code. */
public final class PortedFlash {
    public record Look(boolean strip, ResourceLocation first, ResourceLocation third) {}
    private static final Map<ResourceLocation,Look> byModel=new HashMap<>();
    public static Look lookup(ResourceLocation model){return byModel.get(model);}

    static void register(JsonObject gun){
        var fx=object(gun.get("muzzleEffect"));
        String mode=str(fx,"mode","");
        SmokeRecipe.register(ResourceLocation.parse(str(gun,"model","")),fx);
        if(!mode.equals("source-plane")&&!mode.equals("source-strip"))return;
        byModel.put(ResourceLocation.parse(str(gun,"model","")),new Look(mode.equals("source-strip"),
            location(fx,"firstTexture"),location(fx,"thirdTexture")));
    }
    private static ResourceLocation location(JsonObject fx,String key){
        String id=str(fx,key,"");return id.isEmpty()?null:ResourceLocation.tryParse(id);
    }

    // Recognize the semantics of the shipped Snowstorm flash, not just its filename. Changing any
    // component/expression requires explicit support. Reordering keys or changing whitespace is OK.
    private static final String STOCK_COMPONENTS="0013b59bfb7271d317d206f8e9883742983f36f444e7c933fdbb17e0d59fd5f3";
    private static JsonElement sorted(JsonElement el){
        if(el.isJsonArray()){var arr=new JsonArray();for(var e:el.getAsJsonArray())arr.add(sorted(e));return arr;}
        if(!el.isJsonObject())return el;
        var out=new JsonObject();new TreeMap<>(el.getAsJsonObject().asMap()).forEach((k,v)->out.add(k,sorted(v)));return out;
    }
    private static final String SMOKE_COMPONENTS="726b2f5a00def379bb2054393bccccce9d481b56988816f270c3283abc4bf642";
    private static boolean stock(JsonObject components,String digest){
        try{return digest.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(JSON.toJson(sorted(components)).getBytes(StandardCharsets.UTF_8))));}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private static String texture(PackCompiler c,PackInput pack,String id)throws IOException{
        String own=c.asset(pack,id,"assets/%/textures/",".png","textures/ported_flash",".png");
        if(!own.isEmpty())return own;
        String name=switch(id){
            case "tacz:flash/common_muzzle_flash"->"common_muzzle_flash";
            case "tacz:particle/flash_strip"->"flash_strip";
            case "tacz:particle/smoke_strip"->"smoke_strip";
            default->"";
        };
        if(name.isEmpty())return "";
        String rel="textures/ported_flash/builtin/"+name+".png",dst="assets/"+NS+"/"+rel;
        if(c.written.add(dst)){try(var in=builtin(name+".png")){c.out.putNextEntry(new ZipEntry(dst));in.transferTo(c.out);c.out.closeEntry();}}
        return NS+":"+rel;
    }
    private static InputStream builtin(String name)throws IOException{
        var in=PortedFlash.class.getResourceAsStream("/dev/junran/gunworkshop/stockfx/"+name);
        if(in==null)throw new IOException("Missing workshop stock effect: "+name);return in;
    }
    static String selection(JsonObject src,String field,String def){
        return src.has(field)?str(src,field,""):def;
    }
    private static String emitter(PackCompiler c,Entry e,String ref,JsonObject audit,String view,boolean smoke)throws IOException{
        if(ref.isEmpty()){audit.addProperty(view+"Status","disabled");return "";}
        var file=c.find(e.pack(),resource(ref,"assets/%/particle_definitions/",".particle.json"));
        String basename=smoke?"muzzle_flash_smoke":"muzzle_flash";
        JsonObject document;
        if(file!=null)document=file.source().obj(file.file());
        else if(ref.equals("tacz:"+basename)){
            try(var r=new InputStreamReader(builtin(basename+".particle.json"),StandardCharsets.UTF_8)){document=JsonParser.parseReader(r).getAsJsonObject();}
        }else{audit.addProperty(view+"Issue","missing particle definition: "+ref);return "";}
        var effect=object(document.get("particle_effect"));
        var desc=object(effect.get("description"));var render=object(desc.get("basic_render_parameters"));
        if(!str(desc,"identifier","").equals(ref)||!str(render,"material","").equals(smoke?"particles_add":"energy_swirl")
             ||!stock(object(effect.get("components")),smoke?SMOKE_COMPONENTS:STOCK_COMPONENTS)
             ||effect.has("events")||effect.has("curves")){
            audit.addProperty(view+"Issue","unmapped particle definition: "+ref);return "";
        }
        String id=str(render,"texture","");String copied=texture(c,file==null?e.pack():file.source(),id);
        audit.addProperty(view+"ParticleSource",file==null?"builtin:"+ref:file.file());
        if(copied.isEmpty()){audit.addProperty(view+"Issue","missing particle texture: "+id);return "";}
        if(!smoke)return copied;
        // Use the same Snowstorm engine shipped with SBW. Only resource IDs change in the generated cache.
        // Include the resolved texture owner in the key, so two packs overriding the same stock art remain distinct.
        var tex=ResourceLocation.parse(copied);String name="ported_smoke/"+tex.getPath().substring("textures/".length(),tex.getPath().length()-4);
        String actual=NS+":"+name;
        desc.addProperty("identifier",actual);render.addProperty("texture",NS+":"+tex.getPath().substring(9,tex.getPath().length()-4));
        c.text("assets/"+NS+"/particle_definitions/"+name+".particle.json",document);
        return actual;
    }
    static void compile(PackCompiler c,Entry e,JsonObject source,JsonObject display,JsonObject meta)throws IOException{
        var src=object(source.get("muzzle_flash"));var audit=new JsonObject();meta.add("muzzleEffect",audit);
        audit.add("source",src.deepCopy());String path="unsupported",first="",third="";
        double duration=.05,scale=num(src,"scale",1);
        if(src.isEmpty())path="not-declared";
        else if(!Double.isFinite(scale)||scale<0||scale>Float.MAX_VALUE){audit.addProperty("issue","invalid scale");}
        else if(scale==0)path="disabled-by-scale";
        else switch(str(src,"type","default").toLowerCase(Locale.ROOT)){
            case "default" -> {
                String id=str(src,"texture","");first=third=texture(c,e.pack(),id);
                if(!first.isEmpty()){path="source-plane";if(first.contains("/builtin/"))audit.addProperty("textureSource","builtin:"+id);}
                else audit.addProperty("issue","missing source texture: "+id);
            }
            case "renew" -> {
                duration=.02;
                first=emitter(c,e,selection(src,"first_person_flash","tacz:muzzle_flash"),audit,"first",false);
                third=emitter(c,e,selection(src,"third_person_flash","tacz:muzzle_flash"),audit,"third",false);
                if(!first.isEmpty()||!third.isEmpty())path="source-strip";
            }
            default -> audit.addProperty("issue","unknown flash type");
        }
        audit.addProperty("mode",path);audit.addProperty("scale",scale);audit.addProperty("firstTexture",first);
        audit.addProperty("thirdTexture",third);audit.addProperty("durationSeconds",duration);
        boolean renew=str(src,"type","").equalsIgnoreCase("renew");
        boolean hasSmoke=false;
        if(renew&&Double.isFinite(scale)&&scale>0&&scale<=Float.MAX_VALUE){
            String near=emitter(c,e,selection(src,"first_person_smoke","tacz:muzzle_flash_smoke"),audit,"firstSmoke",true);
            String far=emitter(c,e,selection(src,"third_person_smoke","tacz:muzzle_flash_smoke"),audit,"thirdSmoke",true);
            audit.addProperty("firstSmoke",near);audit.addProperty("thirdSmoke",far);hasSmoke=scale>0&&(!near.isEmpty()||!far.isEmpty());
        }
        audit.addProperty("smokeStatus",!renew?"no-renew-emitter":hasSmoke?"source-emitter":"none-active");
        JsonObject smoke=obj("Enabled",hasSmoke,"NearCount",hasSmoke?1:0,"TailCount",0);
        display.addProperty("HasSmoke",hasSmoke);display.addProperty("FlareSize",first.isEmpty()&&third.isEmpty()?0:scale);
        display.add("MuzzleFx",obj("Trigger","shot","Flash",obj("Enabled",!first.isEmpty()||!third.isEmpty(),"Duration",duration),
            "Smoke",smoke,"Sparks",obj("Probability",0,"MaxCount",0)));
    }
}
