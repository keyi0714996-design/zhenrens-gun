package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.projectile.*;
import io.netty.buffer.ByteBuf;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** The native item owns use, timing, inventory and spawning. A choice alone never spends effort. */
public final class ThrowGesture {
    private ThrowGesture(){}
    public static final int THROW=0, TOSS=1;
    static Class<?> type(ItemStack stack){
        if(stack.isEmpty())return null;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(!id.getNamespace().equals("superbwarfare"))return null;
        return switch(id.getPath()){
            case "hand_grenade" -> HandGrenadeEntity.class;
            case "rgo_grenade" -> RgoGrenadeEntity.class;
            case "type_88_cluster_grenades" -> Type88ClusterGrenadesEntity.class;
            case "m18_smoke_grenade" -> M18SmokeGrenadeEntity.class;
            case "m84_stun_grenade" -> M84StunGrenadeEntity.class;
            case "decoy_grenade" -> DecoyGrenadeEntity.class;
            default -> null;
        };
    }
    public static boolean using(LivingEntity p){return p.isUsingItem()&&type(p.getUseItem())!=null;}
    public static boolean carrying(LivingEntity p){
        return p instanceof ServerPlayer sp?LiveThrow.busy(sp):p.level().isClientSide&&dev.junran.gunworkshop.client.ThrowView.caught(p);
    }
    public static boolean fixed(ItemStack stack){return type(stack)==Type88ClusterGrenadesEntity.class;}
    public static InteractionHand other(InteractionHand h){return h==InteractionHand.MAIN_HAND?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;}
    public static InteractionHand hand(LivingEntity p){
        if(type(p.getMainHandItem())!=null)return InteractionHand.MAIN_HAND;
        if(type(p.getOffhandItem())!=null&&(p.getMainHandItem().isEmpty()||BallisticShields.isShield(p.getMainHandItem())))return InteractionHand.OFF_HAND;
        return null;
    }
    public static boolean ready(LivingEntity p){
        var h=hand(p);
        if(h==null||FastRun.climbing(p)||FastRun.sliding(p)||p.isPassenger())return false;
        var other=p.getItemInHand(other(h));
        return other.isEmpty()||BallisticShields.isShield(other);
    }
    public static double effort(int mode,int level){
        return (mode==TOSS?.75:1)*(.5+.05*net.minecraft.util.Mth.clamp(level,1,10));
    }
    public record Choice(int mode,int level) implements CustomPacketPayload {
        static final Type<Choice> ID=new Type<>(Choice.class,new ResourceLocation("junran_gun_workshop:throw_choice"));
        public Type<Choice> type(){return ID;}
        static final StreamCodec<Choice> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Choice::mode,ByteBufCodecs.VAR_INT,Choice::level,Choice::new);
    }
    // The server owns elapsed time. Scrolling starts at the attainable level,
    // never at a hidden future target. A held selection does not grow with time.
    private static int ceiling(int ticks){return 2+net.minecraft.util.Mth.clamp(ticks,0,16)/2;}
    public static int adjustLevel(int requested,int ticks,int direction){
        int max=ceiling(ticks);
        return net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.clamp(requested,1,max)+Integer.signum(direction),1,max);
    }
    public static Choice charged(Choice limit,int ticks){
        int power=net.minecraft.util.Mth.clamp(limit.level,1,ceiling(ticks));
        return new Choice(limit.mode,power);
    }
    record View(int actor,boolean off,Choice choice,boolean released,int carried) implements CustomPacketPayload {
        static final Type<View> ID=new Type<>(View.class,new ResourceLocation("junran_gun_workshop:gesture_view"));
        public Type<View> type(){return ID;}
        static final StreamCodec<View> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,View::actor,ByteBufCodecs.BOOL,View::off,Choice.CODEC,View::choice,ByteBufCodecs.BOOL,View::released,ByteBufCodecs.VAR_INT,View::carried,View::new);
    }
    public record Motion(InteractionHand hand,Choice choice,int release,int carried,int start){
        public float age(LivingEntity p,float pt){return (carried>0?p.tickCount-start+8:p.getTicksUsingItem())+pt;}
        public boolean recovering(LivingEntity p){
            return release>=0&&p.tickCount-release<7&&p.isAlive()&&!p.isUsingItem()
                    &&(p.getItemInHand(hand).isEmpty()||ThrowGesture.hand(p)==hand)
                    &&(p.getItemInHand(other(hand)).isEmpty()||BallisticShields.isShield(p.getItemInHand(other(hand))));
        }
    }
    private static final WeakHashMap<ServerPlayer,Motion> guards=new WeakHashMap<>();
    static java.util.Set<ServerPlayer> wearers(){return guards.keySet();}
    static Motion motion(LivingEntity p){
        if(p instanceof ServerPlayer sp)return guards.get(sp);
        return p.level().isClientSide?dev.junran.gunworkshop.client.ThrowView.sample(p):null;
    }
    static void update(ServerPlayer p,boolean off,Choice c,boolean released,int carried){
        var h=off?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        if(carried>=0&&BallisticShields.isShield(p.getItemInHand(other(h))))
            guards.put(p,new Motion(h,c,released?p.tickCount:-1,carried,p.tickCount));
        else guards.remove(p);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new View(p.getId(),off,c,released,carried));
    }
    private record Use(Class<?> type,boolean off,Choice choice,int stop){}
    private static final WeakHashMap<ServerPlayer,Use> uses=new WeakHashMap<>();
    private static void choose(ServerPlayer p,Choice c){
        if(!using(p)||!ready(p)||p.getUsedItemHand()!=hand(p)||!p.isAlive()||p.isSpectator())return;
        if(c.level<1||c.level>10||c.mode<THROW||c.mode>TOSS)return;
        var old=uses.get(p);
        if(old!=null&&old.stop<0&&old.choice.mode!=c.mode)return;
        if(fixed(p.getUseItem()))c=new Choice(THROW,c.level);
        boolean off=p.getUsedItemHand()==InteractionHand.OFF_HAND;
        uses.put(p,new Use(type(p.getUseItem()),off,c,-1));
        update(p,off,c,false,0);
    }
    public static void register(IEventBus bus){
        LiveThrow.register(bus);
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");
            r.playToServer(Choice.ID,Choice.CODEC,(m,c)->{if(c.player() instanceof ServerPlayer p)choose(p,m);});
            r.playToClient(View.ID,View.CODEC,(m,c)->{
                if(c.player().level().getEntity(m.actor) instanceof Player p)
                    dev.junran.gunworkshop.client.ThrowView.sync(p,m.off,m.choice,m.released,m.carried);
            });
        });
        var events=MinecraftForge.EVENT_BUS;
        events.addListener((LivingEntityUseItemEvent.Start e)->{
            if(!(e.getEntity() instanceof Player p))return;
            if(carrying(p)){e.setCanceled(true);return;}
            if(type(e.getItem())==null)return;
            if(!ready(p)){e.setCanceled(true);return;}
            if(p instanceof ServerPlayer sp)uses.remove(sp);
        });
        events.addListener(EventPriority.LOWEST,(LivingEntityUseItemEvent.Stop e)->{
            if(!(e.getEntity() instanceof ServerPlayer p)||type(e.getItem())==null||!ready(p))return;
            var u=uses.get(p);
            var c=charged(u==null?new Choice(THROW,10):u.choice,p.getTicksUsingItem());
            uses.put(p,new Use(type(e.getItem()),p.getUsedItemHand()==InteractionHand.OFF_HAND,c,p.tickCount));
        });
        events.addListener(EventPriority.LOWEST,(EntityJoinLevelEvent e)->{
            if(e.getLevel().isClientSide||e.loadedFromDisk()||!(e.getEntity() instanceof FastThrowableProjectile b)||!(b.getOwner() instanceof ServerPlayer p))return;
            var u=uses.get(p);
            if(u==null||u.stop!=p.tickCount||u.type!=b.getClass())return;
            uses.remove(p);
            apply(p,b,u.choice);
            update(p,u.off,u.choice,true,0);
        });
        events.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p))return;
            if(!using(p)||!p.isAlive())uses.remove(p);
            var m=guards.get(p);
            if(m!=null&&(!BallisticShields.isShield(p.getItemInHand(other(m.hand)))||
                    !(m.release>=0?m.recovering(p):m.carried>0?LiveThrow.busy(p):using(p))))guards.remove(p);
        });
        events.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){guards.remove(p);uses.remove(p);}
        });
    }
    public static net.minecraft.world.phys.Vec3 motionVector(Player p,Choice c){
        double weight=.1*c.level;
        if(c.mode==TOSS){
            var arc=net.minecraft.world.phys.Vec3.directionFromRotation(net.minecraft.util.Mth.clamp(p.getXRot()*.68f-39,-82,50),p.getYRot());
            return arc.scale(.91*weight);
        }
        return p.getLookAngle().scale(1.5*weight);
    }
    public static double originHeight(Player p,Choice c){
        return c.mode==TOSS?p.getEyeHeight()*.65:p.getEyeHeight()-.1;
    }
    static void apply(ServerPlayer p,FastThrowableProjectile b,Choice c){
        if(c.mode==TOSS)b.setPos(p.getX(),p.getY()+originHeight(p,c),p.getZ());
        b.setDeltaMovement(motionVector(p,c));
    }
}
