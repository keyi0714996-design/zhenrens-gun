package dev.junran.gunworkshop.bridge;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A server-resolved segment. It conveys no client damage or targeting input. */
public record ImportedLaserPulse(int shooter, boolean offhand, long volley, Vec3 start, Vec3 end,
        int color, float width, int duration, boolean impact) implements CustomPacketPayload {
    public static final Type<ImportedLaserPulse> ID =
            new Type<>(ResourceLocation.parse("junran_gun_workshop:imported_laser_pulse"));
    static final StreamCodec<RegistryFriendlyByteBuf,ImportedLaserPulse> CODEC=StreamCodec.of(
        (b,m)->{b.writeVarInt(m.shooter);b.writeBoolean(m.offhand);b.writeVarLong(m.volley);b.writeVec3(m.start);b.writeVec3(m.end);
            b.writeInt(m.color);b.writeFloat(m.width);b.writeByte(m.duration);b.writeBoolean(m.impact);},
        b->new ImportedLaserPulse(b.readVarInt(),b.readBoolean(),b.readVarLong(),b.readVec3(),b.readVec3(),
            b.readInt(),b.readFloat(),b.readUnsignedByte(),b.readBoolean()));
    @Override public Type<ImportedLaserPulse> type(){return ID;}
    public static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,CODEC,
                (pulse,ctx)->dev.junran.gunworkshop.client.ImportedLaserView.receive(ctx.player().level(),pulse)));
    }
}
