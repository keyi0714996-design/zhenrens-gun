package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.entity.projectile.IAdvancedHitDetection;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.init.ModDamageTypes;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class WorkshopSpear extends Projectile {
    private static final boolean HAS_PARTS=net.neoforged.fml.ModList.get().isLoaded("junran_vehicle_parts");
    private static final EntityDataAccessor<String> AMMO = SynchedEntityData.defineId(WorkshopSpear.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> EMBEDDED = SynchedEntityData.defineId(WorkshopSpear.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RECOVER = SynchedEntityData.defineId(WorkshopSpear.class, EntityDataSerializers.BOOLEAN);
    static final double NOSE = 9.71749/16;
    private static final EntityDataAccessor<Integer> TETHER_OWNER = SynchedEntityData.defineId(WorkshopSpear.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3f> LINE = SynchedEntityData.defineId(WorkshopSpear.class,EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> FALLING = SynchedEntityData.defineId(WorkshopSpear.class,EntityDataSerializers.BOOLEAN);
    private UUID reelGun, lineSession;
    private net.minecraft.core.BlockPos fixedBlock, otherBlock;
    private boolean startAnchor;
    private long expiresAt=-1;
    public boolean startAnchor(){return startAnchor;}
    public long expires(){return expiresAt;}
    public boolean hasLine(){return entityData.get(LINE).lengthSquared()>0;}
    public Vec3 tail(){
        var tail=new org.joml.Vector3f(0,0,.65f).rotate(modelRotation(getYRot(),getXRot()));
        return position().add(tail.x,tail.y,tail.z);
    }
    public Vec3 lineEnd(){var offset=entityData.get(LINE);return position().add(offset.x,offset.y,offset.z);}
    private void joinSpan(ServerLevel world, SpearProfiles.Profile profile){
        if (!(getOwner() instanceof Player player) || hostId!=null || fixedBlock==null)return;
        var stack=dev.junran.gunworkshop.GunHandling.heldStack(player);
        if(!FieldLine.equipped(stack) || !lineSession.equals(FieldLine.session(stack)))return;
        var first=FieldLine.pending(player);
        if(first==null){
            startAnchor=true;FieldLine.remember(stack,this);FieldLine.say(player,"anchor_ready");return;
        }
        var a=tail();var b=first.tail();double dist=a.distanceTo(b);
        if(dist<2 || dist>profile.cableLength() || !FieldLine.clearSpan(world,a,b,this)){
            FieldLine.say(player,"bad_span");detach();return;
        }
        entityData.set(LINE,b.subtract(position()).toVector3f());
        otherBlock=first.fixedBlock;
        first.expiresAt=expiresAt;
        first.startAnchor=false;
        FieldLine.update(stack,n->n.remove(FieldLine.PENDING));
        FieldLine.say(player,"line_ready");detach();
    }
    private boolean pullShooter;
    private long detonateAt = -1;
    public boolean isEmbedded() { return entityData.get(EMBEDDED); }
    public int tetherOwner() { return entityData.get(TETHER_OWNER); }

    private final Set<UUID> hit = new HashSet<>();
    private int age;
    private UUID hostId;
    private int missingHostTicks;
    private Vec3 vehicleDirection;
    private boolean released;
    private ItemStack shaft=ItemStack.EMPTY;
    private float hitDamage = -1, headMultiplier, armorBypass;
    private Vec3 localOffset = Vec3.ZERO;
    private float localYaw;
    private Vec3 trackedPosition;
    private float trackedYaw, trackedPitch;

    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        trackedPosition = new Vec3(x, y, z);
        trackedYaw = yaw;
        trackedPitch = pitch;
    }
    @Override public double lerpTargetX() { return trackedPosition == null ? getX() : trackedPosition.x; }
    @Override public double lerpTargetY() { return trackedPosition == null ? getY() : trackedPosition.y; }
    @Override public double lerpTargetZ() { return trackedPosition == null ? getZ() : trackedPosition.z; }
    @Override public float lerpTargetYRot() { return trackedPosition == null ? getYRot() : trackedYaw; }
    @Override public float lerpTargetXRot() { return trackedPosition == null ? getXRot() : trackedPitch; }

    public WorkshopSpear(EntityType<? extends WorkshopSpear> type, Level level) { super(type, level); }

    public ResourceLocation ammoId() { return ResourceLocation.tryParse(entityData.get(AMMO)); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(AMMO, "");
        b.define(TETHER_OWNER, -1);
        b.define(LINE,new org.joml.Vector3f());
        b.define(EMBEDDED, false).define(RECOVER,false).define(FALLING,false);
    }

    private double nose(){return BowAmmoTypes.utility(ammoId())?WorkshopArrow.NOSE:NOSE;}
    public void finishLaunch(ShootParameters shot) {
        setOwner(shot.shooter);
        var profile = SpearProfiles.get(ammoId());
        if(profile!=null&&profile.durability()>0)shaft=ShaftAmmo.recoverable(shot.data,shot.shooter);
        if (profile != null && profile.payload() == SpearProfiles.Payload.TETHER && shot.shooter instanceof Player player
                && FieldLine.equipped(shot.data.stack)) {
            lineSession=FieldLine.session(shot.data.stack);
            if(lineSession==null){
                reelGun=reelIdentity(shot.data,true);
                pullShooter=player.isShiftKeyDown();
                if(FieldLine.beginGrapple(player,shot.data.stack,this,reelGun))entityData.set(TETHER_OWNER,player.getId());
                else detach();
            }
        }
        if (profile != null && profile.payload() == SpearProfiles.Payload.DELAYED)
            detonateAt = level().getGameTime() + profile.delayTicks();
        hitDamage = (float)(shot.data.get(GunProp.DAMAGE) * Math.max(0, shot.power));
        headMultiplier = shot.data.get(GunProp.HEADSHOT).floatValue();
        armorBypass = net.minecraft.util.Mth.clamp(shot.data.get(GunProp.BYPASSES_ARMOR).floatValue(), 0, 1);
        if (shot.shooter instanceof Player player && (shot.data.stack == player.getMainHandItem()
                || shot.data.stack == player.getOffhandItem())) {
            if(BowAmmoTypes.utility(ammoId())){
                setDeltaMovement(BowBallistics.launch(getDeltaMovement(),.21));align();return;
            }
            var sight = player.getLookAngle();
            setPos(player.getEyePosition());
            shoot(sight.x, sight.y, sight.z, (float)getDeltaMovement().length(), 0);
        }
    }
    /** The authored point faces local -Z. Projectile yaw increases from +Z towards +X. */
    public static org.joml.Quaternionf modelRotation(float yaw,float pitch) {
        return new org.joml.Quaternionf().rotationY((180+yaw)*net.minecraft.util.Mth.DEG_TO_RAD)
            .rotateX(pitch*net.minecraft.util.Mth.DEG_TO_RAD);
    }

    private void align() {
        orient(getDeltaMovement());
    }

    private void orient(Vec3 v) {
        setYRot((float)Math.toDegrees(Math.atan2(v.x, v.z)));
        setXRot((float)Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())));
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel world)) {
            if (trackedPosition != null) {
                // Keep two consecutive authoritative poses for partial-tick rendering.
                Vec3 flight = trackedPosition.subtract(position());
                if (!entityData.get(EMBEDDED) && !entityData.get(FALLING) && flight.lengthSqr() > .0001) {
                    var particle = isInWater() ? net.minecraft.core.particles.ParticleTypes.BUBBLE : net.minecraft.core.particles.ParticleTypes.CRIT;
                    for (int i = 0; i < 4; i++) {
                        Vec3 point = position().add(flight.scale(i / 4.0));
                        level().addParticle(particle, point.x, point.y, point.z, -flight.x * .04, .025, -flight.z * .04);
                    }
                }
                setPos(trackedPosition);
                setRot(trackedYaw, trackedPitch);
                trackedPosition = null;
            }
            return;
        }
        var profile = SpearProfiles.get(ammoId());
        if (profile == null) { discard(); return; }
        ++age;
        if (expiresAt>=0 && world.getGameTime()>=expiresAt) {discard();return;}
        boolean plain = profile.payload()==SpearProfiles.Payload.PLAIN;
        if (entityData.get(FALLING)) { fallTick(world);return; }
        if (plain && isEmbedded() && fixedBlock!=null) {
            var axis=new org.joml.Vector3f(0,0,-1).rotate(modelRotation(getYRot(),getXRot()));
            var tip=position().add(new Vec3(axis).scale(nose()));
            if(!EmbeddedShaft.supported(world,fixedBlock,tip)){beginFall();return;}
        } else if (lostSupport(world,fixedBlock) || lostSupport(world,otherBlock)) {
            if(!shaft.isEmpty())spawnAtLocation(shaft);discard();return;
        }
        if (reelGun != null && !checkReel(profile)) detach();
        if (profile.payload() == SpearProfiles.Payload.DELAYED && detonateAt < 0)
            detonateAt = world.getGameTime() + profile.delayTicks();
        if (entityData.get(EMBEDDED)) {
            Entity anchor = hostId == null ? null : world.getEntity(hostId);
            if (plain && hostId!=null) {
                // A saved host can arrive a few ticks later than its attached entity.
                if(anchor==null ? ++missingHostTicks>=20 : !anchor.isAlive()){beginFall();return;}
                if(anchor!=null)missingHostTicks=0;
            }
            if (anchor != null && vehicleDirection != null) {
                var frame = vehicleFrame(anchor);
                setPos(transform(frame, localOffset, true));
                orient(transform(frame, vehicleDirection, false));
            } else if (anchor instanceof LivingEntity host) {
                float angle = host.yBodyRot;
                setPos(host.position().add(localOffset.yRot((float)Math.toRadians(-angle))));
                setYRot(localYaw - angle);
            }
            if (reelGun != null) windCable(anchor);
            if (due(world, profile)) detonate(world, position(), null, false);
            else if (expiresAt<0 && age >= profile.embedTicks()) discard();
            return;
        }
        if (due(world, profile)) { detonate(world, position(), null, false); return; }
        if (profile.releaseOnExpiry() && profile.airburstTicks() > 0 && age > profile.airburstTicks())
            release(world, position(), profile);
        if (age >= profile.flightTicks()) {
            if (profile.releaseOnExpiry()) release(world, position(), profile);
            discard();
            return;
        }
        Vec3 start = position(), step = getDeltaMovement(), end = start.add(step);
        dev.junran.gunworkshop.BlockHoles.track(world,this,start);
        var wall = world.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean blocked = wall.getType() != HitResult.Type.MISS;
        Vec3 limit = blocked ? wall.getLocation() : end;
        var hits = new java.util.PriorityQueue<EntityHitResult>(Comparator.comparingDouble(h -> start.distanceToSqr(h.getLocation())));
        for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class,
                getBoundingBox().expandTowards(step).inflate(.12), target -> canHitEntity(target) && target.isAlive()
                        && !hit.contains(target.getUUID()) && target != getOwner() && mayDamage(getOwner(),target))) {
            var box = target.getBoundingBox().inflate(.055);
            if (box.contains(start)) hits.add(new EntityHitResult(target, start));
            else box.clip(start, limit).ifPresent(pos -> hits.add(new EntityHitResult(target, pos)));
        }
        var sweep = getBoundingBox().expandTowards(step).inflate(.12);
        for (Entity target : world.getEntities(this, HAS_PARTS?VehicleGlazing.search(sweep):sweep, e -> (e instanceof VehicleEntity ||
                e instanceof net.minecraft.world.entity.vehicle.VehicleEntity) && e.isAlive() &&
                !e.isSpectator())) {
            boolean ownVehicle=getOwner()!=null && target.isPassengerOfSameVehicle(getOwner());
            if(target instanceof VehicleEntity vehicle && HAS_PARTS && VehicleGlazing.supported(vehicle)){
                var barrier=VehicleGlazing.trace(vehicle,start,limit,ownVehicle);
                if(barrier!=null)hits.add(barrier);
                continue;
            }
            if(ownVehicle)continue;
            Vec3 point;
            if (target instanceof VehicleEntity vehicle && !vehicle.enableAABB())
                point = IAdvancedHitDetection.clipObb(this, target, start, limit);
            else {
                var box = target.getBoundingBox();
                point = box.contains(start) ? start : box.clip(start, limit).orElse(null);
            }
            if (point != null) hits.add(new EntityHitResult(target, point));
        }
        while (!hits.isEmpty()) {
            var contact=hits.remove();
            var target = contact.getEntity();
            if(HAS_PARTS && contact instanceof VehicleGlazing.Pane pane){
                if(net.neoforged.neoforge.event.EventHooks.onProjectileImpact(this,pane))continue;
                // Utility shafts may break glass without inflicting direct damage on occupants or the chassis.
                double force=Math.max(profile.glassDamage(),hitDamage>=0?hitDamage:profile.damage());
                boolean shattered=pane.strike(force);
                if(profile.payload()==SpearProfiles.Payload.IMPACT){detonate(world,contact.getLocation(),target,true);return;}
                if(!shattered){embed(world,contact.getLocation(),target,profile);return;}
                // Re-query the newly opened pane. An occupant or block before the far pane still wins.
                var beyond=contact.getLocation().add(step.normalize().scale(.0001));
                if(limit.subtract(beyond).dot(step)>0){
                    var next=VehicleGlazing.trace((VehicleEntity)target,beyond,limit,getOwner()!=null && target.isPassengerOfSameVehicle(getOwner()));
                    if(next!=null)hits.add(next);
                }
                continue;
            }
            if (target instanceof VehicleEntity vehicle && !vehicle.enableAABB()
                    && !(HAS_PARTS && VehicleGlazing.supported(vehicle)))
                IAdvancedHitDetection.clipObb(this, target, start, limit);
            boolean hard = !(target instanceof LivingEntity mob) || mob.getArmorValue() >= profile.hardArmor() ||
                    target.getType().is(TagKey.create(Registries.ENTITY_TYPE, profile.stopsTag()));
            boolean stops = hard || hit.size() >= profile.passes();
            hit.add(target.getUUID());
            if (profile.payload() == SpearProfiles.Payload.IMPACT) {
                detonate(world, contact.getLocation(), target, true);
                return;
            }
            if (profile.payload() != SpearProfiles.Payload.TETHER) applyImpact(target, contact.getLocation(), profile);
            if (stops) { embed(world, contact.getLocation(), target, profile); return; }
        }
        if (blocked) {
            dev.junran.gunworkshop.BlockHoles.impact(world,this,wall.getBlockPos(),world.getBlockState(wall.getBlockPos()),limit);
            if (profile.payload() == SpearProfiles.Payload.IMPACT) detonate(world, limit, null, true);
            else {
                fixedBlock=wall.getBlockPos();
                var shape=world.getBlockState(fixedBlock).getCollisionShape(world,fixedBlock);
                var center=EmbeddedShaft.blockOrigin(limit,step.normalize(),nose(),.24,wall.getDirection(),fixedBlock,shape);
                embed(world, limit, null, profile, center);
            }
            return;
        }
        setPos(end);
        setDeltaMovement(step.scale(profile.drag()).add(0, -profile.gravity(), 0));
        align();
    }

    private void applyImpact(Entity target, Vec3 point, SpearProfiles.Profile profile) {
        float base = hitDamage >= 0 ? hitDamage : profile.damage();
        float bypass = hitDamage >= 0 ? armorBypass : profile.armorBypass();
        double eyeOffset = point.y - target.getEyeY();
        boolean head = target instanceof LivingEntity && eyeOffset > -.25 && eyeOffset < .30;
        float amount = base * (head ? (hitDamage >= 0 ? headMultiplier : profile.headshot()) : 1);
        if (bypass > 0) {
            var type = head ? ModDamageTypes.causeGunFireHeadshotAbsoluteDamage(registryAccess(), this, getOwner())
                            : ModDamageTypes.causeGunFireAbsoluteDamage(registryAccess(), this, getOwner());
            target.hurt(type, amount * bypass);
        }
        if (bypass < 1) {
            if (bypass > 0) target.invulnerableTime = 0;
            var type = head ? ModDamageTypes.causeGunFireHeadshotDamage(registryAccess(), this, getOwner())
                            : ModDamageTypes.causeGunFireDamage(registryAccess(), this, getOwner());
            target.hurt(type, amount * (1 - bypass));
        }
    }

    private void release(ServerLevel level, Vec3 position, SpearProfiles.Profile profile) {
        if (released || profile.payload() != SpearProfiles.Payload.CLOUD) return;
        released = true;
        GasPlume.release(level, position, profile, getOwner(), ammoId());
    }

    private void beginFall(){
        fixedBlock=null;hostId=null;vehicleDirection=null;missingHostTicks=0;
        entityData.set(RECOVER,false);entityData.set(EMBEDDED,false);entityData.set(FALLING,true);
        setDeltaMovement(0,-.04,0);setXRot(-90);
    }
    // A dislodged item only settles on terrain. Replaying embed() would wear it twice.
    private void fallTick(ServerLevel world){
        Vec3 down=new Vec3(0,-1,0);
        Vec3 move=new Vec3(0,getDeltaMovement().y*(isInWater()?.8:.98)-.04,0);
        var next=position().add(move);
        var contact=world.clip(new ClipContext(position(),next.add(down.scale(nose())),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,this));
        if(contact.getType()==HitResult.Type.MISS){setDeltaMovement(move);setPos(next);return;}
        fixedBlock=contact.getBlockPos();
        var shape=world.getBlockState(fixedBlock).getCollisionShape(world,fixedBlock);
        setPos(EmbeddedShaft.blockOrigin(contact.getLocation(),down,nose(),.24,contact.getDirection(),fixedBlock,shape));
        setDeltaMovement(Vec3.ZERO);
        entityData.set(FALLING,false);entityData.set(EMBEDDED,true);entityData.set(RECOVER,!shaft.isEmpty());
    }
    private boolean lostSupport(ServerLevel world,net.minecraft.core.BlockPos block) {
        return block!=null && world.hasChunkAt(block) && world.getBlockState(block).getCollisionShape(world,block).isEmpty();
    }
    private boolean due(ServerLevel level, SpearProfiles.Profile profile) {
        return profile.payload() == SpearProfiles.Payload.DELAYED && level.getGameTime() >= detonateAt;
    }

    private void detonate(ServerLevel world, Vec3 point, Entity target, boolean impact) {
        if (released) return;
        released = true;
        var actor = getOwner() instanceof LivingEntity living ? living : null;
        if (impact) {
            var rgo = new com.atsuishio.superbwarfare.entity.projectile.RgoGrenadeEntity(
                    com.atsuishio.superbwarfare.init.ModEntities.RGO_GRENADE.get(), world);
            rgo.setOwner(actor);
            rgo.setPos(point);
            rgo.performOnHit(target == null ? this : target, 0, false, 0);
        } else {
            var m67 = new com.atsuishio.superbwarfare.entity.projectile.HandGrenadeEntity(
                    com.atsuishio.superbwarfare.init.ModEntities.HAND_GRENADE.get(), world);
            m67.setOwner(actor);
            m67.setPos(point);
            m67.causeExplode(point);
        }
        discard();
    }

    static UUID reelIdentity(com.atsuishio.superbwarfare.data.gun.GunData gun, boolean create) {
        var component=net.minecraft.core.component.DataComponents.CUSTOM_DATA;
        var tag=gun.stack.getOrDefault(component,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        if(tag.hasUUID("JunranReelId"))return tag.getUUID("JunranReelId");
        if(gun.getUuid()!=null || !create)return gun.getUuid();
        var id=UUID.randomUUID();
        net.minecraft.world.item.component.CustomData.update(component,gun.stack,n->n.putUUID("JunranReelId",id));
        return id;
    }
    private boolean checkReel(SpearProfiles.Profile profile) {
        if (!(getOwner() instanceof Player p) || !p.isAlive() || p.isSpectator() || p.distanceToSqr(this) > profile.cableLength()*profile.cableLength())
            return false;
        if(!controls(p,dev.junran.gunworkshop.GunHandling.heldStack(p)))return false;
        entityData.set(TETHER_OWNER,p.getId());return true;
    }
    boolean controls(Player p,net.minecraft.world.item.ItemStack stack){
        return reelGun!=null && getOwner()==p && FieldLine.equipped(stack)
            && reelGun.equals(reelIdentity(com.atsuishio.superbwarfare.data.gun.GunData.from(stack),false));
    }
    void detach() {
        if(reelGun!=null && getOwner() instanceof Player p)FieldLine.forgetGrapple(dev.junran.gunworkshop.GunHandling.heldStack(p),getUUID());
        reelGun=null;entityData.set(TETHER_OWNER,-1);
    }
    void vault(net.minecraft.server.level.ServerPlayer p){
        if(!isEmbedded() || fixedBlock==null || p.distanceToSqr(this)>8 || p.isPassenger())return;
        var facing=Vec3.atCenterOf(fixedBlock).subtract(p.position());
        var landing=RopeVault.find(p,facing);
        if(landing!=null){detach();RopeVault.launch(p,landing);}
    }
    private void windCable(Entity anchor) {
        if (hostId != null && (anchor == null || !anchor.isAlive())) { detach(); return; }
        var owner = (Player)getOwner();
        boolean self = pullShooter || !(anchor instanceof LivingEntity) || anchor instanceof VehicleEntity;
        Entity moving = self ? owner : anchor;
        Vec3 target = self ? position() : owner.getEyePosition();
        Vec3 delta = target.subtract(moving.getBoundingBox().getCenter());
        double distance = delta.length();
        var desired=delta.normalize().scale(Math.clamp((distance-.48)*.30,0,1.15));
        if(self && !moving.onGround())desired=desired.add(0,.08,0);
        var velocity=moving.getDeltaMovement().lerp(desired,.58);
        moving.setDeltaMovement(velocity);
        moving.hurtMarked = true;
        moving.fallDistance = 0;
    }

    private static Matrix4d vehicleFrame(Entity host) {
        if (host instanceof VehicleEntity vehicle) return new Matrix4d(vehicle.getVehicleTransform(1));
        return new Matrix4d().translation(host.getX(),host.getY(),host.getZ())
                .rotateY(Math.toRadians(-host.getYRot())).rotateX(Math.toRadians(host.getXRot()));
    }

    private static Vec3 transform(Matrix4d frame, Vec3 value, boolean point) {
        var v = new Vector3d(value.x, value.y, value.z);
        if (point) frame.transformPosition(v); else frame.transformDirection(v);
        return new Vec3(v.x, v.y, v.z);
    }

    static boolean mayDamage(Entity source, LivingEntity target) {
        return !(source instanceof Player actor && target instanceof Player other && actor != other && !actor.canHarmPlayer(other));
    }

    private void embed(ServerLevel level, Vec3 point, Entity target, SpearProfiles.Profile profile) {
        embed(level,point,target,profile,null);
    }
    private void embed(ServerLevel level, Vec3 point, Entity target, SpearProfiles.Profile profile,Vec3 blockCenter) {
        align();
        Vec3 forward = getDeltaMovement().normalize();
        double depth=target==null?.24:.18;
        if(target instanceof LivingEntity mob){
            point=EmbeddedShaft.livingSurface(position(),point,forward,mob.getBoundingBox());
            depth=EmbeddedShaft.livingDepth(point,forward,mob.getBoundingBox(),.27);
        }
        Vec3 center=blockCenter==null?EmbeddedShaft.origin(point,forward,nose(),depth):blockCenter;
        setPos(center);
        if (target != null) {
            hostId = target.getUUID();
            if (target instanceof LivingEntity mob) {
                localOffset = center.subtract(mob.position()).yRot((float)Math.toRadians(mob.yBodyRot));
                localYaw = getYRot() + mob.yBodyRot;
            } else {
                var inverse = vehicleFrame(target).invert();
                localOffset = transform(inverse, center, true);
                vehicleDirection = transform(inverse, forward, false);
            }
        }
        entityData.set(EMBEDDED, true);
        setDeltaMovement(Vec3.ZERO);
        shaft=ShaftAmmo.wear(shaft,profile.durability(),target instanceof LivingEntity?1:2);
        entityData.set(RECOVER,!shaft.isEmpty());
        expiresAt=shaft.isEmpty()?level.getGameTime()+profile.embedTicks():Long.MAX_VALUE;
        if(profile.payload()==SpearProfiles.Payload.TETHER){
            if(lineSession!=null)joinSpan(level,profile);
        }
        if (reelGun != null) level.playSound(null,getX(),getY(),getZ(),
            net.minecraft.sounds.SoundEvent.createVariableRangeEvent(ResourceLocation.parse("junran_hd2:s11.reel")),
            net.minecraft.sounds.SoundSource.PLAYERS,.8f,1f);
        age = 0;
        release(level, point.subtract(forward.scale(.09)), profile);
    }
    public boolean attachedTo(Entity e){return hostId!=null&&hostId.equals(e.getUUID());}
    @Override public boolean isPickable(){return isAlive()&&isEmbedded()&&entityData.get(RECOVER)&&!hasLine()&&tetherOwner()<0;}
    @Override public float getPickRadius(){return .20f;}
    @Override public InteractionResult interact(Player p,InteractionHand hand){
        var host=level() instanceof ServerLevel world&&hostId!=null?world.getEntity(hostId):null;
        return EmbeddedShaft.pull(this,host,shaft,p,hand,isPickable()&&(level().isClientSide||expiresAt<0||level().getGameTime()<expiresAt));
    }

    @Override protected void addAdditionalSaveData(CompoundTag n) {
        super.addAdditionalSaveData(n);
        n.putString("Ammo",entityData.get(AMMO)); n.putBoolean("Embedded",entityData.get(EMBEDDED));
        n.putInt("Age",age);
        n.putLong("ExpiresAt",expiresAt);n.putBoolean("StartAnchor",startAnchor);
        if(lineSession!=null)n.putUUID("LineSession",lineSession);
        if(fixedBlock!=null)n.putLong("Support",fixedBlock.asLong());
        if(otherBlock!=null)n.putLong("OtherSupport",otherBlock.asLong());
        if(hasLine()){var d=entityData.get(LINE);n.putFloat("LineX",d.x);n.putFloat("LineY",d.y);n.putFloat("LineZ",d.z);}
        n.putLong("DetonateAt", detonateAt);
        if (reelGun != null) n.putUUID("ReelGun", reelGun);
        n.putBoolean("PullShooter", pullShooter);
        n.putBoolean("Released", released);
        if(entityData.get(FALLING))n.putBoolean("ShaftFalling",true);
        if(!shaft.isEmpty())n.put("ShaftStack",shaft.save(level().registryAccess()));
        if (hitDamage >= 0) {
            n.putFloat("HitDamage", hitDamage); n.putFloat("HeadMultiplier", headMultiplier); n.putFloat("ArmorBypass", armorBypass);
        }
        if (vehicleDirection != null) {
            n.putDouble("LocalDirX",vehicleDirection.x); n.putDouble("LocalDirY",vehicleDirection.y); n.putDouble("LocalDirZ",vehicleDirection.z);
        }
        if (hostId != null) {
            n.putUUID("Host",hostId); n.putDouble("LocalX",localOffset.x); n.putDouble("LocalY",localOffset.y);
            n.putDouble("LocalZ",localOffset.z); n.putFloat("LocalYaw",localYaw);
        }
        ListTag ids = new ListTag();
        for (UUID id : hit) ids.add(StringTag.valueOf(id.toString()));
        n.put("Hits",ids);
    }

    @Override protected void readAdditionalSaveData(CompoundTag n) {
        super.readAdditionalSaveData(n);
        entityData.set(AMMO,n.getString("Ammo")); entityData.set(EMBEDDED,n.getBoolean("Embedded"));
        entityData.set(FALLING,!isEmbedded()&&n.getBoolean("ShaftFalling"));
        hostId=null;missingHostTicks=0;
        age = n.getInt("Age");
        expiresAt=n.contains("ExpiresAt")?n.getLong("ExpiresAt"):-1;
        startAnchor=n.getBoolean("StartAnchor");
        lineSession=n.hasUUID("LineSession")?n.getUUID("LineSession"):null;
        fixedBlock=n.contains("Support")?net.minecraft.core.BlockPos.of(n.getLong("Support")):null;
        otherBlock=n.contains("OtherSupport")?net.minecraft.core.BlockPos.of(n.getLong("OtherSupport")):null;
        entityData.set(LINE,new org.joml.Vector3f(n.getFloat("LineX"),n.getFloat("LineY"),n.getFloat("LineZ")));
        released = n.contains("Released") ? n.getBoolean("Released") : entityData.get(EMBEDDED);
        shaft=ItemStack.parseOptional(level().registryAccess(),n.getCompound("ShaftStack"));
        entityData.set(RECOVER,isEmbedded()&&!shaft.isEmpty());
        detonateAt = n.contains("DetonateAt") ? n.getLong("DetonateAt") : -1;
        reelGun = n.hasUUID("ReelGun") ? n.getUUID("ReelGun") : null;
        pullShooter = n.getBoolean("PullShooter");
        hitDamage = n.contains("HitDamage") ? n.getFloat("HitDamage") : -1;
        headMultiplier = n.getFloat("HeadMultiplier"); armorBypass = n.getFloat("ArmorBypass");
        vehicleDirection = n.contains("LocalDirX") ? new Vec3(n.getDouble("LocalDirX"),n.getDouble("LocalDirY"),n.getDouble("LocalDirZ")) : null;
        if (n.hasUUID("Host")) {
            hostId=n.getUUID("Host"); localYaw=n.getFloat("LocalYaw");
            localOffset=new Vec3(n.getDouble("LocalX"),n.getDouble("LocalY"),n.getDouble("LocalZ"));
        }
        hit.clear();
        for (Tag id : n.getList("Hits",Tag.TAG_STRING)) hit.add(UUID.fromString(id.getAsString()));
    }
}
