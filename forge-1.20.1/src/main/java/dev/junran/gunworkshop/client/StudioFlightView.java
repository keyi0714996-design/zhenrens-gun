package dev.junran.gunworkshop.client;

import com.google.gson.Gson;
import dev.junran.gunworkshop.FlightSignal;
import dev.junran.gunworkshop.studio.StudioShot;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;

public final class StudioFlightView {
  record Ink(ParticleOptions options,StudioShot.Trail settings){}
  record Active(ResourceLocation gun,int expires){}
  static Map<ResourceLocation,Ink> looks=Map.of();static final Map<UUID,Active> tracks=new LinkedHashMap<>();static Level scene;static int clock;
  public static ParticleOptions options(StudioShot.Trail t){var id=ResourceLocation.tryParse(t.particle);if(id==null)return null;if(t.particle.equals("minecraft:dust")){int c=Integer.parseInt(t.color,16);return new DustParticleOptions(new Vector3f((c>>16)/255f,((c>>8)&255)/255f,(c&255)/255f),t.size);}return BuiltInRegistries.PARTICLE_TYPE.getOptional(id).orElse(null) instanceof SimpleParticleType p?p:null;}
  public static final ResourceManagerReloadListener RELOAD=manager->{var m=new HashMap<ResourceLocation,Ink>();var gson=new Gson();String dir=StudioShot.DIR+"/";manager.listResources(StudioShot.DIR,k->k.getPath().endsWith(".json")).forEach((id,r)->{try(var in=r.openAsReader()){var t=gson.fromJson(in,StudioShot.Trail.class);t.validate();var o=options(t);if(o!=null)m.put(id.withPath(id.getPath().substring(dir.length(),id.getPath().length()-5)),new Ink(o,t));}catch(Exception e){com.mojang.logging.LogUtils.getLogger().warn("Invalid flight effect {}",id,e);}});looks=Map.copyOf(m);};
  static void level(Level l){if(scene!=l){tracks.clear();scene=l;clock=0;}}
  public static void receive(Level l,FlightSignal.Track m){level(l);if(looks.containsKey(m.gun())){if(tracks.size()>=4096)tracks.remove(tracks.keySet().iterator().next());tracks.put(m.entity(),new Active(m.gun(),clock+60));}}
  public static void cleanup(net.minecraftforge.event.TickEvent.ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;level(net.minecraft.client.Minecraft.getInstance().level);if(++clock%20==0)tracks.values().removeIf(a->a.expires<clock);}
  public static void points(Vec3 a,Vec3 b,int steps,Consumer<Vec3> out){if(a.distanceToSqr(b)<1e-8)return;for(int i=0;i<steps;i++)out.accept(a.lerp(b,(i+.5)/steps));}
  public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){
    if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END||tracks.isEmpty())return;
    var world=net.minecraft.client.Minecraft.getInstance().level;
    if(world!=null)for(var entity:world.entitiesForRendering())point(entity);
  }
  private static void point(net.minecraft.world.entity.Entity e){if(!e.level().isClientSide||tracks.isEmpty()||!(e instanceof net.minecraft.world.entity.projectile.Projectile))return;var active=tracks.get(e.getUUID());if(active==null)return;if(active.expires-clock<25)tracks.put(e.getUUID(),new Active(active.gun,clock+60));var ink=looks.get(active.gun);if(ink==null||e.tickCount%ink.settings.every!=0)return;Vec3 a=new Vec3(e.xo,e.yo,e.zo),b=e.position();if(a.distanceToSqr(b)>65536)return;points(a,b,ink.settings.steps,p->e.level().addParticle(ink.options,p.x,p.y,p.z,0,0,0));}
}
