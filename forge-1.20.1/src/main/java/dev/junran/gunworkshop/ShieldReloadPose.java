package dev.junran.gunworkshop;

import dev.junran.projectiles.client.AimStance;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.event.GunEventHandler;
import io.netty.buffer.ByteBuf;
import java.io.DataInputStream;
import java.util.Map;
import java.util.WeakHashMap;
import dev.junran.forge.ByteBufCodecs;
import dev.junran.forge.StreamCodec;
import dev.junran.forge.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The animation and damage checks sample the same timed shield, including during travel. */
public final class ShieldReloadPose {
    private ShieldReloadPose(){}
    public static final int LOWER=4,RETURN=5;
    public record Frame(Vector3f palm,Quaternionf turn,Vector3f pole,float weight,float work,float viewGuard){}
    private record Phase(long start,long end,float initialGuard){}
    private record Guard(int tick,float last,float value){}
    // The integrated server and its client have separate owner threads.
    private static final Map<LivingEntity,Guard> clientGuards=new WeakHashMap<>(),serverGuards=new WeakHashMap<>();
    private static final class Session{
        final ItemStack gun,shield;final int slot;final boolean strip,quick;final InteractionHand hand;
        Phase phase;boolean dispatch,committed;
        Session(ServerPlayer p,InteractionHand h,boolean strip,long now){
            hand=h;this.strip=strip;gun=gun(p);quick=MagazineReload.requested(gun);shield=p.getItemInHand(h);slot=p.getInventory().selected;
            phase=new Phase(now,-1,guard(p,h,1));
        }
    }
    private static final Map<ServerPlayer,Session> sessions=new WeakHashMap<>();
    static boolean loading(ServerPlayer p){return sessions.containsKey(p);}
    static Iterable<ServerPlayer> movingWearers(){
        if(ThrowGesture.wearers().isEmpty()&&sessions.isEmpty())return ShieldBash.wearers();
        if(ShieldBash.wearers().isEmpty()&&sessions.isEmpty())return ThrowGesture.wearers();
        var all=new java.util.LinkedHashSet<>(sessions.keySet());all.addAll(ShieldBash.wearers());all.addAll(ThrowGesture.wearers());return all;
    }
    static boolean moving(){return !sessions.isEmpty()||!ShieldBash.wearers().isEmpty()||!ThrowGesture.wearers().isEmpty();}
    private static final Map<LivingEntity,Phase> remote=new WeakHashMap<>();
    public static InteractionHand hand(LivingEntity p){
        if(WorkshopProne.lowered(p))return null;
        if(BallisticShields.paired(p))return InteractionHand.OFF_HAND;
        return BallisticShields.reversePair(p)?InteractionHand.MAIN_HAND:null;
    }
    public static ItemStack gun(LivingEntity p){return GunHandling.heldStack(p);}
    private record State(int actor,long start,long end,float initialGuard) implements CustomPacketPayload{
        static final Type<State> ID=new Type<>(State.class,new ResourceLocation("junran_gun_workshop:shield_reload"));
        static final StreamCodec<State> CODEC=StreamCodec.composite(ByteBufCodecs.VAR_INT,State::actor,ByteBufCodecs.VAR_LONG,State::start,
                ByteBufCodecs.VAR_LONG,State::end,ByteBufCodecs.FLOAT,State::initialGuard,State::new);
        public Type<State> type(){return ID;}
    }
    private static State state(ServerPlayer p,Session s){
        return s==null?new State(p.getId(),-1,-1,0):new State(p.getId(),s.phase.start,s.phase.end,s.phase.initialGuard);
    }
    public static void register(IEventBus bus){
        ShieldBash.register(bus);
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(State.ID,State.CODEC,(m,c)->{
            if(c.player().level().getEntity(m.actor) instanceof LivingEntity p){
                var old=remote.get(p);
                // A normal clear can arrive before the client has drawn the last
                // return frames. A cancellation (no end) still takes effect now.
                if(m.start<0){
                    if(old==null||old.end<0||p.tickCount-old.end>=RETURN)remote.remove(p);
                }
                else {
                    // Local world time can lead the server by several ticks. Start
                    // visible edges on receipt; a newly tracked actor instead joins
                    // the existing motion at its elapsed time.
                    long now=p.level().getGameTime();
                    boolean joining=p!=c.player()&&!clientGuards.containsKey(p);
                    long start=old!=null&&m.end>=0?old.start:p.tickCount-(joining?Math.max(0,now-m.start):0);
                    long end=m.end<0?-1:p.tickCount-(joining?Math.max(0,now-m.end):0);
                    remote.put(p,new Phase(start,end,m.initialGuard));
                }
            }
        }));
        MinecraftForge.EVENT_BUS.addListener((PlayerTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
            var p=e.player;var h=ShieldBash.hand(p);
            if(p.level().isClientSide){
                var ph=remote.get(p);
                if(ph!=null&&(hand(p)==null||ph.end>=0&&p.tickCount-ph.end>=RETURN))remote.remove(p);
            }
            if(h!=null)guard(p,h,1);
            else (p.level().isClientSide?clientGuards:serverGuards).remove(p);
            if(p instanceof ServerPlayer sp)tick(sp);
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e)->{
            if(e.getEntity() instanceof ServerPlayer watch && e.getTarget() instanceof ServerPlayer p && sessions.containsKey(p))
                PacketDistributor.sendToPlayer(watch,state(p,sessions.get(p)));
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)sessions.remove(p);});
    }
    /** Called only after the native loader has accepted the ammo and identified the reload type. */
    public static boolean defer(ServerPlayer p,ItemStack gun,boolean strip){
        var h=hand(p);if(h==null || p.isPassenger() || gun!=gun(p))return false;
        if(ShieldBash.busy(p))return true;
        var s=sessions.get(p);
        if(s!=null)return !(s.dispatch && s.strip==strip && s.gun==gun);
        s=new Session(p,h,strip,p.level().getGameTime());sessions.put(p,s);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,state(p,s));return true;
    }
    private static void clear(ServerPlayer p){sessions.remove(p);PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,state(p,null));}
    private static void tick(ServerPlayer p){
        var s=sessions.get(p);if(s==null)return;long now=p.level().getGameTime();
        if(!p.isAlive() || p.isSpectator() || p.isPassenger() || p.containerMenu!=p.inventoryMenu || hand(p)!=s.hand ||
                p.getInventory().selected!=s.slot || gun(p)!=s.gun || p.getItemInHand(s.hand)!=s.shield){clear(p);return;}
        long age=now-s.phase.start;
        if(age<LOWER)return;
        if(!s.committed){
            s.committed=true;s.dispatch=true;
            try{
                if(s.strip)AmmoStrip.load(p);
                else MagazineReload.start(p,GunData.from(s.gun),s.quick);
            }finally{s.dispatch=false;}
            return;
        }
        var data=GunData.from(s.gun);
        boolean loading=data.reloading()||data.reload.reloadStarter.shouldStart()||data.reload.time()>0||AmmoStrip.motion(s.gun,now,0)!=null;
        if(s.phase.end<0 && !loading && age>LOWER+1){
            s.phase=new Phase(s.phase.start,now,s.phase.initialGuard);PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,state(p,s));
        }
        if(s.phase.end>=0 && now-s.phase.end>=RETURN)clear(p);
    }
    private static float smooth(float x){x=Mth.clamp(x,0,1);return x*x*(3-2*x);}
    public static final float MODEL_SCALE=1.08f;
    public static Vector3f grip(){return new Vector3f(1.91f*1.24f,3.38f,1.4f).mul(1.25f*MODEL_SCALE);}
    public static Vector3f port(){return new Vector3f(0,8.5687f,-.9914f).mul(1.25f*MODEL_SCALE);}
    public static float guard(LivingEntity p,InteractionHand h,float partial){
        var map=p.level().isClientSide?clientGuards:serverGuards;
        var g=map.get(p);int t=p.tickCount;
        boolean active=p.isUsingItem() && p.getUsedItemHand()==h && !WorkshopProne.lowered(p);
        if(g==null || t<g.tick || t-g.tick>6){
            float start=active?Mth.clamp(p.getTicksUsingItem()*.26f,0,1):0;
            g=new Guard(t,start,start);map.put(p,g);
        }else if(t!=g.tick){
            float next=Mth.approach(g.value,active?1:0,(t-g.tick)*.26f);
            g=new Guard(t,t==g.tick+1?g.value:next,next);map.put(p,g);
        }
        return smooth(Mth.lerp(partial,g.last,g.value));
    }
    private static float side(LivingEntity p,InteractionHand h){
        return (h==InteractionHand.MAIN_HAND?p.getMainArm():p.getMainArm().getOpposite())==HumanoidArm.LEFT?1:-1;
    }
    private static float bodyTurn(LivingEntity p,float step){
        if(!p.isAlive()||p.isPassenger()||p.isSleeping()||p.isSwimming()||p.isFallFlying()||p.isAutoSpinAttack())return 0;
        float look=Mth.wrapDegrees(Mth.rotLerp(step,p.yHeadRotO,p.yHeadRot)-
                Mth.rotLerp(step,p.yBodyRotO,p.yBodyRot));
        return AimStance.turn(look,AimStance.SHIELD_YAW);
    }
    public record Stride(float sway,float lift){}
    public static Stride stride(LivingEntity p,float partial,float guard){
        float amount=Mth.clamp(p.walkAnimation.speed(partial),0,1)*(p.isCrouching()?.62f:p.isSprinting()?1.2f:1)*(1-.93f*guard);
        float a=p.walkAnimation.position(partial)*.6662f;
        return new Stride(amount*Mth.cos(a),amount*Mth.sin(2*a));
    }
    /** HD2 carry samples in torso metres; pose the same grip before, during and after a reload. */
    public static Frame poseAtRest(LivingEntity p,InteractionHand h,float guard,float partial){
        float s=side(p,h),step=p.level().isClientSide?partial:1;
        float yaw=Mth.clamp((Mth.wrapDegrees(Mth.rotLerp(step,p.yHeadRotO,p.yHeadRot)-
                Mth.rotLerp(step,p.yBodyRotO,p.yBodyRot))-bodyTurn(p,step))*Mth.DEG_TO_RAD,-1.1f,1.1f);
        float pitch=Mth.clamp(Mth.lerp(step,p.xRotO,p.getXRot())*Mth.DEG_TO_RAD,-.92f,.92f);
        boolean run=p.isSprinting(),low=p.isCrouching();
        var palm=run?new Vector3f(.0427f,.2347f,-.4396f):low?new Vector3f(.1178f,.0746f,-.3428f):new Vector3f(.0836f,.2379f,-.2664f);
        var elbow=run?new Vector3f(.1586f,.2199f,-.1330f):low?new Vector3f(.1695f,.2425f,-.0603f):new Vector3f(.1018f,.2770f,.0639f);
        float flank=(float)Math.atan2(elbow.z-palm.z,elbow.x-palm.x);
        var turn=new Quaternionf().rotateY(-s*flank).rotateZ(Mth.PI-s*.10f);
        var stance=(1-p.getSwimAmount(step))*(1-Mth.clamp(p.walkAnimation.speed(step)*.8f,0,.8f));
        var shoulder=new Vector3f(s*5,low?5.2f:2,0).rotateY(s*15*Mth.DEG_TO_RAD*stance);
        palm.mul(s*(32f/1.909f),32f/1.909f,32f/1.909f).add(shoulder);
        var look=new Quaternionf().rotateY(yaw).rotateX(pitch);
        var high=new Quaternionf(look).rotateZ(Mth.PI);
        // HumanoidModel moves the crouching head down 4.2px, the shoulders only 3.2px.
        var eye=new Vector3f(0,-3.5f,-7.4f).rotate(look).add(0,low?4.2f:0,0);
        palm.lerp(eye.add(grip().sub(port()).rotate(high)),guard);
        var pole=elbow.lerp(new Vector3f(.0975f,.2226f,-.1792f),guard).mul(s,1,1).normalize()
                .rotate(new Quaternionf().rotateY(yaw*guard).rotateX(pitch*guard));
        turn.slerp(high,guard);
        if(hand(p)==h){
            var walk=stride(p,step,guard);
            palm.add(.42f*walk.sway,.54f*walk.lift,s*1.28f*walk.sway);
            turn.rotateX(s*.075f*walk.sway).rotateZ(.065f*walk.sway);
        }
        return new Frame(palm,turn,pole,0,0,guard);
    }
    public static Frame sample(LivingEntity p,float partial){
        if(WorkshopProne.lowered(p))return null;
        var bash=ShieldBash.frame(p,partial);if(bash!=null)return bash;
        var gesture=ThrowGesture.motion(p);
        if(gesture!=null){
            var arm=ThrowGesture.other(gesture.hand());
            if(!BallisticShields.isShield(p.getItemInHand(arm)))return null;
            float finish=gesture.release()<0?0:p.tickCount-gesture.release()+partial;
            float age=gesture.release()<0?gesture.age(p,partial):10;
            float w=smooth(age/2.6f)*(1-smooth(finish/7)),reach=(1-smooth((age-3.6f)/3.6f))*w;
            float s=side(p,arm),down=p.isCrouching()?3.2f:0;
            var rest=poseAtRest(p,arm,0,partial);
            var palm=rest.palm.lerp(new Vector3f(s*(5.1f-4.4f*reach),5.6f+down-3.2f*reach,-6.4f-1.6f*reach),w);
            var turn=rest.turn.slerp(new Quaternionf().rotateY(-s*(1.19f+.19f*reach)).rotateZ(Mth.PI-s*.12f),w);
            var pole=rest.pole.lerp(new Vector3f(s*.95f,.68f,.11f),w).normalize();
            return new Frame(palm,turn,pole,w,reach,0);
        }
        var h=hand(p);if(h==null)return null;
        Phase ph;
        if(p instanceof ServerPlayer sp){var s=sessions.get(sp);if(s==null || s.hand!=h || s.gun!=gun(p) || s.shield!=p.getItemInHand(h))return null;ph=s.phase;}
        else{ph=remote.get(p);if(ph==null)return null;}
        long now=p.level().isClientSide?p.tickCount:p.level().getGameTime();
        float age=(now-ph.start)+partial;
        float out=ph.end<0?0:smooth((now-ph.end+partial)/RETURN);
        float w=smooth(age/LOWER)*(1-out);if(age<0 || out>=1)return null;
        float work=smooth((age-LOWER)/3)*(1-out);
        float s=side(p,h),yoff=p.isCrouching()?3.2f:0;
        float guard=ph.end<0?ph.initialGuard:guard(p,h,partial);
        var rest=poseAtRest(p,h,guard,partial);
        float beat=(float)Math.sin(Math.max(0,age-LOWER)*.24)*work;
        var palm=rest.palm.lerp(new Vector3f(s*(3.95f+.25f*beat),6.95f+yoff+.75f*beat,-5.85f+.62f*beat),w);
        var turn=rest.turn.slerp(new Quaternionf().rotateY(-s*(1.52f+.035f*beat)).rotateZ(Mth.PI-s*.13f).rotateX(-.07f),w);
        var pole=rest.pole.lerp(new Vector3f(s*.90f,.75f,.18f),w).normalize();
        return new Frame(palm,turn,pole,w,work,guard*(1-w));
    }
    /** OBJ-local pixel (including the authored render scale) -> current world position. */
    public static Vec3 world(LivingEntity p,Frame f,Vec3 point){
        var m=new Vector3f((float)point.x,(float)point.y,(float)point.z).sub(grip()).rotate(f.turn).add(f.palm);
        double scale=p.getScale()*.9375/16.0,y=p.isCrouching()?-.125*p.getScale():0;
        return new Vec3(m.x*scale,(24.016-m.y)*scale+y,-m.z*scale).yRot(-(p.yBodyRot+bodyTurn(p,1))*Mth.DEG_TO_RAD).add(p.position());
    }
    private static Vector3f local(LivingEntity p,Frame f,Vec3 point){
        double scale=p.getScale()*.9375/16.0,y=p.isCrouching()?-.125*p.getScale():0;
        var v=point.subtract(p.position()).yRot((p.yBodyRot+bodyTurn(p,1))*Mth.DEG_TO_RAD);
        return new Vector3f((float)(v.x/scale),(float)(24.016-(v.y-y)/scale),(float)(-v.z/scale)).sub(f.palm).rotate(f.turn.conjugate(new Quaternionf())).add(grip());
    }
    private static final class Plate {
        static final Vector3f[] v;static final int[] t;
        static final Vector3f min=new Vector3f(Float.POSITIVE_INFINITY),max=new Vector3f(Float.NEGATIVE_INFINITY);
        static{
            try(var in=new DataInputStream(ShieldReloadPose.class.getResourceAsStream("sh32-plate.bin"))){
                v=new Vector3f[in.readInt()];t=new int[in.readInt()*3];
                for(int i=0;i<v.length;i++){
                    v[i]=new Vector3f(in.readFloat(),in.readFloat(),in.readFloat());
                    min.min(v[i]);max.max(v[i]);
                }
                for(int i=0;i<t.length;i++)t[i]=in.readUnsignedShort();
            }catch(Exception ex){throw new ExceptionInInitializerError(ex);}
        }
    }
    public static boolean blocks(LivingEntity p,Frame f,Vec3 from,Vec3 to){
        return Double.isFinite(firstContact(p,f,from,to));
    }
    // A sweep can catch a shoulder with the rim even if the centre ray misses
    // the plate. Test actual mesh points, not the empty space around the shield.
    static Vec3 rimContact(LivingEntity p,Frame f,AABB bounds,Vec3 origin){
        var x=world(p,f,new Vec3(1,0,0)).subtract(origin);
        var y=world(p,f,new Vec3(0,1,0)).subtract(origin);
        var z=world(p,f,new Vec3(0,0,1)).subtract(origin);
        for(var v:Plate.v){
            double px=origin.x+v.x*x.x+v.y*y.x+v.z*z.x;
            if(px<bounds.minX||px>bounds.maxX)continue;
            double pz=origin.z+v.x*x.z+v.y*y.z+v.z*z.z;
            if(pz<bounds.minZ||pz>bounds.maxZ)continue;
            double py=origin.y+v.x*x.y+v.y*y.y+v.z*z.y;
            if(py>=bounds.minY&&py<=bounds.maxY)return new Vec3(px,py,pz);
        }
        return null;
    }
    static double firstContact(LivingEntity p,Frame f,Vec3 from,Vec3 to){
        if(f==null || from==null || to==null || from.distanceToSqr(to)<1e-10)return Double.POSITIVE_INFINITY;
        return firstLocalContact(local(p,f,from),local(p,f,to));
    }
    static double firstLocalContact(Vector3f a,Vector3f b){
        if(Math.min(a.x,b.x)>Plate.max.x+.0001 || Math.max(a.x,b.x)<Plate.min.x-.0001 ||
                Math.min(a.y,b.y)>Plate.max.y+.0001 || Math.max(a.y,b.y)<Plate.min.y-.0001 ||
                Math.min(a.z,b.z)>Plate.max.z+.0001 || Math.max(a.z,b.z)<Plate.min.z-.0001)return Double.POSITIVE_INFINITY;
        var d=b.sub(a,new Vector3f());var e=new Vector3f();var f2=new Vector3f();var q=new Vector3f();var s=new Vector3f();var r=new Vector3f();
        double nearest=Double.POSITIVE_INFINITY;
        for(int i=0;i<Plate.t.length;i+=3){
            var c=Plate.v[Plate.t[i]];Plate.v[Plate.t[i+1]].sub(c,e);Plate.v[Plate.t[i+2]].sub(c,f2);
            d.cross(f2,q);double det=e.dot(q);if(Math.abs(det)<1.e-7)continue;
            a.sub(c,s);double u=s.dot(q)/det;if(u<-.00001 || u>1.00001)continue;
            s.cross(e,r);double v=d.dot(r)/det;if(v<-.00001 || u+v>1.00001)continue;
            double at=f2.dot(r)/det;if(at>=-1.e-8 && at<=1+1.e-8)nearest=Math.min(nearest,Mth.clamp(at,0.,1.));
        }
        return nearest;
    }
}
