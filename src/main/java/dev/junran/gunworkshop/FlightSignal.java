package dev.junran.gunworkshop;

import dev.junran.gunworkshop.studio.StudioShot;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.registries.*;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.core.UUIDUtil;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Tag only projectiles from opted-in guns; supply origin when a viewer starts tracking one. */
public final class FlightSignal {
  private static final String ORIGIN="WorkshopFlightSource";
  static final TagKey<Item> TAG=TagKey.create(Registries.ITEM,ResourceLocation.fromNamespaceAndPath("junran_gun_workshop",StudioShot.TAG));
  public static void stamp(Entity e,ItemStack gun){if(gun.is(TAG))e.getPersistentData().putString(ORIGIN,BuiltInRegistries.ITEM.getKey(gun.getItem()).toString());}
  public record Track(UUID entity,ResourceLocation gun) implements CustomPacketPayload {
    static final Type<Track> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:flight_source")); public Type<Track> type(){return ID;}
    static final StreamCodec<ByteBuf,Track> CODEC=StreamCodec.composite(UUIDUtil.STREAM_CODEC,Track::entity,ResourceLocation.STREAM_CODEC,Track::gun,Track::new);
  }
  public static void register(IEventBus bus){LaunchableCatalog.register(bus);bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(Track.ID,Track.CODEC,(m,c)->dev.junran.gunworkshop.client.StudioFlightView.receive(c.player().level(),m)));
    NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{if(!(e.getEntity() instanceof ServerPlayer player))return;var target=e.getTarget();if(!(target instanceof net.minecraft.world.entity.projectile.Projectile))return;
      String s=target.getPersistentData().getString(ORIGIN);if(!s.isEmpty()){var id=ResourceLocation.tryParse(s);if(id!=null)PacketDistributor.sendToPlayer(player,new Track(target.getUUID(),id));}});}
}
