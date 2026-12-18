package dev.junran.gunworkshop;

import net.minecraft.network.FriendlyByteBuf;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.IEventBus;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Server-confirmed amount, never the pre-block incoming damage. */
record ShieldPayment(float points) implements CustomPacketPayload {
    static final Type<ShieldPayment> ID=new Type<>(ShieldPayment.class,new ResourceLocation("junran_gun_workshop:shield_payment"));
    public Type<ShieldPayment> type(){return ID;}
    static void notify(ServerPlayer p,float amount){
        if(FastRun.available()&&amount>0&&Float.isFinite(amount))PacketDistributor.sendToPlayer(p,new ShieldPayment(amount));
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,
            StreamCodec.<ShieldPayment>of((b,m)->b.writeFloat(m.points),b->new ShieldPayment(b.readFloat())),
            (m,c)->dev.junran.projectiles.client.SharedStamina.block(c.player(),m.points)));
    }
}
