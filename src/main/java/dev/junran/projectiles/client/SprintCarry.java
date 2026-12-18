package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.animation.gun.GunSprintAnimation;
import com.atsuishio.superbwarfare.data.gun.GunData;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Third-person carry works around the model's actual main grip, independently of the viewmodel. */
final class SprintCarry {
    private record Blend(ItemStack item,int slot,HumanoidArm arm,float age,float weight) {}
    private static final Map<LivingEntity,Blend> blends=new WeakHashMap<>();
    private SprintCarry() {}

    static Quaternionf apply(LivingEntity actor,ItemStack stack,Matrix4f gun,Vector3f grip,float partial) {
        return apply(actor,stack,gun,grip,partial,actor.getMainArm(),null,0);
    }
    static void clear(LivingEntity actor){blends.remove(actor);}
    static Quaternionf apply(LivingEntity actor,ItemStack stack,Matrix4f gun,Vector3f grip,float partial,
                             HumanoidArm gunArm,WorldHoldLayers.Carry style,float suppress) {
        float weight=weight(actor,stack,partial,gunArm,suppress);
        if(weight<=0)return null;
        return animate(actor,gun,grip,partial,gunArm,style,weight);
    }
    static float weight(LivingEntity actor,ItemStack stack,float partial,HumanoidArm gunArm,float suppress) {
        var data=GunData.from(stack);
        if(actor instanceof net.minecraft.world.entity.player.Player p&&dev.junran.gunworkshop.FastRun.active(p)){
            float carry=data.reloading()?0:FastRunView.stow(actor,partial);
            blends.put(actor,new Blend(stack,gunArm==actor.getMainArm()?p.getInventory().selected:-1,gunArm,actor.tickCount+partial,carry));
            return carry*(1-Mth.clamp(suppress,0,1));
        }
        boolean running=actor.isSprinting() && actor.getPose()==Pose.STANDING && !actor.isPassenger()
                && !data.zooming.get() && !data.reloading();
        float age=actor.tickCount+partial;
        var last=blends.get(actor);
        int slot=gunArm==actor.getMainArm()&&actor instanceof net.minecraft.world.entity.player.Player p?p.getInventory().selected:-1;
        if(last!=null&&(last.arm!=gunArm || last.slot!=slot || !ItemStack.isSameItem(last.item,stack) || last.age>age+1))last=null;
        if(last==null && !running)return 0;
        float previous=last==null?0:last.weight;
        // Sprint first becomes visible at the tick boundary. Advancing a full
        // tick on the first render skips the opening fifth of the transition.
        float delta=last==null?Mth.clamp(partial,0,1):Mth.clamp(age-last.age,0,8);
        float t=WorldHoldLayers.approach(previous,running,delta);
        if(t<=0){blends.remove(actor);return 0;}
        blends.put(actor,new Blend(stack,slot,gunArm,age,t));
        return WorldHoldLayers.smooth(t)*(1-Mth.clamp(suppress,0,1));
    }
    private static Quaternionf animate(LivingEntity actor,Matrix4f gun,Vector3f grip,float partial,
                                      HumanoidArm gunArm,WorldHoldLayers.Carry style,float weight) {
        float mirror=gunArm==HumanoidArm.RIGHT?1:-1;
        if(style!=null) {
            float stride=actor.walkAnimation.position(partial)*.6662f;
            float step=actor.walkAnimation.speed(partial)*style.stride()*weight;
            var rotation=new Quaternionf().rotateYXZ(-mirror*style.yaw()*Mth.DEG_TO_RAD*weight,
                    (style.pitch()*weight+3.5f*Mth.sin(stride)*step)*Mth.DEG_TO_RAD,
                    mirror*style.roll()*Mth.DEG_TO_RAD*weight);
            var shift=new Vector3f(mirror*.35f*Mth.sin(stride)*step,
                    style.drop()*weight-.34f*Mth.cos(2*stride)*step,style.tuck()*weight).div(16);
            place(gun,grip,rotation,shift);
            return rotation;
        }
        // Preserve the established authored path for the S-11 rig.
        var nativeTrack=GunSprintAnimation.INSTANCE;
        float period=nativeTrack.getLENGTH();
        float phase=Mth.positiveModulo(actor.walkAnimation.position(partial)*.6662f/(2*Mth.PI),1f)*period;
        var angles=nativeTrack.rotationAt(phase,new Vector3f());
        var offset=nativeTrack.positionAt(phase,new Vector3f());
        var turn=new Quaternionf().rotateYXZ(-mirror*angles.y*.78f*weight,angles.x*weight,mirror*angles.z*.68f*weight);
        var shift=new Vector3f(mirror*offset.x*.20f,-offset.y*.30f,-offset.z*.68f).mul(weight/16);
        place(gun,grip,turn,shift);
        return turn;
    }
    private static void place(Matrix4f gun,Vector3f grip,Quaternionf turn,Vector3f shift){
        var pivot=gun.transformPosition(new Vector3f(grip));
        gun.set(new Matrix4f().translation(shift.add(pivot)).rotate(turn).translate(-pivot.x,-pivot.y,-pivot.z).mul(gun));
    }
}
