package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import java.util.Map;
import java.util.WeakHashMap;

/** A side request is resolved against the world once, then shared by the avatar and both cameras. */
public final class TacticalPeek {
    private TacticalPeek() {}
    public static final float REACH=.24f;
    private static final Map<Player,Sample> shown=new WeakHashMap<>();
    private static final Map<ServerPlayer,Request> held=new WeakHashMap<>();
    private static final Map<ServerPlayer,Integer> sent=new WeakHashMap<>();
    private record Request(int side,int expires) {}
    private static final class Sample {
        float previous,value,target;
    }
    public record Input(int side) implements CustomPacketPayload {
        static final Type<Input> ID=new Type<>(Input.class,new ResourceLocation("junran_gun_workshop","peek_input"));
        public Type<Input> type(){return ID;}
    }
    public record State(int entity,int amount) implements CustomPacketPayload {
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop","peek_state"));
        public Type<State> type(){return ID;}
    }
    public static boolean allowed(Player p) {
        return p.isAlive()&&!p.isSpectator()&&!p.isPassenger()&&!p.isSleeping()&&!p.isSprinting()
                &&p.onGround()&&!p.isInWater()&&!p.onClimbable()&&!p.getAbilities().flying
                &&(p.getPose()==Pose.STANDING||p.getPose()==Pose.CROUCHING);
    }
    /** Positive is player right (forward cross up), independent of the F5 camera mode. */
    public static Vec3 axis(float yaw){return Vec3.directionFromRotation(0,yaw+90);}
    public static Vec3 displacement(float yaw,float amount){return axis(yaw).scale(REACH*amount);}

    public static ShootParameters shotOrigin(ShootParameters shot){
        if(!(shot.shooter instanceof ServerPlayer p)||p.isPassenger()||!allowed(p)||shot.targetEntityUUID!=null||shot.targetPos!=null)return shot;
        if(shot.data.stack!=p.getMainHandItem()&&shot.data.stack!=p.getOffhandItem())return shot;
        if(!com.atsuishio.superbwarfare.item.gun.GunItem.class.isInstance(shot.data.stack.getItem())
                || CrematorPack.isGun(shot.data.stack) || WorkshopAbilities.raised(p,shot.data.stack))return shot;
        float amount=sent.getOrDefault(p,0)/32f;
        if(amount==0)return shot;
        float clear=available(p,amount<0?-1:1);
        amount=Math.copySign(Math.min(Math.abs(amount),Math.abs(clear)),amount);
        if(amount==0)return shot;
        Vec3 eye=p.getEyePosition(), offset=displacement(p.getYRot(),amount), shifted=eye.add(offset);
        Vec3 origin=shot.shootPosition.add(offset);
        // Guard both the eye path and the native emission point, including its forward offset.
        if(!clear(p,eye,shifted)||!clear(p,shot.shootPosition,origin)||!clear(p,shifted,origin))return shot;
        Vec3 target=p.level().clip(new ClipContext(shifted,shifted.add(shot.shootDirection.scale(96)),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        Vec3 dir=target.subtract(origin);
        if(dir.lengthSqr()<.01||dir.dot(shot.shootDirection)<=0)return shot;
        return shot.copy(shot.ammoSupplier,p,shot.level,origin,dir.normalize(),shot.data,
                shot.spread,shot.zoom,shot.targetEntityUUID,shot.targetPos,shot.power,shot.mounted);
    }
    private static boolean clear(Player p,Vec3 from,Vec3 to){
        return from.distanceToSqr(to)<1e-8||p.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    private static float available(Player p,int side) {
        var eye=p.getEyePosition();
        // Sweep finite shapes: a clear eye ray alone does not mean a shoulder or a helmet fits.
        Vec3 direction=axis(p.getYRot()).scale(side);
        AABB head=AABB.ofSize(eye.add(0,-.055,0),.52,.49,.52);
        AABB chest=AABB.ofSize(eye.add(0,-.43,0),.58,.40,.58);
        AABB hands=null;
        if(GunHandling.worldFamily(p.getMainHandItem())==GunHandling.SHOTGUN){
            Vec3 forward=Vec3.directionFromRotation(Mth.clamp(p.getXRot(),-35,35),p.getYRot());
            hands=AABB.ofSize(eye.add(forward.scale(.60)).add(0,-.47,0),.30,.40,.30);
        }
        float safe=0;
        for(int i=1;i<=8;i++){
            float f=i/8f;
            Vec3 delta=direction.scale(REACH*f);
            if(blocked(p,head.expandTowards(delta)) || blocked(p,chest.expandTowards(delta.scale(.67)))
                    || hands!=null&&blocked(p,hands.expandTowards(delta.scale(.84))))break;
            safe=f;
        }
        return safe*side;
    }
    private static boolean blocked(Player p,AABB volume){
        return p.level().getBlockCollisions(p,volume).iterator().hasNext();
    }
    public static float sample(Player p,float partial) {
        var s=shown.get(p);
        if(s==null)return 0;
        return Mth.lerp(Mth.clamp(partial,0,1),s.previous,s.value);
    }
    private static void receive(Player p,float value) {
        shown.computeIfAbsent(p,k->new Sample()).target=value;
    }
    public static void register(IEventBus bus) {
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");
            r.playToServer(Input.ID,ByteBufCodecs.VAR_INT.map(Input::new,Input::side),(packet,ctx)->{
                if(!(ctx.player() instanceof ServerPlayer p))return;
                int side=Integer.signum(packet.side);
                if(side==0)held.remove(p);
                else if(allowed(p))held.put(p,new Request(side,p.tickCount+20));
            });
            r.playToClient(State.ID,StreamCodec.composite(ByteBufCodecs.VAR_INT,State::entity,
                    ByteBufCodecs.VAR_INT,State::amount,State::new),(packet,ctx)->{
                if(ctx.player().level().getEntity(packet.entity) instanceof Player p)
                    receive(p,Mth.clamp(packet.amount/32f,-1,1));
            });
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent event)->{if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(event.player instanceof ServerPlayer p)){
                var sample=shown.get(event.player);
                if(sample==null)return;
                sample.previous=sample.value;
                float goal=sample.target;
                if(goal*sample.value<0)goal=0;
                sample.value=Mth.approach(sample.value,goal,.22f);
                if(sample.previous==0&&sample.value==0&&sample.target==0)shown.remove(event.player);
                return;
            }
            Request request=held.get(p);
            int previous=sent.getOrDefault(p,0);
            if(previous==0&&request==null)return;
            if(request!=null&&(p.tickCount>request.expires||!allowed(p))){held.remove(p);request=null;}
            float goal=request==null?0:available(p,request.side);
            float old=previous/32f;
            // Return through neutral before changing side; wall limits take effect immediately.
            boolean reverse=request!=null&&old*request.side<0;
            if(reverse)goal=0;
            float delta=Math.abs(goal-old);
            float next=Mth.approach(old,goal,Mth.clamp(delta*.44f,.09375f,.25f));
            if(request!=null&&!reverse&&Math.abs(next)>Math.abs(goal))next=goal;
            int value=Math.round(next*32f);
            if(value!=previous){
                if(value==0)sent.remove(p);else sent.put(p,value);
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new State(p.getId(),value));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer watcher&&e.getTarget() instanceof ServerPlayer p){
                int value=sent.getOrDefault(p,0);
                if(value!=0)PacketDistributor.sendToPlayer(watcher,new State(p.getId(),value));
            }
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p){held.remove(p);sent.remove(p);}
        });
    }
}
