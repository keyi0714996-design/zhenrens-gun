package dev.junran.projectiles.client;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Split the original arm UV at the elbow. The four strips use the player's actual skin and sleeve settings. */
public final class PlayerArmRig {
    public interface Holder {
        PlayerArmRig workshop$arms();
        void workshop$resetPose();
    }
    public record Joint(Vector3f shoulder,Vector3f elbow,Vector3f palm) {}
    // Model parts are shared by every player with this skin type. Only detached
    // actor-local coordinates may cross render calls.
    record ArmSample(Vector3f shoulder,Vector3f upper,Vector3f lower,Quaternionf frame) {
        Joint towards(Joint target,float t){
            var root=new Vector3f(shoulder).lerp(target.shoulder,t);
            var mid=segment(upper,new Vector3f(target.elbow).sub(target.shoulder),t).add(root);
            return new Joint(root,mid,segment(lower,new Vector3f(target.palm).sub(target.elbow),t).add(mid));
        }
        private static Vector3f segment(Vector3f from,Vector3f to,float t){
            float length=from.length()+(to.length()-from.length())*t;
            var turn=new Quaternionf().rotationTo(from,to);
            return new Vector3f(from).normalize(length).rotate(new Quaternionf().slerp(turn,t));
        }
    }
    record Handoff(ArmSample from,float progress,Joint target){}
    static final float UPPER=5.2f;
    private static final float LOWER=5.7f;
    // Grip contacts belong inside the palm pad, 1.3 pixels up from the skin's end face.
    static final float ELBOW_TO_GRIP=4.7f;
    // Two hands gripping one rigid object must agree on an attainable placement for the object.
    static void bringWithinReach(Vector3f move,Vector3f target,Vector3f shoulder) {
        var excess=new Vector3f(target).add(move).sub(shoulder);
        float length=excess.length();
        float reach=UPPER+ELBOW_TO_GRIP+1.75f-.30f;
        if(length>reach)move.fma((reach-length)/length,excess);
    }
    enum Wrist { GRIP, RELAXED, PISTOL, CLOSED_PALM, STOCKED }
    static Joint checkGrip(Vector3f root,Vector3f palm,Vector3f pole,float scale){return Limb.solve(root,palm,pole,true,scale);}
    interface CurvedArm {
        ModelPart skin();
        ModelPart sleeve();
        void pose(Joint joint, boolean showSkin, boolean showSleeve,Vector3f inward,boolean left,Wrist wristStyle,Quaternionf handTurn,float straight,float prone,Handoff blend);
    }
    private final Limb right,left;
    private final boolean slim;
    private List<ModelPart> curvedParts, curvedLeft, curvedRight;
    private net.minecraft.world.entity.HumanoidArm only;
    private boolean curve,gripping;
    private final List<ModelPart> body, leftOnly, rightOnly;

