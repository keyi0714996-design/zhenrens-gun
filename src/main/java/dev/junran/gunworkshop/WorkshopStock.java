package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.google.gson.Gson;
import dev.junran.gunworkshop.studio.StudioStock;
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
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Selected extension belongs to the installed stock's slot, independently of rail offset. */
public final class WorkshopStock {
  private WorkshopStock(){}
  private static final String STAGE="WorkshopStockStage";
  private static final Gson JSON=new Gson();
  private static final Map<ResourceLocation,Optional<StudioStock.Travel>> SPECS=new ConcurrentHashMap<>();
  public static StudioStock.Travel spec(ItemStack stack){return spec(GunData.from(stack).attachment.id(AttachmentType.STOCK));}
  public static StudioStock.Travel spec(ResourceLocation id){
    if(id==null||!id.getNamespace().startsWith("ws_")||!id.getPath().matches("[a-z][a-z0-9_]{0,29}"))return null;
    return SPECS.computeIfAbsent(id,WorkshopStock::read).orElse(null);
  }
  private static Optional<StudioStock.Travel> read(ResourceLocation id){
    var mod=ModList.get().getModFileById(id.getNamespace());if(mod==null)return Optional.empty();
    var file=mod.getFile().findResource(StudioStock.MARKERS+id.getPath());
    try{
      if(Files.isRegularFile(file)&&Files.size(file)<=4096){var s=JSON.fromJson(Files.readString(file),StudioStock.Travel.class);if(s!=null&&s.valid())return Optional.of(s);}
    }catch(IOException|RuntimeException ignored){}
    return Optional.empty();
  }
  public static int stage(GunData gun,StudioStock.Travel spec){
    var tag=gun.attachment.getTagIfCompound(AttachmentType.STOCK);
    return tag==null||!tag.contains(STAGE)?spec.initial():Math.clamp(tag.getInt(STAGE),0,spec.stops()-1);
  }
  private static void cycle(ServerPlayer player,Cycle msg){
    if(player.isSpectator()||player.getInventory().selected!=msg.selected||!GunItem.isHeldWeapon(player.getMainHandItem()))return;
    var gun=GunData.from(player.getMainHandItem());if(!msg.gun.equals(gun.getUuid()))return;
    var spec=spec(gun.attachment.id(AttachmentType.STOCK));if(spec==null)return;
    int next=(stage(gun,spec)+1)%spec.stops();
    gun.attachment.getOrCreateTag(AttachmentType.STOCK).putInt(STAGE,next);
    gun.save();player.inventoryMenu.broadcastChanges();
    player.displayClientMessage(Component.translatable("message.junran_gun_workshop.stock_stage",next+1,spec.stops()),true);
  }
  public static void register(IEventBus bus){bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1").playToServer(Cycle.ID,Cycle.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer player)cycle(player,m);}));}
  public record Cycle(int selected,UUID gun) implements CustomPacketPayload {
    public static final Type<Cycle> ID=new Type<>(ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","cycle_attachment_stock"));
    public static final StreamCodec<RegistryFriendlyByteBuf,Cycle> CODEC=StreamCodec.of((b,m)->{b.writeVarInt(m.selected);b.writeUUID(m.gun);},b->new Cycle(b.readVarInt(),b.readUUID()));
    @Override public Type<Cycle> type(){return ID;}
  }
}
