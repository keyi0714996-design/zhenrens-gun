package dev.junran.projectiles;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Temporary riding entity. Vanilla mount/dismount packets keep remote riders in sync. */
public final class CableRider extends Entity {
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> POWERED=
        SynchedEntityData.defineId(CableRider.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    public boolean powered(){return entityData.get(POWERED);}
    private static final net.minecraft.network.syncher.EntityDataAccessor<org.joml.Vector3f> DIRECTION=
        SynchedEntityData.defineId(CableRider.class,net.minecraft.network.syncher.EntityDataSerializers.VECTOR3);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> HEIGHT=
        SynchedEntityData.defineId(CableRider.class,net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final double HANG=1.96, POWERED_HANG=2.32;
    // Local cable pitch includes the sag between the anchors.
    private static final double FULL_GRIP=Math.sin(Math.toRadians(12));
    private static final double FULL_SLIP=Math.sin(Math.toRadians(26));
    private UUID line;
    public float handHeight(){return entityData.get(HEIGHT);}
    public Vec3 tangent(){var v=entityData.get(DIRECTION);return new Vec3(v.x,v.y,v.z);}
    @Override public boolean shouldRiderSit(){return false;}
    private void grip(Vec3 a,Vec3 b,Vec3 feet){
        var slope=FieldLine.point(a,b,Math.min(1,progress+.01)).subtract(FieldLine.point(a,b,Math.max(0,progress-.01))).normalize();
        entityData.set(DIRECTION,slope.toVector3f());
        entityData.set(HEIGHT,(float)(FieldLine.point(a,b,progress).y-feet.y));
    }
    void jump(ServerPlayer p){
        if(getFirstPassenger()!=p)return;
        var direction=p.getLookAngle();var landing=RopeVault.find(p,direction,handHeight()+2.05);
        var momentum=tangent().scale(speed);
        p.stopRiding();discard();
        if(landing!=null){RopeVault.launch(p,landing);return;}
        var push=momentum.multiply(.75,0,.75).add(direction.multiply(1,0,1).normalize().scale(.19));
        p.setDeltaMovement(push.x,.78+Math.max(0,momentum.y)*.45,push.z);
        p.hurtMarked=true;p.fallDistance=0;
    }
    private double progress,speed;
    public CableRider(EntityType<? extends CableRider> type,Level world){super(type,world);noPhysics=true;}
    public static void mount(ServerPlayer p,WorkshopSpear shaft){
        var ride=WorkshopProjectiles.CABLE_RIDER.get().create(p.level());
        if(ride==null)return;
        Vec3 a=shaft.tail(),b=shaft.lineEnd();
        ride.line=shaft.getUUID();ride.progress=FieldLine.closest(a,b,p.getEyePosition());
        double sign=Math.abs(b.y-a.y)>.4?Math.signum(a.y-b.y):Math.signum(b.subtract(a).dot(p.getLookAngle()));
        ride.speed=Math.abs(b.subtract(a).normalize().y)<.06?Math.copySign(.21,sign):0;
        boolean powered=dev.junran.gunworkshop.CableRollerItem.heldPower(p)!=null;
        Vec3 feet=belowCable(p,FieldLine.point(a,b,ride.progress),powered);
        if(feet==null)return;
        if(powered){ride.speed=0;ride.entityData.set(POWERED,true);}
        ride.grip(a,b,feet);ride.setPos(feet);
        if(p.level().addFreshEntity(ride) && !p.startRiding(ride,true))ride.discard();
    }
    @Override public void tick(){
        super.tick();
        if(!(level() instanceof ServerLevel w))return;
        if(!(getFirstPassenger() instanceof ServerPlayer p) || line==null || !(w.getEntity(line) instanceof WorkshopSpear s) || !s.hasLine()){
            discard();return;
        }
        Vec3 a=s.tail(),b=s.lineEnd();double length=a.distanceTo(b);
        Vec3 tangent=FieldLine.point(a,b,Math.min(1,progress+.01)).subtract(FieldLine.point(a,b,Math.max(0,progress-.01))).normalize();
        var battery=dev.junran.gunworkshop.CableRollerItem.heldPower(p);
        entityData.set(POWERED,battery!=null);
        double alignment=tangent.dot(p.getLookAngle());
        double facing=Math.abs(tangent.y)>FULL_GRIP && Math.abs(alignment)<.1?Math.signum(tangent.y):Math.copySign(1,alignment);
        boolean drive=battery!=null && Math.abs(p.zza)>.05;
        if(battery!=null){
            double demand=drive?Math.signum(p.zza)*facing*1.2:0;
            speed+=Math.clamp(demand-speed,-.21,.21);
        }else{
            // Hand traction fades continuously; both travel directions share the same downslope pull.
            double slip=Math.clamp((Math.abs(tangent.y)-FULL_GRIP)/(FULL_SLIP-FULL_GRIP),0,1);
            slip=slip*slip*(3-2*slip);
            double downhill=-tangent.y*(.38+.62*slip);
            double effort=Math.abs(p.zza)>.05?Math.signum(p.zza)*facing:0;
            double target=Math.clamp(downhill+.24*effort*(1-slip),-.85,.85);
            double response=effort!=0?.32:.12;
            speed+=(target-speed)*response;
        }
        double next=Math.clamp(progress+speed/Math.max(1,length),0,1);
        int steps=Math.max(1,(int)Math.ceil(Math.abs(next-progress)*length/.20));
        Vec3 feet=position();double reached=progress;
        for(int i=1;i<=steps;i++){
            double t=progress+(next-progress)*i/steps;
            var sample=FieldLine.point(a,b,t);
            var candidate=belowCable(p,sample,battery!=null);
            if(candidate==null){speed=0;break;}
            feet=candidate;reached=t;
        }
        if(drive && reached!=progress)battery.extractEnergy(dev.junran.gunworkshop.CableRollerItem.COST,false);
        setPos(feet);setYRot((float)Math.toDegrees(Math.atan2(-tangent.x,tangent.z)));
        p.fallDistance=0;progress=reached;grip(a,b,feet);
        if(progress==0 || progress==1)speed=0;
    }
    private static Vec3 belowCable(ServerPlayer p,Vec3 cable,boolean powered) {
        Vec3 desired=cable.add(0,-(powered?POWERED_HANG:HANG),0);
        var bounds=p.getBoundingBox().move(desired.subtract(p.position()));
        double lift=0;
        for(var shape:p.level().getBlockCollisions(p,bounds))
            for(var box:shape.toAabbs()) if(box.intersects(bounds)) lift=Math.max(lift,box.maxY-bounds.minY);
        if((powered?POWERED_HANG:HANG)-lift<1.20)return null;
        return p.level().noCollision(p,bounds.move(0,lift,0))?desired.add(0,lift,0):null;
    }
    @Override public Vec3 getPassengerRidingPosition(Entity passenger){
        // The carriage origin already represents the rider's feet. Vanilla subtracts
        // the passenger's seat attachment once more in positionRider.
        return position().add(passenger.getVehicleAttachmentPoint(this));
    }
    @Override public Vec3 getDismountLocationForPassenger(net.minecraft.world.entity.LivingEntity e){return position();}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){b.define(POWERED,false);b.define(DIRECTION,new org.joml.Vector3f(0,0,1));b.define(HEIGHT,(float)HANG);}
    @Override protected void addAdditionalSaveData(CompoundTag n){if(line!=null)n.putUUID("Line",line);n.putDouble("Progress",progress);n.putDouble("Speed",speed);}
    @Override protected void readAdditionalSaveData(CompoundTag n){line=n.hasUUID("Line")?n.getUUID("Line"):null;progress=n.getDouble("Progress");speed=n.getDouble("Speed");}
}
