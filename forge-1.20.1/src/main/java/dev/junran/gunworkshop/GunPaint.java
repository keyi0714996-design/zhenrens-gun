package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun_skin.GunSkin;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;

import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import dev.junran.forge.CustomData;
import net.minecraftforge.eventbus.api.IEventBus;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import java.util.UUID;

/** Transparent 64-pixel UV artwork stays with this particular copy of the item. */
public final class GunPaint {
    public static final int SIZE=64, BYTES=SIZE*SIZE*4;
    public static final String SKIN="workshop_custom", ART="workshop_uv_rgba", REV="workshop_art_revision";
    public static boolean supported(ItemStack stack) {
        return stack.getItem() instanceof GunItem && GunSkin.from(GunData.from(stack)).getSkin(SKIN)!=null;
    }
    public record Apply(int slot,String item,String uuid,byte[] pixels) implements CustomPacketPayload {
        static final Type<Apply> TYPE=new Type<>(Apply.class,new ResourceLocation("junran_gun_workshop","paint"));
        public Type<Apply> type(){return TYPE;}
        static final StreamCodec<Apply> CODEC=StreamCodec.composite(
                ByteBufCodecs.VAR_INT,Apply::slot,ByteBufCodecs.stringUtf8(256),Apply::item,
                ByteBufCodecs.stringUtf8(36),Apply::uuid,ByteBufCodecs.byteArray(BYTES),Apply::pixels,Apply::new);
    }
    public static void register(IEventBus bus) {
        dev.junran.forge.RegisterPayloadHandlersEvent.setup(PaintTransfer::register);
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Apply.TYPE,Apply.CODEC,(msg,ctx)->{
            var player=ctx.player();
            var stack=dev.junran.gunworkshop.DualPistols.edit(player);
            if(msg.pixels.length!=BYTES || player.getInventory().selected!=msg.slot || !supported(stack))return;
            var gun=GunData.from(stack);
            if(!gun.id.equals(msg.item) || !String.valueOf(gun.getUuid()).equals(msg.uuid))return;
            CustomData.update(stack,tag->{
                tag.remove(PaintTransfer.HD);tag.putByteArray(ART,msg.pixels);tag.putUUID(REV,UUID.randomUUID());
            });
            gun.skinId.set(SKIN);
        }));
    }
}
