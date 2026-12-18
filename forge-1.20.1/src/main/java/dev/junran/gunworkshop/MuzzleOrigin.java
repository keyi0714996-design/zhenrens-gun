package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** World rules and short-lived local samples. World transforms are built on the server. */
public final class MuzzleOrigin {
    private MuzzleOrigin() {}
    private static final int HIP=1, ADS=2, EDIT=4, INHERIT=32;
    public enum Rule {
        POINTING(8,false,"directional"), HIP_SPREAD(16,true,"hipSpread");
        final int bit;
        public final boolean initial;
        public final String key;
        Rule(int bit,boolean initial,String key){this.bit=bit;this.initial=initial;this.key=key;}
        // New bits encode deviations from the 211 defaults. Old saves have neither.
        public boolean enabled(Level level){return initial^((flags(level)&bit)!=0);}
        public Request set(boolean on){return new Request(on!=initial?bit:-bit);}
    }
    private static final Map<Level,Integer> synced=new WeakHashMap<>();
    private static final class Rules extends SavedData {
        int mask=HIP;
        boolean pointingExplicit;
        static final java.util.function.Function<net.minecraft.nbt.CompoundTag,Rules> FACTORY=tag->{
            var rules=new Rules();
            if(tag.contains("Modes"))rules.mask=tag.getInt("Modes")&(HIP|ADS);
            rules.pointingExplicit=tag.contains(Rule.POINTING.key);
            for(var rule:Rule.values())if(tag.contains(rule.key)&&tag.getBoolean(rule.key)!=rule.initial)rules.mask|=rule.bit;
            return rules;
        };
        @Override public CompoundTag save(CompoundTag tag){
            tag.putInt("Modes",mask&(HIP|ADS));
            // Saving another rule must not turn the host's session preference into a world override.
            for(var rule:Rule.values())if(rule!=Rule.POINTING||pointingExplicit)
                tag.putBoolean(rule.key,rule.initial^((mask&rule.bit)!=0));
            return tag;
        }
    }
    private static Rules rules(ServerLevel level){
        return level.getServer().overworld().getDataStorage().computeIfAbsent(Rules.FACTORY,Rules::new,"junran_muzzle_origin");
    }
    private static int flags(Level level){
        return level instanceof ServerLevel world?rules(world).mask:synced.getOrDefault(level,HIP);
    }
    public static boolean enabled(Level level,boolean zoom){
        return (flags(level)&(zoom?ADS:HIP))!=0;
    }
    public static boolean editable(Level level){return (synced.getOrDefault(level,0)&EDIT)!=0;}
    private static boolean mayEdit(ServerPlayer p){return p.hasPermissions(2)||p.server.isSingleplayerOwner(p.getGameProfile());}
    private static boolean inherits(ServerPlayer p,Rules r){
        return !r.pointingExplicit&&!p.server.isDedicatedServer()&&p.server.isSingleplayerOwner(p.getGameProfile());
    }
    public static boolean inherits(Level level){return (synced.getOrDefault(level,0)&INHERIT)!=0;}
    // Client: negotiate only when the integrated server has advertised an unconfigured world.
    public static void syncPreference(Level level){
        if(!inherits(level))return;
        boolean hold=WorkshopOptions.RETURN_MODE.get()==WorkshopOptions.ReturnMode.HOLD;
        if(hold!=Rule.POINTING.enabled(level))PacketDistributor.sendToServer(new Request(hold?INHERIT:-INHERIT));
    }
    private static void sync(ServerPlayer p){
        var r=rules(p.serverLevel());
        PacketDistributor.sendToPlayer(p,new State(r.mask|(mayEdit(p)?EDIT:0)|(inherits(p,r)?INHERIT:0)));
    }
    public record Request(int change) implements CustomPacketPayload {
        static final Type<Request> ID=new Type<>(Request.class,new ResourceLocation("junran_gun_workshop:muzzle_rule"));
        public Request(boolean zoom,boolean on){this((zoom?ADS:HIP)*(on?1:-1));}
        public Type<Request> type(){return ID;}
    }
    private record State(int flags) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop:muzzle_state"));
        public Type<State> type(){return ID;}
    }
    public record Socket(UUID gun,boolean off,float right,float up,float forward) implements CustomPacketPayload {
        // The stock AA-12 hand pass reaches ~2.01 blocks even without attachments.
        public static final float MAX_DISTANCE=2.5f;
        static final Type<Socket> ID=new Type<>(Socket.class,new ResourceLocation("junran_gun_workshop:model_socket"));
        static final StreamCodec<Socket> CODEC=StreamCodec.composite(ByteBufCodecs.UUID_CODEC,Socket::gun,
                ByteBufCodecs.BOOL,Socket::off,ByteBufCodecs.FLOAT,Socket::right,ByteBufCodecs.FLOAT,Socket::up,
                ByteBufCodecs.FLOAT,Socket::forward,Socket::new);
        public Type<Socket> type(){return ID;}
        public boolean valid(){
            return Math.abs(right)<=.85f && up>=-1.15f && up<=.55f && forward>.06f
                    && right*right+up*up+forward*forward<=MAX_DISTANCE*MAX_DISTANCE;
        }
        /** Resolve the same local transform and solid block boundary on both sides. */
        public Vec3 resolve(net.minecraft.world.entity.player.Player p,Vec3 start,float yaw,Vec3 facing){
            var side=TacticalPeek.axis(yaw);
            var vertical=side.cross(facing).normalize();
            Vec3 tip=start.add(side.scale(right)).add(vertical.scale(up)).add(facing.scale(forward));
            var wall=p.level().clip(new ClipContext(start,tip,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            return wall.getType()==HitResult.Type.MISS?tip:wall.getLocation().lerp(start,.04);
        }
    }
    private record Sample(ItemStack stack,Socket socket,int tick){}
    private static final Map<ServerPlayer,Sample[]> samples=new WeakHashMap<>();
    private static void receive(ServerPlayer p,Socket s){
        if(!p.isAlive()||p.isSpectator()||p.isPassenger()||(rules(p.serverLevel()).mask&(HIP|ADS))==0)return;
        ItemStack held=s.off?p.getOffhandItem():p.getMainHandItem();
        if(!(held.getItem() instanceof GunItem)||!s.gun.equals(GunData.from(held).getUuid()))return;
        var hands=samples.computeIfAbsent(p,key->new Sample[2]);
        hands[s.off?1:0]=s.valid()?new Sample(held,s,p.tickCount):null;
    }
    public record Drift(UUID gun,boolean off,float x,float y) implements CustomPacketPayload {
        static final Type<Drift> ID=new Type<>(Drift.class,new ResourceLocation("junran_gun_workshop:pointing_sample"));
        static final StreamCodec<Drift> CODEC=StreamCodec.composite(ByteBufCodecs.UUID_CODEC,Drift::gun,
                ByteBufCodecs.BOOL,Drift::off,ByteBufCodecs.FLOAT,Drift::x,ByteBufCodecs.FLOAT,Drift::y,Drift::new);
        public Type<Drift> type(){return ID;}
        public boolean valid(){return Math.abs(x)<=30&&Math.abs(y)<=25;}
        /** The HUD and server use the same tangent plane, including when looking steeply up/down. */
        public Vec3 direction(Vec3 forward,float yaw){
            var up=TacticalPeek.axis(yaw).cross(forward).normalize();
            var right=forward.cross(up).normalize();
            return forward.add(right.scale(Math.tan(Math.toRadians(x))))
                    .subtract(up.scale(Math.tan(Math.toRadians(y)))).normalize();
        }
        /** Preserve a custom direction that is already independent of the player's view. */
        public Vec3 applied(Vec3 forward,Vec3 view,float yaw){
            if((x==0&&y==0)||forward.dot(view)<.98)return forward;
            return direction(forward,yaw);
        }
        /** Re-express the rendered direction in the receiver's frame without changing the wire format. */
        public Drift relativeTo(Vec3 direction,Vec3 forward,float yaw){
            double depth=direction.dot(forward);
            if(depth<=0)return this;
            var up=TacticalPeek.axis(yaw).cross(forward).normalize();
            var right=forward.cross(up).normalize();
            var adjusted=new Drift(gun,off,(float)Math.toDegrees(Math.atan2(direction.dot(right),depth)),
                    (float)Math.toDegrees(Math.atan2(-direction.dot(up),depth)));
            return adjusted.valid()?adjusted:this;
        }
    }
    private record Point(ItemStack stack,Drift value,int tick,int slot){}
    private static final Map<ServerPlayer,Point[]> points=new WeakHashMap<>();
    private static void receive(ServerPlayer p,Drift d){
        if(!Rule.POINTING.enabled(p.level())||p.isSpectator()||p.isPassenger()||!p.isAlive())return;
        var stack=d.off?p.getOffhandItem():p.getMainHandItem();
        if(!(stack.getItem() instanceof GunItem)||!d.gun.equals(GunData.from(stack).getUuid()))return;
        points.computeIfAbsent(p,k->new Point[2])[d.off?1:0]=d.valid()?new Point(stack,d,p.tickCount,p.getInventory().selected):null;
    }
    private static void forget(ServerPlayer p){samples.remove(p);points.remove(p);}
    public static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent event)->{
            var reg=event.registrar("1");
            reg.playToClient(State.ID,ByteBufCodecs.VAR_INT.map(State::new,State::flags),(msg,ctx)->{
                var level=ctx.player().level();
                synced.put(level,msg.flags);
                syncPreference(level);
            });
            reg.playToServer(Socket.ID,Socket.CODEC,(msg,ctx)->{
                if(ctx.player() instanceof ServerPlayer p)receive(p,msg);
            });
            reg.playToServer(Drift.ID,Drift.CODEC,(msg,ctx)->{
                if(ctx.player() instanceof ServerPlayer p)receive(p,msg);
            });
            reg.playToServer(Request.ID,ByteBufCodecs.VAR_INT.map(Request::new,Request::change),(msg,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p))return;
                int delta=msg.change;
                int bit=Math.abs(delta);
                var r=rules(p.serverLevel());
                boolean preference=bit==INHERIT&&inherits(p,r);
                if((preference||bit==HIP||bit==ADS||bit==Rule.POINTING.bit||bit==Rule.HIP_SPREAD.bit)&&mayEdit(p)){
                    if(preference)bit=Rule.POINTING.bit;
                    int next=delta>0?r.mask|bit:r.mask&~bit;
                    boolean pin=!preference&&bit==Rule.POINTING.bit&&!r.pointingExplicit;
                    if(r.mask!=next||pin){
                        r.mask=next;
                        if(pin)r.pointingExplicit=true;
                        if(!preference)r.setDirty();
                        if((next&(HIP|ADS))==0)samples.clear();
                        if((next&Rule.POINTING.bit)==0)points.clear();
                        p.server.getPlayerList().getPlayers().forEach(MuzzleOrigin::sync);
                        return;
                    }
                }
                sync(p);
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sync(p);});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p){forget(p);sync(p);}});
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){forget(p);sync(p);}
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)forget(p);});
    }
    private static ShootParameters point(ServerPlayer p,ShootParameters shot,int hand){
        var pair=points.get(p);
        if(pair==null||!Rule.POINTING.enabled(p.level())||shot.targetEntityUUID!=null||shot.targetPos!=null)return shot;
        var sample=pair[hand];
        if(sample==null||sample.stack!=shot.data.stack||sample.slot!=p.getInventory().selected||
                p.tickCount-sample.tick>3||!sample.value.gun.equals(shot.data.getUuid()))return shot;
        var d=sample.value;
        var forward=shot.shootDirection.normalize();
        var dir=d.applied(forward,p.getViewVector(1),p.getYRot());
        if(dir==forward)return shot;
        return shot.copy(shot.ammoSupplier,p,shot.level,shot.shootPosition,dir,shot.data,shot.spread,
                shot.zoom,shot.targetEntityUUID,shot.targetPos,shot.power,shot.mounted);
    }
    public static ShootParameters apply(ShootParameters shot,ShootParameters peek){
        if(!(shot.shooter instanceof ServerPlayer p)||p.isPassenger()
                ||p.isSpectator()||!p.isAlive()||shot.level!=p.level())return peek;
        ItemStack stack=shot.data.stack;
        if(stack!=p.getMainHandItem()&&stack!=p.getOffhandItem()||CrematorPack.isGun(stack)||WorkshopAbilities.raised(p,stack)
                ||stack.is(SpearLoading.SINGLE_SHAFT)||dev.junran.projectiles.BowShaftRules.bocek(stack))return peek;
        Vec3 eye=p.getEyePosition();
        if(eye.distanceToSqr(shot.shootPosition)>.01)return peek; // respect custom launchers
        int hand=stack==p.getOffhandItem()?1:0;
        peek=point(p,peek,hand);
        var hands=samples.get(p);
        if(hands==null||!enabled(shot.level,shot.zoom))return peek;
        var frame=hands[hand];
        if(frame==null||frame.stack!=stack||p.tickCount-frame.tick>5||!frame.socket.gun.equals(shot.data.getUuid()))return peek;
        // The sample is relative to the camera. Only the server's accepted lean is added.
        Vec3 start=eye.add(peek.shootPosition.subtract(shot.shootPosition));
        Vec3 tip=frame.socket.resolve(p,start,p.getYRot(),p.getViewVector(1));
        return peek.copy(peek.ammoSupplier,p,peek.level,tip,peek.shootDirection,peek.data,peek.spread,
                peek.zoom,peek.targetEntityUUID,peek.targetPos,peek.power,peek.mounted);
    }
}
