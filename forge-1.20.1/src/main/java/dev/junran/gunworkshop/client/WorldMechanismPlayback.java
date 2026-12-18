package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import com.google.gson.*;
import com.maydaymemory.mae.basic.*;
import com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender;
import dev.junran.gunworkshop.WorkshopShot;
import dev.junran.gunworkshop.studio.WorldMechanism;
import dev.junran.gunworkshop.studio.WorldMechanism.Rule;
import dev.junran.projectiles.client.IterativeGunPose;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Applies authored channels after SBW poses the held model and before attachment transforms. SBW
 * resets the shared item mesh at the end of renderModel. Evaluators never mutate the FP instance. */
public final class WorldMechanismPlayback extends SimpleJsonResourceReloadListener {
  private static final Map<ResourceLocation,Map<String,Rule>> defs=new HashMap<>();
  private static final Map<GeoGunModel,TreeModelInstance> samples=new WeakHashMap<>();
  private record Lane(Item item, String slot,int since){}
  private static final Map<LivingEntity,EnumMap<ItemDisplayContext,Lane>> clocks=new WeakHashMap<>();
  private static final Map<LivingEntity,EnumMap<ItemDisplayContext,ShotTime>> shots=new WeakHashMap<>();
  private static final class ShotTime {
    final Item item;final long stamp;final int tick;final float origin;float last;
    ShotTime(Item item,long stamp,int tick,float origin){this.item=item;this.stamp=stamp;this.tick=tick;this.origin=origin;last=-1;}
    float sample(int now,float partial){return last=Math.max(last,origin+((long)now-tick+partial)*3);}
  }
  /** Use the replicated shot timestamp only to establish the starting age. Later time packets
   * must not rewind the same clip. Keep independent clocks for the two held models. */
  private static float shotAge(LivingEntity entity,ItemDisplayContext view,ItemStack stack,float partial){
    long stamp=WorkshopShot.time(stack);if(stamp==Long.MIN_VALUE)return -1;
    var lanes=shots.computeIfAbsent(entity,k->new EnumMap<>(ItemDisplayContext.class));var s=lanes.get(view);
    if(s==null||s.stamp!=stamp||s.item!=stack.getItem()||entity.tickCount<s.tick){
      s=new ShotTime(stack.getItem(),stamp,entity.tickCount,Math.max(0,entity.level().getGameTime()-stamp)*3f);lanes.put(view,s);
    }
    return s.sample(entity.tickCount,partial);
  }
  private static final Gson json=new Gson();
  private static final SimpleEulerAdditiveBlender BLEND=new SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
  public WorldMechanismPlayback(){super(json,"workshop_mechanisms");}
  protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager resources,net.minecraft.util.profiling.ProfilerFiller profiler){
    defs.clear();samples.clear();clocks.clear();shots.clear();
    data.forEach((id,raw)->{try{var rules=new HashMap<String,Rule>();for(var pair:raw.getAsJsonObject().entrySet()){
      var r=json.fromJson(pair.getValue(),Rule.class);
      if(!WorldMechanism.SLOTS.contains(pair.getKey())||r.clip()==null||r.clip().isBlank()||r.end()<1||r.end()>3600||r.channels()==null||r.channels().size()>4096||r.channels().entrySet().stream().anyMatch(e->e.getKey().isBlank()||e.getValue()==null||e.getValue()<1||e.getValue()>7))throw new IllegalArgumentException();
      rules.put(pair.getKey(),r);
    }if(!rules.isEmpty())defs.put(id,Map.copyOf(rules));}catch(RuntimeException ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid third-person mechanism {}",id,ex);}});
  }
  private static boolean world(ItemDisplayContext v){return v==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||v==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;}
  private static Map<String,Rule> rules(ItemStack s){return defs.get(BuiltInRegistries.ITEM.getKey(s.getItem()));}
  public static boolean detailed(ItemStack s,ItemDisplayContext v){return world(v)&&rules(s)!=null;}
  public static boolean managed(ItemStack stack,String clip){var rules=rules(stack);return rules!=null&&rules.values().stream().anyMatch(r->r.clip().equals(clip)&&!Boolean.TRUE.equals(r.effectsOnly()));}
  /** Sample the held mechanism without importing the source clip's first-person root motion. */
  public static Vector3f contact(ItemStack stack,GeoGunModel geo,String slot,String bone,float phase){
    var rules=rules(stack);if(rules==null)return null;
    var rule=rules.get(slot);if(rule==null||!rule.channels().containsKey(bone))return null;
    var tracks=clips(stack);int index=geo.getIndex(bone),root=geo.getIndex("root");
    if(tracks==null||index<0||root<0)return null;
    for(var clip:tracks)if(rule.clip().equals(clip.getName())){
      var sample=samples.computeIfAbsent(geo,g->g.getBaseModel().createInstance());
      sample.applyPose(BLEND.blend(geo.getBindPose(),clip.evaluate(Mth.clamp(phase,0,1)*rule.end()/60f)));
      var point=sample.getGlobalTransform(index).getTranslation(new Vector3f());
      new Matrix4f(geo.getBindGlobalTransform("root")).mul(new Matrix4f(sample.getGlobalTransform(root)).invert()).transformPosition(point);
      return point.isFinite()?point:null;
    }
    return null;
  }
  private static List<com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation> clips(ItemStack stack){
    var path=GunResource.compute(stack).getModel().animation;
    return path==null?null:GunModelReloadListener.INSTANCE.getAnimation(path);
  }
  public static void draw(ItemStack stack,GeoGunModel geo,ItemDisplayContext view,LivingEntity holder,float partial){
    if(holder==null||!world(view))return;PartEffectPlayback.resetWorldFrame(holder,view);var rules=rules(stack);if(rules==null)return;
    var data=GunData.from(stack);String slot="Idle";float progress=-1,elapsed=-1;
    float charge=rules.containsKey("Charge")&&dev.junran.gunworkshop.StudioBowSignal.usesTension(stack)?StudioBowInput.progress(holder,stack,data,partial):-1;
    boolean bocek=dev.junran.gunworkshop.GunHandling.nativeBow(stack)&&rules.containsKey("Charge");
    if(bocek)charge=data.reloading()?-1:dev.junran.projectiles.client.BocekPose.renderPhase(holder,stack,charge);
    if(charge>=0){slot="Charge";progress=charge;}
    else if(data.reloading()){
      if(data.reload.stage()!=0){var stage=IterativeGunPose.sample(data,partial);if(stage==null)return;
        slot=switch(data.reload.stage()){case 1->data.reload.prepareLoadTimer.get()>0?"PrepareLoad":"Prepare";case 2->"Iterative";default->"Finish";};progress=stage.phase();
      }else{slot=data.reload.empty()?"ReloadEmpty":"ReloadNormal";progress=dev.junran.gunworkshop.client.ReloadViewClock.progress(holder,data,partial);}
    }else if(data.bolt.actionTimer.get()>0){slot="Bolt";progress=Mth.lerp(partial,data.bolt.previousProgress(),data.bolt.currentProgress());}
    else{
      var fire=rules.get("Fire");float age=fire==null?-1:shotAge(holder,view,stack,partial);
      if(fire!=null&&age>=0&&age<fire.end()){slot="Fire";elapsed=age;}
      else if(data.holdOpen.get()&&rules.containsKey("HoldOpen"))slot="HoldOpen";
      else if(holder.isSprinting()&&rules.containsKey("Sprint"))slot="Sprint";
    }
    if(managed(stack,"animation.rpg.reload")){
      var projectile=geo.getBone("projectile");
      if(projectile!=null)projectile.visible=data.reloading()||data.ammo.get()>0;
      if(!data.reloading()&&data.ammo.get()<=0)slot="HoldOpen";
    }
    if(bocek && geo.getBone("arrow")!=null && geo.getBone("arrow2")!=null){
      // The authored spare travels to the string, then returns to the rack at 0.35s.
      geo.getBone("arrow").visible=data.reloading()?progress>=.875f:data.ammo.get()>0;
      geo.getBone("arrow2").visible=data.reloading()||data.ammo.get()>0;
    }
    var lanes=clocks.computeIfAbsent(holder,x->new EnumMap<>(ItemDisplayContext.class));var lane=lanes.get(view);
    if(lane==null||lane.item()!=stack.getItem()||!lane.slot().equals(slot)||lane.since()>holder.tickCount){lane=new Lane(stack.getItem(),slot,holder.tickCount);lanes.put(view,lane);}
    var rule=rules.get(slot);if(rule==null)return;
    float frame=progress>=0?Mth.clamp(progress,0,1)*rule.end():elapsed>=0?elapsed:(holder.tickCount-lane.since()+partial)*3;
    if(progress<0&&elapsed<0&&rule.loop())frame%=rule.end();
    PartEffectPlayback.worldFrame(holder,view,stack,rule.clip(),slot.equals("Fire")?WorkshopShot.time(stack):lane.since(),frame);
    if(rule.channels().isEmpty())return;
    var tracks=clips(stack);if(tracks==null)return;
    for(var anim:tracks)if(rule.clip().equals(anim.getName())){
      var sample=samples.computeIfAbsent(geo,g->g.getBaseModel().createInstance());
      applyKeys(geo,sample,rule,anim.evaluate(Mth.clamp(frame,0,rule.end())/60f));return;
    }
  }
  /** Same axis mask and bind pose on the author's private preview tree and on the published model. */
  public static void applyKeys(GeoGunModel geo,TreeModelInstance sample,Rule rule,com.maydaymemory.mae.basic.Pose offsets){
      sample.applyPose(BLEND.blend(geo.getBindPose(),offsets));
      for(var track:rule.channels().entrySet()){
        var to=geo.getBone(track.getKey());if(to==null)continue;var from=sample.getBone(to.index());int mask=track.getValue();
        if((mask&1)!=0){to.x=from.x;to.y=from.y;to.z=from.z;}
        if((mask&2)!=0){to.rotation.set(from.rotation);to.rotationInEuler.set(from.rotationInEuler);}
        if((mask&4)!=0){to.xScale=from.xScale;to.yScale=from.yScale;to.zScale=from.zScale;}
      }
  }
}
