package dev.junran.gunworkshop;

import java.util.Map;
import java.util.WeakHashMap;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import io.netty.buffer.ByteBuf;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

public final class CowboyDraw {
    private CowboyDraw(){}
    private record Session(ItemStack drawn,int slot,long start,long until,boolean pendingClick){}
    private static final Map<ServerPlayer,Session> active=new WeakHashMap<>();
    private record Visual(long start,long until,boolean sweep){}
    private static final int FIRST=3, LAST=9;
    // This flag is set only around one scheduled draw shot on the server thread.
    private static final Map<ServerPlayer,ItemStack> sweepShots=new WeakHashMap<>();
    static boolean fastPull(ServerPlayer p,ItemStack gun){return sweepShots.get(p)==gun;}
    private static final Map<ServerPlayer,ItemStack> partners=new WeakHashMap<>();
    private record Dispatch(ServerPlayer player,GunData gun){}
    private static final ThreadLocal<Dispatch> dispatched=new ThreadLocal<>();
    static boolean dispatchedShot(ServerPlayer p,GunData gun){
        var current=dispatched.get();return current!=null && current.player==p && current.gun==gun;
    }
    private static void dispatch(ServerPlayer p,GunData gun){
        double rate=MuzzleOrigin.Rule.HIP_SPREAD.enabled(p.level())?1:gun.zoomSpreadRateFor(true,p);
        dispatch(p,gun,gun.get(GunProp.SPREAD)*rate,false);
    }
    static void dispatch(ServerPlayer p,GunData gun,double spread,boolean aim){
        if(RevolverCylinder.tryEmpty(p,gun))return;
        // Only the native Post callback from this exact call needs shooter audio. Some
        // ordinary client-predicted shots can still arrive during the stance/fade.
        var previous=dispatched.get();dispatched.set(new Dispatch(p,gun));
        try{gun.shoot(p,spread,aim,null);}
        finally{if(previous==null)dispatched.remove();else dispatched.set(previous);}
    }
    private static final Map<ServerPlayer,Integer> extraTaps=new WeakHashMap<>();
    private static boolean sweeps(ServerPlayer p,ItemStack gun){
        return gun.is(RoundLoading.REVOLVERS) && (p.getOffhandItem().isEmpty()||partners.get(p)==p.getOffhandItem());
    }
    private static final Map<LivingEntity,Visual> visuals=new WeakHashMap<>();

