package dev.junran.forge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import static net.minecraftforge.network.PacketDistributor.*;
public final class PacketDistributor {
    static final String VERSION="forge-1";
    static final SimpleChannel CHANNEL=NetworkRegistry.newSimpleChannel(new ResourceLocation("junran_gun_workshop","main"),()->VERSION,VERSION::equals,VERSION::equals);
    public static void sendToPlayer(ServerPlayer p,Object packet){CHANNEL.send(PLAYER.with(()->p),packet);}
    public static void sendToServer(Object packet){CHANNEL.sendToServer(packet);}
    public static void sendToPlayersInDimension(ServerLevel l,Object packet){CHANNEL.send(DIMENSION.with(l::dimension),packet);}
    public static void sendToPlayersTrackingEntity(Entity e,Object packet){CHANNEL.send(TRACKING_ENTITY.with(()->e),packet);}
    public static void sendToPlayersTrackingEntityAndSelf(Entity e,Object packet){CHANNEL.send(TRACKING_ENTITY_AND_SELF.with(()->e),packet);}
}
