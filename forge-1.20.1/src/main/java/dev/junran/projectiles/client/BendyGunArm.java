package dev.junran.projectiles.client;

import io.github.kosmx.bendylib.ModelPartAccessor;
import io.github.kosmx.bendylib.impl.BendableCuboid;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A complete player-skin arm. Bendy Lib deforms the inner elbow and shares the seam vertices. */
final class BendyGunArm implements PlayerArmRig.CurvedArm {
    private static final String KEY="junran_gun_workshop:elbow";
    private record Layer(ModelPart part, BendableCuboid mesh) {
        // Follow a quadratic arc through the elbow. Every cross-section retains its width,
        // including at acute bends where intersecting the two rigid sides produces a long spike.
        void bend(Vector3f lower,float upperLength,float lowerLength,Quaternionf wrist,float roll,PlayerArmRig.Wrist style,Quaternionf handTurn) {
            float hinge=upperLength, radius=2.6f;
            var turn=new Quaternionf().rotationTo(0,1,0,lower.x,lower.y,lower.z);
            var crossSection=new Quaternionf();
            var tangent=new Vector3f();
            var outward=new Vector3f();
            var handPivot=handTurn==null?null:new Vector3f(0,hinge,0).fma(lowerLength,lower);
            var handBlend=new Quaternionf();
            mesh.iteratePositions(vertex -> {
                var rest=vertex.getOriginalPos();
                float along=rest.y<=5.2f ? (rest.y-5.2f)*upperLength/5.2f :
                        rest.y<=9.9f ? (rest.y-5.2f)*lowerLength/4.7f : lowerLength+rest.y-9.9f;
                float t=net.minecraft.util.Mth.clamp((along+radius)/(2*radius),0,1);
                float u=1-t;
                float ease=t*t*(3-2*t);
                if(style==PlayerArmRig.Wrist.PISTOL || style==PlayerArmRig.Wrist.CLOSED_PALM || style==PlayerArmRig.Wrist.STOCKED){
                    // Follow the actual tangent of the rounded elbow. Its centreline has
                    // derivative (1-t)*upper + t*lower; align sleeve and skin to that frame.
                    tangent.set(0,u,0).fma(t,lower).normalize();
                    crossSection.rotationTo(0,1,0,tangent.x,tangent.y,tangent.z);
                } else crossSection.identity().slerp(turn,ease);
                if(style!=PlayerArmRig.Wrist.GRIP) {
                    // Transport the square skin along the elbow, then spread axial roll from elbow to palm.
                    float blend=net.minecraft.util.Mth.clamp(along/lowerLength,0,1);
                    crossSection.rotateY(roll*blend*blend*(3-2*blend));
                } else {
                    float blend=net.minecraft.util.Mth.clamp((rest.y-6.2f)/3f,0,1);
                    crossSection.slerp(wrist,blend*blend*(3-2*blend));
                }
                outward.set(rest.x,0,rest.z).rotate(crossSection);
                if(along<=-radius) outward.y+=hinge+along;
                else if(along>=radius) outward.add(0,hinge,0).fma(along,lower);
                else outward.add(0,hinge-radius*u*u,0).fma(radius*t*t,lower);
                if(handPivot!=null && rest.y>6.8f){
                    float weight=net.minecraft.util.Mth.clamp((rest.y-6.8f)/3.1f,0,1);
                    outward.sub(handPivot).rotate(handBlend.identity().slerp(handTurn,weight*weight*(3-2*weight))).add(handPivot);
                }
                var target=vertex.getPos();
                if(target==null)vertex.setPos(new Vector3f(outward));
                else target.set(outward);
            });
        }
        private static Layer create(boolean left, boolean sleeve, boolean slim) {
            int width=slim?3:4;
            int u=left?(sleeve?48:32):40;
            int v=left?48:(sleeve?32:16);
            float pad=sleeve?.25f:0;
            // Original twelve texture rows. The elbow is at 5.2 and the gripping palm centre at 9.9.
            var cube=new ModelPart.Cube(u,v,-width/2f,-.8f,-2,width,12,4,pad,pad,pad,false,
                    64,64,EnumSet.allOf(Direction.class));
            var part=new ModelPart(List.of(cube),Map.of());
            var mutable=ModelPartAccessor.getCuboid(part,0);
            var builder=new BendableCuboid.Builder().setDirection(Direction.UP);
            mutable.registerMutator(KEY,builder::build);
            return new Layer(part,(BendableCuboid)mutable.getAndActivateMutator(KEY));
        }
    }
    private final Layer inner, outer;
    BendyGunArm(boolean left, boolean slim) {
        inner=Layer.create(left,false,slim);
        outer=Layer.create(left,true,slim);
    }
    public ModelPart skin() { return inner.part; }
    public ModelPart sleeve() { return outer.part; }

