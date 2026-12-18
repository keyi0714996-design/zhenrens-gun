package dev.junran.projectiles.client;

import dev.junran.projectiles.CableRider;
import net.minecraft.client.model.PlayerModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix4f;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

/** In model pixels: solve both hands on the moving cable, leaving the player's head free to look. */
public final class CablePose {
    // The active pose stack includes other mods' player transforms as well as vanilla scale.
    private record Frame(Entity actor, PoseStack stack, Matrix4f origin, float partial) {}
    private static Frame frame;
    public static void beforeSkin(RenderLivingEvent.Pre<?,?> event) {
        if (event.getEntity().getVehicle() instanceof CableRider)
            frame = new Frame(event.getEntity(), event.getPoseStack(),
                    new Matrix4f(event.getPoseStack().last().pose()), event.getPartialTick());
    }
    public static void afterSkin(RenderLivingEvent.Post<?,?> event) {
        if (frame != null && frame.actor() == event.getEntity()) frame = null;
    }
    private static Vec3 renderPosition(Entity e,float t) {
        return new Vec3(Mth.lerp(t,e.xOld,e.getX()),Mth.lerp(t,e.yOld,e.getY()),Mth.lerp(t,e.zOld,e.getZ()));
    }
    public static Vec3 carriageOffset(Entity actor,CableRider rider,float partial) {
        return renderPosition(rider,partial).subtract(renderPosition(actor,partial));
    }
    public static void apply(PlayerModel<?> model,PlayerArmRig arms,LivingEntity actor,CableRider ride,float age){
        float part=Mth.clamp(age-actor.tickCount,0,1);
        float yaw=Mth.rotLerp(part,actor.yBodyRotO,actor.yBodyRot)*Mth.DEG_TO_RAD;
        var t=ride.tangent();
        Frame active=frame!=null && frame.actor()==actor?frame:null;
        var offset=carriageOffset(actor,ride,active==null?part:active.partial());
        Matrix4f skinFromWorld=active==null?null:new Matrix4f(active.stack().last().pose()).invert().mul(active.origin());
        float x=skinFromWorld==null?(float)(t.x*Math.cos(yaw)+t.z*Math.sin(yaw))
                :skinFromWorld.transformDirection(t.toVector3f()).x;
        float order=x<0?-1:1;
        double travel=Math.hypot(ride.getX()-ride.xo,ride.getZ()-ride.zo);
        float swing=(float)Math.sin(age*.23)*Math.min(.14f,(float)travel*.23f);
        float tuck=Mth.clamp((1.90f-ride.handHeight())*1.8f,0,.80f);
        model.body.y+=3*tuck;
        model.head.y+=3*tuck;model.hat.copyFrom(model.head);
        model.body.xRot=.08f+swing*.4f;model.body.zRot=swing*.15f;model.jacket.copyFrom(model.body);
        model.leftLeg.setRotation(-.12f-.62f*tuck+swing,0,.065f);
        model.rightLeg.setRotation(.13f-.62f*tuck-swing,0,-.065f);
        model.leftPants.copyFrom(model.leftLeg);model.rightPants.copyFrom(model.rightLeg);
        float pixelsPerBlock=16f/(.9375f*actor.getScale());
        for(boolean left:new boolean[]{true,false}){
            float side=left?1:-1;
            var arm=left?model.leftArm:model.rightArm;
            var sleeve=left?model.leftSleeve:model.rightSleeve;
            var shoulder=new Vector3f(side*(model.leftArm.x-model.rightArm.x)*.5f,1.4f+3*tuck,0);
            var grip=ride.powered() ? RollerGrip.contact(t,order*side>0) : t.scale(order*side*2.6/pixelsPerBlock);
            Vector3f palm;
            if (skinFromWorld!=null) {
                var local=offset.add(grip).add(0,ride.handHeight(),0);
                palm=skinFromWorld.transformPosition(local.toVector3f()).mul(16);
            } else {
                palm=new Vector3f((float)(grip.x*Math.cos(yaw)+grip.z*Math.sin(yaw))*pixelsPerBlock,
                        24.016f-(float)(ride.handHeight()+grip.y)*pixelsPerBlock,
                        (float)(grip.x*Math.sin(yaw)-grip.z*Math.cos(yaw))*pixelsPerBlock);
            }
            var pole=new Vector3f(side,-.15f,-.64f);
            arms.pose(left,shoulder,palm,pole,arm,sleeve);
            var up=arms.joint(left).elbow().sub(arms.joint(left).shoulder(),new Vector3f());
            arm.setRotation((float)-Math.atan2(Math.hypot(up.x,up.z),up.y),(float)Math.atan2(-up.x,-up.z),0);
            sleeve.copyFrom(arm);
        }
    }
    private CablePose(){}
}
