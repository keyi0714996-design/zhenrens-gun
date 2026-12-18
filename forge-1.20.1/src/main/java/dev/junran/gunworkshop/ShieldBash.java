package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.data.gun.GunData;
import io.netty.buffer.ByteBuf;
import java.util.*;
import dev.junran.forge.*;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One server-owned SH-32 sweep. The contact mesh, player rig and viewport share its timeline. */
public final class ShieldBash {
    private ShieldBash(){}
    public record Request() implements CustomPacketPayload {
        static final Type<Request> ID=new Type<>(Request.class,new ResourceLocation("junran_gun_workshop:bash"));
        public Type<Request> type(){return ID;}
    }
    private record Sync(int actor,long start,boolean off,boolean guarded) implements CustomPacketPayload {
        static final Type<Sync> ID=new Type<>(Sync.class,new ResourceLocation("junran_gun_workshop:bash_view"));
        static final StreamCodec<Sync> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,Sync::actor,
                ByteBufCodecs.VAR_LONG,Sync::start,ByteBufCodecs.BOOL,Sync::off,ByteBufCodecs.BOOL,Sync::guarded,Sync::new);
        public Type<Sync> type(){return ID;}
    }
    private record Swing(long start,InteractionHand hand,boolean guarded,ItemStack shield,Set<Integer> hit){}
    private static final Map<ServerPlayer,Swing> active=new WeakHashMap<>();
    private static final Map<LivingEntity,Swing> remote=new WeakHashMap<>();
    private static final int END=13;
    public static InteractionHand hand(LivingEntity p){
        if(p==null)return null;
        if(BallisticShields.usable(p,InteractionHand.OFF_HAND))return InteractionHand.OFF_HAND;
        return BallisticShields.usable(p,InteractionHand.MAIN_HAND)?InteractionHand.MAIN_HAND:null;
    }
    public static boolean raised(LivingEntity p){
        return p!=null&&p.isBlocking()&&BallisticShields.canRaise(p,p.getUsedItemHand());
    }
    public static boolean suppressesMelee(LivingEntity p){
        return p!=null&&(WorkshopProne.lowered(p)||hand(p)!=null);
    }
    static boolean busy(ServerPlayer p){return active.containsKey(p);}
    static Set<ServerPlayer> wearers(){return active.keySet();}
    private static boolean valid(ServerPlayer p){return p.isAlive()&&!p.isSpectator()&&!p.isPassenger()&&p.containerMenu==p.inventoryMenu;}
    private static void begin(ServerPlayer p){
        var h=hand(p);
        if(h==null||!BallisticShields.canRaise(p,h)||!valid(p)||busy(p)||ShieldReloadPose.loading(p))return;
        var shield=p.getItemInHand(h);
        if(p.getCooldowns().isOnCooldown(shield.getItem()))return;
        if(ShieldReloadPose.hand(p)!=null&&GunData.from(ShieldReloadPose.gun(p)).reloading())return;
        long now=p.level().getGameTime();
        boolean guarded=raised(p);
        active.put(p,new Swing(now,h,guarded,shield,new HashSet<>()));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new Sync(p.getId(),now,h==InteractionHand.OFF_HAND,guarded));
    }
    static void register(IEventBus bus){
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1")
            .playToServer(Request.ID,StreamCodec.unit(new Request()),(m,c)->{if(c.player() instanceof ServerPlayer p)begin(p);})
            .playToClient(Sync.ID,Sync.CODEC,(m,c)->{
                if(c.player().level().getEntity(m.actor) instanceof LivingEntity p){
                    var h=m.off?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
                    if(m.start<0)remote.remove(p);
                    else {
                        remote.put(p,new Swing(p.tickCount,h,m.guarded,ItemStack.EMPTY,Set.of()));
                    }
                }
            }));
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            if(!(e.player instanceof ServerPlayer p)){
                var actor=e.player;var swing=remote.get(actor);
                if(swing!=null&&(actor.tickCount-swing.start>=END||!actor.isAlive()))remote.remove(actor);
                return;
            }
            var s=active.get(p);if(s==null)return;
            long t=p.level().getGameTime()-s.start;
            if(t>=END||t<0||!valid(p)||!BallisticShields.canRaise(p,s.hand)||p.getItemInHand(s.hand)!=s.shield){
                active.remove(p);
                if(t<END)PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,new Sync(p.getId(),-1,false,false));
                return;
            }
            if(t==3)p.level().playSound(null,p,SoundEvents.PLAYER_ATTACK_SWEEP,SoundSource.PLAYERS,s.guarded?.97f:.77f,s.guarded?.72f:.93f);
            if(t>=4&&t<=(s.guarded?7:8)){
                contact(p,s,-.5f);
                contact(p,s,0);
            }
        });
    }
    private static float ease(float x){x=Mth.clamp(x,0,1);return x*x*(3-2*x);}
    // Screen space: right, up, forward. The wrist reaches the target before the
    // shield opens fully; the elbow folds back low rather than reversing the hit.
    public record Motion(boolean guarded,float weight,float across,float arc,float direction,float recovery){
        public float yaw(){return direction*(guarded?Mth.lerp(across,.16f,-1.76f):1.5f*across-.8f);}
        public float bank(){return direction*(guarded?.16f-.29f*across:.10f);}
        public float lateral(){return direction*(guarded?-1.2f+13.4f*across:7-10*across);}
        public float depth(){return guarded?5.7f+5.15f*arc-.8f*recovery:6+5*arc;}
        public float shoulderTurn(){return guarded?direction*(.36f*across-.18f-.18f*arc)*weight:0;}
        public float height(){return guarded?4.15f-1.85f*arc-.95f*across+1.6f*recovery:3.4f-arc;}
    }
    public static Motion motion(LivingEntity p,float partial){
        var s=p.level().isClientSide?remote.get(p):active.get(p);
        if(s==null||!BallisticShields.canRaise(p,s.hand))return null;
        float t=(p.level().isClientSide?p.tickCount:p.level().getGameTime())-s.start+partial;
        if(t<0||t>=END)return null;
        var arm=s.hand==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
        float direction=arm==HumanoidArm.LEFT?-1:1;
        float across=s.guarded?ease((t-2.6f)/4.1f):ease((t-3)/5);
        float recover=s.guarded?ease((t-7)/6):ease((t-8)/5);
        float weight=ease(t/(s.guarded?2.6f:3))*(1-recover);
        return new Motion(s.guarded,weight,across,4*across*(1-across),direction,recover);
    }
    static ShieldReloadPose.Frame frame(LivingEntity p,float partial){
        var m=motion(p,partial);if(m==null)return null;
        var h=hand(p);float b=ShieldReloadPose.guard(p,h,partial);
        var base=ShieldReloadPose.poseAtRest(p,h,b,partial);
        var aim=m.guarded?ShieldReloadPose.poseAtRest(p,h,1,partial).turn():new Quaternionf().rotationZ(Mth.PI);
        var target=new Vector3f(m.lateral(),-m.height(),-m.depth()).rotate(aim).add(0,p.isCrouching()?3.2f:0,0);
        var elbow=new Vector3f(-m.direction*.85f,.78f,.28f);
        if(m.guarded)elbow.set(-m.direction*(.6f+.42f*m.arc),1-.5f*m.arc,.26f+.38f*m.across);
        var turn=aim.rotateY(m.yaw()).rotateZ(m.bank());
        return new ShieldReloadPose.Frame(base.palm().lerp(target,m.weight),base.turn().slerp(turn,m.weight),
                base.pole().lerp(elbow,m.weight).normalize(),m.weight,0,m.guarded?b:b*(1-m.weight));
    }
    private static void contact(ServerPlayer p,Swing s,float step){
        var f=frame(p,step);if(f==null)return;
        var level=p.level();var axis=ShieldReloadPose.world(p,f,Vec3.ZERO);
        var normal=ShieldReloadPose.world(p,f,new Vec3(0,0,1)).subtract(axis).normalize();
        for(var b:level.getEntitiesOfClass(com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile.class,p.getBoundingBox().inflate(2*p.getScale()))){
            if(s.hit.contains(b.getId())||LiveThrow.attached(b)||!LiveThrow.live(b))continue;
            var box=b.getBoundingBox();var center=box.getCenter();var d=normal.scale(2*p.getScale());
            var from=center.subtract(d);var to=center.add(d);
            double t=ShieldReloadPose.firstContact(p,f,from,to);
            boolean hit=Double.isFinite(t)&&box.inflate(.06).contains(from.lerp(to,t));
            if(!hit&&!ShieldReloadPose.blocks(p,f,new Vec3(b.xo,b.yo,b.zo),center))continue;
            if(level.clip(new ClipContext(p.getEyePosition(),center,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
            s.hit.add(b.getId());
            if(b instanceof com.atsuishio.superbwarfare.entity.projectile.DecoyGrenadeEntity decoy)decoy.setSettled(false);
            var forward=p.getLookAngle();var outward=normal.dot(forward)<0?normal.scale(-1):normal;
            b.setDeltaMovement(forward.add(outward).normalize().scale(.92).add(0,.29,0));
            b.setOnGround(false);b.hurtMarked=true;
            level.playSound(null,b,SoundEvents.SHIELD_BLOCK,SoundSource.PLAYERS,.85f,1.13f);
        }
        for(var target:level.getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(2*p.getScale()))){
            if(target==p||!target.isAlive()||target.isSpectator()||!target.isPickable()||s.hit.contains(target.getId())||p.isAlliedTo(target)
                    ||target instanceof Player other&&(!p.canHarmPlayer(other)||!p.server.isPvpAllowed()))continue;
            var box=target.getBoundingBox();var centre=box.getCenter();
            var delta=normal.scale(2*p.getScale());var from=centre.subtract(delta);var to=centre.add(delta);
            double at=ShieldReloadPose.firstContact(p,f,from,to);
            var point=Double.isFinite(at)?from.lerp(to,at):null;
            if(point==null||!box.inflate(.06).contains(point))
                point=ShieldReloadPose.rimContact(p,f,box.inflate(.035),axis);
            if(point==null||level.clip(new ClipContext(p.getEyePosition(),point,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()!=HitResult.Type.MISS)continue;
            if(s.hit.add(target.getId())){
                target.hurt(p.damageSources().playerAttack(p),10.0f);
                var push=target.position().subtract(p.position()).multiply(1,0,1).normalize();
                if(s.guarded){
                    var arm=s.hand==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite();
                    var outward=new Vec3(arm==HumanoidArm.LEFT?1:-1,0,0).yRot(-p.getYRot()*Mth.DEG_TO_RAD);
                    push=push.add(outward.scale(.55));
                }
                target.knockback(s.guarded?1.45:1.1,-push.x,-push.z);target.hurtMarked=true;
                if(s.hit.size()==1){
                    level.playSound(null,target,SoundEvents.SHIELD_BLOCK,SoundSource.PLAYERS,.9f,.78f);
                    level.playSound(null,target,SoundEvents.PLAYER_ATTACK_KNOCKBACK,SoundSource.PLAYERS,.9f,.86f);
                }
            }
        }
    }
}
