package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.charm.*;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.google.gson.*;
import dev.junran.gunworkshop.studio.StudioMotion.Pendant;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Instance-local motion; the original authored bone rotation is restored after the mesh draw. */
public final class StudioPendants extends SimpleJsonResourceReloadListener {
  static final Map<ResourceLocation,Map<String,Pendant>> definitions=new HashMap<>();
  private record Lane(Item item,ItemDisplayContext view,String bone){}
  private record Held(ItemStack stack,Swing swing){}
  private static final Map<LivingEntity,Map<Lane,Held>> actors=new WeakHashMap<>();
  public StudioPendants(){super(new Gson(),"workshop_pendants");}
  protected void apply(Map<ResourceLocation,JsonElement> resources,ResourceManager rm,net.minecraft.util.profiling.ProfilerFiller p){
    definitions.clear();actors.clear();
    resources.forEach((id,raw)->{try{
      var entries=raw.getAsJsonObject().entrySet();if(entries.size()>16)throw new IllegalArgumentException();
      var valid=new TreeMap<String,Pendant>();
      for(var e:entries){var v=new Gson().fromJson(e.getValue(),Pendant.class);
        if(v==null||!v.valid()||e.getKey().isBlank())throw new IllegalArgumentException();valid.put(e.getKey(),v);}
      definitions.put(id,Map.copyOf(valid));
    }catch(RuntimeException e){com.mojang.logging.LogUtils.getLogger().warn("Invalid workshop pendant definition {}",id);}});
  }
  public static final class Swing {
    final CharmSolver solver=new CharmSolver();
    final CharmParams params=new CharmParams();final CharmFrame frame=new CharmFrame();
    final Vector3f anchor=new Vector3f();final Vector3d previous=new Vector3d();
    static final double STEP=1d/120;
    double last=Double.NaN,simulation;float accumulated,angle;
    public float angle(){return angle;}
    public Swing(Pendant def){params.length=.075f;params.applyFrequency(2.6);params.damping=(float)def.damping();
      params.setMaxAngleDegrees(def.limit());params.setMaxAngleFreeDegrees(def.limit());
      frame.gravity.set(0,-1,0);frame.sideAxis.set(1,0,0);}
    public float step(double seconds,Vector3d pivot,Vector3f direction,Pendant def){
      double dt=seconds-last;
      if(!Double.isFinite(dt)||dt<0||dt>.35||previous.distanceSquared(pivot)>1){
        previous.set(pivot);accumulated=angle=0;simulation=last=seconds;anchor.zero();
        solver.reset(anchor,frame.gravity,params.length);return 0;
      }
      if(dt<=0)return angle;
      var delta=new Vector3d(pivot).sub(previous);
      float pos=accumulated+(float)(delta.x*direction.x+delta.y*direction.y+delta.z*direction.z);
      while(simulation+STEP<=seconds+1e-8){
        simulation+=STEP;float t=(float)net.minecraft.util.Mth.clamp((simulation-last)/dt,0,1);
        anchor.z=accumulated+(pos-accumulated)*t;solver.update(anchor,frame,params,(float)STEP);
      }
      previous.set(pivot);last=seconds;accumulated=pos;var r=solver.getRope();
      angle=(float)net.minecraft.util.Mth.clamp(Math.atan2(r.z,-r.y),-Math.toRadians(def.limit()),Math.toRadians(def.limit()));
      return angle;
    }
  }
  public static void pose(GeoGunModel model,String name,Pendant def,Swing state,double seconds,Vector3d origin,Quaternionf rotation,Vector3f offset,List<Runnable> restore){
    var b=model.getBone(name);if(b==null)return;
    var transform=model.getGlobalTransform(name);if(transform==null)return;
    var pivot=transform.getTranslation(new Vector3f()).add(offset).rotate(rotation);
    var axis="Z".equals(def.axis())?new Vector3f(1,0,0):new Vector3f(0,0,1);
    transform.transformDirection(axis);if(axis.lengthSquared()<1e-9)return;axis.normalize().rotate(rotation);
    float a=state.step(seconds,new Vector3d(origin).add(pivot.x,pivot.y,pivot.z),axis,def);
    var old=new Quaternionf(b.rotation);restore.add(()->b.rotation.set(old));
    if("Z".equals(def.axis()))b.rotation.rotateZ(a);else b.rotation.rotateX(-a);
  }
  public static void render(GeoGunModel model,LivingEntity actor,ItemStack stack,ItemDisplayContext view,float partial,Runnable draw){
    var defs=definitions.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    if(actor==null||defs==null||defs.isEmpty()||!(view.firstPerson()||view==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||view==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)){draw.run();return;}
    var active=actors.computeIfAbsent(actor,k->new HashMap<>());
    active.keySet().removeIf(k->k.view()==view&&k.item()!=stack.getItem());
    var origin=actor.getPosition(partial);var pos=new Vector3d(origin.x,origin.y,origin.z);
    var rot=new Quaternionf().rotateY((float)Math.toRadians(-actor.getViewYRot(partial))).rotateX((float)Math.toRadians(actor.getViewXRot(partial)));
    double seconds=(actor.tickCount+net.minecraft.util.Mth.clamp((double)partial,0,1))/20;
    var restore=new ArrayList<Runnable>();
    try{for(var e:defs.entrySet()){
      var key=new Lane(stack.getItem(),view,e.getKey());var h=active.get(key);
      if(h==null||h.stack()!=stack){h=new Held(stack,new Swing(e.getValue()));active.put(key,h);}
      pose(model,e.getKey(),e.getValue(),h.swing(),seconds,pos,rot,new Vector3f(.18f,0,.35f),restore);}
      draw.run();
    }finally{for(int i=restore.size()-1;i>=0;i--)restore.get(i).run();}
  }
}
