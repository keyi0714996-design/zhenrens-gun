package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.google.gson.*;
import dev.junran.gunworkshop.studio.HandBinding;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class HandBindingView extends SimpleJsonResourceReloadListener{
  private static final Gson JSON=new Gson();
  static final Map<ResourceLocation,Map<String,HandBinding.Rule>> models=new HashMap<>();
  public HandBindingView(){super(JSON,"workshop_hand_contacts");}
  protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager rm,net.minecraft.util.profiling.ProfilerFiller p){models.clear();data.forEach((id,val)->{try{var entries=val.getAsJsonObject();if(entries.size()>128)throw new IllegalArgumentException();var rules=new TreeMap<String,HandBinding.Rule>();for(var e:entries.entrySet()){
    var r=JSON.fromJson(e.getValue(),HandBinding.Rule.class);if(r==null||!dev.junran.gunworkshop.studio.StudioPalm.HANDS.contains(r.hand())||!e.getKey().startsWith("ws_contact_"))throw new IllegalArgumentException();r.binding().valid(3600);rules.put(e.getKey(),r);}models.put(id,Collections.unmodifiableMap(rules));
    }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid workshop hand contacts {}",id,ex);}});}
  public interface GripSource{Matrix4f frame(HandBinding binding);}
  static Matrix4f base(GeoGunModel model,HandBinding f,GripSource grip){return f.accessory()?(grip==null?null:grip.frame(f)):model.getGlobalTransform(f.part());}
  public static Quaternionf rotation(Matrix4f m){return m.getUnnormalizedRotation(new Quaternionf()).normalize();}
  public static boolean usable(Matrix4f m){return m!=null&&m.isFinite()&&m.determinant3x3()>.0000001f;}
  // Rotate the rendered skin rigidly after the source arm's (often unequal) axis scales.
  // Multiplying a wrist rotation inside that scale shears both the sleeve and the fist.
  public static Matrix4f wrist(Matrix4f raw,Vector3f palm,Quaternionf local){
    if(Math.abs(local.x)+Math.abs(local.y)+Math.abs(local.z)<1e-7f)return raw;
    var rest=rotation(raw);var world=new Quaternionf(rest).mul(local).mul(rest.invert());var keep=raw.transformPosition(new Vector3f(palm));
    var out=new Matrix4f().rotation(world).mul(new Matrix4f(raw).setTranslation(0,0,0));return out.setTranslation(keep.sub(out.transformDirection(new Vector3f(palm))));
  }
  private static Quaternionf orientation(Matrix4f carrier,HandBinding f){var a=f.relative();var tilt=f.angles();return rotation(carrier).mul(new Quaternionf((float)a[0],(float)a[1],(float)a[2],(float)a[3])).rotateXYZ((float)Math.toRadians(tilt[0]),(float)Math.toRadians(tilt[1]),(float)Math.toRadians(tilt[2]));}
  private static Vector3f position(Matrix4f carrier,HandBinding f){var p=f.point();return carrier.transformPosition(new Vector3f((float)p[0],(float)p[1],(float)p[2]));}
  private static Matrix4f solve(Matrix4f raw,Vector3f target,Quaternionf desired,boolean left,float weight){
    Vector3f palm;try{palm=SkinPalm.palm(left);}catch(java.io.IOException ex){return null;}
    var now=rotation(raw);var turn=new Quaternionf(now).slerp(desired,weight).mul(now.invert());var aim=raw.transformPosition(new Vector3f(palm)).lerp(target,weight);
    var out=new Matrix4f().rotation(turn).mul(new Matrix4f(raw).setTranslation(0,0,0));return out.setTranslation(aim.sub(out.transformDirection(palm)));
  }
  public static Matrix4f preview(GeoGunModel model,Matrix4f raw,String hand,HandBinding f,double frame,GripSource grip){var m=base(model,f,grip);float w=(float)f.weight(frame);return w>0&&usable(raw)&&usable(m)?solve(raw,position(m,f),orientation(m,f),"lefthand_pos".equals(hand),w):null;}
  public static Map<HumanoidArm,Matrix4f> apply(ItemStack stack,GeoGunModel model,Map<HumanoidArm,Matrix4f> input,GripSource grip){
    var rules=models.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));EnumMap<HumanoidArm,Matrix4f> result=null;
    // During native crossfades more than one clip may contribute: interpolate only constraints
    // whose gates and targets exist. The original pose supplies the remaining weight.
    for(var side:HumanoidArm.values()){String key=side==HumanoidArm.LEFT?"lefthand_pos":"righthand_pos";var marker=model.getBone(dev.junran.gunworkshop.studio.StudioPalm.skinMarker(key));float mixSkin=marker==null?0:net.minecraft.util.Mth.clamp(marker.xScale-1,0f,1f);
      if(rules==null&&!(mixSkin>0))continue;var raw=input.get(side);if(raw==null)raw=model.getGlobalTransform(key);if(!usable(raw))continue;
      if(mixSkin>0)try{var palm=SkinPalm.palm(side==HumanoidArm.LEFT);var diff=marker.getLocalTransform().getTranslation(new Vector3f()).sub(marker.getBindLocalTransform().getTranslation(new Vector3f())).fma(-mixSkin,palm);
        if(diff.isFinite()){var adjusted=wrist(diff.lengthSquared()>1e-12f?new Matrix4f(raw).translate(diff):raw,palm,rotation(marker.getLocalTransform()));if(adjusted!=raw){raw=adjusted;if(result==null){result=new EnumMap<>(HumanoidArm.class);result.putAll(input);}result.put(side,raw);}}
      }catch(java.io.IOException noSkin){}
      if(rules==null)continue;
      float sum=0;Vector3f aim=null;Quaternionf orientation=null;
      for(var e:rules.entrySet()){var r=e.getValue();if(!r.hand().equals(key))continue;var gate=model.getBone(e.getKey());if(gate==null)continue;
        float weight=net.minecraft.util.Mth.clamp(gate.xScale-1f,0,1);if(!(weight>0))continue;var f=r.binding();
        if(f.accessory()){var id=GunData.from(stack).attachment.id(AttachmentType.GRIP);if(id==null||!f.item().equals(id.toString()))continue;}
        var target=base(model,f,grip);if(!usable(target))continue;var point=position(target,f);var q=orientation(target,f);float mix=weight/(sum+weight);if(aim==null){aim=point;orientation=q;}else{aim.lerp(point,mix);orientation.slerp(q,mix);}sum+=weight;
      }
      if(aim==null)continue;var out=solve(raw,aim,orientation,side==HumanoidArm.LEFT,Math.min(1,sum));if(out==null)continue;
      if(result==null){result=new EnumMap<>(HumanoidArm.class);result.putAll(input);}result.put(side,out);
    }return result==null?input:result;
  }
}
