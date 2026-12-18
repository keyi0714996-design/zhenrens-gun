package dev.junran.projectiles;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import dev.junran.vehicleparts.OccupantProtection;
import dev.junran.vehicleparts.PartDamage;
import dev.junran.vehicleparts.PartsRuntime;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Only loaded when the optional vehicle parts mod is installed. */
final class VehicleGlazing {
    // Older part libraries expose the same pane API but predate catalog-sized query bounds.
    private static final java.util.function.DoubleSupplier padding = queryPadding();
    private static java.util.function.DoubleSupplier queryPadding() {
        try {
            var method=java.lang.invoke.MethodHandles.publicLookup().findStatic(
                Class.forName("dev.junran.vehicleparts.VehicleQueryBounds"), "padding", java.lang.invoke.MethodType.methodType(double.class));
            return ()->{try{return (double)method.invokeExact();}catch(Throwable e){throw new IllegalStateException(e);}};
        } catch(ReflectiveOperationException e){return ()->5.0;}
    }
    static net.minecraft.world.phys.AABB search(net.minecraft.world.phys.AABB sweep){return sweep.inflate(padding.getAsDouble());}
    static boolean supported(VehicleEntity vehicle) { return PartsRuntime.supported(vehicle); }

    static EntityHitResult trace(VehicleEntity vehicle,Vec3 start,Vec3 end,boolean fromCabin) {
        var barrier=OccupantProtection.barrier(vehicle,start,end).orElse(null);
        if(barrier==null)return null;
        Vec3 point=PartsRuntime.vec(barrier.point());
        if(barrier.part()!=null && PartsRuntime.definition(vehicle).part(barrier.part()).glass())
            return new Pane(vehicle,point,barrier.part());
        return fromCabin ? null : new EntityHitResult(vehicle,point);
    }

    static final class Pane extends EntityHitResult {
        private final String part;
        Pane(VehicleEntity vehicle,Vec3 point,String part){super(vehicle,point);this.part=part;}
        boolean strike(double damage){
            var vehicle=(VehicleEntity)getEntity();
            var state=PartsRuntime.read(vehicle);
            state.impact(part,PartDamage.Input.nativeAccepted(damage));
            PartsRuntime.commit(vehicle,state);
            return state.get(part).broken();
        }
    }
    private VehicleGlazing(){}
}
