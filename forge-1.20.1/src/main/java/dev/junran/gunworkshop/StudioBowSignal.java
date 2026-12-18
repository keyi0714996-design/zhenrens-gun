package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.core.registries.Registries;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Cosmetic bow tension for observers. This channel cannot shoot, reload, change ammo or set power. */
public final class StudioBowSignal {
  private StudioBowSignal(){}
  public static final TagKey<Item> BOW=TagKey.create(Registries.ITEM,new ResourceLocation("junran_gun_workshop:handling/bow"));
  public static boolean usesTension(ItemStack stack){return stack.is(BOW)||GunHandling.worldFamily(stack)==GunHandling.BOW;}
  record Held(ItemStack stack,int slot,long start,int limit){}
  static final Map<ServerPlayer,Held> active=new WeakHashMap<>();
  record Seen(Item item,long start,int limit){}
  static final Map<LivingEntity,Seen> seen=new WeakHashMap<>();
  public record Pull(boolean on) implements CustomPacketPayload {
    static final Type<Pull> ID=new Type<>(Pull.class,new ResourceLocation("junran_gun_workshop:bow_pull"));public Type<Pull> type(){return ID;}
  }
  public record Stop(int limit) implements CustomPacketPayload {
    static final Type<Stop> ID=new Type<>(Stop.class,new ResourceLocation("junran_gun_workshop:bow_draw_stop"));public Type<Stop> type(){return ID;}
  }
  public record Tension(int entity,long start,ResourceLocation item,int limit) implements CustomPacketPayload {
    static final Type<Tension> ID=new Type<>(Tension.class,new ResourceLocation("junran_gun_workshop:bow_tension"));public Type<Tension> type(){return ID;}
    static final StreamCodec<Tension> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Tension::entity,ByteBufCodecs.VAR_LONG,Tension::start,ByteBufCodecs.LOCATION,Tension::item,ByteBufCodecs.VAR_INT,Tension::limit,Tension::new);
  }
  static Tension message(ServerPlayer player,Held held){return new Tension(player.getId(),held==null?-1:held.start,net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held==null?Items.AIR:held.stack.getItem()),held==null?10:held.limit);}
  public static float remote(LivingEntity actor, ItemStack stack,float partial,int duration){var s=seen.get(actor);return s==null||s.item!=stack.getItem()?-1:net.minecraft.util.Mth.clamp((actor.level().getGameTime()-s.start+partial)/Math.max(1,duration),0,s.limit/10f);}
  static void stop(ServerPlayer p){if(active.remove(p)!=null)PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,message(p,null));}
  public static void register(IEventBus bus){dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent ev)->{
    var r=ev.registrar("1");r.playToServer(Pull.ID,ByteBufCodecs.BOOL.map(Pull::new,Pull::on),(m,c)->{
      if(!(c.player() instanceof ServerPlayer p))return;if(!m.on){stop(p);return;}var s=p.getMainHandItem();if(active.containsKey(p)||!p.isAlive()||p.isSpectator()||!(s.getItem() instanceof GunItem)||!usesTension(s))return;
      var d=GunData.from(s);if(d.reloading()||d.selectedFireModeInfo().chargeConfig()==null||!d.hasEnoughAmmoToShoot(p))return;
      var h=new Held(s,p.getInventory().selected,p.level().getGameTime(),10);active.put(p,h);PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,message(p,h));});
    r.playToServer(Stop.ID,ByteBufCodecs.VAR_INT.map(Stop::new,Stop::limit),(m,c)->{
      if(!(c.player() instanceof ServerPlayer p)||m.limit<5||m.limit>10)return;
      var h=active.get(p);
      if(h==null||h.limit==m.limit||h.slot!=p.getInventory().selected||h.stack!=p.getMainHandItem()||!dev.junran.projectiles.BowShaftRules.bocek(h.stack))return;
      var next=new Held(h.stack,h.slot,h.start,m.limit);active.put(p,next);PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,message(p,next));
    });
    r.playToClient(Tension.ID,Tension.CODEC,(m,c)->{if(c.player().level().getEntity(m.entity) instanceof LivingEntity e){if(m.start<0)seen.remove(e);else seen.put(e,new Seen(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(m.item),m.start,m.limit));}});
    });MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{if(e.getEntity() instanceof ServerPlayer viewer&&e.getTarget() instanceof ServerPlayer subject){var h=active.get(subject);if(h!=null)PacketDistributor.sendToPlayer(viewer,message(subject,h));}});
    MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;if(e.player instanceof ServerPlayer p){var h=active.get(p);if(h!=null&&(h.stack!=p.getMainHandItem()||h.slot!=p.getInventory().selected||!p.isAlive()||p.isSpectator()||GunData.from(h.stack).reloading()||WorkshopShot.time(h.stack)>=h.start))stop(p);}});
  }
}
