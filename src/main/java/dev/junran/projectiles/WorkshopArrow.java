package dev.junran.projectiles;

import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import dev.junran.gunworkshop.RevolverCylinder;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Bocek keeps the SBW hit pipeline; this subclass supplies arrow flight, physical lodging and recovery. */
public final class WorkshopArrow extends ProjectileEntity {
    private static final EntityDataAccessor<Byte> STYLE=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> EMBED=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RECOVER=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> FALL=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DRAG=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> CREATIVE_ONLY=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RELEASED=SynchedEntityData.defineId(WorkshopArrow.class,EntityDataSerializers.BOOLEAN);
    private static final int EXPIRY=1200;
    public static final double NOSE=13.7768/16; // native Bocek head tip
    private Vec3 lodge,offset=Vec3.ZERO;
    private BlockPos support;
    private UUID host;
    private float lodgedYaw, lodgedPitch, hostYaw;
    private long expiry=-1;
    private ItemStack shaft=ItemStack.EMPTY;
    private int durability;
    private int missingHostTicks;

    public WorkshopArrow(EntityType<? extends ProjectileEntity> type,Level level){super(type,level);}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){
        super.defineSynchedData(b); b.define(STYLE,(byte)0).define(EMBED,false).define(RECOVER,false).define(FALL,.11f).define(DRAG,.989f)
                .define(CREATIVE_ONLY,false).define(RELEASED,false);
    }
    public byte style(){return entityData.get(STYLE);}
    public boolean embedded(){return entityData.get(EMBED);}
    public boolean attachedTo(Entity e){return host!=null&&host.equals(e.getUUID());}
    @Override public boolean isPickable(){return isAlive()&&embedded()&&entityData.get(RECOVER);}
    @Override public float getPickRadius(){return .15f;}
    public boolean canPull(Player player){return isPickable()&&(!entityData.get(CREATIVE_ONLY)||player.isCreative());}
    Vec3 axis(){
        var forward=new org.joml.Vector3f(0,0,-1).rotate(WorkshopSpear.modelRotation(getYRot(),getXRot()));
        return new Vec3(forward.x,forward.y,forward.z);
    }

    public void configure(ShootParameters shot){
        var ammo=RevolverCylinder.model(shot.data.selectedAmmoConsumer());
        boolean shatter=shot.data.get(GunProp.PROJECTILE_AMOUNT)>1
                &&shot.data.perk.get(com.atsuishio.superbwarfare.perk.Perk.Type.AMMO)
                  ==com.atsuishio.superbwarfare.init.ModPerks.SHATTER_CAPS.get();
        var profile=BowAmmoTypes.profile(ammo,shatter);
        entityData.set(STYLE,profile.style());entityData.set(FALL,(float)profile.gravity());entityData.set(DRAG,(float)profile.drag());
        super.setCustomGravity(0);
        super.setUnderwaterMotionScale(1);
        Vec3 nativeVelocity=getDeltaMovement();
        Vec3 velocity=BowBallistics.launch(nativeVelocity,profile.speedScale());
        if(velocity.lengthSqr()>1e-8){setDeltaMovement(velocity);setVelocity((float)velocity.length());updateHeading();}
        if(profile.recover()&&getExplosionDamage()<=0){
            shaft=ShaftAmmo.recoverable(shot.data,shot.shooter);
            if(shot.shooter instanceof Player player&&player.isCreative()&&!ammo.isEmpty()){
                shaft=ammo.copyWithCount(1);
                entityData.set(CREATIVE_ONLY,true);
            }
            durability=profile.durability();
        }
    }
    @Override public void tick(){
        if(entityData.get(RELEASED)){fallTick();return;}
        if(!embedded()){super.tick();return;}
        baseTick();
        if(!(level() instanceof ServerLevel world))return;
        if(world.getGameTime()>=expiry){discard();return;}
        if(support!=null&&!EmbeddedShaft.supported(world,support,position().add(axis().scale(NOSE)))){
            release();return;
        }
        if(host!=null){
            var anchor=world.getEntity(host);
            if(anchor instanceof LivingEntity mob && mob.isAlive()){
                missingHostTicks=0;
                setPos(mob.position().add(offset.yRot((float)Math.toRadians(-mob.yBodyRot))));
                setYRot(hostYaw-mob.yBodyRot);setXRot(lodgedPitch);
            }else if(anchor!=null || ++missingHostTicks>=20){
                release();
            }
        }
    }
    private void release(){
        support=null;host=null;lodge=null;missingHostTicks=0;
        entityData.set(RECOVER,false);entityData.set(EMBED,false);entityData.set(RELEASED,true);
        setDeltaMovement(0,-.04,0);
        setXRot(-90);
        super.syncMotion();
    }
    private void fallTick(){
        baseTick();
        if(!(level() instanceof ServerLevel world))return;
        if(world.getGameTime()>=expiry){discard();return;}
        var movement=BowBallistics.advance(getDeltaMovement(),entityData.get(FALL),entityData.get(DRAG),isInWater());
        var next=position().add(movement);
        var forward=new Vec3(0,-1,0);
        var hit=world.clip(new net.minecraft.world.level.ClipContext(position(),next.add(forward.scale(NOSE)),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,this));
        if(hit.getType()==HitResult.Type.BLOCK){
            support=hit.getBlockPos();
            var shape=world.getBlockState(support).getCollisionShape(world,support);
            lodgeAt(EmbeddedShaft.blockOrigin(hit.getLocation(),forward,NOSE,.16,hit.getDirection(),support,shape),null,0);
            setPos(lodge);setDeltaMovement(Vec3.ZERO);
        }else{setPos(next);setDeltaMovement(movement);}
        super.syncMotion();
    }
    @Override protected void onHitBlock(BlockHitResult back){
        if(getExplosionDamage()>0||style()==4){super.onHitBlock(back);return;}
        if(!embedded()){
            var direction=getDeltaMovement().normalize();
            support=back.getBlockPos();
            var state=level().getBlockState(support);
            var event=new com.atsuishio.superbwarfare.api.event.ProjectileHitEvent.HitBlock(support,state,back.getDirection(),getOwner(),this,back.getLocation());
            if(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled()){support=null;return;}
            state.onProjectileHit(level(),state,back,this);
            lodgeAt(EmbeddedShaft.blockOrigin(back.getLocation(),direction,NOSE,.16,back.getDirection(),
                    support,state.getCollisionShape(level(),support)),null,2);
        }
    }
    @Override public void afterHitEntity(EntityHitResult result){
        if(getExplosionDamage()>0||style()==4){super.afterHitEntity(result);return;}
        if(embedded())return;
        var target=result.getEntity();
        if(target instanceof net.neoforged.neoforge.entity.PartEntity<?> part)target=part.getParent();
        if(!(target instanceof LivingEntity mob)){super.afterHitEntity(result);return;}
        var forward=getDeltaMovement().normalize();
        var point=EmbeddedShaft.livingSurface(position(),result.getLocation(),forward,mob.getBoundingBox());
        if(style()==2)mob.addEffect(new MobEffectInstance(MobEffects.GLOWING,100),getOwner());
        embed(point,mob,EmbeddedShaft.livingDepth(point,forward,mob.getBoundingBox(),.16),1);
    }
    @Override protected void onHitEntity(EntityHitResult hit){if(!embedded())super.onHitEntity(hit);}
    private void embed(Vec3 surface,LivingEntity mob,double depth,int wear){
        lodgeAt(EmbeddedShaft.origin(surface,getDeltaMovement().normalize(),NOSE,depth),mob,wear);
    }
    private void lodgeAt(Vec3 center,LivingEntity mob,int wear){
        if(!(level() instanceof ServerLevel world))return;
        lodge=center;
        lodgedYaw=getYRot();lodgedPitch=getXRot();
        if(mob!=null){host=mob.getUUID();offset=lodge.subtract(mob.position()).yRot((float)Math.toRadians(mob.yBodyRot));hostYaw=lodgedYaw+mob.yBodyRot;}
        if(wear>0)shaft=ShaftAmmo.wear(shaft,durability,wear);
        entityData.set(RELEASED,false);
        entityData.set(RECOVER,!shaft.isEmpty());entityData.set(EMBED,true);
        if(expiry<0||wear>0)expiry=shaft.isEmpty()||entityData.get(CREATIVE_ONLY)?world.getGameTime()+EXPIRY:Long.MAX_VALUE;
        setLife(Math.max(getLife(),tickCount+2));
    }
    @Override public void syncMotion(){
        if(embedded()){
            if(lodge!=null){setPos(lodge);setRot(lodgedYaw,lodgedPitch);}
            setDeltaMovement(Vec3.ZERO);
        }else{
            setDeltaMovement(BowBallistics.advance(getDeltaMovement(),entityData.get(FALL),entityData.get(DRAG),isInWater()));
        }
        if(!isRemoved())super.syncMotion();
    }
    @Override public InteractionResult interact(Player p,InteractionHand hand){
        var source=level() instanceof ServerLevel w&&host!=null?w.getEntity(host):null;
        return EmbeddedShaft.pull(this,source,shaft,p,hand,canPull(p)&&(level().isClientSide||level().getGameTime()<expiry));
    }
    @Override protected void addAdditionalSaveData(CompoundTag n){
        super.addAdditionalSaveData(n);
        n.putBoolean("ShaftCreativeOnly",entityData.get(CREATIVE_ONLY));n.putBoolean("ShaftReleased",entityData.get(RELEASED));
        n.putByte("ShaftStyle",style());n.putBoolean("ShaftEmbedded",embedded());n.putLong("ShaftExpiry",expiry);
        n.putFloat("ShaftGravity",entityData.get(FALL));n.putFloat("ShaftDrag",entityData.get(DRAG));n.putInt("ShaftMaximumWear",durability);
        if(host!=null){n.putUUID("ShaftHost",host);n.putDouble("ShaftX",offset.x);n.putDouble("ShaftY",offset.y);n.putDouble("ShaftZ",offset.z);n.putFloat("ShaftHostYaw",hostYaw);}
        if(support!=null)n.putLong("ShaftSupport",support.asLong());
        if(!shaft.isEmpty())n.put("ShaftStack",shaft.save(level().registryAccess()));
    }
    @Override protected void readAdditionalSaveData(CompoundTag n){
        super.readAdditionalSaveData(n);
        entityData.set(CREATIVE_ONLY,n.getBoolean("ShaftCreativeOnly"));entityData.set(RELEASED,n.getBoolean("ShaftReleased"));
        entityData.set(STYLE,n.getByte("ShaftStyle"));entityData.set(EMBED,n.getBoolean("ShaftEmbedded"));
        if(n.contains("ShaftGravity"))entityData.set(FALL,n.getFloat("ShaftGravity"));
        if(n.contains("ShaftDrag"))entityData.set(DRAG,n.getFloat("ShaftDrag"));
        expiry=n.contains("ShaftExpiry")?n.getLong("ShaftExpiry"):-1; durability=n.getInt("ShaftMaximumWear");
        if(n.hasUUID("ShaftHost")){host=n.getUUID("ShaftHost");offset=new Vec3(n.getDouble("ShaftX"),n.getDouble("ShaftY"),n.getDouble("ShaftZ"));hostYaw=n.getFloat("ShaftHostYaw");}
        if(n.contains("ShaftSupport"))support=BlockPos.of(n.getLong("ShaftSupport"));
        shaft=ItemStack.parseOptional(level().registryAccess(),n.getCompound("ShaftStack"));
        entityData.set(RECOVER,embedded()&&!shaft.isEmpty());
        lodgedYaw=getYRot();lodgedPitch=getXRot();
    }
}
