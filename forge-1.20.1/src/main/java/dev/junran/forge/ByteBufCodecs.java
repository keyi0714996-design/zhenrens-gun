package dev.junran.forge;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.util.UUID;
public final class ByteBufCodecs {
    public static final StreamCodec<net.minecraft.world.item.ItemStack> STACK=StreamCodec.of(FriendlyByteBuf::writeItem,FriendlyByteBuf::readItem);
    public static final StreamCodec<Boolean> BOOL = StreamCodec.of(FriendlyByteBuf::writeBoolean,FriendlyByteBuf::readBoolean);
    public static final StreamCodec<Integer> VAR_INT = StreamCodec.of(FriendlyByteBuf::writeVarInt,FriendlyByteBuf::readVarInt);
    public static final StreamCodec<Long> VAR_LONG = StreamCodec.of(FriendlyByteBuf::writeVarLong,FriendlyByteBuf::readVarLong);
    public static final StreamCodec<Short> SHORT = StreamCodec.of((b,v)->b.writeShort(v),FriendlyByteBuf::readShort);
    public static final StreamCodec<Float> FLOAT = StreamCodec.of(FriendlyByteBuf::writeFloat,FriendlyByteBuf::readFloat);
    public static final StreamCodec<UUID> UUID_CODEC = StreamCodec.of(FriendlyByteBuf::writeUUID,FriendlyByteBuf::readUUID);
    public static final StreamCodec<ResourceLocation> LOCATION = StreamCodec.of(FriendlyByteBuf::writeResourceLocation,FriendlyByteBuf::readResourceLocation);
    public static StreamCodec<String> stringUtf8(int max){return StreamCodec.of((b,s)->b.writeUtf(s,max),b->b.readUtf(max));}
    public static StreamCodec<byte[]> byteArray(int max){return StreamCodec.of((b,s)->{if(s.length>max)throw new IllegalArgumentException("oversize");b.writeByteArray(s);},b->b.readByteArray(max));}
}
