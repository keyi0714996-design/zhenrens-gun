package dev.junran.projectiles.client;

import io.github.kosmx.bendylib.ModelPartAccessor;
import io.github.kosmx.bendylib.impl.BendableCuboid;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Loaded only with Bendy Lib. Skin, pants and standard humanoid plates share a knee at row six. */
final class TacticalKnee {
    private static final String KEY="junran_gun_workshop:knee";

    static void apply(ModelPart part,float bend){
        var cube=ModelPartAccessor.optionalGetCuboid(part,0).orElse(null);
        if(cube==null)return;
        var active=cube.getActiveMutator();
        if(active!=null&&active.getA()!=null&&!KEY.equals(active.getA()))return;
        if(bend<.001f){
            if(active!=null&&KEY.equals(active.getA()))cube.getAndActivateMutator(null);
            return;
        }
        if(!cube.hasMutator(KEY))cube.registerMutator(KEY,new BendableCuboid.Builder().setDirection(Direction.UP)::build);
        if(!(cube.getAndActivateMutator(KEY) instanceof BendableCuboid mesh))return;
        float c=Mth.cos(bend),s=Mth.sin(bend);
        // Round the seam, while keeping the shin and the boot rigid below it.
        mesh.iteratePositions(vertex->{
            var pos=vertex.getOriginalPos();
            float d=pos.y-6,rad=2.15f;
            float t=Mth.clamp(.5f+.5f*d/rad,0,1);
            float tail=Math.max(0,d-rad)+rad*t*t;
            float a=bend*t;
            float y=pos.y+tail*(c-1)-Mth.sin(a)*pos.z;
            float z=tail*s+Mth.cos(a)*pos.z;
            var target=vertex.getPos();
            if(target==null)vertex.setPos(new Vector3f(pos.x,y,z));
            else target.set(pos.x,y,z);
        });
    }
}
