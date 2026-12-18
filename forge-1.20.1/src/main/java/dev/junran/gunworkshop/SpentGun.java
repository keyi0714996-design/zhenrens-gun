package dev.junran.gunworkshop;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The recoverable stack is the moving object for its entire lifetime. */
public final class SpentGun extends Entity {
    private static final EntityDataAccessor<ItemStack> STACK=SynchedEntityData.defineId(SpentGun.class,EntityDataSerializers.ITEM_STACK);
    private long expiresAt;
    private boolean visual;
    private Vec3 netTarget;
    private int interpolation;
    private static final EntityDataAccessor<Vector3f> ANGLES=SynchedEntityData.defineId(SpentGun.class,EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> SOURCE=SynchedEntityData.defineId(SpentGun.class,EntityDataSerializers.INT);
    public int releaseSource(){return entityData.get(SOURCE);}
    private final Vector3f previous=new Vector3f(),current=new Vector3f();
    private float pitchRate,rollRate,yawRate;
    private boolean settled,landed;
    private void landed(double speed){
        if(landed || !(getItem().getItem() instanceof BoxMagazine) || speed<.10)return;
        landed=true;if(isInWater())return;
        var ground=getBlockStateOn().getSoundType();
        boolean soft=ground==net.minecraft.world.level.block.SoundType.GRASS || ground==net.minecraft.world.level.block.SoundType.WOOL || ground==net.minecraft.world.level.block.SoundType.SAND || ground==net.minecraft.world.level.block.SoundType.SNOW || ground==net.minecraft.world.level.block.SoundType.GRAVEL || ground==net.minecraft.world.level.block.SoundType.MUD;
        var cue=soft?MagazineFoley.MUTED.get():MagazineFoley.CLACK.get();
        float pitch=(float)net.minecraft.util.Mth.clamp(1.16-Math.log1p(BoxMagazine.cap(getItem()))*.064-BoxMagazine.count(getItem())*.001,.76,1.12)*(1f+.06f*(random.nextFloat()-.5f));
        float volume=(float)net.minecraft.util.Mth.clamp(speed*1.6,.13,.82)*(soft?.54f:1f);
        if(visual)level().playLocalSound(getX(),getY(),getZ(),cue,net.minecraft.sounds.SoundSource.PLAYERS,volume,pitch,false);
        else level().playSound(null,getX(),getY(),getZ(),cue,net.minecraft.sounds.SoundSource.PLAYERS,volume,pitch);
    }
    public SpentGun(EntityType<? extends SpentGun> type,Level level){super(type,level);expiresAt=level.getGameTime()+SealedMagazine.GROUND_TICKS;}

    public static SpentGun toss(Player p,ItemStack empty,int handSign){
        var drop=new SpentGun(dev.junran.projectiles.WorkshopProjectiles.SPENT_GUN.get(),p.level());
        Vec3 forward=Vec3.directionFromRotation(0,p.getYRot());
        Vec3 left=new Vec3(forward.z,0,-forward.x).scale(handSign);
        Vec3 hand=p.getEyePosition().add(p.getLookAngle().scale(.36)).add(left.scale(.14)).add(0,-.33,0);
        drop.setPos(hand);
        if(!p.level().noCollision(drop,drop.getBoundingBox()))drop.setPos(p.getEyePosition().add(0,-.35,0));
        drop.entityData.set(STACK,empty);
        drop.setDeltaMovement(p.getDeltaMovement().scale(.65).add(forward.scale(.12)).add(left.scale(.24)).add(0,.13,0));
        drop.pitchRate=-12;drop.rollRate=handSign*24;drop.yawRate=handSign*6;
        drop.entityData.set(ANGLES,new Vector3f(-14,-p.getYRot(),handSign*32));return drop;
    }
    static SpentGun fallFromHand(Player p,ItemStack magazine,int sign,boolean reloading){
        var body=toss(p,magazine,sign);var look=p.getLookAngle();var flat=Vec3.directionFromRotation(0,p.getYRot());
        var left=new Vec3(flat.z,0,-flat.x);var up=look.cross(left);var near=p.getEyePosition().add(look.scale(.73)).add(left.scale(sign*.22)).add(up.scale(reloading?-.32:-.43));
        body.setPos(near);if(!p.level().noCollision(body,body.getBoundingBox()))body.setPos(p.getEyePosition().add(0,-.31,0));
        body.entityData.set(SOURCE,sign*(p.getId()+1));
        // A loose box slips clear of the wrist before gravity takes it below the HUD.
        body.setDeltaMovement(p.getDeltaMovement().scale(.7).add(flat.scale(.09)).add(left.scale(-sign*.075)).add(0,-.014,0));
        body.entityData.set(ANGLES,new Vector3f(p.getXRot(),-p.getYRot(),sign*8));body.pitchRate=3;body.rollRate=sign*6;body.yawRate=sign*2;return body;
    }
    public static SpentGun visual(Player p,ItemStack mag,boolean off,int seconds){
        var body=fallFromHand(p,mag,(p.getMainArm()==HumanoidArm.RIGHT?-1:1)*(off?-1:1),true);body.visual=true;body.expiresAt=p.level().getGameTime()+20L*seconds;return body;
    }
    public boolean visualOnly(){return visual;}
    static SpentGun fromDrop(net.minecraft.world.entity.item.ItemEntity old){
        var body=new SpentGun(dev.junran.projectiles.WorkshopProjectiles.SPENT_GUN.get(),old.level());
        body.setPos(old.position());body.setDeltaMovement(old.getDeltaMovement());
        body.entityData.set(STACK,old.getItem().copy());
        body.expiresAt-=Math.max(0,old.getAge());
        body.rollRate=14;body.pitchRate=-8;return body;
    }
    public ItemStack getItem(){return entityData.get(STACK);}
    public long expiresAt(){return expiresAt;}
    @Override public boolean isPickable(){return !visual&&isAlive();}
    @Override public float getPickRadius(){return .10f;}
    @Override public InteractionResult interact(Player p,InteractionHand hand){
        if(visual||hand!=InteractionHand.MAIN_HAND || !p.getMainHandItem().isEmpty() || p.isSpectator() || !isAlive() || getItem().isEmpty())return InteractionResult.PASS;
        if(!level().isClientSide){
            if(level().getGameTime()>=expiresAt){discard();return InteractionResult.PASS;}
            p.setItemInHand(hand,getItem().copy());
            discard();
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    @Override public void lerpTo(double x,double y,double z,float yaw,float pitch,int steps,boolean teleport){
        netTarget=new Vec3(x,y,z);interpolation=net.minecraft.util.Mth.clamp(steps,1,2);
    }
    public double lerpTargetX(){return interpolation>0?netTarget.x:getX();}
    public double lerpTargetY(){return interpolation>0?netTarget.y:getY();}
    public double lerpTargetZ(){return interpolation>0?netTarget.z:getZ();}
    public static int handSign(ServerPlayer p,boolean offhand){return (p.getMainArm()==HumanoidArm.RIGHT?1:-1)*(offhand?-1:1);}
    public Vector3f orientation(float partial){return level().isClientSide ? new Vector3f(previous).lerp(current,partial) : new Vector3f(entityData.get(ANGLES));}
    public boolean settled(){return settled;}
    @Override protected void defineSynchedData(){entityData.define(STACK,ItemStack.EMPTY);entityData.define(ANGLES,new Vector3f());entityData.define(SOURCE,0);}
    @Override public void tick(){
        previous.set(current);current.set(entityData.get(ANGLES));
        if(tickCount==0)previous.set(current);
        super.tick();
        if(level().isClientSide&&!visual){
            if(interpolation>0){setPos(position().lerp(netTarget,1.0/interpolation));interpolation--;}
            return;
        }
        if(getItem().isEmpty() || level().getGameTime()>=expiresAt || (visual&&!WorkshopOptions.VISUAL_MAG.get())){discard();return;}
        Vec3 before=getDeltaMovement().add(0,isInWater()?-.012:-.04,0),start=position();
        move(MoverType.SELF,before);
        setDeltaMovement(before.multiply(onGround()?.64:.98,onGround()?0:.98,onGround()?.64:.98));
        if(settled && onGround() && getDeltaMovement().horizontalDistanceSqr()<.00001){
            setDeltaMovement(Vec3.ZERO);return;
        }
        settled=false;
        var a=new Vector3f(entityData.get(ANGLES));
        var after=getDeltaMovement();
        if(horizontalCollision){
            boolean x=Math.abs(getX()-start.x)<Math.abs(before.x)*.7;
            boolean z=Math.abs(getZ()-start.z)<Math.abs(before.z)*.7;
            setDeltaMovement(x?-before.x*.32:after.x,after.y,z?-before.z*.32:after.z);
            if(x || z){yawRate*=-.55;rollRate*=.7;}
        }
        if(onGround()){
            landed(-before.y);
            if(before.y<-.16){
                setDeltaMovement(getDeltaMovement().multiply(.65,0,.65).add(0,Math.min(.17,-before.y*.28),0));
                pitchRate*=-.30;rollRate*=.48;
            }
            float flat=90+180*Math.round((a.z-90)/180);
            float levelPitch=180*Math.round(a.x/180);
            a.z=Mth.lerp(.42f,a.z,flat);a.x=Mth.lerp(.48f,a.x,levelPitch);
            yawRate*=.55;pitchRate*=.60;rollRate*=.60;
            if(Math.abs(a.z-flat)<1 && Math.abs(a.x-levelPitch)<1 && getDeltaMovement().horizontalDistanceSqr()<.0001 && Math.abs(getDeltaMovement().y)<.05){
                a.z=flat;a.x=levelPitch;yawRate=pitchRate=rollRate=0;setDeltaMovement(Vec3.ZERO);settled=true;
            }
        }else{
            a.x+=pitchRate;a.z+=rollRate;
        }
        a.y+=yawRate;
        if(!a.equals(entityData.get(ANGLES)))entityData.set(ANGLES,a);
    }
    @Override public void addAdditionalSaveData(CompoundTag n){
        n.putLong("ExpiresAt",expiresAt);
        if(!getItem().isEmpty())n.put("Gun",getItem().save(new CompoundTag()));
        var a=entityData.get(ANGLES);
        n.putFloat("Pitch",a.x);n.putFloat("Heading",a.y);n.putFloat("Roll",a.z);
        n.putFloat("PitchRate",pitchRate);n.putFloat("YawRate",yawRate);n.putFloat("RollRate",rollRate);n.putBoolean("Settled",settled);n.putBoolean("Landed",landed);
    }
    @Override public void readAdditionalSaveData(CompoundTag n){
        expiresAt=n.contains("ExpiresAt")?n.getLong("ExpiresAt"):level().getGameTime()+SealedMagazine.GROUND_TICKS;
        entityData.set(STACK,ItemStack.of(n.getCompound("Gun")));
        previous.set(n.getFloat("Pitch"),n.getFloat("Heading"),n.getFloat("Roll"));entityData.set(ANGLES,new Vector3f(previous));
        pitchRate=n.getFloat("PitchRate");yawRate=n.getFloat("YawRate");rollRate=n.getFloat("RollRate");settled=n.getBoolean("Settled");landed=settled||n.getBoolean("Landed");
    }
}
