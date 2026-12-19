package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Shared with cover: a body consumes penetration reserve, not a second, additive pierce counter. */
public final class ImpactBodies {
    private ImpactBodies(){}
    public enum Result { NATIVE, STOP, PASS }
    public static Result hit(ProjectileEntity shot,LivingEntity target,Vec3 hit,int armor,boolean damaged){
        if(!(shot.level() instanceof ServerLevel level)||shot.isBeast()||!ImpactBallistics.kinetic(shot))return Result.NATIVE;
        var rules=HoleRules.world(level).values;
        if(!HoleRules.enabled(rules,HoleRules.BODIES))return Result.NATIVE;
        var mark=shot.getPersistentData().getCompound(HoleRules.MARK);
        String gun=mark.getString("Gun"),ammo=mark.getString("Ammo"),mount=mark.getString("Mount");
        if(gun.isEmpty())gun=java.util.Objects.toString(shot.getGunItemId(),"");
        if(gun.isEmpty()&&mount.isEmpty())return Result.NATIVE;
        double scale=HoleRules.scale(rules,mount,gun,ammo,true);
        if(scale<=0)return Result.NATIVE;
        if(!damaged||shot.isRemoved()||target==shot.getOwner())return Result.STOP;
        var path=ImpactBallistics.advance(shot,hit);
        var stats=HoleRules.profile(rules,gun,ammo,scale,path.getDouble("Damage"),path.getDouble("Speed"));
        double distance=path.getDouble("Distance")+path.getDouble("Cover");
        double remaining=stats.afterBody(distance,path.getDouble("Reserve"),armor);
        if(remaining<0)return Result.STOP;
        path.putDouble("Reserve",remaining);
        // SBW has already applied the current hit. Only reduce damage for subsequent contacts.
        shot.setDamage((float)(shot.getDamage()*(.78-.012*Math.max(0,armor))));
        return Result.PASS;
    }
}
