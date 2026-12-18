package dev.junran.gunworkshop.bridge;

import net.minecraft.network.FriendlyByteBuf;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** A server-resolved segment. It conveys no client damage or targeting input. */
public record ImportedLaserPulse(int shooter, boolean offhand, long volley, Vec3 start, Vec3 end,
        int color, float width, int duration, boolean impact) implements CustomPacketPayload {
    public static final Type<ImportedLaserPulse> ID =
            new Type<>(ImportedLaserPulse.class,new ResourceLocation("junran_gun_workshop:imported_laser_pulse"));
    static final StreamCodec<ImportedLaserPulse> CODEC=StreamCodec.of(
        (b,m)->{b.writeVarInt(m.shooter);b.writeBoolean(m.offhand);b.writeVarLong(m.volley);dev.junran.forge.Vectors.write(b,m.start);dev.junran.forge.Vectors.write(b,m.end);
            b.writeInt(m.color);b.writeFloat(m.width);b.writeByte(m.duration);b.writeBoolean(m.impact);},
        b->new ImportedLaserPulse(b.readVarInt(),b.readBoolean(),b.readVarLong(),dev.junran.forge.Vectors.read(b),dev.junran.forge.Vectors.read(b),
            b.readInt(),b.readFloat(),b.readUnsignedByte(),b.readBoolean()));
    @Override public Type<ImportedLaserPulse> type(){return ID;}
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,CODEC,
                (pulse,ctx)->dev.junran.gunworkshop.client.ImportedLaserView.receive(ctx.player().level(),pulse)));
    }
}
