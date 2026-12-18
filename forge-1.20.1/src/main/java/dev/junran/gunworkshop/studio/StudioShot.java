package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** Sparse overrides: type, feed, reload graphs and the source gun remain independently owned. */
public final class StudioShot {
  public enum Field {
    DAMAGE("伤害","Damage",0,10000,false), RPM("每分钟射击次数","RPM",1,2400,true), SPREAD("散布","Spread",0,180,false), AMOUNT("每次发射数量","ProjectileAmount",1,64,true),
    SPEED("速度（格/刻）","Velocity",.01,256,false), GRAVITY("重力系数","Gravity",0,16,false), LIFE("存续时间（刻）","ProjectileLife",1,12000,true), HEAD("爆头倍率","Headshot",0,100,false);
    public final String label,key;final double lo,hi;final boolean integer;
    Field(String n,String k,double l,double h,boolean i){label=n;key=k;lo=l;hi=h;integer=i;}
    public void write(JsonObject o,String text)throws IOException{if(text.isBlank()){o.remove(key);return;}double n;try{n=Double.parseDouble(text);}catch(NumberFormatException ex){throw new IOException(label+"：请输入数字");}
      if(!Double.isFinite(n)||n<lo||n>hi||integer&&n!=Math.rint(n))throw new IOException(label+"："+lo+" 至 "+hi+(integer?"（整数）":""));if(integer)o.addProperty(key,(int)n);else o.addProperty(key,n);}
  }
  public static final String DIR="workshop_flight",TAG="flight_effects";
  public JsonObject stats=new JsonObject();public String projectile="";public JsonObject payload;
  public Trail trail;
  public static final class Trail {
    public String particle="minecraft:dust",color="66D8F0"; public float size=.8f;public int steps=3,every=1;
    public void validate()throws IOException{if(!id(particle)||!color.matches("(?i)[a-f0-9]{6}")||!Float.isFinite(size)||size<.1f||size>4||steps<1||steps>12||every<1||every>20)throw new IOException("检查粒子、六位颜色、尺寸 0.1–4、密度 1–12、间隔 1–20 刻");}
  }
  public static boolean id(String s){return s!=null&&s.contains(":")&&s.length()<=200&&ResourceLocation.tryParse(s)!=null;}
  public boolean empty(){return (stats.size()==0)&&projectile.isEmpty()&&trail==null;}
  public void validate()throws IOException{if(stats==null||projectile==null||!projectile.isEmpty()&&!id(projectile))throw new IOException("弹体编号无效");var known=new HashSet<String>();for(var f:Field.values()){known.add(f.key);if(stats.has(f.key)){var v=stats.get(f.key);if(!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber())throw new IOException(f.label+"：无效数据");f.write(new JsonObject(),v.getAsString());}}if(!known.containsAll(stats.keySet()))throw new IOException("包含未知射击参数");if(payload!=null&&(projectile.isEmpty()||payload.toString().length()>8192))throw new IOException("弹体附加数据超出限制或缺少实体类型");if(trail!=null)trail.validate();}
  public void write(JsonObject gun)throws IOException{validate();for(var e:stats.entrySet())gun.add(e.getKey(),e.getValue().deepCopy());if(!projectile.isEmpty()){if(payload==null)gun.addProperty("Projectile",projectile);else{var p=new JsonObject();p.addProperty("Type",projectile);p.add("Data",payload.deepCopy());gun.add("Projectile",p);}}}
}
