package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.github.mcmodderanchor.simplebedrockmodel.v1.client.handler.FirstPersonRenderHandler;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.render.ParticleRenderer;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.resource.ParticleDefinitionLoader;
import com.github.mcmodderanchor.simplebedrockmodel.v1.particle.runtime.*;
import com.google.gson.*;
import com.atsuishio.superbwarfare.client.renderer.gun.MuzzleParticles;
import com.atsuishio.superbwarfare.resource.gun.DefaultGunResource;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import java.util.function.Supplier;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.junran.gunworkshop.studio.PartEffects;
import dev.junran.gunworkshop.studio.PartEffects.*;
import java.util.*;
import net.minecraft.client.renderer.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import org.joml.Matrix4f;

public final class PartEffectPlayback extends SimpleJsonResourceReloadListener {
  static final Gson JSON=new Gson();
  static Map<ResourceLocation,Map<String,Track>> library=Map.of();
  static final ResourceLocation CHERRY=ResourceLocation.fromNamespaceAndPath("superbwarfare","cherry_blossom");
  static final class Voice { final ParticleEmitterInstance emitter;double age;
    Voice(ParticleEmitterInstance emitter){this.emitter=emitter;} }
  /** Private to one hand/view, or one open editor. No effect is added to a global particle system. */
  public static final class Layer{
    String clip;Object playback;double last=-1;final Map<Integer,Voice> voices=new HashMap<>();
    public void clear(){voices.values().forEach(v->v.emitter.discard());voices.clear();clip=null;playback=null;last=-1;}
    public void sample(Track track,Object token,double frame,boolean first,Supplier<DefaultGunResource> resource,GeoGunModel model,PoseStack pose,MultiBufferSource buffers,int light){
      if(!track.clip().equals(clip)||!Objects.equals(token,playback)||frame+.00001<last)clear();
      clip=track.clip();playback=token;last=frame;int i=-1;
      for(var cue:track.cues()){i++;double age=(frame-cue.frame())/60d;
        var anchor=frame<track.end()&&cue.view().shows(first)&&age>=0&&age<cue.duration()/60d?model.getGlobalTransform(cue.bone()):null;
        if(anchor==null||!anchor.isFinite()){var v=voices.remove(i);if(v!=null)v.emitter.discard();continue;}
        var v=voices.get(i);if(v==null){
          var def=ParticleDefinitionLoader.getInstance().getDefinition(ResourceLocation.parse(cue.effect()));if(def==null)continue;
          var e=new ParticleEmitterInstance(def,new ParticleMolangEnvironment());v=new Voice(e);voices.put(i,v);e.setEmitterTransform(anchor,anchor);
          var id=def.getIdentifier();var nativeFx=MuzzleParticles.INSTANCE;
          if(id.equals(nativeFx.getSmoke())||id.equals(nativeFx.getSparks())||id.equals(nativeFx.getTail())||id.equals(CHERRY))nativeFx.configure(e,resource.get(),id);
          e.tick(0);
        }
        var e=v.emitter;e.setEmitterTransform(anchor,anchor);
        // Integrate elapsed clip time, not wall time or render passes. A paused scrub stays frozen.
        while(v.age+1e-6<age&&!e.isFinished()){double dt=Math.min(1d/30,age-v.age);e.tick((float)dt);v.age+=dt;}
        if(e.getParticleCount()>0)ParticleRenderer.render(e,pose,buffers,light,0,0,0,new Matrix4f());
      }
    }
  }
  private record WorldFrame(Item item,Track track,long run,float frame){}
  private static final class Held{Item item;Map<String,Layer> layers=new HashMap<>();}
  private static final Map<LivingEntity,EnumMap<ItemDisplayContext,Held>> actors=new WeakHashMap<>();
  private static final Map<LivingEntity,EnumMap<ItemDisplayContext,WorldFrame>> world=new WeakHashMap<>();
  public PartEffectPlayback(){super(JSON,PartEffects.DIR);}
  protected void apply(Map<ResourceLocation,JsonElement> all,ResourceManager rm,net.minecraft.util.profiling.ProfilerFiller p){
    var out=new HashMap<ResourceLocation,Map<String,Track>>();all.forEach((id,raw)->{try{
      var tracks=new HashMap<String,Track>();var obj=raw.getAsJsonObject();if(obj.size()>64)throw new IllegalArgumentException();
      for(var e:obj.entrySet()){Track t=JSON.fromJson(e.getValue(),Track.class);if(!e.getKey().equals(t.clip())||t.end()<1||t.end()>3600)throw new IllegalArgumentException();
        PartEffects.check(t.cues(),t.end(),null);tracks.put(t.clip(),t);}
      out.put(id,Map.copyOf(tracks));
    }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().warn("Invalid part effect track {}",id,ex);}});
    actors.clear();world.clear();library=Map.copyOf(out);
  }
  static void resetWorldFrame(LivingEntity holder,ItemDisplayContext view){var map=world.get(holder);if(map!=null)map.remove(view);}
  static void worldFrame(LivingEntity holder,ItemDisplayContext view,ItemStack stack,String clip,long run,float frame){
    var tracks=library.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));var t=tracks==null?null:tracks.get(clip);
    if(t==null){var map=world.get(holder);if(map!=null)map.remove(view);return;}
    world.computeIfAbsent(holder,k->new EnumMap<>(ItemDisplayContext.class)).put(view,new WorldFrame(stack.getItem(),t,run,frame));
  }
  public static void draw(LivingEntity holder,ItemDisplayContext view,ItemStack stack,GeoGunModel model,PoseStack pose,MultiBufferSource b,int light){
    if(holder==null||(!view.firstPerson()&&view!=ItemDisplayContext.THIRD_PERSON_LEFT_HAND&&view!=ItemDisplayContext.THIRD_PERSON_RIGHT_HAND))return;
    var tracks=library.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    if(tracks==null){var map=actors.get(holder);if(map!=null)map.remove(view);return;}
    var h=actors.computeIfAbsent(holder,k->new EnumMap<>(ItemDisplayContext.class)).computeIfAbsent(view,k->new Held());
    if(h.item!=stack.getItem()){h.layers.clear();h.item=stack.getItem();}
    Set<String> seen=new HashSet<>();boolean fp=view.firstPerson();
    EffectRailClock.Sink accept=(lane,name,token,frame)->{Track track=tracks.get(name);if(track==null)return;seen.add(lane);
      h.layers.computeIfAbsent(lane,k->new Layer()).sample(track,token,frame,fp,()->GunResource.compute(stack),model,pose,b,light);};
    if(fp){var hand=ShieldFirstPerson.animationHand();if(hand==null)hand=(view==ItemDisplayContext.FIRST_PERSON_LEFT_HAND)==(holder.getMainArm()==HumanoidArm.LEFT)?InteractionHand.MAIN_HAND:InteractionHand.OFF_HAND;
      var instance=FirstPersonRenderHandler.getActiveAnimationInstance(hand);
      if(!(instance instanceof EquippedClipView overlay&&overlay.workshop$overlayFx(accept))&&instance instanceof EffectRailClock clock)clock.workshop$effectFrames(accept);
    }else{var map=world.get(holder);var f=map==null?null:map.get(view);if(f!=null&&f.item()==stack.getItem())accept.sample("world",f.track.clip(),f.run,f.frame);}
    h.layers.entrySet().removeIf(e->{if(seen.contains(e.getKey()))return false;e.getValue().clear();return true;});
  }
}
