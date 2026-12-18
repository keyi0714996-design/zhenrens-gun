package dev.junran.gunworkshop.studio;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Authored mechanics shared by the editor, exporter and stock runtime. */
public final class StudioStock {
  public static final String MARKERS="META-INF/junran-gun-workshop/stocks/";
  private StudioStock(){}

  public static final class Draft {
    public String group="ext",pad="butt",stroke="0, 0, -4";
    public int stops=3,initial=0,frames=5;
    public Travel travel(double modelScale)throws IOException{
      if(group==null||pad==null||group.isBlank()||pad.isBlank()||group.length()>100||pad.length()>100)throw new IOException("请填写伸缩分组和托垫分组");
      if(stops<2||stops>8||initial<0||initial>=stops||frames<0||frames>30)throw new IOException("档数 2–8；初始档从 1 算起；过渡 0–30 游戏刻");
      var xyz=NativeStudio.position(stroke);double length=Math.sqrt(xyz[0]*xyz[0]+xyz[1]*xyz[1]+xyz[2]*xyz[2])*modelScale;
      StudioAttachments.range(length,.1,12,"枪托有效行程（像素）");
      return new Travel(group,pad,(float)(-xyz[0]*modelScale),(float)(xyz[1]*modelScale),(float)(-xyz[2]*modelScale),stops,initial,frames);
    }
  }

  /** Baked vector follows the renderer's local translation convention, in sixteen-pixel units. */
  public record Travel(String group,String pad,float x,float y,float z,int stops,int initial,int frames){
    public boolean valid(){
      if(group==null||pad==null||group.isBlank()||pad.isBlank()||group.length()>100||pad.length()>100)return false;
      float length=x*x+y*y+z*z;
      return Float.isFinite(length)&&length>=.0099f&&length<=144.001f&&stops>=2&&stops<=8&&initial>=0&&initial<stops&&frames>=0&&frames<=30;
    }
    public float fraction(int stage){return net.minecraft.util.Mth.clamp(stage,0,stops-1)/(float)(stops-1);}
  }

  static void model(StudioAttachments.Draft draft,Map<String,JsonObject> bones)throws IOException{
    if(draft.stock==null)return;
    var travel=draft.stock.travel(draft.size);
    if(!bones.containsKey(travel.group())||!bones.containsKey(travel.pad()))throw new IOException("枪托模型缺少伸缩组或托垫组");
    if(!below(bones,travel.pad(),travel.group()))throw new IOException("托垫组必须在伸缩组之内");
    if(bones.entrySet().stream().noneMatch(e->below(bones,e.getKey(),travel.pad())&&(!arr(e.getValue(),"cubes").isEmpty()||e.getValue().has("poly_mesh"))))throw new IOException("托垫组需要可用于抵肩的实体几何");
    if(bones.entrySet().stream().noneMatch(e->!below(bones,e.getKey(),travel.group())&&(!arr(e.getValue(),"cubes").isEmpty()||e.getValue().has("poly_mesh"))))throw new IOException("至少保留一处不会随伸缩移动的托座几何");
  }
  private static boolean below(Map<String,JsonObject> bones,String name,String parent){
    var seen=new HashSet<String>();while(bones.containsKey(name)&&seen.add(name)){if(name.equals(parent))return true;name=text(bones.get(name),"parent","");}return false;
  }
  static void emit(StudioAttachments.Draft d,Map<String,byte[]> files)throws IOException{
    if(d.stock!=null)files.put(MARKERS+d.id,JSON.toJson(d.stock.travel(d.size)).getBytes(StandardCharsets.UTF_8));
  }
}
