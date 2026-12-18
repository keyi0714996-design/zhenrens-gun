package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.attachment.AttachmentDefinition;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.studio.StudioAttachmentBehavior;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Switch for opt-in Workshop laser models. The native renderer still owns the beam. */
public final class WorkshopLaser {
  private WorkshopLaser(){}
  private static final String ON="WorkshopLaserOn";
  private enum Mode { NATIVE, ON, OFF }
  private static final Map<ResourceLocation,Mode> MODES=new ConcurrentHashMap<>();

  private static Mode mode(ResourceLocation id){
    if(id==null||!id.getNamespace().startsWith("ws_")||!id.getPath().matches("[a-z][a-z0-9_]{0,29}"))return Mode.NATIVE;
    return MODES.computeIfAbsent(id,WorkshopLaser::read);
  }
  private static Mode read(ResourceLocation id){
    var mod=ModList.get().getModFileById(id.getNamespace());if(mod==null)return Mode.NATIVE;
    var file=mod.getFile().findResource(StudioAttachmentBehavior.LASER_MARKERS+id.getPath());
    try{
      if(Files.isRegularFile(file)&&Files.size(file)<=3){
        String saved=Files.readString(file);if(saved.equals("on"))return Mode.ON;if(saved.equals("off"))return Mode.OFF;
      }
    }catch(IOException ignored){}
    return Mode.NATIVE;
  }
  public static boolean visible(GunData gun,AttachmentType slot){
    var mode=mode(gun.attachment.id(slot));if(mode==Mode.NATIVE)return true;
    var tag=gun.attachment.getTagIfCompound(slot);return tag!=null&&tag.contains(ON)?tag.getBoolean(ON):mode==Mode.ON;
  }
  private static void toggle(ServerPlayer player,Toggle req){
    if(player.isSpectator()||player.getInventory().selected!=req.selected||!GunItem.isHeldWeapon(player.getMainHandItem()))return;
    var gun=GunData.from(player.getMainHandItem());if(!req.gun.equals(gun.getUuid()))return;
    var slots=AttachmentDefinition.findLaserEmitters(gun).stream().map(e->e.getSlot().getType())
      .filter(s->mode(gun.attachment.id(s))!=Mode.NATIVE).toList();
    if(slots.isEmpty())return;
    boolean next=slots.stream().noneMatch(s->visible(gun,s));
    for(var slot:slots)gun.attachment.getOrCreateTag(slot).putBoolean(ON,next);
    gun.save();player.inventoryMenu.broadcastChanges();
    player.displayClientMessage(Component.translatable(next?"message.junran_gun_workshop.laser_on":"message.junran_gun_workshop.laser_off"),true);
  }
  public static void register(IEventBus bus){
    bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").playToServer(Toggle.ID,Toggle.CODEC,(req,ctx)->{
      if(ctx.player() instanceof ServerPlayer player)toggle(player,req);
    }));
  }
  public record Toggle(int selected,UUID gun) implements CustomPacketPayload {
    public static final Type<Toggle> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","toggle_attachment_lasers"));
    public static final StreamCodec<RegistryFriendlyByteBuf,Toggle> CODEC=StreamCodec.of(
      (buf,req)->{buf.writeVarInt(req.selected);buf.writeUUID(req.gun);},buf->new Toggle(buf.readVarInt(),buf.readUUID()));
    @Override public Type<Toggle> type(){return ID;}
  }
}
