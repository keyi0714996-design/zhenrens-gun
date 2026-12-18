package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.world.phys.EntityResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Merge the rendered, moving plate into native wall-clipped projectile sweeps. */
public final class ShieldSweep {
    private ShieldSweep(){}
    private record Contact(ServerPlayer wearer,Vec3 point){}
    public static final class ArrowContact extends EntityHitResult {
        ArrowContact(ServerPlayer wearer,Vec3 point){super(wearer,point);}
    }
    private static Contact nearest(Projectile shot,Vec3 start,Vec3 end,Predicate<Entity> nativeFilter){
        if(shot.level().isClientSide || !ShieldReloadPose.moving())return null;
        var sweep=new AABB(start,end);
        double nearest=1.;Contact best=null;
        for(var wearer:ShieldReloadPose.movingWearers()){
            var owner=shot.getOwner();
            if(wearer.level()!=shot.level() || wearer==owner || !wearer.isAlive() || wearer.isSpectator()
                    || !sweep.inflate(1.e-6).intersects(wearer.getBoundingBox().inflate(2.*wearer.getScale()))
                    || !nativeFilter.test(wearer) || owner instanceof Player other && !other.canHarmPlayer(wearer))continue;
            double t=ShieldReloadPose.firstContact(wearer,ShieldReloadPose.sample(wearer,0f),start,end);
            // Wall wins for a coplanar tie at the end of the clipped segment.
            if(t<nearest-1.e-8){nearest=t;best=new Contact(wearer,start.lerp(end,t));}
        }
        return best;
    }
    public static EntityHitResult arrowHit(AbstractArrow arrow,Vec3 start,Vec3 end,EntityHitResult original,Predicate<Entity> allowed){
        var contact=nearest(arrow,start,end,allowed);
        if(contact==null)return original;
        if(original!=null){
            var target=original.getEntity();var box=target.getBoundingBox();
            if(box.contains(start))return original;
            // The vanilla arrow's EntityHitResult stores target.position() instead of the entry point.
            // The 0.3-block aim margin is not part of the wearer's body or shield mesh.
            var body=box.clip(start,end);
            Vec3 existing=original.getLocation().equals(target.position())
                    ? (contact.wearer==target?body:box.inflate((double).3f).clip(start,end)).orElse(null)
                    : original.getLocation();
            if(existing!=null && start.distanceToSqr(existing)<=start.distanceToSqr(contact.point)+1.e-9)return original;
        }
        return new ArrowContact(contact.wearer,contact.point);
    }
    static void deflect(AbstractArrow arrow,ArrowContact hit){
        var p=(ServerPlayer)hit.getEntity();
        var speed=arrow.getDeltaMovement();
        MovingShieldImpact.wear(p,(float)Math.ceil(speed.length()*arrow.getBaseDamage()));
        arrow.setPos(hit.getLocation().subtract(speed.normalize().scale(.002)));
        arrow.deflect(ProjectileDeflection.REVERSE,p,arrow.getOwner(),false);
        arrow.setDeltaMovement(arrow.getDeltaMovement().scale(.2));
    }
    /** Native sorting (when a shooter exists) is kept separately for targets preceding and following the plate. */
    public static final class GunContacts extends ArrayList<EntityResult> {
        public final EntityResult plate;
        private final Vec3 start;
        GunContacts(List<EntityResult> originals,Vec3 start,Contact hit){
            super(originals.size()+1);this.start=start;plate=new EntityResult(hit.wearer,hit.point,false,false);
            addAll(originals);add(plate);sort(null);
        }
        @Override public void sort(Comparator<? super EntityResult> nativeOrder){
            if(nativeOrder!=null)super.sort(nativeOrder);
            double shieldDistance=start.distanceToSqr(plate.getHitPos());
            // Stable partition: retain native traversal/penetration order on either side.
            super.sort(Comparator.comparingInt(r->r==plate?1:start.distanceToSqr(r.getHitPos())<=shieldDistance+1.e-9?0:2));
        }
    }
    public static List<EntityResult> gunHits(ProjectileEntity shot,Vec3 start,Vec3 end,List<EntityResult> originals){
        if(shot.isBeast() || shot.getExplosionDamage()>0 || shot.getDamage()<=0)return originals;
        var contact=nearest(shot,start,end,p->ProjectileEntity.PROJECTILE_TARGETS_FAST.test(p)
                && (shot.getOwner()==null || !p.hasIndirectPassenger(shot.getOwner())));
        return contact==null?originals:new GunContacts(originals,start,contact);
    }
    public static void stopGun(ProjectileEntity shot,EntityResult result){
        var p=(ServerPlayer)result.getEntity();
        MovingShieldImpact.wear(p,shot.getDamage());
        shot.setPos(result.getHitPos());shot.afterShieldBlock(new EntityHitResult(p,result.getHitPos()));
    }
}
