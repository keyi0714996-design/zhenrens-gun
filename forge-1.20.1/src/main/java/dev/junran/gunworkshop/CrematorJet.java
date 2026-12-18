package dev.junran.gunworkshop;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent.LevelTickEvent;
import dev.junran.forge.CustomPacketPayload;
import dev.junran.forge.StreamCodec;
import net.minecraft.network.FriendlyByteBuf;
import dev.junran.forge.PacketDistributor;
import dev.junran.forge.RegisterPayloadHandlersEvent;

/** Time-metered game stream. Releasing the valve detaches the existing flow from the inlet. */
public final class CrematorJet {
    public static final double REACH=16.0, TRAVEL=22.0, STEP=1.12;
    // Age coordinate, not horizontal range. Allows an upward shot to descend from
    // the top of an overworld-sized level without extending the reach along the ground.
    public static final double FLIGHT=96;
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> CONTACT=
        net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
            new net.minecraft.resources.ResourceLocation("junran_gun_workshop","cremator_contact"));
    public static double sag(double d){double tail=Math.max(0,d-REACH);return .10*tail*tail;}
    public static double advance(double d){if(d<=REACH)return d; double t=d-REACH, coast=TRAVEL-REACH; return REACH+.42*t-.58*coast*Math.expm1(-t/coast);}
    public static double spread(double d){double t=net.minecraft.util.Mth.clamp((d-3.8)/(REACH*.85-3.8),0,1);return t*t*(3-2*t);}
    public static double contactRadius(double d){return .065+.045*Math.min(1,d/3)+spread(d)*(.12+.043*advance(d));}
    public static Vec3 point(Vec3 o,Vec3 dir,double d){return o.add(dir.scale(advance(d))).add(0,-sag(d),0);}
    public record Contact(double distance,BlockHitResult hit){}
    public static Contact tracePath(Level w,Vec3 o,Vec3 dir){double start=0;Vec3 a=o;
        for(double end=REACH;;end=Math.min(FLIGHT,end+STEP)){
            var b=point(o,dir,end);var hit=w.clip(new ClipContext(a,b,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,(net.minecraft.world.entity.Entity)null));
            if(hit.getType()==HitResult.Type.BLOCK || end>=FLIGHT || b.y<w.getMinBuildHeight()-1 || !w.hasChunkAt(BlockPos.containing(b)))return new Contact(start+(end-start)*Math.min(1,a.distanceTo(hit.getLocation())/Math.max(.000001,a.distanceTo(b))),hit);
            a=b;start=end;
        }
    }
    public record Ignition(int slot) implements CustomPacketPayload {
        static final Type<Ignition> ID=new Type<>(Ignition.class,CrematorPack.id("pilot"));
        public Type<Ignition> type(){return ID;}
    }
    public record Wave(int actor,Vec3 origin,Vec3 direction,boolean continuous,long tick,boolean first) implements CustomPacketPayload {
        static final Type<Wave> ID=new Type<>(Wave.class,CrematorPack.id("wave"));
        public Type<Wave> type(){return ID;}
    }
    public record BodyCurl(int target,Vec3 offset,Vec3 normal,float scale) implements CustomPacketPayload {
        static final Type<BodyCurl> ID=new Type<>(BodyCurl.class,CrematorPack.id("body_curl"));public Type<BodyCurl> type(){return ID;}
    }
    // Visual rate limit only; never skip damage, a following entity, or a wall behind it.
    private static final Map<LivingEntity,Long> lastCurl=new WeakHashMap<>();
    public record Release(int slot) implements CustomPacketPayload {
        static final Type<Release> ID=new Type<>(Release.class,CrematorPack.id("release_jet"));public Type<Release> type(){return ID;}
    }
    public record End(int actor,long last) implements CustomPacketPayload {
        static final Type<End> ID=new Type<>(End.class,CrematorPack.id("jet_end"));public Type<End> type(){return ID;}
    }
    /** Shared by every section of ONE uninterrupted emission. The inlet keeps its
     * original speed while held; established tails leave together on release. */
    public static final class FlowTime {
        private final long start;
        private final boolean continuous;
        private double off=Double.POSITIVE_INFINITY,extra;
        public FlowTime(long start,boolean continuous){this.start=start;this.continuous=continuous;}
        public void close(long last){
            if(!continuous||Double.isFinite(off))return;
            off=last+1d;
            double t=net.minecraft.util.Mth.clamp((off-start-4)/6,0,1);
            extra=(2.70-STEP)*t*t*(3-2*t);
        }
        public double shift(double clock){return Math.max(0,clock-off)*extra;}
        public double arrival(double born,double distance){
            double ordinary=born+distance/STEP;
            return ordinary<=off?ordinary:off+(ordinary-off)*STEP/(STEP+extra);
        }
    }
    private static void end(Valve v){if(v.last!=Long.MIN_VALUE){v.flow.close(v.last);if(!v.owner.isRemoved())
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(v.owner,new End(v.owner.getId(),v.last));}}
    private static final class Valve {
        final ServerPlayer owner;final int slot;final ItemStack gun;final boolean auto;final long begin;
        long until,last=Long.MIN_VALUE; Vec3 previousOrigin,previousDir;
        final FlowTime flow;
        Valve(ServerPlayer p,boolean a,long now){owner=p;slot=p.getInventory().selected;gun=p.getMainHandItem();auto=a;begin=now;flow=new FlowTime(now,a);}
    }
    private static final Map<ServerLevel,Map<UUID,Valve>> valves=new IdentityHashMap<>();
    static boolean request(ServerPlayer p,boolean auto){
        var map=valves.computeIfAbsent(p.serverLevel(),k->new HashMap<>());long now=p.level().getGameTime();
        var v=map.get(p.getUUID());if(v==null||v.gun!=p.getMainHandItem()||v.auto!=auto||now>=v.until){if(v!=null)end(v);v=new Valve(p,auto,now);map.put(p.getUUID(),v);}
        // SBW's 300-RPM hold renews every four ticks. Allow one late renewal:
        // a real release still closes immediately, even between level ticks.
        if(auto || v.last==Long.MIN_VALUE)v.until=now+(auto?9:3);
        return sample(v,now); // A quick tap can begin and end between two level ticks.
    }
    private static boolean sample(Valve v,long now){var p=v.owner;
        if(now>=v.until || p.isRemoved() || !p.isAlive() || p.isSpectator() || p.getInventory().selected!=v.slot || v.gun!=p.getMainHandItem())return false;
        boolean first=v.last==Long.MIN_VALUE;
        if((v.auto||first)&&!CrematorPack.ready(p,v.gun))return false;
        if(v.last!=now){
            int cost=v.auto?CrematorPack.CONTINUOUS_COST:first?CrematorPack.PULSE_COST:0;
            if(cost>0 && !p.getAbilities().instabuild && !CrematorPack.pay(CrematorPack.tank(p),cost-CrematorPack.alreadyPaid(v.gun,now)))return false;
            v.last=now;
            CrematorPack.fired(p,v.gun,now,first);launch(p,v,first);
        }return true;
    }
    /** One section of a valve-open interval, rather than independently launched objects.
     * Sample the swept width only as finely as the turn requires. Contact closes a lane
     * at a wall; the rest of the section keeps travelling after release. */
    private static final class FluidSection {
        final UUID owner; final long born; final boolean sustained; final Vec3[] origin,axis;
        final double[] phase; final BitSet flowing; final FlowTime flow; long lastTick=Long.MIN_VALUE;
        FluidSection(ServerPlayer p,Valve v,long tick,Vec3 from,Vec3 dir,boolean join){
            owner=p.getUUID();born=tick;sustained=v.auto;flow=v.flow;
            int n=join?substeps(v.previousDir,dir):1;phase=new double[n];origin=new Vec3[n];axis=new Vec3[n];flowing=new BitSet(n);flowing.set(0,n);
            for(int i=0;i<n;i++){double t=(i+1.0)/n;phase[i]=join?1-t:0;
                origin[i]=join?v.previousOrigin.lerp(from,t):from;axis[i]=join?direction(v.previousDir,dir,t):dir;}
        }
        boolean step(ServerLevel world,ServerPlayer player,long now,Set<Integer> touched){
            if(lastTick==now)return true;
            for(int i=flowing.nextSetBit(0);i>=0;i=flowing.nextSetBit(i+1)){
                double lo=lastTick==Long.MIN_VALUE?0:net.minecraft.util.Mth.clamp((lastTick-born+phase[i])*STEP+flow.shift(lastTick),0,FLIGHT);
                double hi=net.minecraft.util.Mth.clamp((now-born+phase[i])*STEP+flow.shift(now),0,FLIGHT);
                while(hi-lo>1e-8){
                    double next=Math.min(hi,lo+STEP);
                    var a=point(origin[i],axis[i],lo);var b=point(origin[i],axis[i],next);
                    if(a.y<world.getMinBuildHeight()-1 || !world.hasChunkAt(BlockPos.containing(a))||!world.hasChunkAt(BlockPos.containing(b))){flowing.clear(i);break;}
                    var hit=clip(player,a,b);touch(world,player,a,hit.getLocation(),contactRadius(next),touched);
                    if(hit.getType()==HitResult.Type.BLOCK){impact(world,player,hit,sustained);flowing.clear(i);break;}
                    lo=next;
                }
                if(hi>=FLIGHT)flowing.clear(i);
            }
            lastTick=now;return !flowing.isEmpty();
        }
    }
    private static final Map<ServerLevel,List<FluidSection>> active=new IdentityHashMap<>();
    static void register(net.minecraftforge.eventbus.api.IEventBus bus) {
        dev.junran.forge.RegisterPayloadHandlersEvent.setup((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");
            r.playToServer(Release.ID,StreamCodec.<Release>of((b,m)->b.writeVarInt(m.slot),b->new Release(b.readVarInt())),(m,c)->{
                if(c.player() instanceof ServerPlayer p){var map=valves.get(p.serverLevel());if(map!=null){var v=map.get(p.getUUID());if(v!=null && v.slot==m.slot && v.auto){end(v);map.remove(p.getUUID());}}}});
            r.playToClient(BodyCurl.ID,StreamCodec.<BodyCurl>of((b,m)->{
                b.writeVarInt(m.target);dev.junran.forge.Vectors.write(b,m.offset);dev.junran.forge.Vectors.write(b,m.normal);b.writeFloat(m.scale);
            },b->new BodyCurl(b.readVarInt(),dev.junran.forge.Vectors.read(b),dev.junran.forge.Vectors.read(b),b.readFloat())),(m,c)->dev.junran.gunworkshop.client.ReviewedCremator.body(m));
            r.playToClient(End.ID,StreamCodec.<End>of((b,m)->{b.writeVarInt(m.actor);b.writeVarLong(m.last);},b->new End(b.readVarInt(),b.readVarLong())),
                (m,c)->dev.junran.gunworkshop.client.CrematorPlume.close(m.actor,m.last));
            r.playToServer(Ignition.ID,StreamCodec.<Ignition>of((b,m)->b.writeVarInt(m.slot),
                    b->new Ignition(b.readVarInt())),(m,c)->{if(c.player() instanceof ServerPlayer p)CrematorPack.toggle(p,m.slot);});
            r.playToClient(Wave.ID,StreamCodec.<Wave>of(
                    (b,m)->{b.writeVarInt(m.actor);dev.junran.forge.Vectors.write(b,m.origin);dev.junran.forge.Vectors.write(b,m.direction);b.writeBoolean(m.continuous);b.writeVarLong(m.tick);b.writeBoolean(m.first);},
                    b->new Wave(b.readVarInt(),dev.junran.forge.Vectors.read(b),dev.junran.forge.Vectors.read(b),b.readBoolean(),b.readVarLong(),b.readBoolean())),
                    (m,c)->dev.junran.gunworkshop.client.CrematorPlume.accept(m));
        });
        MinecraftForge.EVENT_BUS.addListener((LevelTickEvent e)->{if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;if(e.level instanceof ServerLevel w) tick(w);});
        MinecraftForge.EVENT_BUS.addListener((LevelEvent.Unload e)->{if(e.getLevel() instanceof ServerLevel w){active.remove(w);valves.remove(w);}});
    }
    public static Vec3 origin(LivingEntity user) {
        Vec3 eye=user.getEyePosition(), look=user.getLookAngle();
        Vec3 side=look.cross(new Vec3(0,1,0)).normalize();
        double hand=user.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT?1:-1;
        Vec3 to=eye.add(look.scale(.94)).add(side.scale(hand*.28)).add(0,-.46,0);
        var hit=clip(user,eye,to);
        return hit.getType()==HitResult.Type.BLOCK?hit.getLocation().lerp(eye,.04):to;
    }
    private static BlockHitResult clip(LivingEntity user,Vec3 from,Vec3 to) {
        return user.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,user));
    }
    private static Vec3 aim(LivingEntity user) {
        Vec3 eye=user.getEyePosition();
        Vec3 to=clip(user,eye,eye.add(user.getLookAngle().scale(REACH+1))).getLocation().subtract(origin(user));
        return to.dot(user.getLookAngle())>.005?to.normalize():user.getLookAngle();
    }
    public static double clearDistance(LivingEntity user) {
        Vec3 from=origin(user);
        return clip(user,from,from.add(aim(user).scale(REACH))).getLocation().distanceTo(from);
    }
    public static int substeps(Vec3 a,Vec3 b){return net.minecraft.util.Mth.clamp((int)Math.ceil(REACH*a.distanceTo(b)/.45),2,64);}
    public static Vec3 direction(Vec3 a,Vec3 b,double t){
        if(t<=0)return a;if(t>=1)return b;
        if(a.dot(b)<-.90){
            double yaw=Math.atan2(a.x,a.z),turn=Math.IEEEremainder(Math.atan2(b.x,b.z)-yaw,2*Math.PI);
            double pitch=(1-t)*Math.asin(net.minecraft.util.Mth.clamp(a.y,-1,1))+t*Math.asin(net.minecraft.util.Mth.clamp(b.y,-1,1));yaw+=turn*t;
            return new Vec3(Math.sin(yaw)*Math.cos(pitch),Math.sin(pitch),Math.cos(yaw)*Math.cos(pitch));
        }return a.lerp(b,t).normalize();
    }
    private static void launch(ServerPlayer player,Valve v,boolean first) {
        var stream=active.computeIfAbsent(player.serverLevel(),world->new ArrayList<>());
        Vec3 from=origin(player),dir=aim(player);
        boolean sustained=v.auto;
        stream.add(new FluidSection(player,v,player.level().getGameTime(),from,dir,!first && v.previousOrigin.distanceToSqr(from)<9));
        v.previousOrigin=from;v.previousDir=dir;
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,new Wave(player.getId(),from,dir,sustained,player.level().getGameTime(),first));
    }
    private static void tick(ServerLevel world){
        var sessions=valves.get(world);if(sessions!=null){sessions.values().removeIf(v->{if(v.owner.level()==world&&sample(v,world.getGameTime()))return false;end(v);return true;});if(sessions.isEmpty())valves.remove(world);}
        for(var player:world.players())CrematorPack.idle(player,world.getGameTime());
        var stream=active.get(world);
        if(stream==null)return;
        var touched=new HashMap<UUID,Set<Integer>>();
        stream.removeIf(section->{var player=world.getServer().getPlayerList().getPlayer(section.owner);
            return player==null || player.level()!=world || !section.step(world,player,world.getGameTime(),touched.computeIfAbsent(section.owner,k->new HashSet<>()));});
        if(stream.isEmpty())active.remove(world);
    }
    private static void touch(ServerLevel world,ServerPlayer player,Vec3 from,Vec3 end,double radius,Set<Integer> touched){
        var axis=end.subtract(from);double length=axis.lengthSqr();if(length<1e-10)return;
        for(var mob:world.getEntitiesOfClass(LivingEntity.class,new AABB(from,end).inflate(radius),e->e!=player && e.isAlive() && !e.isSpectator() && !touched.contains(e.getId()))){
            if(mob instanceof net.minecraft.world.entity.player.Player other && (other.isCreative() || !player.canHarmPlayer(other)))continue;
            var box=mob.getBoundingBox();
            var expanded=box.inflate(radius);var entry=expanded.contains(from)?from:expanded.clip(from,end).orElse(null);
            if(entry==null)continue;
            var near=from.add(axis.scale(net.minecraft.util.Mth.clamp(box.getCenter().subtract(from).dot(axis)/length,0,1)));
            // Test the centreline, its closest approach, and both ends of this short slice.
            // The last lateral ray must also be clear: a grazing overlap across a wall is not contact.
            Vec3 contact=null, normal=null;
            for(var p:List.of(near,entry,from,end)){
                var q=new Vec3(net.minecraft.util.Mth.clamp(p.x,box.minX,box.maxX),net.minecraft.util.Mth.clamp(p.y,box.minY,box.maxY),net.minecraft.util.Mth.clamp(p.z,box.minZ,box.maxZ));
                if(p.distanceToSqr(q)<=radius*radius && (p.distanceToSqr(q)<1e-9 || clip(player,p.lerp(from,.001),q).getType()==HitResult.Type.MISS)){
                    contact=q;normal=p.subtract(q).normalize();
                    if(normal.lengthSqr()<.1){var back=axis.normalize().scale(box.getXsize()+box.getYsize()+box.getZsize()+1);
                        contact=box.clip(q.subtract(back),q.add(axis.scale(.001))).orElse(q);
                        var rel=contact.subtract(box.getCenter());double x=rel.x/Math.max(.001,box.getXsize()),y=rel.y/Math.max(.001,box.getYsize()),z=rel.z/Math.max(.001,box.getZsize());
                        normal=Math.abs(x)>=Math.max(Math.abs(y),Math.abs(z))?new Vec3(Math.copySign(1,x),0,0):Math.abs(y)>Math.abs(z)?new Vec3(0,Math.copySign(1,y),0):new Vec3(0,0,Math.copySign(1,z));}
                    break;}
            }
            if(contact==null)continue;
            long now=world.getGameTime();Long prior=lastCurl.get(mob);
            if(prior==null || now<prior || now-prior>=3){lastCurl.put(mob,now);
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(mob,new BodyCurl(mob.getId(),contact.subtract(mob.position()),normal,(float)net.minecraft.util.Mth.clamp(mob.getBbWidth()*.55,.19,.68)));}
            touched.add(mob.getId());
            mob.hurt(new net.minecraft.world.damagesource.DamageSource(world.registryAccess()
                .registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(CONTACT),player),1f);
        }
    }
    private static void impact(ServerLevel level,ServerPlayer player,BlockHitResult hit,boolean sustained) {
        Vec3 normal=Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        Vec3 at=hit.getLocation().add(normal.scale(.045));
        if(!level.getFluidState(hit.getBlockPos()).isEmpty()){
            level.sendParticles(ParticleTypes.CLOUD,at.x,at.y,at.z,5,.12,.06,.12,.025);return;
        }
        ignite(level,player,hit);
        // Trace along the exposed side, then back into the surface. A corner or hole interrupts the fan.
        for(Direction edge:Direction.values()){
            if(edge.getAxis()==hit.getDirection().getAxis())continue;
            var tangent=Vec3.atLowerCornerOf(edge.getNormal());
            var out=at.add(tangent.scale(sustained?1.12:.39));
            Vec3 end=clip(player,at,out).getLocation();
            for(int i=1;i<=3;i++){
                var probe=at.lerp(end,i/3d);
                var contact=clip(player,probe,probe.subtract(normal.scale(.28)));
                if(contact.getType()!=HitResult.Type.BLOCK || contact.getDirection()!=hit.getDirection()
                        || !level.getFluidState(contact.getBlockPos()).isEmpty())break;
                if(sustained && i==3)ignite(level,player,contact);
            }
        }
    }
    public static void ignite(ServerLevel level,ServerPlayer player,BlockHitResult hit) {
        var target=hit.getBlockPos().relative(hit.getDirection());
        if(!level.getGameRules().getBoolean(GameRules.RULE_DOFIRETICK) || !level.isInWorldBounds(target)
                || !player.mayBuild() || !level.mayInteract(player,target) || !level.getWorldBorder().isWithinBounds(target)
                || !level.isEmptyBlock(target) || !BaseFireBlock.getState(level,target).canSurvive(level,target))return;
        var tool=new ItemStack(Items.FLINT_AND_STEEL);
        // Enter MinecraftForge's ordinary item placement path so protection handlers can reject the fire.
        tool.useOn(new UseOnContext(level,player,InteractionHand.MAIN_HAND,tool,hit){});
    }
}
