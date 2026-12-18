package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Cosmetic only. The server supplies the actor, only observers consume these values. */
public final class ObservedPose {
    private ObservedPose(){}
    public record Phase(ResourceLocation item,int slot,int length,int elapsed,int peak,int brace) implements CustomPacketPayload {
        static final Type<Phase> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:pose_progress"));
        static final StreamCodec<ByteBuf,Phase> CODEC=StreamCodec.composite(
                ResourceLocation.STREAM_CODEC,Phase::item,ByteBufCodecs.VAR_INT,Phase::slot,
                ByteBufCodecs.VAR_INT,Phase::length,ByteBufCodecs.VAR_INT,Phase::elapsed,
                ByteBufCodecs.VAR_INT,Phase::peak,ByteBufCodecs.VAR_INT,Phase::brace,Phase::new);
        public Type<Phase> type(){return ID;}
        public boolean active(){return length!=0||brace!=0;}
        public Phase advance(int ticks){
            if(ticks<=0||length==0)return this;
            return elapsed+ticks>=length?new Phase(item,slot,0,0,0,brace):new Phase(item,slot,length,elapsed+ticks,peak,brace);
        }
        boolean matches(ItemStack stack){return item.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));}
    }
    private record View(int actor,Phase phase) implements CustomPacketPayload {
        static final Type<View> ID=new Type<>(ResourceLocation.parse("junran_gun_workshop:pose_observer"));
        static final StreamCodec<ByteBuf,View> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,View::actor,Phase.CODEC,View::phase,View::new);
        public Type<View> type(){return ID;}
    }
    private record Session(ItemStack held,Phase phase,int tick){
        Phase current(ServerPlayer p){
            if(!eligible(p)||p.getInventory().selected!=phase.slot||held!=GunHandling.heldStack(p))return null;
            int age=p.tickCount-tick;
            if(age>40)return null;
            var now=phase.advance(age);
            return now.active()&&(now.brace==0||WorkshopProne.lowered(p))?now:null;
        }
    }
    private record Sample(Phase phase,int tick,float previous){}
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    private static final Map<LivingEntity,Sample> visible=new WeakHashMap<>();
    private static boolean eligible(Player p){return p.isAlive()&&!p.isSpectator()&&!p.isPassenger()&&!p.isSleeping();}
    public static Phase motion(LivingEntity p,ItemStack stack){
        var state=visible.get(p);
        if(state==null||state.phase.length==0||!state.phase.matches(stack))return null;
        int age=p.tickCount-state.tick;
        return age>40||age+state.phase.elapsed>=state.phase.length?null:state.phase.advance(age);
    }
    public static float brace(Player p,ItemStack stack,float pt){
        var state=visible.get(p);
        if(state==null||!state.phase.matches(stack))return 0;
        int age=p.tickCount-state.tick;
        if(age>40)return 0;
        return Mth.lerp(Mth.clamp(age+pt,0,1),state.previous,state.phase.brace/100f);
    }
    private static void clear(ServerPlayer p){
        var s=sessions.remove(p);
        if(s!=null)PacketDistributor.sendToPlayersTrackingEntity(p,new View(p.getId(),new Phase(s.phase.item,s.phase.slot,0,0,0,0)));
    }
    private static void accept(ServerPlayer p,Phase phase){
        if(!phase.active()){clear(p);return;}
        if(!eligible(p)||phase.slot!=p.getInventory().selected||phase.brace<0||phase.brace>100
                ||phase.length<0||phase.length>200||phase.elapsed<0||phase.elapsed>=Math.max(1,phase.length)
                ||phase.peak<0||phase.peak>=Math.max(1,phase.length))return;
        var stack=GunHandling.heldStack(p);
        if(!(stack.getItem() instanceof GunItem g)||!phase.matches(stack))return;
        var data=GunData.from(stack);
        if(phase.length!=0&&(phase.length<2||stack!=p.getMainHandItem()||!data.hasMeleeAttack()||data.meleeOnly()))return;
        if(phase.brace!=0&&(!WorkshopProne.lowered(p)||!(data.attachment.hasBipod()||g.hasBipod(data))))return;
        var old=sessions.get(p);
        if(old!=null&&old.tick==p.tickCount&&old.phase.equals(phase))return;
        sessions.put(p,new Session(stack,phase,p.tickCount));
        PacketDistributor.sendToPlayersTrackingEntity(p,new View(p.getId(),phase));
    }
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playToServer(Phase.ID,Phase.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer p)accept(p,m);});
            reg.playToClient(View.ID,View.CODEC,(m,c)->{
                if(c.player().level().getEntity(m.actor) instanceof Player p&&p!=c.player()){
                    var old=visible.get(p);
                    float prev=old==null||!old.phase.item.equals(m.phase.item)?m.phase.brace/100f:old.phase.brace/100f;
                    visible.put(p,new Sample(m.phase,p.tickCount,prev));
                }
            });
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e)->{
            if(e.getEntity() instanceof ServerPlayer p){
                var s=sessions.get(p);
                if(s!=null&&s.current(p)==null)clear(p);
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer viewer&&e.getTarget() instanceof ServerPlayer p){
                var s=sessions.get(p);
                var now=s==null?null:s.current(p);
                if(now!=null)PacketDistributor.sendToPlayer(viewer,new View(p.getId(),now));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p)sessions.remove(p);
        });
    }
}
