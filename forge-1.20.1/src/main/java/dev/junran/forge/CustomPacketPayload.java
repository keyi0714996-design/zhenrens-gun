package dev.junran.forge;
import net.minecraft.resources.ResourceLocation;
public interface CustomPacketPayload {
    record Type<T>(Class<T> packet, ResourceLocation id) {}
    Type<?> type();
}
