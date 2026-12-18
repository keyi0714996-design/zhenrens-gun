package dev.junran.gunworkshop;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-confirmed amount, never the pre-block incoming damage. */
record ShieldPayment(float points) implements CustomPacketPayload {
    static final Type<ShieldPayment> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:shield_payment"));
    public Type<ShieldPayment> type(){return ID;}
    static void notify(ServerPlayer p,float amount){
        if(FastRun.available()&&amount>0&&Float.isFinite(amount))PacketDistributor.sendToPlayer(p,new ShieldPayment(amount));
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,
            StreamCodec.<RegistryFriendlyByteBuf,ShieldPayment>of((b,m)->b.writeFloat(m.points),b->new ShieldPayment(b.readFloat())),
            (m,c)->dev.junran.projectiles.client.SharedStamina.block(c.player(),m.points)));
    }
}
