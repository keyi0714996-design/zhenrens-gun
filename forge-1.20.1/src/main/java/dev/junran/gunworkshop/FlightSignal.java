package dev.junran.gunworkshop;

import dev.junran.gunworkshop.studio.StudioShot;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.registries.*;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.core.UUIDUtil;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Tag only projectiles from opted-in guns; supply origin when a viewer starts tracking one. */
public final class FlightSignal {
  private static final String ORIGIN="WorkshopFlightSource";
  static final TagKey<Item> TAG=TagKey.create(Registries.ITEM,new ResourceLocation("junran_gun_workshop",StudioShot.TAG));
  public static void stamp(Entity e,ItemStack gun){if(gun.is(TAG))e.getPersistentData().putString(ORIGIN,BuiltInRegistries.ITEM.getKey(gun.getItem()).toString());}
  public record Track(UUID entity,ResourceLocation gun) implements CustomPacketPayload {
    static final Type<Track> ID=new Type<>(Track.class,new ResourceLocation("junran_gun_workshop:flight_source")); public Type<Track> type(){return ID;}
    static final StreamCodec<Track> CODEC=StreamCodec.composite(ByteBufCodecs.UUID_CODEC,Track::entity,ByteBufCodecs.LOCATION,Track::gun,Track::new);
  }
  public static void register(IEventBus bus){LaunchableCatalog.register(bus);dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(Track.ID,Track.CODEC,(m,c)->dev.junran.gunworkshop.client.StudioFlightView.receive(c.player().level(),m)));
    MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{if(!(e.getEntity() instanceof ServerPlayer player))return;var target=e.getTarget();if(!(target instanceof net.minecraft.world.entity.projectile.Projectile))return;
      String s=target.getPersistentData().getString(ORIGIN);if(!s.isEmpty()){var id=ResourceLocation.tryParse(s);if(id!=null)PacketDistributor.sendToPlayer(player,new Track(target.getUUID(),id));}});}
}
