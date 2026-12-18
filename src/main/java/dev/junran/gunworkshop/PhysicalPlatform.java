package dev.junran.gunworkshop;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import dev.junran.vehicleparts.VehicleMotionRuntime;
import net.minecraft.world.phys.Vec3;

/** Loaded only with the optional vehicle library. The workshop knows no Sable/native implementation. */
final class PhysicalPlatform {
    // Gameplay calibration of SBW's dimensionless recoil proxy, NOT measured projectile momentum.
    // Physical mass/inertia belong to the backend; do not divide by vehicle mass a second time here.
    private static final double IMPULSE_SCALE_NS=1200;
    static boolean apply(VehicleEntity vehicle,Vec3 direction,double recoil,Vec3 muzzle){
        return VehicleMotionRuntime.worldImpulse(vehicle,direction.normalize().scale(-recoil*IMPULSE_SCALE_NS),muzzle);
    }
}
