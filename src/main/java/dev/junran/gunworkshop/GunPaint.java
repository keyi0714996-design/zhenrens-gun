package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun_skin.GunSkin;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.UUID;

/** Transparent 64-pixel UV artwork stays with this particular copy of the item. */
public final class GunPaint {
    public static final int SIZE=64, BYTES=SIZE*SIZE*4;
    public static final String SKIN="workshop_custom", ART="workshop_uv_rgba", REV="workshop_art_revision";
    public static boolean supported(ItemStack stack) {
        return stack.getItem() instanceof GunItem && GunSkin.from(GunData.from(stack)).getSkin(SKIN)!=null;
    }
    public record Apply(int slot,String item,String uuid,byte[] pixels) implements CustomPacketPayload {
        static final Type<Apply> TYPE=new Type<>(ResourceLocation.fromNamespaceAndPath("junran_gun_workshop","paint"));
        public Type<Apply> type(){return TYPE;}
        static final StreamCodec<ByteBuf,Apply> CODEC=StreamCodec.composite(
                ByteBufCodecs.VAR_INT,Apply::slot,ByteBufCodecs.stringUtf8(256),Apply::item,
                ByteBufCodecs.stringUtf8(36),Apply::uuid,ByteBufCodecs.byteArray(BYTES),Apply::pixels,Apply::new);
    }
    public static void register(IEventBus bus) {
        bus.addListener(PaintTransfer::register);
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Apply.TYPE,Apply.CODEC,(msg,ctx)->{
            var player=ctx.player();
            var stack=dev.junran.gunworkshop.DualPistols.edit(player);
            if(msg.pixels.length!=BYTES || player.getInventory().selected!=msg.slot || !supported(stack))return;
            var gun=GunData.from(stack);
            if(!gun.id.equals(msg.item) || !String.valueOf(gun.getUuid()).equals(msg.uuid))return;
            CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{
                tag.remove(PaintTransfer.HD);tag.putByteArray(ART,msg.pixels);tag.putUUID(REV,UUID.randomUUID());
            });
            gun.skinId.set(SKIN);
        }));
    }
}
