package dev.junran.forge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
public final class Vectors {
    public static void write(FriendlyByteBuf b,Vec3 v){b.writeDouble(v.x);b.writeDouble(v.y);b.writeDouble(v.z);}
    public static Vec3 read(FriendlyByteBuf b){return new Vec3(b.readDouble(),b.readDouble(),b.readDouble());}
}
