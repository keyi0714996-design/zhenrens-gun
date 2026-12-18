package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/** The native display-resource vocabulary. No paths to other packs enter an export. */
public final class StudioMuzzle {
  private StudioMuzzle(){}
  public enum Knob {
    SIZE("焰光尺寸","FlareSize",1,0,16,false), LENGTH("前伸长度","MuzzleFx.Flash.Length",.85,0,3,false), DURATION("持续秒数","MuzzleFx.Flash.Duration",.045,.015,.09,false), VARIANTS("随机图样数","MuzzleFx.Flash.Variants",8,1,8,true),
    NEAR("近烟数量","MuzzleFx.Smoke.NearCount",4,0,6,true), TAIL("尾烟数量","MuzzleFx.Smoke.TailCount",0,0,2,true), RADIUS("烟团大小","Smoke.Size",.3,0,8,false), OPACITY("不透明度","Smoke.Opacity",1,0,1,false),
    LIFE("烟团寿命（秒）","Smoke.Lifetime",.3,.01,8,false), GROWTH("扩张速度","Smoke.Growth",.3,0,24,false), SPEED("飘出速度","Smoke.Speed",.6,0,32,false), DRAG("阻力","Smoke.Drag",2,0,32,false),
    CHANCE("出现概率","MuzzleFx.Sparks.Probability",.12,0,1,false), MAX("火星数量上限","MuzzleFx.Sparks.MaxCount",2,0,2,true);
    public final String label,path; public final double fallback,min,max;public final boolean integer;
    Knob(String l,String p,double f,double a,double b,boolean i){label=l;path=p;fallback=f;min=a;max=b;integer=i;}
    public double read(JsonObject j){var v=get(j,path);if(v==null&&this==NEAR)v=get(j,"Smoke.Count");return v==null?fallback:v.getAsDouble();}
    public void set(JsonObject j,double n)throws IOException{if(!Double.isFinite(n)||n<min||n>max||integer&&Math.rint(n)!=n)throw new IOException(label+"："+min+" – "+max+(integer?"（整数）":""));put(j,path,integer?new JsonPrimitive((int)n):new JsonPrimitive(n));}
  }
  public static final String FLASH="MuzzleFx.Flash.Enabled", SMOKE="MuzzleFx.Smoke.Enabled";
  public static JsonObject legacy(double length){var o=new JsonObject();put(o,"MuzzleFx.Trigger",new JsonPrimitive("shot"));put(o,Knob.LENGTH.path,new JsonPrimitive(length));put(o,Knob.DURATION.path,new JsonPrimitive(.06));return o;}
  static JsonElement get(JsonObject o,String path){JsonElement v=o;for(var k:path.split("\\.")){if(v==null||!v.isJsonObject())return null;v=v.getAsJsonObject().get(k);}return v;}
  public static void put(JsonObject o,String path,JsonElement value){String[] ks=path.split("\\.");for(int i=0;i<ks.length-1;i++){if(!o.has(ks[i]))o.add(ks[i],new JsonObject());o=o.getAsJsonObject(ks[i]);}o.add(ks[ks.length-1],value);}
  public static boolean enabled(JsonObject o,String key){var v=get(o,key);if(v==null&&SMOKE.equals(key))v=get(o,"HasSmoke");return v==null?FLASH.equals(key):v.getAsBoolean();}
  public static void toggle(JsonObject o,String key){boolean val=!enabled(o,key);put(o,key,new JsonPrimitive(val));if(SMOKE.equals(key))o.addProperty("HasSmoke",val);}
  public static JsonObject recipe(JsonObject source)throws IOException{
    var out=new JsonObject();put(out,"MuzzleFx.Trigger",new JsonPrimitive("shot"));
    try{
      for(var k:Knob.values())if(get(source,k.path)!=null){var v=get(source,k.path);if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber())throw new IOException(k.label+"必须为数字");k.set(out,v.getAsDouble());}
      for(String key:List.of(FLASH,SMOKE,"HasSmoke")){var v=get(source,key);if(v!=null){if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isBoolean())throw new IOException(key+" 必须为开关");put(out,key,v.deepCopy());}}
      for(String key:List.of("Count","RandomSize","RandomGrowth","RandomLifetime","RandomSpeed","RandomCount","RandomOpacity")){String path="Smoke."+key;var v=get(source,path);if(v==null)continue;if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber()||!Double.isFinite(v.getAsDouble())||v.getAsDouble()<0||v.getAsDouble()>64)throw new IOException("烟尘参数无效："+key);put(out,path,v.deepCopy());}
    }catch(RuntimeException ex){throw new IOException("枪口效果字段格式错误",ex);}return out;
  }
  public static void publish(JsonObject display,JsonObject effects)throws IOException{for(var e:recipe(effects).entrySet())display.add(e.getKey(),e.getValue());}
}
