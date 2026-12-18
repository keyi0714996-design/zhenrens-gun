package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** CPU-side source settings; the target's own Bedrock runtime samples the original smoke curve. */
public record SmokeRecipe(ResourceLocation first,ResourceLocation third,Map<String,Float> variables){
    private static final Map<ResourceLocation,SmokeRecipe> byModel=new HashMap<>();
    public static SmokeRecipe of(ResourceLocation model){return byModel.get(model);}
    static void register(ResourceLocation model,JsonObject fx){
        if(!fx.has("firstSmoke"))return;
        var src=object(fx.get("source"));var vars=new LinkedHashMap<String,Float>();
        vars.put("smoke_count",bounded(src,"smoke_particle_count",0,128));
        vars.put("smoke_size",bounded(src,"smoke_scale",0,32));
        vars.put("smoke_vel",bounded(src,"initial_speed_scale",1,32));
        List<Vector3f> dirs=parse(src,true);boolean angles=!dirs.isEmpty();
        if(!angles)dirs=parse(src,false);
        double spread=num(src,angles?"smoke_spread_angle":"smoke_spread",angles?20:.35);
        if(spread<0||(angles&&spread>180))spread=angles?20:.35;
        vars.put("smoke_dir_n",(float)dirs.size());vars.put("smoke_spread",dirs.isEmpty()?0f:(float)spread);
        vars.put("smoke_angle_mode",angles?1f:0f);
        for(int i=0;i<4;i++){
            var d=i<dirs.size()?dirs.get(i):new Vector3f();var u=new Vector3f();var v=new Vector3f();
            if(i<dirs.size()){if(Math.hypot(d.x,d.y)>1e-6)u.set(-d.y,d.x,0).normalize();else u.set(1,0,0);d.cross(u,v);}
            put(vars,"smoke_dir"+i,d);put(vars,"smoke_u"+i,u);put(vars,"smoke_v"+i,v);
        }
        byModel.put(model,new SmokeRecipe(loc(fx,"firstSmoke"),loc(fx,"thirdSmoke"),Map.copyOf(vars)));
    }
    private static ResourceLocation loc(JsonObject fx,String key){
        String v=str(fx,key,"");return v.isEmpty()?null:ResourceLocation.tryParse(v);
    }
    private static float bounded(JsonObject o,String key,float def,float max){return (float)net.minecraft.util.Mth.clamp(num(o,key,def),0,max);}
    private static void put(Map<String,Float> m,String k,Vector3f v){m.put(k+"_x",v.x);m.put(k+"_y",v.y);m.put(k+"_z",v.z);}
    private static List<Vector3f> parse(JsonObject src,boolean angles){
        var items=array(src,angles?"smoke_directions":"smoke_direction");if(items.isEmpty())return List.of();
        if(!angles&&!items.get(0).isJsonArray()){var group=new JsonArray();group.add(items);items=group;}
        var dirs=new ArrayList<Vector3f>();
        try{for(int i=0;i<Math.min(4,items.size());i++){
            Vector3f d=new Vector3f();
            if(angles){var o=items.get(i).getAsJsonObject();double p=num(o,"plane_angle",Double.NaN),a=num(o,"out_angle",Double.NaN);
                if(!Double.isFinite(p+a)||Math.abs(a)>90||Math.abs(p)>180)return List.of();
                p=Math.toRadians(p);a=Math.toRadians(a);d.set((float)(Math.cos(p)*Math.cos(a)),(float)(Math.sin(p)*Math.cos(a)),(float)-Math.sin(a));
            }else{var v=items.get(i).getAsJsonArray();if(v.size()!=3)return List.of();d.set(v.get(0).getAsFloat(),v.get(1).getAsFloat(),v.get(2).getAsFloat());}
            if(!d.isFinite()||!Float.isFinite(d.lengthSquared())||d.lengthSquared()<1e-12f)return List.of();
            dirs.add(d.normalize().mul(-1,-1,1));
        }}catch(RuntimeException malformed){return List.of();}
        return dirs;
    }
}
