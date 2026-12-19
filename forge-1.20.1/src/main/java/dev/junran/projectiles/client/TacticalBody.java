package dev.junran.projectiles.client;

import dev.junran.gunworkshop.TacticalPeek;
import dev.junran.gunworkshop.WorkshopProne;
import com.atsuishio.superbwarfare.item.gun.GunItem;
import dev.junran.gunworkshop.GunHandling;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Model-space presentation. Captures a single transform for the receiver, wrists, head and torso. */
public final class TacticalBody {
    private TacticalBody(){}

    // Apply lean once, after the local pose, so even early-return rigs keep
    // their wrist-to-item transforms. Skin +X is player left.
    private static UpperAim peek(LivingEntity actor,PlayerModel<?> model,PlayerArmRig arms,float pt){
        if(!(actor instanceof Player p))return null;
        float w=lean(p,pt);
        if(Math.abs(w)<.001f)return null;
        float heading=model.head.yRot;
        // Eye centre is about 16 skin pixels above the waist, at .9375 render scale.
        // Put most of the camera excursion into the arc, not a sliding torso.
        var shift=new Vector3f(-.55f*w,.31f*w*w,0).rotateY(heading);
        float roll=(float)Math.asin((TacticalPeek.REACH*16/.9375f-.55f)/16);
        var turn=new Quaternionf().rotationY(heading).rotateZ(-w*roll).rotateY(-heading);
        var pivot=new Vector3f(model.body.x,model.body.y+12,model.body.z);
        var tilt=new UpperAim(pivot,turn,shift);
        if(arms!=null)arms.rotateUpper(model,tilt);
        else{
            tilt.part(model.head);tilt.part(model.body);tilt.part(model.leftArm);tilt.part(model.rightArm);
            model.hat.copyFrom(model.head);model.jacket.copyFrom(model.body);
            model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);
        }
        // Transfer weight at the hip and counter-rotate towards the planted feet.
        for(int side:new int[]{-1,1}){
            var leg=side>0?model.leftLeg:model.rightLeg;
            leg.x+=shift.x;leg.z+=shift.z;
            leg.zRot+=shift.x/12;leg.xRot-=shift.z/12;
            (side>0?model.leftPants:model.rightPants).copyFrom(leg);
        }
        return tilt;
    }
    public static void heldPeek(LivingEntity actor,PlayerModel<?> model,PlayerArmRig arms,float pt){
        ProneTurn.apply(actor,model,arms,pt,false);
        var tilt=peek(actor,model,arms,pt);
        if(tilt==null)return;
        tilt.frame(CommonGunPose.frame(actor));
        PairGunPose.rotateUpper(actor,tilt);
        var shield=ShieldCarry.frame(actor);
        if(shield!=null){
            tilt.point(shield.palm());
            shield.turn().premul(tilt.turn());
        }
    }
    /** Match the player renderer's dry-swim transform, including its transition translation. */
    static float lowWeight(LivingEntity actor,float pt){
        return actor instanceof Player p&&!p.isInWater()&&!p.isSwimming()&&!p.isFallFlying()?p.getSwimAmount(pt):0;
    }
    private static float lean(Player p,float pt){
        return TacticalPeek.sample(p,pt)*(1-(float)Mth.smoothstep(lowWeight(p,pt)));
    }
    static Vector3f floorNormal(float low){return new Vector3f(0,-1,0).rotateX(-low*Mth.HALF_PI);}
    // Check the entire moving forearm in jacket space, including the wrist.
    // Feather the corners so passing the side seam doesn't snap the prop forward.
    static Vector3f sleeveClearance(ModelPart chest,PlayerArmRig.Joint j,float weight){
        var basis=new Quaternionf().rotationZYX(chest.zRot,chest.yRot,chest.xRot);
        var a=basis.transformInverse(new Vector3f(j.elbow()).sub(chest.x,chest.y,chest.z));
        var b=basis.transformInverse(new Vector3f(j.palm()).sub(chest.x,chest.y,chest.z));
        float shift=0,side=0;
        for(int i=0;i<=10;i++){
            float t=i*.1f,x=Mth.lerp(t,a.x,b.x),y=Mth.lerp(t,a.y,b.y),z=Mth.lerp(t,a.z,b.z);
            float edge=Math.min(5.25f-Math.abs(x),Math.min(y+1.25f,13.25f-y));
            float forward=Math.min(3.8f,Math.min(2.35f+z,edge*2.5f));
            if(forward<=0)continue;
            float nearSide=(float)Mth.smoothstep(Mth.clamp((Math.abs(x)-2.15f)/1.25f,0,1));
            float across=Math.max(0,Math.min(4.5f-Math.abs(x),forward*1.65f));
            float lever=.56f+.44f*t;
            float lateral=across*nearSide/lever;
            if(lateral>Math.abs(side))side=Math.copySign(lateral,x);
            shift=Math.max(shift,forward*(1-nearSide)/lever);
        }
        return new Vector3f(side*weight,0,-shift*weight).rotate(basis);
    }
    static float anchorSleeve(ModelPart chest,Vector3f root,Vector3f hand,float scale){
        var basis=new Quaternionf().rotationZYX(chest.zRot,chest.yRot,chest.xRot);
        var local=basis.transformInverse(new Vector3f(root).sub(chest.x,chest.y,chest.z));
        var nearest=new Vector3f(Mth.clamp(local.x,-4,4),Mth.clamp(local.y,0,12),Mth.clamp(local.z,-2,2));
        var gap=local.sub(nearest);
        // Reserve .75 pixels for the final clavicle excursion in Limb.solve.
        if(gap.lengthSquared()>.95f*.95f)
            root.set(nearest.add(gap.normalize(.95f)).rotate(basis)).add(chest.x,chest.y,chest.z);
        return Math.max(scale,Math.min(1.5f,(root.distance(hand)-.45f)/(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)));
    }
    static float skinsAboveFeet(LivingEntity actor,float low){
        float cos=Mth.cos(low*Mth.HALF_PI),sin=Mth.sin(low*Mth.HALF_PI);
        return 24.016f*cos+.30f*sin*(16/.9375f);
    }
    static float armClearance(PlayerArmRig.Joint joint,Vector3f up){
        var tip=new Vector3f(joint.palm()).sub(joint.elbow()).normalize(1.6f).add(joint.palm());
        // Conservative skin/sleeve cross section across the forearm and elbow.
        return Math.min(up.dot(tip),Math.min(up.dot(joint.elbow()),up.dot(joint.palm())))-2.8f;
    }
    private record Blend(float time,float weight){}
    private static final WeakHashMap<Player,Blend> crouches=new WeakHashMap<>();
    private static final WeakHashMap<Player,Gait> gaits=new WeakHashMap<>();
    // Tick samples, interpolated per render pass. A second camera or armor layer
    // must not advance the gait. Model +X is the player's left, not camera left.
    private static final class Gait {
        int tick=-1;
        float yaw,f0,f,l0,l,turn0,turn,phase0,phase;
        void update(Player p){
            if(tick==p.tickCount)return;
            int elapsed=p.tickCount-tick;
            double dx=p.getX()-p.xo,dz=p.getZ()-p.zo;
            double travel=Math.hypot(dx,dz);
            float heading=p.yHeadRot;
            boolean reset=tick<0||elapsed<=0||elapsed>6||travel>1.5;
            float rate=reset?0:Mth.wrapDegrees(heading-yaw)/elapsed;
            tick=p.tickCount;yaw=heading;
            float a=heading*Mth.DEG_TO_RAD,cos=Mth.cos(a),sin=Mth.sin(a);
            float front=0,left=0;
            if(travel>.001&&travel<=1.5){
                front=(float)((cos*dz-sin*dx)/travel);
                left=(float)((cos*dx+sin*dz)/travel);
            }
            if(reset){
                f0=f=front;l0=l=left;turn0=turn=phase0=phase=0;
                return;
            }
            f0=f;l0=l;turn0=turn;phase0=phase;
            float mix=1-(float)Math.pow(.54,elapsed);
            f=Mth.lerp(mix,f,front);
            l=Mth.lerp(mix,l,left);
            // At rest let the pelvis catch up to the shoulders in short alternating steps.
            float pivot=Math.copySign(Mth.clamp((Math.abs(rate)-.65f)/6,0,1),rate);
            turn=Mth.lerp(mix,turn,pivot);
            phase+=Math.abs(turn)*elapsed*.53f;
            if(phase>2*Mth.PI){phase-=2*Mth.PI;phase0-=2*Mth.PI;}
        }
    }
    private static final WeakHashMap<ModelPart,Float> knees=new WeakHashMap<>();
    private static final boolean CURVE=net.minecraftforge.fml.ModList.get().isLoaded("bendylib");
    private static final float OFFSET=2/.9375f;
    private static float crouch(Player p,float pt){
        boolean down=p.isCrouching();
        float time=p.tickCount+pt;
        var last=crouches.get(p);
        if(last==null&&!down)return 0;
        float dt=last==null?1:time-last.time;
        float w=dt<0||dt>8?(down?1:0):Mth.clamp((last==null?0:last.weight)+(down?dt:-dt)/4.5f,0,1);
        if(w==0&&!down)crouches.remove(p);else crouches.put(p,new Blend(time,w));
        return w*w*(3-2*w);
    }
    public static boolean active(LivingEntity actor,float pt){
        return actor instanceof Player p&&!p.isPassenger()&&!p.isInWater()&&(p.isCrouching()||crouches.containsKey(p)
                ||lowWeight(p,pt)>0||WorkshopProne.prone(p)||Math.abs(TacticalPeek.sample(p,pt))>.001f);
    }
    private static float rest(Player player,float pt){
        var item=GunHandling.heldStack(player);
        if(!(item.getItem() instanceof GunItem))return 0;
        if(player==Minecraft.getInstance().player)
            return (float)Mth.clamp(com.atsuishio.superbwarfare.event.ClientEventHandler.bipodViewTime,0,1);
        return dev.junran.gunworkshop.ObservedPose.brace(player,item,pt);
    }
    /** Neutralize the discontinuous vanilla crouch before evaluating any arm sockets. */
    public static Motion begin(LivingEntity actor,PlayerModel<?> m,float pt){
        if(!(actor instanceof Player p)||p.isPassenger()||p.isInWater())return null;
        float low=lowWeight(p,pt),down=crouch(p,pt)*(1-low);
        if(low<=0&&down<=0&&!p.isCrouching())return null;
        if(m.crouching){
            m.body.xRot-=.5f;m.body.y-=3.2f;m.head.y-=4.2f;
            m.leftArm.y-=3.2f;m.rightArm.y-=3.2f;
            m.leftArm.xRot-=.4f;m.rightArm.xRot-=.4f;
            m.leftLeg.y=m.rightLeg.y=12;m.leftLeg.z=m.rightLeg.z=0;
            m.hat.copyFrom(m.head);
        }
        var gait=gaits.computeIfAbsent(p,k->new Gait());
        gait.update(p);
        float dive=WorkshopProne.diveWeight(p,pt);
        float speed=ProneTurn.pinned(p)?0:Mth.clamp((p.walkAnimation.speed(pt)-.012f)*4.7f,0,1)*(1-dive);
        float phase=p.walkAnimation.position(pt)*1.12f;
        float forward=Mth.lerp(pt,gait.f0,gait.f)*speed,left=Mth.lerp(pt,gait.l0,gait.l)*speed;
        float pivot=ProneTurn.pinned(p)?.48f*ProneTurn.drive(p,pt):Mth.lerp(pt,gait.turn0,gait.turn)*(1-speed)*(1-dive);
        float angle=Mth.lerp(pt,gait.phase0,gait.phase);
        // Reverse the horizontal stroke, not the lift. Turning in place has no walk phase.
        float shift=forward*Mth.cos(phase)+.52f*pivot*Mth.cos(angle);
        float step=Mth.sqrt(forward*forward+left*left)*Mth.sin(phase)+Math.abs(pivot)*Mth.sin(angle);
        float brace=low>0?rest(p,pt)*(1-speed)*(1-dive):0;
        return new Motion(down,low,shift,step,brace,p.isCrouching()?OFFSET:0,dive,
                left,left*Mth.cos(phase),Math.max(0,-forward),pivot);
    }
    public static void authored(LivingEntity actor,PlayerModel<?> model,PlayerArmRig arms,Motion motion,float pt){
        var transform=motion==null?null:motion.upper();
        if(transform!=null){
            arms.rotateUpper(model,transform);
            motion.lower(model);
        }
        var tilt=peek(actor,model,arms,pt);
        if(tilt!=null){
            // GripContact holds the local sample for next frame. Compose only the display transform.
            transform=transform==null?tilt:new UpperAim(new Vector3f(),
                    new Quaternionf(tilt.turn()).mul(transform.turn()),tilt.point(transform.point(new Vector3f())));
        }
        var roll=ProneTurn.apply(actor,model,arms,pt,false);
        if(roll!=null)transform=transform==null?roll:new UpperAim(new Vector3f(),
                new Quaternionf(roll.turn()).mul(transform.turn()),roll.point(transform.point(new Vector3f())));
        GripContact.body(actor,transform);
    }
    public record Motion(float down,float low,float shift,float step,float brace,float offset,float dive,
                         float left,float cross,float reverse,float pivot){
        float weightShift(){return shift*shift+cross*cross;}
        float drop(){return down*((CURVE?5.05f:3.25f)+.39f*weightShift())-offset;}
        // Lower the chest, not the player origin. The legs and planted elbows
        // already touch the ground. A sideways jacket also has a low corner.
        float settle(){return .64f*low*(1-dive);}
        float chestLift(){return low*(.38f+.33f*brace+.24f*weightShift())-settle();}
        UpperAim upper(){
            float side=down*(.38f*shift+.54f*left)+low*(.60f*step+.45f*left);
            float lift=chestLift();
            var move=new Vector3f(side,drop()+low*(.23f*weightShift()-.30f*brace+.20f*reverse),lift-1.30f*down);
            var q=new Quaternionf().rotationZYX(-.036f*down*shift+.062f*low*shift+.030f*left*(down+low),
                    .052f*down*step+.044f*low*step+.032f*down*pivot,0);
            return new UpperAim(new Vector3f(0,2,0),q,move);
        }
        Quaternionf spine(ModelPart b){
            float pelvis=settle()*Math.min(1,Math.abs(b.yRot)*3.2f)/12;
            return new Quaternionf().rotationZYX(b.zRot,b.yRot,b.xRot).premul(new Quaternionf().rotationX(.38f*down-.21f*low+pelvis));
        }
        // Limit the clavicle excursion in the final chest's local axes. A hand
        // reaching forward must not leave the upper sleeve floating off the jacket.
        float seat(ModelPart chest,Vector3f root,Vector3f hand,float scale){
            var basis=spine(chest);
            var local=basis.transformInverse(new Vector3f(root).sub(chest.x,chest.y,chest.z));
            local.x=Mth.clamp(local.x,-4.75f,4.75f);
            local.y=Mth.clamp(local.y,1.1f,3.2f);
            local.z=Mth.clamp(local.z,-1.35f,1.35f);
            root.lerp(local.rotate(basis).add(chest.x,chest.y,chest.z),down+low);
            float needed=(root.distance(hand)-.46f)/(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP);
            return Math.max(scale,Math.min(needed,scale+.36f*(down+low)));
        }
        // Intersect the two reach disks parallel to the floor. A shared correction
        // preserves the distance between the sockets without undoing floor clearance.
        Vector3f fitReach(Vector3f root,Vector3f palm,Vector3f other,Vector3f support,float scale){
            var normal=floorNormal(low);
            var delta=new Vector3f();
            var axis=new Vector3f();
            float max=(PlayerArmRig.UPPER+PlayerArmRig.ELBOW_TO_GRIP)*scale+.45f;
            for(int pass=0;pass<6;pass++){
                if((pass&1)==0)axis.set(support).sub(other);else axis.set(palm).sub(root);
                axis.add(delta);
                if(axis.lengthSquared()<=max*max)continue;
                float height=axis.dot(normal);
                axis.fma(-height,normal);
                float length=axis.length();
                if(length>.001f)delta.fma(Mth.sqrt(Math.max(0,max*max-height*height))/length-1,axis);
            }
            return delta.mul(low*low*(3-2*low));
        }
        // The elbow can only move on a circle about the shoulder-to-palm axis.
        // Pick the outward point nearest the support plane. Never pull a wrist off
        // its target just to put a second elbow down when that plane is out of reach.
        void settleElbow(Vector3f root,Vector3f palm,Vector3f pole,float scale,int side,float weight){
            if(low<=.52f||weight<=0)return;
            var joint=PlayerArmRig.checkGrip(root,palm,pole,scale);
            var axis=new Vector3f(joint.palm()).sub(joint.shoulder());
            if(axis.lengthSquared()<.0001f)return;
            axis.normalize();
            var radial=new Vector3f(joint.elbow()).sub(joint.shoulder());
            radial.fma(-radial.dot(axis),axis);
            float radius=radial.length();
            var up=floorNormal(low);
            var vertical=new Vector3f(up).fma(-axis.dot(up),axis);
            float height=vertical.length()*radius;
            if(height<.01f)return;
            vertical.normalize();
            var outward=new Vector3f(axis).cross(vertical);
            // Use the oriented tangent, even when a palm passes beside its shoulder.
            // Choosing the sign from X would flip the elbow halfway around the axis.
            outward.mul(-side);
            float center=up.dot(joint.elbow())-up.dot(radial);
            float floor=-5.12f+2.45f-(.38f+.33f*brace)+settle()+.55f*Math.max(0,side*step);
            float fraction=Mth.clamp((floor-center)/height,-1,1);
            var bend=vertical.mul(fraction).fma(Mth.sqrt(1-fraction*fraction),outward);
            float blend=(float)Mth.smoothstep((low-.52f)/.48f)*weight*(1-dive);
            pole.lerp(bend.mul(Math.max(.1f,pole.length())),blend);
        }
        void lower(PlayerModel<?> m){
            // Keep the neck and both sockets on the upper frame. Only the spine spans
            // between that frame and the counter-moving pelvis.
            var b=m.body;
            var basis=spine(b);
            var angles=GripContact.eulerZYX(basis);
            b.setRotation(angles.x,angles.y,angles.z);
            m.jacket.copyFrom(b);
            for(int sign:new int[]{-1,1}){
                var leg=sign>0?m.leftLeg:m.rightLeg;
                var pants=sign>0?m.leftPants:m.rightPants;
                float w=down+low;
                float swing=sign*shift,lift=Math.max(0,sign*step);
                float weight=down*(.24f*shift+.46f*left)+low*(.54f*left-.38f*step);
                float hipX=sign*1.9f+weight;
                float hipY=12+drop()-.68f*down+low*(.25f*shift*sign-.20f+.5f*reverse);
                float hipZ=2.65f*down-2.44f*low;
                if(down>0){
                    var socket=GroundJoints.hip(basis,b.x,b.y,b.z,sign);
                    hipX=Mth.lerp(down,hipX,socket.x);
                    hipY=Mth.lerp(down,hipY,socket.y);
                    hipZ=Mth.lerp(down,hipZ,socket.z);
                }
                float reach=24-offset-hipY;
                float travel=sign*1.65f+3.65f*swing-.82f*reverse;
                float depth=reach-down*(1.37f+.35f*sign+.84f*lift);
                float bend=2*(float)Math.acos(Mth.clamp((float)Math.hypot(depth,travel*down)/12,0,1));
                float thigh=CURVE?(float)Math.atan2(travel*down,depth)-bend*.5f:down*(.17f+.45f*swing);
                float crawl=Mth.lerp(dive,-.11f+.035f*swing,sign>0?-.12f:.23f);
                leg.setPos(hipX,hipY,hipZ);
                leg.xRot=Mth.lerp(low,leg.xRot*(1-w)+thigh,crawl);
                // Open the leading leg on its swing and let the planted leg push
                // against the direction of travel. A turn takes the feet around the hips.
                leg.zRot=leg.zRot*(1-w)-sign*(.10f*down+low*(.15f+.16f*lift))
                        +w*(.135f*pivot-.14f*sign*cross-.12f*left*lift);
                leg.yRot=leg.yRot*(1-w)+sign*(.12f*down+.14f*low)+w*(.15f*pivot-.13f*left);
                pants.copyFrom(leg);
                float knee=Mth.lerp(low,bend,.18f+.18f*lift);
                if(CURVE){bend(leg,knee);bend(pants,knee);}
            }
        }
    }
    private static void bend(ModelPart part,float angle){
        Float previous=knees.get(part);
        if(angle<=.001f){
            if(previous==null)return;
            knees.remove(part);
        }else knees.put(part,angle);
        TacticalKnee.apply(part,angle);
    }
    public static void reset(PlayerModel<?> m){
        if(!CURVE||knees.isEmpty())return;
        bend(m.leftLeg,0);bend(m.rightLeg,0);bend(m.leftPants,0);bend(m.rightPants,0);
    }
    public static void armor(HumanoidModel<?> parent,HumanoidModel<?> armor){
        if(!CURVE)return;
        bend(armor.leftLeg,knees.getOrDefault(parent.leftLeg,0f));
        bend(armor.rightLeg,knees.getOrDefault(parent.rightLeg,0f));
    }
    public static boolean crawlArms(LivingEntity actor,float pt){
        return lowWeight(actor,pt)>.001f&&!actor.isInWater();
    }
    private static void groundArms(PlayerModel<?> model,PlayerArmRig arms,UpperAim tilt,float low){
        arms.rotateUpper(model,tilt);
        // The outside elbow dips during a pivot, after the local IK solve.
        float min=Float.POSITIVE_INFINITY;
        for(boolean left:new boolean[]{false,true}){
            var joint=arms.joint(left);
            min=Math.min(min,Math.min(joint.elbow().z,joint.palm().z));
        }
        if(min< -2.89f)arms.rotateUpper(model,new UpperAim(new Vector3f(),new Quaternionf(),
                new Vector3f(0,0,(-2.89f-min)*low)));
    }
    // Apply the crawl gait before the common held-item roll. This also handles zero
    // roll, where ProneTurn has no rotation to solve and exits immediately.
    public static void groundCarry(PlayerModel<?> model,PlayerArmRig arms,Motion motion){
        groundArms(model,arms,motion.upper(),motion.low);
        motion.lower(model);
    }
    public static void plain(LivingEntity actor,PlayerModel<?> model,float pt,PlayerArmRig arms){
        var motion=begin(actor,model,pt);
        if(motion==null){peek(actor,model,arms,pt);return;}
        var tilt=motion.upper();
        if(arms!=null){
            float low=motion.low;
            model.head.xRot=Mth.clamp(actor.getViewXRot(pt)*Mth.DEG_TO_RAD,-.4f,.2f)-low*Mth.HALF_PI;
            for(int sign:new int[]{-1,1}){
                var skin=sign>0?model.leftArm:model.rightArm;
                var sleeve=sign>0?model.leftSleeve:model.rightSleeve;
                var root=new Vector3f(sign*5.5f,2,0);
                float lateral=.92f*sign*motion.cross+.68f*motion.left-.85f*motion.pivot;
                var palm=new Vector3f(sign*5.5f,11.6f,0).lerp(new Vector3f(sign*5.4f+lateral,
                        -5.4f-1.75f*sign*motion.shift,-2.2f+Math.max(0,sign*motion.step)),low);
                // Leave the original support stroke on the empty side. Lift carried items clear of the floor.
                boolean main=actor.getMainArm()==(sign>0?net.minecraft.world.entity.HumanoidArm.LEFT:net.minecraft.world.entity.HumanoidArm.RIGHT);
                if(!(main?actor.getMainHandItem():actor.getOffhandItem()).isEmpty()){
                    palm.lerp(new Vector3f(sign*5.7f+lateral*.6f,-6.05f-.78f*sign*motion.shift,-.45f+.35f*sign*motion.step),low);
                }
                var pole=new Vector3f(sign*.85f,.4f,-.32f);
                arms.pose(sign>0,root,palm,pole,skin,sleeve);
            }
            groundArms(model,arms,tilt,low);
        }else{
            tilt.part(model.body);tilt.part(model.head);tilt.part(model.leftArm);tilt.part(model.rightArm);
            model.hat.copyFrom(model.head);
            model.leftSleeve.copyFrom(model.leftArm);model.rightSleeve.copyFrom(model.rightArm);
        }
        motion.lower(model);
        ProneTurn.apply(actor,model,arms,pt,true);
        peek(actor,model,arms,pt);
    }
}
