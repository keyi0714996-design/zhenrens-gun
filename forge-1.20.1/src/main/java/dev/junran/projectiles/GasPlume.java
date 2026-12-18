package dev.junran.projectiles;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class GasPlume extends Entity {
    private static final EntityDataAccessor<Long> BORN = SynchedEntityData.defineId(GasPlume.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DURATION = SynchedEntityData.defineId(GasPlume.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(GasPlume.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(GasPlume.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> TOXIC=SynchedEntityData.defineId(GasPlume.class,EntityDataSerializers.BOOLEAN);
    private net.minecraft.resources.ResourceLocation ammo;
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> GAS =
        net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
            new net.minecraft.resources.ResourceLocation("junran_gun_workshop","spear_gas"));
    private float damage;
    private UUID source;

    public GasPlume(EntityType<? extends GasPlume> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void release(ServerLevel level, Vec3 point, SpearProfiles.Profile profile, Entity owner,net.minecraft.resources.ResourceLocation ammo) {
        GasPlume plume = new GasPlume(WorkshopProjectiles.PLUME.get(), level);
        plume.setPos(point);
        plume.entityData.set(BORN, level.getGameTime());
        plume.entityData.set(DURATION, profile.smokeTicks());
        plume.entityData.set(RADIUS, profile.radius());
        plume.entityData.set(COLOR, profile.smokeColor());
        plume.source = owner == null ? null : owner.getUUID();
        plume.damage = profile.gasDamage();
        plume.ammo=ammo;plume.entityData.set(TOXIC,profile.gasDamage()>0 || !profile.effects().isEmpty());
        if (level.addFreshEntity(plume)) {
            SuperbSmoke.marker(level,point,profile);
            level.playSound(null,point.x,point.y,point.z,com.atsuishio.superbwarfare.init.ModSounds.SM0KE_GRENADE_RELEASE.get(),
                net.minecraft.sounds.SoundSource.NEUTRAL,2f,1f);
        }
    }

    @Override protected void defineSynchedData() {
        entityData.define(TOXIC,false); entityData.define(BORN, 0L); entityData.define(DURATION, 100); entityData.define(RADIUS, 2f); entityData.define(COLOR,0x78aa32);
    }

    @Override public void tick() {
        super.tick();
        long age = Math.max(0, level().getGameTime() - entityData.get(BORN));
        int duration = entityData.get(DURATION);
        if (age >= duration) {
            if (!level().isClientSide) discard();
            return;
        }
        double radius = entityData.get(RADIUS) * (.13 + .87 * Math.min(1, age / (duration * .33)));
        if (level().isClientSide) {
            if(age%2==0) dev.junran.projectiles.client.PlumeVisuals.emit(position(),entityData.get(COLOR),age,duration,entityData.get(TOXIC),radius);
        } else if (age % 5 == 0 && level() instanceof ServerLevel world) {
            var profile=SpearProfiles.get(ammo);
            var effects=profile==null?java.util.List.<SpearProfiles.GasEffect>of():profile.effects();
            if(damage==0 && effects.isEmpty())return;
            Entity owner = source == null ? null : world.getEntity(source);
            Vec3 center = position().add(0,radius*.36,0);
            AABB area = new AABB(center,center).inflate(radius, radius*.77, radius);
            for (LivingEntity target : world.getEntitiesOfClass(LivingEntity.class, area)) {
                if (!target.isAlive() || target.isSpectator() || !WorkshopSpear.mayDamage(owner,target)) continue;
                Vec3 closest = areaContact(target.getBoundingBox(),center);
                if (closest.distanceToSqr(center) > radius*radius) continue;
                if (world.clip(new ClipContext(position(),closest,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,this)).getType() == HitResult.Type.MISS) {
                    if (damage > 0 && age % 20 == 0) {
                        var source = new net.minecraft.world.damagesource.DamageSource(
                            world.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(GAS), this, owner);
                        target.hurt(source, damage);
                    }
                    for(var effect:effects)target.addEffect(effect.instance(),owner);
                }
            }
        }
    }

    private static Vec3 areaContact(AABB box, Vec3 p) {
        return new Vec3(Mth.clamp(p.x,box.minX,box.maxX),Mth.clamp(p.y,box.minY,box.maxY),Mth.clamp(p.z,box.minZ,box.maxZ));
    }

    @Override protected void addAdditionalSaveData(CompoundTag n) {
        n.putLong("Born",entityData.get(BORN)); n.putFloat("Radius",entityData.get(RADIUS));
        n.putInt("Duration",entityData.get(DURATION)); n.putFloat("DamagePerSecond",damage);
        n.putBoolean("Toxic",entityData.get(TOXIC));
        n.putInt("Color",entityData.get(COLOR));
        if(ammo!=null)n.putString("Ammo",ammo.toString());
        if(source!=null) n.putUUID("Owner",source);
    }
    @Override protected void readAdditionalSaveData(CompoundTag n) {
        entityData.set(BORN,n.getLong("Born")); entityData.set(RADIUS,n.getFloat("Radius"));
        entityData.set(DURATION,n.getInt("Duration")); damage=n.contains("DamagePerSecond") ? n.getFloat("DamagePerSecond") : 2*n.getFloat("Damage");
        if(n.contains("Color")) entityData.set(COLOR,n.getInt("Color"));
        ammo=net.minecraft.resources.ResourceLocation.tryParse(n.getString("Ammo"));
        var profile=SpearProfiles.get(ammo);entityData.set(TOXIC,n.contains("Toxic")?n.getBoolean("Toxic"):damage>0 || (profile!=null&&!profile.effects().isEmpty()));
        source=n.hasUUID("Owner") ? n.getUUID("Owner") : null;
    }
}