    private static ModelPart segment(boolean left,boolean sleeve,boolean slim,boolean lower) {
        int u=left?(sleeve?48:32):40;
        int v=left?48:(sleeve?32:16);
        int width=slim?3:4;
        float pad=sleeve?.25f:0;
        float x=-width*.5f;
        var sides=EnumSet.of(Direction.WEST,Direction.EAST,Direction.NORTH,Direction.SOUTH);
        // The six lower skin rows begin at V+10 (after the four-pixel top face).
        // Top and bottom caps have their own strip at the original UV.
        var wall=new ModelPart.Cube(u,v+(lower?6:0),x,0,-2,width,6,4,pad,pad,pad,false,64,64,sides);
        var cap=new ModelPart.Cube(u,v,x,0,-2,width,6,4,pad,pad,pad,false,64,64,
                EnumSet.of(Direction.UP,Direction.DOWN));
        return new ModelPart(List.of(wall,cap),Map.of());
    }
    private static final class Limb {
        final ModelPart upper,lower,upperSleeve,lowerSleeve;
        Joint joint;
        CurvedArm curved;
        final boolean left;
        Wrist wristStyle=Wrist.GRIP;
        Quaternionf handTurn;
        ArmSample previousArm;
        float progress;
        float prone;
        final Vector3f inward=new Vector3f();
        Limb(boolean left,boolean slim) {
            this.left=left;
            upper=segment(left,false,slim,false);lower=segment(left,false,slim,true);
            upperSleeve=segment(left,true,slim,false);lowerSleeve=segment(left,true,slim,true);
        }
        void pose(Vector3f root,Vector3f target,Vector3f pole,boolean skin,boolean sleeve,boolean useCurve,boolean gripping,float maxScale,float straight) {
            joint=solve(root,target,pole,gripping,maxScale);
            var blend=previousArm==null?null:new Handoff(previousArm,progress,joint);
            previousArm=null;
            if(blend!=null)joint=blend.from.towards(joint,blend.progress);
            var shoulder=joint.shoulder();
            var elbow=joint.elbow();
            var palm=joint.palm();
            if(useCurve) {
                curved.pose(joint,skin,sleeve,inward,left,wristStyle,handTurn,straight,prone,blend);
                return;
            }
            // Round-trip through the exact matrices used by the Minecraft skin renderer.
            orient(upper,shoulder,elbow,.9f,6f+.9f);
            orient(lower,elbow,palm,.2f,gripping?ELBOW_TO_GRIP:5f+.2f);
            upperSleeve.copyFrom(upper);lowerSleeve.copyFrom(lower);
            upper.visible=lower.visible=skin;upperSleeve.visible=lowerSleeve.visible=sleeve;
        }
        private static Joint solve(Vector3f root,Vector3f target,Vector3f pole,boolean gripping,float maxScale) {
            float lowerLength=gripping?ELBOW_TO_GRIP:LOWER;
            Vector3f axis=new Vector3f(target).sub(root);
            float raw=axis.length();
            if(raw<.0001f)axis.set(0,1,0);else axis.div(raw);
            // Keep an elbow crease at full reach. A small clavicle excursion covers long grips.
            float along=net.minecraft.util.Mth.clamp(raw-UPPER-lowerLength+.55f,0,gripping?.75f:1.75f);
            float upperLength=UPPER;
            if(maxScale>1f) {
                float reach=net.minecraft.util.Mth.clamp((raw-along+.3f)/(UPPER+lowerLength),1f,maxScale);
                upperLength*=reach;lowerLength*=reach;
            }
            Vector3f shoulder=new Vector3f(root).fma(along,axis);
            float distance=net.minecraft.util.Mth.clamp(raw-along,.6f,upperLength+lowerLength-.25f);
            Vector3f palm=new Vector3f(shoulder).fma(distance,axis);
            Vector3f bend=new Vector3f(pole).fma(-axis.dot(pole),axis);
            if(bend.lengthSquared()<.0001f) {
                var fallback=Math.abs(axis.x)<.8f?new Vector3f(1,0,0):new Vector3f(0,0,1);
                bend.set(fallback).fma(-fallback.dot(axis),axis);
            }
            bend.normalize();
            float projection=(upperLength*upperLength-lowerLength*lowerLength+distance*distance)/(2*distance);
            float rise=(float)Math.sqrt(Math.max(0,upperLength*upperLength-projection*projection));
            Vector3f elbow=new Vector3f(shoulder).fma(projection,axis).fma(rise,bend);
            return new Joint(shoulder,elbow,palm);
        }
        private static void orient(ModelPart part,Vector3f start,Vector3f end,float overlap,float interval) {
            var delta=new Vector3f(end).sub(start);
            float length=delta.length();delta.div(Math.max(.001f,length));
            float yaw=(float)Math.atan2(-delta.x,-delta.z);
            float pitch=(float)Math.atan2(-Math.hypot(delta.x,delta.z),delta.y);
            var rot=GripContact.eulerZYX(new Quaternionf().rotateY(yaw).rotateX(pitch));
            part.setRotation(rot.x,rot.y,rot.z);
            part.yScale=length/interval;
            var origin=new Vector3f(start).fma(-overlap*part.yScale,delta);
            part.setPos(origin.x,origin.y,origin.z);
        }
    }
    public PlayerArmRig(PlayerModel<?> model,boolean slim,Iterable<ModelPart> original) {
        this.slim=slim;
        left=new Limb(true,slim);right=new Limb(false,slim);
        var parts=new ArrayList<ModelPart>();
        var leftParts=new ArrayList<ModelPart>();
        var rightParts=new ArrayList<ModelPart>();
        for(var part:original) {
            Limb side=(part==model.leftArm || part==model.leftSleeve)?left:right;
            List<ModelPart> replacement;
            if(part==model.leftArm || part==model.rightArm) replacement=List.of(side.upper,side.lower);
            else if(part==model.leftSleeve || part==model.rightSleeve) replacement=List.of(side.upperSleeve,side.lowerSleeve);
            else replacement=List.of(part);
            parts.addAll(replacement);
            leftParts.addAll(side==left?replacement:List.of(part));
            rightParts.addAll(side==right?replacement:List.of(part));
        }
        body=List.copyOf(parts);
        leftOnly=List.copyOf(leftParts);
        rightOnly=List.copyOf(rightParts);
    }
    boolean freeGroundHand;
    public void useCurvedArms(boolean requested) {
        freeGroundHand=false;
        only=null;left.handTurn=null;right.handTurn=null;
        left.previousArm=right.previousArm=null;
        left.prone=right.prone=0;
        gripping=requested;
        curve=requested && net.minecraftforge.fml.ModList.get().isLoaded("bendylib");
        if(!curve || curvedParts!=null)return;
        left.curved=new BendyGunArm(true,slim);
        right.curved=new BendyGunArm(false,slim);
        var parts=new ArrayList<ModelPart>();
        for(var part:body) {
            if(part==left.upper)parts.add(left.curved.skin());
            else if(part==right.upper)parts.add(right.curved.skin());
            else if(part==left.upperSleeve)parts.add(left.curved.sleeve());
            else if(part==right.upperSleeve)parts.add(right.curved.sleeve());
            else if(part!=left.lower && part!=right.lower && part!=left.lowerSleeve && part!=right.lowerSleeve)parts.add(part);
        }
        curvedParts=List.copyOf(parts);
        curvedLeft=oneCurve(leftOnly,left);curvedRight=oneCurve(rightOnly,right);
    }
    private static List<ModelPart> oneCurve(List<ModelPart> source,Limb limb){
        var out=new ArrayList<ModelPart>();
        for(var p:source){if(p==limb.upper)out.add(limb.curved.skin());else if(p==limb.upperSleeve)out.add(limb.curved.sleeve());
            else if(p!=limb.lower && p!=limb.lowerSleeve)out.add(p);}
        return List.copyOf(out);
    }
    public void showOnly(net.minecraft.world.entity.HumanoidArm arm){only=arm;}
    public List<ModelPart> parts(){
        if(only==null)return curve?curvedParts:body;
        return only==net.minecraft.world.entity.HumanoidArm.LEFT?(curve?curvedLeft:leftOnly):(curve?curvedRight:rightOnly);
    }
    public List<ModelPart> parts(boolean useLeft,boolean useRight) {
        return useLeft && useRight ? body : useLeft ? leftOnly : rightOnly;
    }
    public Joint joint(boolean leftSide){return (leftSide?left:right).joint;}
    // The unused side of a one-arm render can still contain the previous player's pose.
    Joint activeJoint(boolean leftSide){
        return only!=null && (only==net.minecraft.world.entity.HumanoidArm.LEFT)!=leftSide?null:joint(leftSide);
    }
    Joint groundSample(Vector3f root,Vector3f target,Vector3f pole,float scale){
        return Limb.solve(root,target,pole,gripping,scale);
    }
    void groundPose(boolean leftSide,PlayerModel<?> model,Vector3f root,Vector3f target,Vector3f pole,
                    Quaternionf palmFrame,float scale,float weight){
        var limb=leftSide?left:right;
        limb.inward.rotate(palmFrame);
        limb.prone=Math.max(limb.prone,weight);
        pose(leftSide,root,target,pole,leftSide?model.leftArm:model.rightArm,
                leftSide?model.leftSleeve:model.rightSleeve,scale);
    }
    ArmSample snapshot(boolean leftSide){
        var limb=leftSide?left:right;
        var j=limb.joint;
        var skin=curve?limb.curved.skin():limb.upper;
        return new ArmSample(new Vector3f(j.shoulder),new Vector3f(j.elbow).sub(j.shoulder),
                new Vector3f(j.palm).sub(j.elbow),new Quaternionf().rotationZYX(skin.zRot,skin.yRot,skin.xRot));
    }
    void handoff(ArmSample r,ArmSample l,float progress){
        right.previousArm=r;left.previousArm=l;
        right.progress=left.progress=progress;
    }
    public void carry(boolean leftSide,Vector3f root,Vector3f palm,Vector3f pole,PlayerModel<?> player){
        faceGrip(leftSide,new Vector3f(leftSide?-1:1,0,-.25f),Wrist.RELAXED);
        pose(leftSide,root,palm,pole,leftSide?player.leftArm:player.rightArm,
                leftSide?player.leftSleeve:player.rightSleeve,1.04f);
    }
    void rotateUpper(PlayerModel<?> model,UpperAim tilt){
        tilt.part(model.body);
        tilt.part(model.head);
        model.jacket.copyFrom(model.body);
        model.hat.copyFrom(model.head);
        rotateArms(model,tilt);
    }
    void rotateArms(PlayerModel<?> model,UpperAim tilt){
        for(var limb:new Limb[]{left,right}){
            if(only!=null && (only==net.minecraft.world.entity.HumanoidArm.LEFT)!=limb.left){
                var skin=limb.left?model.leftArm:model.rightArm;
                tilt.part(skin);
                (limb.left?model.leftSleeve:model.rightSleeve).copyFrom(skin);
                continue;
            }
            if(limb.joint==null)continue;
            tilt.point(limb.joint.shoulder());
            tilt.point(limb.joint.elbow());
            tilt.point(limb.joint.palm());
            if(curve){
                tilt.part(limb.curved.skin());
                tilt.part(limb.curved.sleeve());
            }else{
                tilt.part(limb.upper);tilt.part(limb.lower);
                tilt.part(limb.upperSleeve);tilt.part(limb.lowerSleeve);
            }
        }
    }
    /** Copy this frame's upper-arm axes only. The vanilla shoulder pivot is one skin pixel off its centre. */
    public void fitShoulderArmor(boolean leftSide,ModelPart plate) {
        if(only!=null && (only==net.minecraft.world.entity.HumanoidArm.LEFT)!=leftSide)return;
        var limb=leftSide?left:right;
        if(limb.joint==null)return;
        var upper=curve?limb.curved.skin():limb.upper;
        plate.setRotation(upper.xRot,upper.yRot,upper.zRot);
        var sideways=new Vector3f(leftSide?1:-1,0,0)
                .rotate(new Quaternionf().rotationZYX(upper.zRot,upper.yRot,upper.xRot));
        var shoulder=limb.joint.shoulder();
        plate.setPos(shoulder.x-sideways.x,shoulder.y-sideways.y,shoulder.z-sideways.z);
    }
    // The first two rows below the shoulder still have a rigid square cross-section.
    // Seat the pad against that surface, respecting the short excursion of the skin shoulder.
    void seatShoulder(Vector3f root,Vector3f palm,Vector3f elbowPole,Vector3f pad,float weight,float maxScale) {
        var start=new Vector3f(root);
        float halfWidth=slim?1.5f:2f;
        for(int pass=0;pass<3;pass++) {
            var joint=Limb.solve(root,palm,elbowPole,true,maxScale);
            var along=new Vector3f(joint.elbow).sub(joint.shoulder).normalize();
            var rotation=new Quaternionf().rotationTo(0,1,0,along.x,along.y,along.z);
            var point=rotation.transformInverse(new Vector3f(pad).sub(joint.shoulder));
            var surface=new Vector3f(net.minecraft.util.Mth.clamp(point.x,-halfWidth,halfWidth),
                    net.minecraft.util.Mth.clamp(point.y,-.8f,2f),net.minecraft.util.Mth.clamp(point.z,-2f,2f));
            if(surface.equals(point)){
                // Choose the closest exposed face. The bottom continues into the rest of the arm.
                float side=halfWidth-Math.abs(point.x),front=2f-Math.abs(point.z),top=point.y+.8f;
                if(top<side && top<front)surface.y=-.8f;
                else if(side<front)surface.x=Math.copySign(halfWidth,point.x);
                else surface.z=Math.copySign(2f,point.z);
            }
            var shift=point.sub(surface).rotate(rotation);
            if(shift.lengthSquared()<.0004f)break;
            shift.add(root).sub(start);
            float length=shift.length();
            if(length>2.65f)shift.mul(2.65f/length);
            root.set(start).add(shift);
        }
        root.lerp(start,1-weight);
    }
    // Centre the actual handle inside the closed fist, slightly toward its inner wall.
    // Seat the top of the fist just under the frame.
    Vector3f closedPalm(Vector3f handle,Vector3f outside,Vector3f down) {
        return handle.fma(slim?.32f:.42f,outside).fma(-.24f,down);
    }
    void encloseGrip(Vector3f palm,Vector3f handle,Vector3f outside,Vector3f down,Vector3f root,float scale) {
        closedPalm(palm.set(handle),outside,down);
        var reach=new Vector3f(palm).sub(root);
        float distance=reach.length();
        float extra=net.minecraft.util.Mth.clamp(distance-(UPPER+ELBOW_TO_GRIP)*scale-.5f,0,1.5f);
        root.fma(extra/Math.max(.001f,distance),reach);
    }

