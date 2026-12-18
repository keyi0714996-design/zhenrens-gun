package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import static dev.junran.gunworkshop.studio.StudioModel.obj;

/** Per-weapon authored media. Drafts own the PNG; published specifications only contain package-relative ids. */
public final class StudioEffectArt {
  public static final String DIR="workshop_muzzle_art";
  public enum Mode { INHERIT("沿用"),CUSTOM("作者素材"),OFF("关闭"); public final String title;Mode(String t){title=t;} }
  public enum View { BOTH("全部视角"), FIRST("仅第一人称"), THIRD("仅第三人称"); public final String title;View(String t){title=t;}public boolean shows(boolean first){return this==BOTH||(first?this==FIRST:this==THIRD);} }
  public static final class Channel {
    public Mode mode=Mode.INHERIT; public View view=View.BOTH;public String image="";public int frames=1,columns=1,width,height,count=4;
    public double fps=24,size=.4,life=.6,growth=.25,speed=.7,lift=.8,opacity=1;
    public void check(boolean flash)throws IOException{
      if(mode==null||view==null)throw new IOException("缺少效果方式或视角");if(mode!=Mode.CUSTOM)return;
      if(image==null||!image.matches("[0-9a-f]{64}")||width<1||height<1||width>2048||height>2048)throw new IOException("请先导入 PNG");
      if(frames<1||frames>256||columns<1||columns>frames||width%columns!=0||height%rows()!=0)throw new IOException("帧数 1–256，列数不超过帧数，图宽高应能整除行列数");
      if(!range(fps,1,240)||!range(size,.005,8)||!range(life,flash?.015:.025,flash?.09:8)||!range(opacity,0,1)||!range(growth,-4,24)||!range(speed,0,32)||!range(lift,-16,16)||count<1||count>64)throw new IOException("请检查效果参数；焰光持续 0.015–0.09 秒，烟尘 0.025–8 秒");
    }
    int rows(){return (frames+columns-1)/columns;}public int frame(double seconds){return net.minecraft.util.Mth.clamp((int)Math.floor(seconds*fps),0,frames-1);}
    static boolean range(double n,double lo,double hi){return Double.isFinite(n)&&n>=lo&&n<=hi;}
  }
  public static final class Layout {
    public Channel flash=new Channel(),smoke=new Channel();public Layout(){flash.life=.075;flash.size=.45;}
    public void validate()throws IOException{if(flash==null||smoke==null)throw new IOException("效果通道缺失");flash.check(true);smoke.check(false);}
    public boolean inherited(){return flash.mode==Mode.INHERIT&&smoke.mode==Mode.INHERIT;}
    public void apply(JsonObject display){if(flash.mode!=Mode.INHERIT){StudioMuzzle.put(display,StudioMuzzle.FLASH,new JsonPrimitive(flash.mode==Mode.CUSTOM));if(flash.mode==Mode.CUSTOM)StudioMuzzle.put(display,"MuzzleFx.Flash.Duration",new JsonPrimitive(flash.life));}
      if(smoke.mode!=Mode.INHERIT){boolean on=smoke.mode==Mode.CUSTOM;StudioMuzzle.put(display,StudioMuzzle.SMOKE,new JsonPrimitive(on));display.addProperty("HasSmoke",on);StudioMuzzle.put(display,"MuzzleFx.Smoke.NearCount",new JsonPrimitive(on?1:0));StudioMuzzle.put(display,"MuzzleFx.Smoke.TailCount",new JsonPrimitive(0));}}
  }
  public static final class Book {
    public Layout spec=new Layout();public Map<String,String> images=new HashMap<>();public void attach(Channel ch,Path path)throws IOException{
      if(!Files.isRegularFile(path)||Files.size(path)>LIMIT)throw new IOException("请选择 2 MiB 以内的 PNG");byte[] bytes;try(var in=Files.newInputStream(path)){bytes=in.readNBytes(LIMIT+1);}int[] size=dimensions(bytes);String key=StudioAreas.hash(bytes);ch.image=key;ch.width=size[0];ch.height=size[1];ch.mode=Mode.CUSTOM;images.put(key,Base64.getEncoder().encodeToString(bytes));compact();}
    public void compact(){images.keySet().removeIf(k->!k.equals(spec.flash.image)&&!k.equals(spec.smoke.image));}
    public byte[] bytes(Channel c)throws IOException{var enc=images.get(c.image);if(enc==null||enc.length()>4*((LIMIT+2)/3))throw new IOException("工程缺少效果原图");try{var b=Base64.getDecoder().decode(enc);if(!StudioAreas.hash(b).equals(c.image))throw new IOException("效果原图校验不符");int[] size=dimensions(b);if(size[0]!=c.width||size[1]!=c.height)throw new IOException("图像尺寸已改变");return b;}catch(IllegalArgumentException ex){throw new IOException("效果图片损坏",ex);}}
    public void validate()throws IOException{if(spec==null||images==null||images.size()>2)throw new IOException("效果草稿损坏");spec.validate();for(var c:List.of(spec.flash,spec.smoke))if(c.mode==Mode.CUSTOM)bytes(c);}
  }
  static final int LIMIT=2*1024*1024;
  static int[] dimensions(byte[] b)throws IOException{if(b.length<33||b.length>LIMIT||java.nio.ByteBuffer.wrap(b).getLong()!=0x89504e470d0a1a0aL)throw new IOException("需要有效的 PNG");try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(b))){var it=ImageIO.getImageReaders(in);if(!it.hasNext())throw new IOException("无法解析图片");var r=it.next();try{r.setInput(in);int w=r.getWidth(0),h=r.getHeight(0);if(w<1||h<1||w>2048||h>2048)throw new IOException("单边最大 2048 像素");r.read(0);return new int[]{w,h};}finally{r.dispose();}}}
  public static String art(String key){return "textures/workshop/muzzle/"+key+".png";}public static String emitter(String key){return "workshop_muzzle/"+key;}
  public static JsonObject smoke(Channel c,String id,String texture){int w=c.width/c.columns,h=c.height/c.rows();String fr="math.min("+(c.frames-1)+",math.floor(variable.particle_age*"+c.fps+"))";
    var parts=obj("sbm:fp_emitter_local_space",obj("position",false,"rotation",false,"to_world",true),"minecraft:emitter_rate_instant",obj("num_particles",c.count),"minecraft:emitter_lifetime_once",obj("active_time",.01),"minecraft:emitter_shape_point",obj("direction",List.of("math.random(-0.12,0.12)","math.random(-0.12,0.12)",-1)),"minecraft:particle_initial_speed",c.speed,"minecraft:particle_lifetime_expression",obj("max_lifetime",c.life),"minecraft:particle_motion_dynamic",obj("linear_acceleration",List.of(0,c.lift,0)),"minecraft:particle_appearance_billboard",obj("size",List.of("math.max(0.001,"+c.size+"+variable.particle_age*("+c.growth+"))","math.max(0.001,"+c.size+"+variable.particle_age*("+c.growth+"))"),"facing_camera_mode","rotate_xyz","uv",obj("texture_width",c.width,"texture_height",c.height,"uv",List.of("math.mod("+fr+","+c.columns+")*"+w,"math.floor("+fr+"/"+c.columns+")*"+h),"uv_size",List.of(w,h))),"minecraft:particle_appearance_tinting",obj("color",List.of(1,1,1,c.opacity+"*(1-variable.particle_age/variable.particle_lifetime)")));
    return obj("format_version","1.10.0","particle_effect",obj("description",obj("identifier",id,"basic_render_parameters",obj("material","particles_blend","texture",texture)),"components",parts));}
  static void publish(Book b,String ns,String id,JsonObject display,Map<String,byte[]> files)throws IOException{if(b==null)return;b.validate();if(b.spec.inherited())return;String prefix="assets/"+ns+"/";b.spec.apply(display);for(var c:List.of(b.spec.flash,b.spec.smoke))if(c.mode==Mode.CUSTOM)files.put(prefix+art(c.image),b.bytes(c));var c=b.spec.smoke;if(c.mode==Mode.CUSTOM)NativeStudio.put(files,prefix+"particle_definitions/"+emitter(id)+".particle.json",smoke(c,ns+":"+emitter(id),ns+":"+art(c.image)));NativeStudio.put(files,prefix+DIR+"/"+id+".json",b.spec);}
}
