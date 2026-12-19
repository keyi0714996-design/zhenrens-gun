package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import dev.junran.forge.PacketDistributor;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Pack-defined flight; SBW still owns the sweep, damage, attribution and block impacts. */
public final class ImportedBullet extends ProjectileEntity {
    private static final EntityDataAccessor<Float> DRAG = SynchedEntityData.defineId(ImportedBullet.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DROP = SynchedEntityData.defineId(ImportedBullet.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LIFE = SynchedEntityData.defineId(ImportedBullet.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TRACER = SynchedEntityData.defineId(ImportedBullet.class, EntityDataSerializers.INT);
    private static final WeakHashMap<Entity, Long> shotCounts = new WeakHashMap<>();
    private static final class Volley { final long id; int count; Volley(long id){this.id=id;} }
    private static final ThreadLocal<Volley> shotFrame=new ThreadLocal<>();
    private static final AtomicLong nextVolley=new AtomicLong();
    public static void withLaserVolley(ShootParameters shot,Runnable trigger){
        var previous=shotFrame.get();
        try{
            if(PackBridge.laser(shot.data.stack)!=null)shotFrame.set(new Volley(nextVolley.incrementAndGet()));
            else shotFrame.remove();
            trigger.run();
        }finally{
            if(previous==null)shotFrame.remove();else shotFrame.set(previous);
        }
    }
    private ImportedLaserSpec laser;
    private long laserVolley;
    private Vec3 laserStart, laserImpact;
    private boolean offhand;
    private int igniteTicks, fuseTicks, cluster;
    private java.util.UUID guideTarget;
    private ProjectileProfile.Guidance guidance;
    public ImportedBullet(EntityType<? extends ProjectileEntity> type, Level level) {
        super(type,level);
        // The parent advances and collides first. Apply both motion terms together before its sync packet.
        super.setCustomGravity(0);
        super.setUnderwaterMotionScale(1);
    }
    @Override protected void defineSynchedData() {
        // The compile-only SBW JAR exposes its implementation under the Forge SRG name.
        super.m_8097_();
        entityData.define(DRAG,.01f);entityData.define(DROP,0f);entityData.define(LIFE,200);entityData.define(TRACER,-1);
    }
    public boolean workshopLaser(){return laser!=null;}
    public boolean workshopKinetic(){return laser==null&&guidance==null&&guideTarget==null&&cluster==0&&fuseTicks==0&&igniteTicks==0;}
    public int tracerColor() { return entityData.get(TRACER); }
    public void configure(ShootParameters shot) {
        ProjectileProfile profile = PackBridge.flight(shot.data.stack);
        if (profile == null || level().isClientSide) return;
        laser=PackBridge.laser(shot.data.stack);
        var entry=PackBridge.weapon(shot.data.stack);
        if(entry!=null&&entry.has("explosivePayload")){
            var payload=entry.getAsJsonObject("explosivePayload");
            fuseTicks=payload.get("fuseTicks").getAsInt();
            if("staged_charge".equals(PackInput.str(payload,"adaptation",""))){
                int tier=ImportedPayload.tier(shot.power);
                setDamage((float)(getDamage()/Math.max(ImportedPayload.MINIMUM,shot.power)));
                double speed=shot.data.get(com.atsuishio.superbwarfare.data.gun.GunProp.VELOCITY);
                setDeltaMovement(getDeltaMovement().normalize().scale(speed));setVelocity((float)speed);
                if(tier==2){setDamage(getDamage()*2);setExplosionDamage(getExplosionDamage()*1.6f);setExplosionRadius(getExplosionRadius()*1.5f);}
                if(tier==3){setDeltaMovement(getDeltaMovement().normalize().scale(.005));setVelocity(.005f);fuseTicks=1;}
            }
        }
        if(laser!=null){
            laserStart=position();igniteTicks=laser.igniteTicks();
            var volley=shotFrame.get();
            if(volley==null)volley=new Volley(nextVolley.incrementAndGet());
            laserVolley=volley.id;
            int index=volley.count++;
            if(laser.scatter()!=null){
                double speed=getDeltaMovement().length();
                if(speed>1e-8)setDeltaMovement(laser.scatter().direction(shot.shootDirection,index,laserVolley,shot.zoom).scale(speed));
            }
            offhand=shot.shooter instanceof LivingEntity e&&e.getOffhandItem()==shot.data.stack;
        }
        if(PackBridge.ignites(dev.junran.gunworkshop.RevolverCylinder.model(shot.data.selectedAmmoConsumer())))setFireLevel(Math.max(1,getFireLevel()));
        entityData.set(DRAG,profile.drag());
        if(ImportedPayload.cluster(shot.data.stack))ImportedPayload.cluster(this,shot);
        if (profile.interval() >= 0 && shot.shooter != null) {
            long count = shotCounts.merge(shot.shooter,1L,Long::sum);
            if (count % (1L + profile.interval()) == 0) entityData.set(TRACER,profile.rgb());
        }
        if(profile.guidance()!=null){
            var control=profile.guidance();
            if(control.mode(shot.data)&&(!control.aimOnly()||shot.zoom)){
                if(shot.shooter instanceof LivingEntity actor){
                    var mark=ImportedFireControl.select(actor,profile);
                    if(mark!=null){guideTarget=mark.entity().getUUID();guidance=control;}
                }
            }else if(!control.mode(shot.data)){
                if(control.directSpeed()>0){setDeltaMovement(getDeltaMovement().normalize().scale(control.directSpeed()));setVelocity((float)control.directSpeed());}
                if(control.directLife()>0)setLife(control.directLife());
            }
        }else if(shot.shooter instanceof LivingEntity actor)ImportedFireControl.release(this,actor,profile);
    }
    void setDrag(float value){entityData.set(DRAG,value);}
    void setCluster(int kind,int fuse){cluster=kind;fuseTicks=fuse;}
    private void releaseCluster(Vec3 origin){
        int branch=cluster;if(branch==0||level().isClientSide)return;
        cluster=0;
        Vec3 forward=getDeltaMovement().normalize();
        if(forward.lengthSqr()<.5)forward=new Vec3(0,0,1);
        var tangent=forward.cross(Math.abs(forward.y)>.96?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        var up=tangent.cross(forward).normalize();
        for(int i=0;i<25;i++){
            var child=PackBridge.kinetic.get().create(level());if(child==null)continue;
            double angle=i*2.3999632297;double spread=(branch==2?.31:.53)*Math.sqrt((i+.5)/25);
            Vec3 direction=forward.add(tangent.scale(Math.cos(angle)*spread)).add(up.scale(Math.sin(angle)*spread)).normalize();
            double speed=Math.max(1.4,getDeltaMovement().length())*(branch==2?.94:.85);
            child.setOwner(getOwner());child.setGunItemId(getGunItemId());child.setPos(origin);child.setDeltaMovement(direction.scale(speed));
            child.setVelocity((float)speed);child.setDamage(600);child.setExplosionDamage(80);child.setExplosionRadius(branch==2?6:5);
            child.setExplosionDestroy(false);child.setLife(branch==2?30:35);child.setDrag(.075f);
            child.setCustomGravity(branch==2?0:.375f);child.fuseTicks=branch==2?2+i/2:0;
            child.getPersistentData().putString("JunranPortedWeapon",getPersistentData().getString("JunranPortedWeapon"));
            String mark=dev.junran.gunworkshop.HoleRules.MARK;
            if(getPersistentData().contains(mark))child.getPersistentData().put(mark,getPersistentData().getCompound(mark).copy());
            child.updateHeading();level().addFreshEntity(child);
        }
    }
    @Override public void tick(){
        if(!level().isClientSide&&fuseTicks>0&&tickCount>=fuseTicks&&getExplosionDamage()>0&&getExplosionRadius()>0){
            releaseCluster(position());
            new com.atsuishio.superbwarfare.tools.CustomExplosion.Builder(this).attacker(getOwner())
                    .damage(getExplosionDamage()).radius(getExplosionRadius()).position(position()).destroyBlock(hasExplosionDestroy()).explode();
            discard();return;
        }
        if(guidance!=null&&guideTarget!=null&&level() instanceof net.minecraft.server.level.ServerLevel server
                &&server.getEntity(guideTarget) instanceof LivingEntity target&&target.isAlive()){
            setDeltaMovement(ImportedFireControl.steer(getDeltaMovement(),target.getBoundingBox().getCenter().subtract(position()),guidance));
            updateHeading();
        }
        super.tick();
    }
    @Override public void setCustomGravity(float value) { entityData.set(DROP,value); }
    @Override public float getCustomGravity() { return entityData.get(DROP); }
    @Override public void setUnderwaterMotionScale(float ignored) { super.setUnderwaterMotionScale(1); }
    @Override public void setLife(int value) {
        super.setLife(value);
        entityData.set(LIFE,value);
    }
    private void sendLaser() {
        if(laserStart!=null){
            Vec3 end=laserImpact==null?position():laserImpact;
            if(getOwner()!=null && laserStart.distanceToSqr(end)>1e-8)
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(getOwner(),
                        new ImportedLaserPulse(getOwner().getId(),offhand,laserVolley,laserStart,end,
                                laser.color(),laser.width(),laser.visibleTicks(),laserImpact!=null));
            laserStart=null;laserImpact=null;
        }
    }
    @Override public void syncMotion() {
        sendLaser();
        boolean water=isInWater();
        setDeltaMovement(getDeltaMovement().scale(water ? .6 : 1 - entityData.get(DRAG))
                .add(0,-entityData.get(DROP)*(water ? .6 : 1),0));
        if (tickCount >= (long)entityData.get(LIFE)-1) discard();
        if (!isRemoved()) super.syncMotion();
    }
    @Override public void onHit(HitResult result) {
        if(cluster!=0&&result.getType()!=HitResult.Type.MISS)
            releaseCluster(result.getLocation().subtract(getDeltaMovement().normalize().scale(.1)));
        if(laserStart!=null && result.getType()!=HitResult.Type.MISS
                && (laserImpact==null || laserStart.distanceToSqr(result.getLocation())<laserStart.distanceToSqr(laserImpact)))
            laserImpact=result.getLocation();
        super.onHit(result);
        if(isRemoved())sendLaser();
    }
    @Override public void afterHitEntity(EntityHitResult result) {
        if(igniteTicks>0 && !level().isClientSide && !result.getEntity().fireImmune()){
            Entity target=result.getEntity();
            if(target instanceof net.minecraftforge.entity.PartEntity<?> part) target=part.getParent();
            if(!target.fireImmune())target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(),igniteTicks));
        }
        super.afterHitEntity(result);
    }
    @Override protected void addAdditionalSaveData(CompoundTag n) {
        super.addAdditionalSaveData(n);
        n.putFloat("PackDrag",entityData.get(DRAG)); n.putFloat("PackDrop",getCustomGravity());
        n.putInt("PackLife",entityData.get(LIFE)); n.putInt("PackAge",tickCount); n.putInt("PackTracer",tracerColor());
        if(igniteTicks>0)n.putInt("PackLaserIgnite",igniteTicks);
        if(fuseTicks>0)n.putInt("PackFuseTicks",fuseTicks);
        if(cluster>0)n.putInt("PackCluster",cluster);
    }
    @Override protected void readAdditionalSaveData(CompoundTag n) {
        super.readAdditionalSaveData(n);
        igniteTicks=n.getInt("PackLaserIgnite");fuseTicks=n.getInt("PackFuseTicks");
        cluster=net.minecraft.util.Mth.clamp(n.getInt("PackCluster"),0,2);
        if(n.contains("PackAge")){
            entityData.set(DRAG,n.getFloat("PackDrag"));setCustomGravity(n.getFloat("PackDrop"));
            setLife(n.getInt("PackLife"));tickCount=n.getInt("PackAge");entityData.set(TRACER,n.getInt("PackTracer"));
        }
    }
}