    // The middle of the hand's inside wall lies half a skin width off the
    // forearm axis. Solve that offset with the elbow so the end cap stays free.
    void gripWithSide(Vector3f palm,Vector3f surface,Vector3f outward,Vector3f root,Vector3f pole,float scale,float inset) {
        float halfWidth=(slim?1.5f:2f)-inset;
        var normal=new Vector3f(outward);
        var socket=new Vector3f(root);
        palm.set(surface).fma(halfWidth,normal);
        for(int pass=0;pass<5;pass++) {
            // Let the shoulder follow a raised hand within the width of the shoulder skin.
            var reach=new Vector3f(palm).sub(socket);
            float distance=reach.length();
            float extra=net.minecraft.util.Mth.clamp(distance-(UPPER+ELBOW_TO_GRIP)*scale-.5f,0,1.5f);
            root.set(socket).fma(extra/Math.max(.001f,distance),reach);
            var joint=Limb.solve(root,palm,pole,true,scale);
            var along=new Vector3f(joint.palm).sub(joint.elbow).normalize();
            normal.set(outward).fma(-outward.dot(along),along);
            if(normal.lengthSquared()<.0001f)break;
            palm.set(surface).fma(halfWidth,normal.normalize());
        }
    }

    // During two-handed ADS the support palm crosses the lower front corner of
    // the main fist. The contact follows the deformed hand, including on slim skins.
    void cradle(Vector3f support,Vector3f supportContact,Vector3f palm,Vector3f grip,
                Vector3f root,Vector3f pole,Vector3f supportRoot,
                Vector3f forward,Vector3f down,float scale,float weight) {
        if(weight<=0)return;
        var hand=Limb.solve(root,palm,pole,true,scale);
        var along=new Vector3f(hand.palm).sub(hand.elbow).normalize();
        var inside=new Vector3f(grip).sub(palm).normalize();
        var below=new Vector3f(along).cross(inside).normalize();
        if(below.dot(down)<0)below.negate();
        // Wrap in depth: the palm nearest the muzzle covers part of the main fist
        // when seen along the sights. Two full-width fists still occupy distinct space.
        var corner=new Vector3f(palm).fma(1.22f,along).fma(.85f,inside).fma(1.00f,below);
        supportContact.lerp(corner,weight);
        float ads=net.minecraft.util.Mth.clamp((weight-.38f)/.62f,0,1);
        var wrapped=new Vector3f(palm).fma(net.minecraft.util.Mth.lerp(ads,2.76f,1.35f),forward)
                .fma(net.minecraft.util.Mth.lerp(ads,.73f,.93f),inside).fma(.82f,down);
        support.lerp(wrapped,weight);
        var reach=new Vector3f(support).sub(supportRoot);
        float length=reach.length();
        float extra=net.minecraft.util.Mth.clamp(length-(UPPER+ELBOW_TO_GRIP)*scale-.5f,0,1.5f);
        supportRoot.fma(extra/Math.max(.001f,length),reach);
    }
    void faceGrip(boolean leftSide,Vector3f inward,Wrist wristStyle) {
        var limb=leftSide?left:right;
        limb.inward.set(inward);
        limb.wristStyle=wristStyle;
    }
    void armPlane(float prone){left.prone=right.prone=prone;}
    // Keep the shield grip fixed. The elbow may turn about the shoulder-to-palm
    // line without changing either bone's length or the world pose of the shield.
    Vector3f behindShield(Vector3f root,Vector3f palm,Vector3f preferred,Vector3f back,float scale) {
        var joint=Limb.solve(root,palm,preferred,gripping,scale);
        var axis=new Vector3f(joint.palm).sub(joint.shoulder);
        if(axis.lengthSquared()<1.e-6f)return preferred;
        axis.normalize();
        var arm=new Vector3f(joint.elbow).sub(joint.shoulder);
        var centre=new Vector3f(joint.shoulder).fma(axis.dot(arm),axis);
        var bend=new Vector3f(joint.elbow).sub(centre);
        float radius=bend.length();
        var rear=new Vector3f(back).fma(-axis.dot(back),axis);
        float radial=rear.length();
        if(radius<.001f || radial<.001f)return preferred;
        // A full-width sleeved arm is 4.5px wide. Leave room for its near corner
        // at the rounded elbow, not just the centre of the untextured bone.
        if(new Vector3f(joint.elbow).sub(joint.palm).dot(back)>=2.2f)return preferred;
        float minCos=(2.2f-new Vector3f(centre).sub(joint.palm).dot(back))/(radius*radial);
        rear.div(radial);bend.div(radius);
        if(minCos>=1)return rear;
        var tangent=new Vector3f(bend).fma(-bend.dot(rear),rear);
        if(tangent.lengthSquared()<1.e-6f)tangent.set(axis).cross(rear);
        minCos=net.minecraft.util.Mth.clamp(minCos,-1f,1f);
        return tangent.normalize().mul((float)Math.sqrt(1-minCos*minCos)).fma(minCos,rear);
    }
    void turnHand(boolean leftSide,Quaternionf turn) {(leftSide?left:right).handTurn=turn;}
    public void pose(boolean leftSide,Vector3f shoulder,Vector3f palm,Vector3f pole,ModelPart skin,ModelPart sleeve) {
        pose(leftSide,shoulder,palm,pole,skin,sleeve,1f);
    }
    public void pose(boolean leftSide,Vector3f shoulder,Vector3f palm,Vector3f pole,ModelPart skin,ModelPart sleeve,boolean planted) {
        pose(leftSide,shoulder,palm,pole,skin,sleeve,planted?1.42f:1f);
    }
    public void pose(boolean leftSide,Vector3f shoulder,Vector3f palm,Vector3f pole,ModelPart skin,ModelPart sleeve,float maxScale) {
        pose(leftSide,shoulder,palm,pole,skin,sleeve,maxScale,0);
    }
    void pose(boolean leftSide,Vector3f shoulder,Vector3f palm,Vector3f pole,ModelPart skin,ModelPart sleeve,float maxScale,float straight) {
        (leftSide?left:right).pose(shoulder,palm,pole,skin.visible && !skin.skipDraw,sleeve.visible && !sleeve.skipDraw,curve,gripping,maxScale,straight);
    }
}
