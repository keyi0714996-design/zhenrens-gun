package dev.junran.projectiles;

import io.netty.buffer.ByteBuf;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

public final class BowShaftRules {
    private BowShaftRules(){}
    private static final WeakHashMap<Level,State> client=new WeakHashMap<>();
    public static boolean bocek(ItemStack stack){return stack.is(com.atsuishio.superbwarfare.init.ModItems.BOCEK.get());}
    public static java.util.List<com.atsuishio.superbwarfare.data.gun.AmmoConsumer> ammo(
            java.util.List<com.atsuishio.superbwarfare.data.gun.AmmoConsumer> types){return BowAmmoTypes.append(types);}
    private static final class Option extends SavedData {
        boolean enabled=true;
        static final java.util.function.Function<net.minecraft.nbt.CompoundTag,Option> FACTORY=tag->{
            var data=new Option();if(tag.contains("Enabled")) data.enabled=tag.getBoolean("Enabled");return data;
        };
        @Override public CompoundTag save(CompoundTag tag){tag.putBoolean("Enabled",enabled);return tag;}
    }
    private static Option option(ServerLevel world){
        return world.getServer().overworld().getDataStorage().computeIfAbsent(Option.FACTORY,Option::new,"junran_physical_bow");
    }
    public static boolean enabled(ServerLevel world){return option(world).enabled;}
    public static boolean display(Level world){var s=client.get(world);return s==null||s.enabled;}
    public static boolean canEdit(Level world){var s=client.get(world);return s!=null&&s.editable;}
    private static boolean editable(ServerPlayer p){return p.hasPermissions(2)||p.server.isSingleplayerOwner(p.getGameProfile());}
    private static void sync(ServerPlayer p){PacketDistributor.sendToPlayer(p,new State(enabled(p.serverLevel()),editable(p)));}
    public record Request(int value) implements CustomPacketPayload {
        static final Type<Request> ID=new Type<>(Request.class,WorkshopProjectiles.id("physical_bow_request"));
        static final StreamCodec<Request> CODEC=ByteBufCodecs.VAR_INT.map(Request::new,Request::value);
        public Type<Request> type(){return ID;}
    }
    private record State(boolean enabled,boolean editable) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,WorkshopProjectiles.id("physical_bow_state"));
        static final StreamCodec<State> CODEC=StreamCodec.composite(ByteBufCodecs.BOOL,State::enabled,ByteBufCodecs.BOOL,State::editable,State::new);
        public Type<State> type(){return ID;}
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playToClient(State.ID,State.CODEC,(m,c)->client.put(c.player().level(),m));
            reg.playToServer(Request.ID,Request.CODEC,(m,c)->{
                if(!(c.player() instanceof ServerPlayer p))return;
                if(editable(p)&&(m.value==0||m.value==1)){
                    var o=option(p.serverLevel());
                    if(o.enabled!=(m.value==1)){o.enabled=m.value==1;o.setDirty();p.server.getPlayerList().getPlayers().forEach(BowShaftRules::sync);return;}
                }
                sync(p);
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
    }
}