    public record Swap() implements CustomPacketPayload {
        static final Type<Swap> ID=new Type<>(Swap.class,new ResourceLocation("junran_gun_workshop:holster_swap"));
        public Type<Swap> type(){return ID;}
    }
    public record DrawOnly(int slot) implements CustomPacketPayload {
        static final Type<DrawOnly> ID=new Type<>(DrawOnly.class,new ResourceLocation("junran_gun_workshop:holster_draw_only"));
        static final StreamCodec<DrawOnly> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,DrawOnly::slot,DrawOnly::new);
        public Type<DrawOnly> type(){return ID;}
    }
    public record State(int actor,long start,long until,boolean sweep) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop:cowboy_stance"));
        static final StreamCodec<State> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,State::actor,ByteBufCodecs.VAR_LONG,State::start,ByteBufCodecs.VAR_LONG,State::until,ByteBufCodecs.BOOL,State::sweep,State::new);
        public Type<State> type(){return ID;}
    }
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var reg=e.registrar("1");
            reg.playToServer(Swap.ID,StreamCodec.unit(new Swap()),(m,c)->{
                if(c.player() instanceof ServerPlayer p && !tapWindow(p))CowboyHolster.exchange(p);
            });
            reg.playToServer(DrawOnly.ID,DrawOnly.CODEC,(m,c)->{
                if(c.player() instanceof ServerPlayer p && p.getInventory().selected==m.slot())CowboyHolster.exchange(p,true);
            });
            reg.playToClient(State.ID,State.CODEC,(m,c)->{
                if(c.player().level().getEntity(m.actor()) instanceof LivingEntity actor){
                    if(m.start()<0)visuals.remove(actor);else visuals.put(actor,new Visual(m.start(),m.until(),m.sweep()));
                }
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p))return;
            var s=active.get(p);
            if(s==null)return;
            long now=p.level().getGameTime();
            if(!valid(p,s) || now>s.until()){stop(p);return;}
            if((s.until()==Long.MAX_VALUE || s.pendingClick()) && now>=s.start()+3){
                var gun=GunData.from(s.drawn());
                if(ready(p,gun,now)){
                    if(!s.drawn().is(RoundLoading.REVOLVERS)){
                        // Keep the waist origin and the shooter's report for this one shot.
                        // Release input ownership before the next input, even on an empty mag.
                        try{dispatch(p,gun);}
                        finally{
                            active.remove(p);extraTaps.remove(p);partners.remove(p);
                            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new State(p.getId(),s.start(),now+3,false));
                        }
                        return;
                    }
                    update(p,new Session(s.drawn(),s.slot(),s.start(),now+window(gun),false));
                    dispatch(p,gun);var other=partners.get(p);if(other!=null&&other==p.getOffhandItem()&&ready(p,GunData.from(other),now))dispatch(p,GunData.from(other));
                }else if(s.until()==Long.MAX_VALUE){
                    update(p,new Session(s.drawn(),s.slot(),s.start(),now+window(gun),true));
                }
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer watcher && e.getTarget() instanceof ServerPlayer p){
                var s=active.get(p);
                if(s!=null)PacketDistributor.sendToPlayer(watcher,new State(p.getId(),s.start(),s.until(),sweeps(p,s.drawn())));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->active.remove(e.getEntity()));
    }

    private static boolean valid(ServerPlayer p,Session s){
        if(p.containerMenu!=p.inventoryMenu || p.hasEffect(com.atsuishio.superbwarfare.init.ModMobEffects.SHOCK.get()) || !p.isAlive() || p.isPassenger() || p.isSpectator() || p.getInventory().selected!=s.slot()
                || p.getMainHandItem()!=s.drawn() || !CowboyHolster.wornBy(p))return false;
        var data=GunData.from(s.drawn());
        return !data.reloading() && !data.zooming.get();
    }
    static void showDraw(ServerPlayer p){
        // Only the visual travels from belt to hand. Only a short press starts the quick-draw firing session.
        active.remove(p);extraTaps.remove(p);partners.remove(p);
        long now=p.level().getGameTime();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new State(p.getId(),now,now+7,false));
    }
    static void start(ServerPlayer p){
        partners.remove(p);if(PairReload.twins(p)&&CowboyHolster.doubleBelt(CowboyHolster.belt(p)))partners.put(p,p.getOffhandItem());
        extraTaps.put(p,0);
        update(p,new Session(p.getMainHandItem(),p.getInventory().selected,p.level().getGameTime(),Long.MAX_VALUE,false));
    }
    static void stop(ServerPlayer p){
        extraTaps.remove(p);partners.remove(p);
        if(active.remove(p)!=null)PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new State(p.getId(),-1,0,false));
    }
    private static boolean ready(ServerPlayer p,GunData gun,long now){
        if(p.getCooldowns().isOnCooldown(gun.stack.getItem()) || gun.shootTimer.get()>0)return false;
        if(gun.stack.is(RoundLoading.REVOLVERS))return RevolverCylinder.ready(gun.stack,now);
        // The direct draw shot skips SBW's input scheduler. Keep the normal cadence
        // for magazine pistols, including the first shot after holstering a fired gun.
        long last=WorkshopShot.time(gun.stack);
        return last==Long.MIN_VALUE || last>now || now-last>=shotInterval(gun);
    }
    private static boolean tapWindow(ServerPlayer p){
        var s=active.get(p);if(s==null || !valid(p,s) || !sweeps(p,s.drawn()))return false;
        long now=p.level().getGameTime(), age=now-s.start();
        if(age<0 || age>LAST)return false;
        if(age<FIRST || s.until()==Long.MAX_VALUE || s.pendingClick() || extraTaps.getOrDefault(p,0)>=5)return true;
        if(RevolverCylinder.rolling(s.drawn(),now) || AmmoStrip.moving(p) || WorkshopAbilities.raised(p,s.drawn()))return true;
        extraTaps.merge(p,1,Integer::sum);
        var gun=GunData.from(s.drawn());sweepShots.put(p,s.drawn());
        try{dispatch(p,gun);var other=partners.get(p);if(other!=null&&other==p.getOffhandItem()&&!GunData.from(other).reloading()&&!RevolverCylinder.rolling(other,now)){sweepShots.put(p,other);dispatch(p,GunData.from(other));}}
        finally{sweepShots.remove(p);}
        return true;
    }
    public static boolean press(ServerPlayer p,GunData gun){
        var s=active.get(p);
        if(s==null || !valid(p,s) || s.drawn()!=gun.stack)return false;
        if(!gun.stack.is(RoundLoading.REVOLVERS))return true; // first draw shot pending; never enqueue another
        long now=p.level().getGameTime();
        if(now>s.until())return false;
        if(s.until()==Long.MAX_VALUE || sweeps(p,s.drawn()) && now<=s.start()+LAST)return true;
        if(ready(p,gun,now)){
            dispatch(p,gun);
        }
        else active.put(p,new Session(s.drawn(),s.slot(),s.start(),s.until(),true));
        return true;
    }
    public static boolean drawing(ServerPlayer p){
        var s=active.get(p);
        return s!=null && valid(p,s) && p.level().getGameTime()<s.start()+3;
    }
    private static int shotInterval(GunData d){return (int)Math.ceil(1200.0/Math.max(1,d.get(GunProp.RPM)));}
    private static int window(GunData d){return shotInterval(d)+5;}
    public static com.atsuishio.superbwarfare.data.gun.ShootParameters hipOrigin(com.atsuishio.superbwarfare.data.gun.ShootParameters shot){
        if(!(shot.shooter instanceof ServerPlayer p))return shot;
        var session=active.get(p);
        if(session==null || !valid(p,session) || session.drawn()!=shot.data.stack || shot.zoom)return shot;
        var forward=net.minecraft.world.phys.Vec3.directionFromRotation(0,p.getYRot());
        double sign=p.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?1:-1;
        var hip=p.position().add(0,p.getBbHeight()*.47,0);
        var end=hip.add(-forward.z*.27*sign,0,forward.x*.27*sign).add(forward.scale(.38));
        var wall=p.level().clip(new net.minecraft.world.level.ClipContext(hip,end,
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,p));
        if(wall.getType()!=net.minecraft.world.phys.HitResult.Type.MISS)end=wall.getLocation().lerp(hip,.05);
        var aim=p.pick(64,1,false).getLocation();
        return shot.copy(shot.ammoSupplier,p,shot.level,end,aim.subtract(end).normalize(),shot.data,
                shot.spread,shot.zoom,shot.targetEntityUUID,shot.targetPos,shot.power,shot.mounted);
    }
    static void fired(ServerPlayer p,ItemStack gun){
        var s=active.get(p);
        if(s==null || gun!=s.drawn() || !gun.is(RoundLoading.REVOLVERS))return;
        long now=p.level().getGameTime();
        if(!valid(p,s) || now>s.until()){stop(p);return;}
        int gap=window(GunData.from(gun));
        update(p,new Session(gun,s.slot(),s.start(),now+gap,false));
    }
    private static void update(ServerPlayer p,Session s){
        active.put(p,s);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new State(p.getId(),s.start(),s.until(),sweeps(p,s.drawn())));
    }
    public static float visualWeight(LivingEntity actor,ItemStack gun,float partial){
        if(actor==null || !CowboyHolster.accepts(gun) || !CowboyHolster.wornBy(actor))return 0;
        var s=visuals.get(actor);
        if(s==null)return 0;
        long now=actor.level().getGameTime();
        return s.until()==Long.MAX_VALUE?1:(float)net.minecraft.util.Mth.smoothstep(
                net.minecraft.util.Mth.clamp((s.until()-now+1-partial)/(gun.is(RoundLoading.REVOLVERS)?6f:4f),0,1));
    }
    public static float sweepPhase(LivingEntity actor,ItemStack gun,float partial){
        var visual=visuals.get(actor);
        if(visual==null || !visual.sweep || !gun.is(RoundLoading.REVOLVERS) || !actor.getOffhandItem().isEmpty())return -1;
        float age=actor.level().getGameTime()-visual.start+partial;
        return age>=0 && age<=10?age/10:-1;
    }
    public static float liftProgress(LivingEntity actor,float partial){
        var s=visuals.get(actor);
        if(s==null)return 1;
        return (float)net.minecraft.util.Mth.smoothstep(net.minecraft.util.Mth.clamp(
                (actor.level().getGameTime()-s.start()+partial)/6f,0,1));
    }
}
