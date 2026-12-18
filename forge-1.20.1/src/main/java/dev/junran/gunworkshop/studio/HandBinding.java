package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

/** A contact is in the selected bone's local coordinate frame, not in the camera or player's frame. */
public record HandBinding(String part,String face,String item,String asset,double[] point,double[] relative,
                          double[] angles,int from,int to,int fade){
  public record Rule(String hand,HandBinding binding){}
  public boolean accessory(){return item!=null&&!item.isEmpty();}
  static boolean vec(double[] a,int n,double max){return a!=null&&a.length==n&&Arrays.stream(a).allMatch(x->Double.isFinite(x)&&Math.abs(x)<=max);}
  public void valid(int end)throws IOException{
    if(part==null||part.isBlank()||part.length()>192||MechanismLibrary.reserved(part)||part.startsWith("ws_contact_")||face==null||face.isBlank()||item==null||asset==null
      ||accessory()&&(ResourceLocation.tryParse(item)==null||ResourceLocation.tryParse(asset)==null)||!accessory()&&!asset.isEmpty()
      ||!vec(point,3,128)||!vec(angles,3,180)||!vec(relative,4,1.001)||Math.abs(Arrays.stream(relative).map(x->x*x).sum()-1)>.005
      ||from<0||to<from||to>end||fade<1||fade>120)throw new IOException("握点的目标、角度或抓放帧无效");
  }
  public double weight(double frame){return net.minecraft.util.Mth.clamp(Math.min(1+(frame-from)/fade,1+(to-frame)/fade),0,1);}
  public HandBinding span(int a,int b,int blend,double[] rot){return new HandBinding(part,face,item,asset,point,relative,rot,a,b,blend);}
  static void check(StudioMotion.Clip c,List<String> names)throws IOException{
    if(c.follows==null||c.follows.size()>2||!StudioPalm.HANDS.containsAll(c.follows.keySet()))throw new IOException("随动握点的侧别无效");
    for(var k:c.follows.entrySet()){var b=k.getValue();if(b==null)throw new IOException("缺少随动握点");b.valid(c.end);
      if(!names.contains(b.accessory()?"grip_pos":b.part))throw new IOException("缺少握点所在的结构："+(b.accessory()?"grip_pos":b.part));}
  }
  /** Animate a geometry-free control using the original SBW clip clock, including native blends. */
  public static Map<String,Rule> bake(JsonObject geo,JsonObject clips,StudioMotion.Book book)throws IOException{
    var out=new TreeMap<String,Rule>();if(book==null)return out;
    var bones=arr(arr(geo,"minecraft:geometry").get(0).getAsJsonObject(),"bones");var names=new HashSet<String>();for(var v:bones)names.add(text(v.getAsJsonObject(),"name",""));
    for(var clip:book.clips)for(var entry:clip.follows.entrySet()){
      String hand=entry.getKey(),gate="ws_contact_"+(hand.equals("lefthand_pos")?"l_":"r_")+clip.id;var b=entry.getValue();b.valid(clip.end);
      if(!names.add(gate)||clips.entrySet().stream().anyMatch(e->{var t=e.getValue().getAsJsonObject().getAsJsonObject("bones");return t!=null&&t.has(gate);}))throw new IOException("随动握点控制骨重名："+gate);
      bones.add(obj("name",gate,"parent",hand,"pivot",new int[3]));
      var curve=new JsonObject();var frames=new TreeSet<Integer>(List.of(0,Math.max(0,b.from-b.fade),b.from,b.to,Math.min(clip.end,b.to+b.fade),clip.end));
      for(int f:frames)curve.add(StudioMotion.seconds(f),JSON.toJsonTree(new double[]{1+b.weight(f),1,1}));
      clips.getAsJsonObject(clip.name()).getAsJsonObject("bones").add(gate,obj("scale",curve));out.put(gate,new Rule(hand,b));
    }return out;
  }
  static void allowGrips(Map<String,Rule> rules,JsonObject gun){var ids=new TreeSet<String>();for(var r:rules.values())if(r.binding.accessory())ids.add(r.binding.item);if(ids.isEmpty())return;
    var allowed=gun.has("AvailableAttachments")?gun.getAsJsonObject("AvailableAttachments"):new JsonObject();if(allowed.has("Grip"))for(var id:allowed.getAsJsonArray("Grip"))ids.add(id.getAsString());allowed.add("Grip",JSON.toJsonTree(ids));gun.add("AvailableAttachments",allowed);}
}