    public void pose(PlayerArmRig.Joint joint, boolean showSkin, boolean showSleeve,Vector3f inward,boolean left,PlayerArmRig.Wrist style,Quaternionf handTurn,float straight,float prone,PlayerArmRig.Handoff blend) {
        // Resolve the requested wrist against the destination, not against
        // intermediate forearms that can cross the grip normal during a handoff.
        var target=blend==null?joint:blend.target();
        var upper=new Vector3f(target.elbow()).sub(target.shoulder()).normalize();
        var lower=new Vector3f(target.palm()).sub(target.elbow()).normalize();
        // Transport the bind frame with the body. In prone space the upper arm often
        // crosses -Y: rotating directly from +Y flips the square sleeve at that pole.
        var rest=new Quaternionf().rotationX(-prone*(float)Math.PI*.5f);
        var rotation=new Quaternionf().rotationTo(rest.transformPositiveY(new Vector3f()),upper).mul(rest);
        if(prone<1&&(style==PlayerArmRig.Wrist.CLOSED_PALM || straight>0)) {
            // Set the width of the closed fist across the item as viewed from behind it.
            // Transport that frame back around the elbow, keeping wrist twist at zero.
            var lateral=new Vector3f(inward).mul(left?-1:1);
            var across=lateral.fma(-lateral.dot(lower),lower);
            if(across.lengthSquared()>.0001f) {
                across.normalize().rotate(new Quaternionf().rotationTo(lower,upper));
                var front=new Vector3f(across).cross(upper);
                var frame=new Quaternionf().setFromNormalized(new org.joml.Matrix3f().setColumn(0,across).setColumn(1,upper).setColumn(2,front));
                if(style==PlayerArmRig.Wrist.CLOSED_PALM || straight==1)rotation.set(frame);
                else rotation.slerp(frame,straight);
            }
        }
        if(prone>0){
            var reach=new Vector3f(target.palm()).sub(target.shoulder()).normalize();
            var grounded=GroundJoints.sleeve(reach,upper);
            if(prone>=1)rotation.set(grounded);
            else rotation.slerp(grounded,prone);
        }
        var local=rotation.transformInverse(lower);
        var turn=new Quaternionf().rotationTo(0,1,0,local.x,local.y,local.z);
        // Local X points toward the other hand on a right-hand skin. Align the
        // inside face of the fist with the grip while leaving the elbow's plane independent.
        var x=rotation.transformInverse(new Vector3f(inward)).mul(left?-1:1);
        x.fma(-x.dot(local),local);
        float roll=0;
        if((style!=PlayerArmRig.Wrist.CLOSED_PALM||prone>0) && x.lengthSquared()>.0001f){
            float magnitude=x.length();
            if(style!=PlayerArmRig.Wrist.RELAXED)x.div(magnitude);
            var from=new Vector3f(1,0,0).rotate(turn);
            // Bias the projected grip normal toward neutral for the trailing arm. The
            // positive denominator also resolves a nearly parallel or reversed normal continuously.
            float sin=local.dot(new Vector3f(from).cross(x));
            roll=(float)Math.atan2(sin,from.dot(x)+(style==PlayerArmRig.Wrist.RELAXED?2f:0f));
            if(style==PlayerArmRig.Wrist.STOCKED){
                // A square sleeve has equivalent faces every quarter turn. Pick the
                // nearby roll continuously, keeping the far half of the wrist neutral.
                roll=(float)Math.atan2(.64f*sin,1.15f+.64f*from.dot(x));
            }
            if(prone>0){
                if(style==PlayerArmRig.Wrist.CLOSED_PALM)roll=0;
                float projection=style==PlayerArmRig.Wrist.RELAXED?1:Math.min(magnitude,1);
                roll+=prone*(GroundJoints.twist(sin*projection,from.dot(x)*projection)-roll);
            }
        }
        if(blend!=null){
            var old=blend.from();
            var axis=new Vector3f(joint.elbow()).sub(joint.shoulder()).normalize();
            var start=new Quaternionf().rotationTo(old.upper(),axis).mul(old.frame());
            var end=new Quaternionf().rotationTo(upper,axis).mul(rotation);
            rotation.set(start.slerp(end,blend.progress()));
            rotation.transformInverse(local.set(joint.palm()).sub(joint.elbow()).normalize());
            turn.rotationTo(0,1,0,local.x,local.y,local.z);
            roll*=blend.progress();
        }
        var wrist=turn.rotateY(roll);
        var euler=GripContact.eulerZYX(rotation);
        var skin=inner.part;
        skin.setPos(joint.shoulder().x,joint.shoulder().y,joint.shoulder().z);
        skin.setRotation(euler.x,euler.y,euler.z);
        outer.part.copyFrom(skin);
        skin.visible=showSkin;
        outer.part.visible=showSleeve;
        float upperLength=joint.shoulder().distance(joint.elbow());
        float lowerLength=joint.elbow().distance(joint.palm());
        var localHand=handTurn==null?null:new Quaternionf(rotation).conjugate().mul(handTurn).mul(rotation);
        if(showSkin)inner.bend(local,upperLength,lowerLength,wrist,roll,style,localHand);
        if(showSleeve)outer.bend(local,upperLength,lowerLength,wrist,roll,style,localHand);
    }
}
