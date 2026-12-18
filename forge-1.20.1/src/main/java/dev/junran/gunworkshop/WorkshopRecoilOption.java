package dev.junran.gunworkshop;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Opt-in for the workshop's extra push and matching third-person kick. SBW keeps its native animation. */
public final class WorkshopRecoilOption {
    private WorkshopRecoilOption(){}
    private static final java.util.Map<Level,Boolean> clientValues=new java.util.WeakHashMap<>();
    private static final class Setting extends SavedData {
        boolean on;
        static final java.util.function.Function<net.minecraft.nbt.CompoundTag,Setting> FACTORY=tag->{
            var saved=new Setting();saved.on=tag.getBoolean("Enabled");return saved;
        };
        public CompoundTag save(CompoundTag tag){tag.putBoolean("Enabled",on);return tag;}
    }
    private static Setting setting(ServerLevel level){
        return level.getServer().overworld().getDataStorage().computeIfAbsent(Setting.FACTORY,Setting::new,"junran_workshop_recoil");
    }
    public static boolean enabled(Level level){
        return level instanceof ServerLevel server?setting(server).on:Boolean.TRUE.equals(clientValues.get(level));
    }
    private static boolean editable(ServerPlayer p){return p.hasPermissions(2)||p.server.isSingleplayerOwner(p.getGameProfile());}
    private static void sync(ServerPlayer p){
        PacketDistributor.sendToPlayer(p,new State((enabled(p.level())?1:0)|(editable(p)?2:0)));
    }
    public record Request(int value) implements CustomPacketPayload {
        static final Type<Request> ID=new Type<>(Request.class,new ResourceLocation("junran_gun_workshop:recoil_request"));
        static final StreamCodec<Request> CODEC=ByteBufCodecs.VAR_INT.map(Request::new,Request::value);
        public Type<Request> type(){return ID;}
    }
    public record State(int flags) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop:recoil_state"));
        static final StreamCodec<State> CODEC=ByteBufCodecs.VAR_INT.map(State::new,State::flags);
        public Type<State> type(){return ID;}
    }
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playToClient(State.ID,State.CODEC,(msg,ctx)->{
                var p=ctx.player();clientValues.put(p.level(),(msg.flags&1)!=0);
                p.getPersistentData().putBoolean("JunranCanSetRecoil",(msg.flags&2)!=0);
            });
            reg.playToServer(Request.ID,Request.CODEC,(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p))return;
                if((msg.value==0||msg.value==1)&&editable(p)){
                    var saved=setting(p.serverLevel());
                    if(saved.on!=(msg.value==1)){
                        saved.on=msg.value==1;saved.setDirty();
                        p.server.getPlayerList().getPlayers().forEach(WorkshopRecoilOption::sync);return;
                    }
                }
                sync(p);
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
    }
}
