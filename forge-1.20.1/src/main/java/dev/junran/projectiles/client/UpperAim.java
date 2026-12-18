package dev.junran.projectiles.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Transfer steep looks to one rigid torso transform after solving the local grip. */
record UpperAim(Vector3f hip, Quaternionf turn, Vector3f translation) {
    UpperAim(Vector3f hip,Quaternionf turn){this(hip,turn,new Vector3f());}
    static UpperAim reduce(LivingEntity actor,PlayerModel<?> model){
        // Keep the authored ground pose and the collision-linked shield position.
        if(!CommonGunPose.canTurn(actor)||actor.getPose()==net.minecraft.world.entity.Pose.SWIMMING
                ||ShieldCarry.pairedShieldHand(actor)!=null)return null;
        float pitch=model.head.xRot;
        float local=AimStance.localPitch(pitch*Mth.RAD_TO_DEG)*Mth.DEG_TO_RAD;
        float excess=pitch-local;
        if(Math.abs(excess)<1e-5f)return null;
        model.head.xRot=local;
        model.hat.copyFrom(model.head);
        float yaw=model.head.yRot;
        var hip=new Vector3f(model.leftLeg.x+model.rightLeg.x,model.leftLeg.y+model.rightLeg.y,
                model.leftLeg.z+model.rightLeg.z).mul(.5f);
        return new UpperAim(hip,new Quaternionf().rotateY(yaw).rotateX(excess).rotateY(-yaw));
    }
    Vector3f point(Vector3f p){return p.sub(hip).rotate(turn).add(hip).add(translation);}
    void part(ModelPart p){
        var pos=point(new Vector3f(p.x,p.y,p.z));
        var q=new Quaternionf().rotationZYX(p.zRot,p.yRot,p.xRot).premul(turn);
        var angles=GripContact.eulerZYX(q);
        p.setPos(pos.x,pos.y,pos.z);
        p.setRotation(angles.x,angles.y,angles.z);
    }
    void matrix(Matrix4f item){
        var pivot=new Vector3f(hip).div(16);
        item.set(new Matrix4f().translation(new Vector3f(translation).div(16).add(pivot)).rotate(turn).translate(pivot.negate()).mul(item));
    }
    void frame(CommonGunPose.Frame f){
        if(f==null)return;
        matrix(f.gun());
        point(f.grip());
        point(f.support());
        f.magazineTravel().rotate(turn);
        if(f.carriedRound()!=null)point(f.carriedRound());
    }
}
