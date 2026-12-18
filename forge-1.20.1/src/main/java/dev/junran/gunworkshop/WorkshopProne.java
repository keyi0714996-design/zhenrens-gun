package dev.junran.gunworkshop;

import io.netty.buffer.ByteBuf;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.atsuishio.superbwarfare.data.gun.GunData;

public final class WorkshopProne {
    private static final Map<ServerPlayer,Low> active=new WeakHashMap<>();
    private static final Map<ServerPlayer,Pending> pending=new WeakHashMap<>();
    private static final double DIVE_SPEED=1.11, DIVE_LIFT=.33;
    private static final Map<Player,Flight> clientDive=new WeakHashMap<>();
    private static final Map<Player,Integer> clientRise=new WeakHashMap<>();
    // A swimming pose alone may be owned by ParCool, water or a low ceiling.
    private static final java.util.Set<Player> clientLow=java.util.Collections.newSetFromMap(new WeakHashMap<>());
    public static boolean owned(Player p){return clientLow.contains(p)&&p.getForcedPose()==Pose.SWIMMING;}
    private record Flight(int start,int landed) {}
    private record Low(int start,boolean diving,boolean riseOnLanding) {}
    private record Pending(int forward,int side,int expires,net.minecraft.world.item.ItemStack stack) {}
    // Send the reference heading on entry and to late observers. Turning the
    // camera does not generate packets. Travel realigns the body in both views.
    private static final Map<ServerPlayer,Float> headings=new WeakHashMap<>();
    private static final Map<Player,Float> anchors=new WeakHashMap<>();
    public static Float takeHeading(Player p){return anchors.remove(p);}
    // Only a pose is shared. Position remains on the normal player movement channel.
    public static final short FREE=Short.MIN_VALUE;
    private static final Map<ServerPlayer,Short> stoppedAngles=new WeakHashMap<>();
    private static final Map<Player,Short> remoteAngles=new WeakHashMap<>();
    public static Short takeAngle(Player p){return remoteAngles.remove(p);}
    public record Roll(short angle) implements CustomPacketPayload {
        static final Type<Roll> ID=new Type<>(Roll.class,new ResourceLocation("junran_gun_workshop","prone_roll"));
        public Type<Roll> type(){return ID;}
    }
    public record RollView(int entity,short angle) implements CustomPacketPayload {
        static final Type<RollView> ID=new Type<>(RollView.class,new ResourceLocation("junran_gun_workshop","prone_roll_view"));
        public Type<RollView> type(){return ID;}
    }
    public record Heading(int entity,float yaw) implements CustomPacketPayload {
        static final Type<Heading> ID=new Type<>(Heading.class,new ResourceLocation("junran_gun_workshop","prone_heading"));
        public Type<Heading> type(){return ID;}
    }
    public record Settle() implements CustomPacketPayload {
        static final Type<Settle> ID=new Type<>(Settle.class,new ResourceLocation("junran_gun_workshop","settle_prone"));
        public Type<Settle> type(){return ID;}
    }
    public record Toggle() implements CustomPacketPayload {
        static final Type<Toggle> ID=new Type<>(Toggle.class,new ResourceLocation("junran_gun_workshop","toggle_prone"));
        public Type<Toggle> type(){return ID;}
    }
    public record State(boolean enabled) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop","prone"));
        public Type<State> type(){return ID;}
    }
    // Never use Toggle for sprint: a late or duplicate request must not put a standing player down.
    public record Rise() implements CustomPacketPayload {
        static final Type<Rise> ID=new Type<>(Rise.class,new ResourceLocation("junran_gun_workshop","rise"));
        public Type<Rise> type(){return ID;}
    }
    public record RiseView(int entity) implements CustomPacketPayload {
        static final Type<RiseView> ID=new Type<>(RiseView.class,new ResourceLocation("junran_gun_workshop","rise_view"));
        public Type<RiseView> type(){return ID;}
    }
    public static boolean quickRise(Player p){
        Integer until=clientRise.get(p);
        if(until==null)return false;
        if(p.tickCount<until)return true;
        clientRise.remove(p);
        return false;
    }
    public record Dive(int direction) implements CustomPacketPayload {
        static final Type<Dive> ID=new Type<>(Dive.class,new ResourceLocation("junran_gun_workshop","dive"));
        public Type<Dive> type(){return ID;}
    }
    public record DiveView(int entity,boolean moving) implements CustomPacketPayload {
        static final Type<DiveView> ID=new Type<>(DiveView.class,new ResourceLocation("junran_gun_workshop","dive_view"));
        public Type<DiveView> type(){return ID;}
    }
    public static float diveWeight(Player p,float partial){
        Flight flight=clientDive.get(p);
        if(flight==null || p.tickCount-flight.start>40)return 0;
        float rise=net.minecraft.util.Mth.clamp((p.tickCount-flight.start+partial)/2f,0,1);
        return flight.landed<0?rise:rise*net.minecraft.util.Mth.clamp(1-(p.tickCount-flight.landed+partial)/4f,0,1);
    }
    private static void diveView(ServerPlayer p,boolean moving){
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new DiveView(p.getId(),moving));
    }
    public static void register(IEventBus bus) {
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent event)->{
            var registrar=event.registrar("1");
            registrar.playToClient(Heading.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,Heading::entity,
                    ByteBufCodecs.FLOAT,Heading::yaw,Heading::new),(packet,ctx)->{
                if(ctx.player().level().getEntity(packet.entity) instanceof Player p){
                    remoteAngles.remove(p);
                    anchors.put(p,packet.yaw);
                }
            });
            registrar.playToServer(Roll.ID,ByteBufCodecs.SHORT.map(Roll::new,Roll::angle),(packet,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p)||!eligible(p)||p.getForcedPose()!=Pose.SWIMMING)return;
                Low low=active.get(p);
                if(low==null||low.diving)return;
                short a=packet.angle;
                if(a==FREE){
                    if(stoppedAngles.remove(p)==null)return;
                    headings.put(p,p.getYRot());
                }else{
                    if(Math.abs((int)a)>18000)return;
                    Short previous=stoppedAngles.put(p,a);
                    if(previous!=null&&previous==a)return;
                }
                PacketDistributor.sendToPlayersTrackingEntity(p,new RollView(p.getId(),a));
            });
            registrar.playToClient(RollView.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,RollView::entity,
                    ByteBufCodecs.SHORT,RollView::angle,RollView::new),(packet,ctx)->{
                if(ctx.player().level().getEntity(packet.entity) instanceof Player p&&p!=ctx.player())remoteAngles.put(p,packet.angle);
            });
            registrar.playToServer(Settle.ID,StreamCodec.unit(new Settle()),(packet,ctx)->{
                if(ctx.player() instanceof ServerPlayer p&&ready(p)&&!pending.containsKey(p))enter(p,false);
            });
            registrar.playToServer(Toggle.ID,StreamCodec.unit(new Toggle()),(packet,ctx)->{
                if(ctx.player() instanceof ServerPlayer player) {
                    if(active.containsKey(player)){
                        if(!active.get(player).diving&&fits(player,player.isShiftKeyDown()?Pose.CROUCHING:Pose.STANDING))
                            release(player);
                    }
                    else if(eligible(player) && player.onGround() && player.getForcedPose()==null) {
                        pending.remove(player);
                        if(fits(player,Pose.SWIMMING))enter(player,false);
                    }
                }
            });
            registrar.playToServer(Rise.ID,StreamCodec.unit(new Rise()),(packet,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p))return;
                Low low=active.get(p);
                if(low==null||!eligible(p)||p.getForcedPose()!=Pose.SWIMMING)return;
                if(low.diving)active.put(p,new Low(low.start,true,true));
                else tryRise(p);
            });
            registrar.playToClient(RiseView.ID,ByteBufCodecs.VAR_INT.map(RiseView::new,RiseView::entity),(packet,ctx)->{
                if(ctx.player().level().getEntity(packet.entity) instanceof Player p){
                    clientDive.remove(p);
                    clientRise.put(p,p.tickCount+8);
                }
            });
            registrar.playToServer(Dive.ID,ByteBufCodecs.VAR_INT.map(Dive::new,Dive::direction),(packet,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p)||!ready(p)||packet.direction<0||packet.direction>8||pending.containsKey(p))return;
                int forward=packet.direction/3-1, side=packet.direction%3-1;
                if(forward==0&&side==0)forward=1;
                if(p.getMainHandItem().getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem){
                    var gun=GunData.from(p.getMainHandItem());
                    if(gun.reloading()){
                        if(gun.reload.stage()<1||gun.reload.stage()>3)return; // Do not invalidate an in-flight magazine exchange.
                        if(!RoundLoading.stopAfterCurrentRound(gun))return;
                        pending.put(p,new Pending(forward,side,p.tickCount+90,p.getMainHandItem()));
                        return;
                    }
                }
                dive(p,forward,side);
            });
            registrar.playToClient(State.ID,ByteBufCodecs.BOOL.map(State::new,State::enabled),(packet,ctx)->{
                var player=ctx.player();
                if(packet.enabled())clientLow.add(player);else clientLow.remove(player);
                if(packet.enabled()){clientRise.remove(player);player.setForcedPose(Pose.SWIMMING);}
                else if(player.getForcedPose()==Pose.SWIMMING)player.setForcedPose(null);
            });
            registrar.playToClient(DiveView.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,DiveView::entity,
                    ByteBufCodecs.BOOL,DiveView::moving,DiveView::new),(packet,ctx)->{
                if(ctx.player().level().getEntity(packet.entity) instanceof Player p){
                    if(packet.moving)clientDive.put(p,new Flight(p.tickCount,-1));
                    else clientDive.computeIfPresent(p,(player,flight)->new Flight(flight.start,player.tickCount));
                }
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer viewer&&e.getTarget() instanceof ServerPlayer p&&headings.containsKey(p)){
                PacketDistributor.sendToPlayer(viewer,new Heading(p.getId(),headings.get(p)));
                var angle=stoppedAngles.get(p);
                if(angle!=null)PacketDistributor.sendToPlayer(viewer,new RollView(p.getId(),angle));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p))return;
            var request=pending.get(p);
            if(request!=null){
                if(p.tickCount>request.expires||!ready(p)||p.getMainHandItem()!=request.stack)pending.remove(p);
                else if(!(p.getMainHandItem().getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem)
                        ||!GunData.from(p.getMainHandItem()).reloading()){
                    pending.remove(p);dive(p,request.forward,request.side);
                }
            }
            var low=active.get(p);
            if(low==null)return;
            if(!eligible(p)||p.getForcedPose()!=Pose.SWIMMING){release(p);return;}
            if(!low.diving&&!stoppedAngles.containsKey(p)&&Math.hypot(p.getX()-p.xo,p.getZ()-p.zo)>.002)headings.put(p,p.getYRot());
            if(low.diving){
                int age=p.tickCount-low.start;
                if(age>=3&&p.onGround()){
                    active.put(p,new Low(p.tickCount,false,false));
                    diveView(p,false);
                    if(low.riseOnLanding)tryRise(p);
                }
                else if(age>35)release(p);
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){
                pending.remove(p);
                headings.remove(p);
                stoppedAngles.remove(p);
                if(active.remove(p)!=null&&p.getForcedPose()==Pose.SWIMMING)p.setForcedPose(null);
            }
        });
    }
    public static boolean prone(Player p){return p.getPose()==Pose.SWIMMING&&!p.isInWater()&&!p.isSwimming();}
    /** The forced pose is set one tick before Player updates the visible pose. */
    public static boolean lowered(net.minecraft.world.entity.LivingEntity actor){
        return actor instanceof Player p && !p.isInWater() && (p.getForcedPose()==Pose.SWIMMING || prone(p));
    }
    public static boolean diving(ServerPlayer p){var state=active.get(p);return state!=null&&state.diving;}
    public static boolean supports(net.minecraft.world.item.ItemStack held){return held.isEmpty()||held.getItem() instanceof com.atsuishio.superbwarfare.item.gun.GunItem;}
    private static boolean eligible(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isInWater() && !p.isSleeping()
            && !p.isFallFlying() && !p.onClimbable()&&!p.getAbilities().flying;
    }
    private static boolean fits(ServerPlayer p,Pose pose){
        return !p.level().getBlockCollisions(p,p.getDimensions(pose).makeBoundingBox(p.position()).deflate(.001)).iterator().hasNext();
    }
    private static boolean ready(ServerPlayer p){
        return eligible(p)&&p.onGround()&&p.getForcedPose()==null&&!active.containsKey(p)&&fits(p,Pose.SWIMMING);
    }
    private static void dive(ServerPlayer p,int forward,int side){
        if(!ready(p))return;
        var heading=Vec3.directionFromRotation(0,p.getYRot());
        var delta=heading.scale(forward).add(TacticalPeek.axis(p.getYRot()).scale(side)).normalize().scale(DIVE_SPEED);
        AABB low=p.getDimensions(Pose.SWIMMING).makeBoundingBox(p.position()).deflate(.002);
        var path=low.expandTowards(delta).expandTowards(0,DIVE_LIFT,0);
        if(p.level().getBlockCollisions(p,path).iterator().hasNext())return;
        enter(p,true);
        p.setDeltaMovement(delta.x,DIVE_LIFT,delta.z);
        p.hurtMarked=true;
    }
    private static void enter(ServerPlayer p,boolean diving){
        active.put(p,new Low(p.tickCount,diving,false));
        p.setSprinting(false);
        p.setForcedPose(Pose.SWIMMING);
        if(p.isUsingItem()&&BallisticShields.isShield(p.getUseItem()))p.stopUsingItem();
        PacketDistributor.sendToPlayer(p,new State(true));
        headings.put(p,p.getYRot());
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new Heading(p.getId(),p.getYRot()));
        if(diving)diveView(p,true);
    }
    private static void tryRise(ServerPlayer p){
        if(!p.onGround()||!fits(p,Pose.STANDING))return;
        release(p);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new RiseView(p.getId()));
    }
    private static void release(ServerPlayer p) {
        headings.remove(p);
        stoppedAngles.remove(p);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new Heading(p.getId(),Float.NaN));
        Low previous=active.remove(p);
        if(previous!=null&&previous.diving)diveView(p,false);
        if(p.getForcedPose()==Pose.SWIMMING)p.setForcedPose(null);
        PacketDistributor.sendToPlayer(p,new State(false));
    }
}
