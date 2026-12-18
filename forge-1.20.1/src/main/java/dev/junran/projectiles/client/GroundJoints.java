package dev.junran.projectiles.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Model units. In the ground view, forward is -Y and the floor normal is +Z. */
final class GroundJoints {
    private GroundJoints(){}

    // A direct -Y -> reach rotation flips through +Y when the hand comes
    // back past the shoulder. Use an elevated reference for both the elbow
    // and sleeve, so the antipode points down through the ground instead.
    private static final float LIFT=(float)Math.atan2(.8,.6);
    private static Quaternionf transport(Vector3f axis){
        return new Quaternionf().rotationTo(0,-.6f,.8f,axis.x,axis.y,axis.z).rotateX(-LIFT);
    }

    // Elbows follow the reach in view space. The chest has already turned with
    // the camera, so multiplying the hand sign by cos(roll) swaps sides twice.
    static Vector3f outside(Vector3f axis,boolean left){
        float sign=left?1:-1;
        var lateral=new Vector3f(sign,0,0).rotate(transport(axis));
        // A floor tangent has no direction when looking straight up. Transport
        // the lateral instead, easing into the tangent only for low reaches.
        float t=net.minecraft.util.Mth.clamp((.93f-Math.abs(axis.z))/.43f,0,1);
        if(t>0&&axis.y<0){
            var tangent=new Vector3f(-axis.y,axis.x,0).normalize(sign);
            t*=net.minecraft.util.Mth.clamp(-axis.y*4,0,1);
            lateral.lerp(tangent,t*t*(3-2*t)).normalize();
        }
        return lateral;
    }

    static Vector3f gunPole(Vector3f axis,boolean left){
        var up=new Vector3f(0,0,1).fma(-axis.z,axis);
        return outside(axis,left).mul(1.35f).fma(-1.25f,up);
    }

    // Move the elbow on its bend circle without displacing the grip.
    static void floor(Vector3f axis,Vector3f pole,PlayerArmRig.Joint sample){
        if(sample.elbow().z>=-2.54f)return;
        var up=new Vector3f(0,0,1).fma(-axis.z,axis);
        var radial=new Vector3f(sample.elbow()).sub(sample.shoulder());
        radial.fma(-radial.dot(axis),axis);
        float height=radial.length()*up.length();
        if(height<=.0001f)return;
        float z=net.minecraft.util.Mth.clamp((-2.54f-sample.elbow().z+radial.z)/height,-1,1);
        var across=new Vector3f(axis).cross(up.normalize());
        if(across.dot(pole)<0)across.negate();
        pole.set(up).mul(z).fma((float)Math.sqrt(1-z*z),across);
    }

    // Transport the sleeve via the whole reach. The upper arm alone can
    // swing through the antipode of the old -Z rest frame when aiming up.
    static Quaternionf sleeve(Vector3f axis,Vector3f upper){
        var bind=transport(axis).rotateX((float)Math.PI);
        return new Quaternionf().rotationTo(axis,upper).mul(bind);
    }

    static float twist(float sine,float cosine){
        // The palm normal loses its meaning parallel to the forearm. Its
        // unnormalised projection fades to zero; the denominator stays positive.
        return (float)Math.atan2(.72f*sine,1.18f+.72f*cosine);
    }

    static Vector3f hip(Quaternionf spine,float x,float y,float z,int sign){
        // Seat inside the bottom of the actual jacket, including its yaw and lean.
        return new Vector3f(sign*1.9f,11.55f,0).rotate(spine).add(x,y,z);
    }
}
