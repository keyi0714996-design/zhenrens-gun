package dev.junran.forge;
import java.util.function.*;
import net.minecraftforge.network.NetworkDirection;
import net.minecraft.world.entity.player.Player;
import dev.junran.forge.CustomPacketPayload.Type;
public final class RegisterPayloadHandlersEvent {
    private static int next;
    public static void setup(Consumer<RegisterPayloadHandlersEvent> c){c.accept(new RegisterPayloadHandlersEvent());}
    public RegisterPayloadHandlersEvent registrar(String v){return this;}
    public <T> RegisterPayloadHandlersEvent playToClient(Type<T> type,StreamCodec<T> codec,BiConsumer<T,IPayloadContext> handler){add(type,codec,handler,NetworkDirection.PLAY_TO_CLIENT);return this;}
    public <T> RegisterPayloadHandlersEvent playToServer(Type<T> type,StreamCodec<T> codec,BiConsumer<T,IPayloadContext> handler){add(type,codec,handler,NetworkDirection.PLAY_TO_SERVER);return this;}
    public <T> RegisterPayloadHandlersEvent playBidirectional(Type<T> type,StreamCodec<T> codec,BiConsumer<T,IPayloadContext> handler){add(type,codec,handler,null);return this;}
    private <T> void add(Type<T> type,StreamCodec<T> codec,BiConsumer<T,IPayloadContext> handler,NetworkDirection direction){
        var builder=direction==null?PacketDistributor.CHANNEL.messageBuilder(type.packet(),next++):PacketDistributor.CHANNEL.messageBuilder(type.packet(),next++,direction);
        builder
            .encoder((packet,b)->codec.encode(b,packet)).decoder(codec::decode)
            .consumerMainThread((packet,context)->{
                Player player=context.get().getDirection()==NetworkDirection.PLAY_TO_SERVER?context.get().getSender():Client.player();
                if(player!=null)handler.accept(packet,new IPayloadContext(player));
            }).add();
    }
    private static final class Client {
        static Player player(){return net.minecraft.client.Minecraft.getInstance().player;}
    }
}
