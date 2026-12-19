package dev.junran.projectiles.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Pose only the free side. The hand on the ledge stays in ParCool's animation. */
final class LedgePose {
    private LedgePose(){}

    static void apply(Player player,PlayerModel<?> model,boolean left,float t,float focus){
        // ParCool rolls and turns the entire skin independently of Minecraft's body yaw.
        // Undo the actual rendered root, including the transition between wall poses.
        var inverse=ParkourBridge.takeRootCorrection(player);
        if(!inverse.isFinite())return;
        float body=Mth.rotLerp(t,player.yBodyRotO,player.yBodyRot);
        float view=player.isLocalPlayer()?player.getViewYRot(t):Mth.rotLerp(t,player.yHeadRotO,player.yHeadRot);
        float pitch=net.minecraft.util.Mth.clamp(player.getViewXRot(t),-60f,60f)*Mth.DEG_TO_RAD;
        var look=new Quaternionf(inverse).rotateY(Mth.wrapDegrees(view-body)*Mth.DEG_TO_RAD);
        var forward=new Vector3f(0,0,-1).rotate(look);
        float yaw=(float)Math.atan2(-forward.x,-forward.z);
        float twist=net.minecraft.util.Mth.clamp(yaw*(.20f+.08f*focus),-.42f,.42f);
        model.body.yRot+=twist;
        model.jacket.copyFrom(model.body);
        rotate(model.head,new Quaternionf(look).rotateX(pitch));
        model.hat.copyFrom(model.head);

        var arm=left?model.leftArm:model.rightArm;
        var rest=arm.getInitialPose();
        var shoulder=new Vector3f(rest.x,rest.y,rest.z).rotateY(twist);
        arm.setPos(model.body.x+shoulder.x,model.body.y+shoulder.y,model.body.z+shoulder.z);
        // Follow gravity while at rest, even when the ledge animation leans sideways.
        var down=new Vector3f(0,1,0).rotate(inverse);
        var lowered=new Quaternionf().rotationTo(0,1,0,down.x,down.y,down.z)
                .rotateY(twist).rotateZ(left?-.10f:.10f).rotateX(-.08f);
        rotate(arm,lowered.slerp(look.rotateX(pitch-Mth.HALF_PI),focus));
        (left?model.leftSleeve:model.rightSleeve).copyFrom(arm);
    }

    private static void rotate(ModelPart part,Quaternionf rotation){
        var angles=GripContact.eulerZYX(rotation);
        part.setRotation(angles.x,angles.y,angles.z);
    }
}
