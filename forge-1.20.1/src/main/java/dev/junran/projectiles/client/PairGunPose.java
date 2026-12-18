package dev.junran.projectiles.client;

import java.util.WeakHashMap;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import dev.junran.gunworkshop.*;
import dev.junran.gunworkshop.client.PairMotion;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;
import org.joml.*;
import java.lang.Math;

final class PairGunPose {
    private static final WeakHashMap<LivingEntity,CommonGunPose.Frame[]> frames=new WeakHashMap<>();
    private record Stride(float age,float weight){}
    private static final WeakHashMap<Player,Stride> strides=new WeakHashMap<>();
    static void clear(LivingEntity p){frames.remove(p);strides.remove(p);}
    static void rotateUpper(LivingEntity p,UpperAim tilt){
        var pair=frames.get(p);
        if(pair!=null)for(var frame:pair)tilt.frame(frame);
    }
    static CommonGunPose.Frame frame(LivingEntity p,HumanoidArm arm,ItemStack stack){var v=frames.get(p);if(v==null)return null;var f=v[arm.ordinal()];return f!=null&&f.stack()==stack?f:null;}
    static boolean pose(Player p,PlayerModel<?> m,PlayerArmRig arms,float t,float age){var old=frames.get(p);var next=new CommonGunPose.Frame[2];boolean high=(p.isSprinting()&&!dev.junran.gunworkshop.FastRun.active(p))||DualPistols.raised(p);
        var last=strides.get(p);float goal=(p.isSprinting()&&!dev.junran.gunworkshop.FastRun.active(p))?1:0;
        float gait=last==null?goal:Mth.approach(last.weight,goal,net.minecraft.util.Mth.clamp(age-last.age,0,10)*.18f);
        boolean fast=FastRun.active(p);
        if(fast)gait=FastRunView.stow(p,t);
        strides.put(p,new Stride(age,gait));
        boolean sliding=ParkourBridge.slideHand(p)!=null;
        if(sliding){high=false;gait=0;}
        float low=sliding?0:TacticalBody.lowWeight(p,t);
        if(low>0){
            m.head.xRot=Mth.clamp(p.getViewXRot(t)*Mth.DEG_TO_RAD,-.24f,.095f)-low*Mth.HALF_PI;
            m.head.yRot=Mth.lerp(low,m.head.yRot,Mth.clamp(m.head.yRot,-.26f,.26f));
            m.hat.copyFrom(m.head);
        }
        for(var arm:HumanoidArm.values()){boolean left=arm==HumanoidArm.LEFT;int sign=left?1:-1;var hand=DualPistols.side(p,!left);var stack=p.getItemInHand(hand);var res=GunResource.compute(stack);var geo=GeoGunModel.create(res.getModel());if(geo==null){clear(p);return false;}
            var family=GunHandling.classify(stack);
            boolean sidearm=family==GunHandling.SIDEARM;
            var prior=old==null?null:old[arm.ordinal()];
            float dt=prior==null?0:net.minecraft.util.Mth.clamp(age-prior.age(),0,10);
            float speed=sidearm?(high?.13f:.12f):(high?.19f:.13f);
            float carry=prior==null?(high?1:0):Mth.approach(prior.draw(),high?1:0,dt*speed);
            if(fast&&!DualPistols.raised(p))carry=gait;
            if(sliding)carry=0;
            float aim=Mth.approach(prior==null?0:prior.aim(),DualPistols.focused(p)?1:0,dt*.2f);
            float phaseArm=PairMotion.runArm(carry,hand!=net.minecraft.world.InteractionHand.MAIN_HAND);
            float lift=(sidearm?WorldHoldLayers.smooth(Mth.lerp(.3f,carry,phaseArm)):(float)Mth.smoothstep(phaseArm))*(1-low);
            var art=ModelGrip.get(geo,res,stack,left);var socket=geo.getBindGlobalTransform("thirdperson_hand");if(socket==null||art==null){clear(p);return false;}var muzzle=geo.getBindGlobalTransform("muzzle_pos");if(muzzle==null)muzzle=geo.getBindGlobalTransform("flare");var sight=geo.getBindGlobalTransform("iron_view");float axis=muzzle!=null?Math.signum(muzzle.m32()-socket.m32()):sight!=null?Math.signum(socket.m32()-sight.m32()):1;if(axis==0)axis=1;
            long stamp=WorkshopShot.time(stack);float kick=stamp==Long.MIN_VALUE?0:net.minecraft.util.Mth.clamp(1-(p.level().getGameTime()-stamp+t)/3,0,1);var turn=new Quaternionf().rotateY(m.head.yRot).rotateX(m.head.xRot*(1-lift));
            var palm=new Vector3f(sign*Mth.lerp(lift,5.1f-2.5f*aim,6.4f),Mth.lerp(lift,3-2*aim,1.3f),
                    Mth.lerp(lift,-9f+kick*.45f,sidearm?-6.8f:-3.7f)).rotate(turn);
            float step=p.walkAnimation.position(t)*.6662f+(!left?Mth.PI:0);
            float weight=gait*Math.min(1,p.walkAnimation.speed(t))*lift;
            float stride=Mth.sin(step)*weight,rebound=Mth.cos(step)*weight;
            if(sidearm)stride*=.35f;
            float phase=PairMotion.phase(p,hand,t),exchange=PairMotion.down(phase)*(1-lift),offer=PairMotion.wrist(phase)*(1-lift);
            float bodyBeat=p.walkAnimation.position(t)*.6662f;
            var profile=ModelGrip.profile(stack);
            var compact=family==GunHandling.COMPACT
                    ?CompactStance.fit(WeaponSizes.hull(geo),art,axis,profile==null?0:profile.length(),true):null;
            if(compact!=null){
                // Keep a separate lane for each forearm, even when one side is a pistol.
                turn.rotationY(m.head.yRot).rotateX(sliding?m.head.xRot:Mth.clamp(m.head.xRot+low*Mth.HALF_PI,-.36f,.36f)*(1-lift)-low*Mth.HALF_PI);
                palm.set(sign*Mth.lerp(lift,5.75f-2.35f*aim,7.1f),Mth.lerp(lift,4.15f-2.1f*aim,2.25f),
                        Mth.lerp(lift,-9.2f+.35f*kick,-6.9f)).rotate(turn);
                stride*=.44f;
            }
            palm.add(new Vector3f(.43f*Mth.sin(bodyBeat)*weight+sign*(.7f*lift-.45f*exchange+.65f*offer),
                -.38f*Mth.cos(2*bodyBeat)*weight+3.2f*exchange-.9f*offer,stride*1.85f+2.6f*exchange-.4f*offer).rotate(turn));
            var skin=left?m.leftArm:m.rightArm;
            var root=new Vector3f(skin.x,skin.y,skin.z);
            var pole=new Vector3f(sign*(.40f+.10f*rebound),1,.36f+.09f*stride);
            var rot=new Quaternionf(turn).rotateX(-(lift*(compact==null?72:55)+kick*5+stride*6-18*exchange+6*offer)*Mth.DEG_TO_RAD).rotateZ(sign*(8-6*aim+9*exchange-19*offer+2*rebound)*Mth.DEG_TO_RAD);
            var target=new Matrix3f().set(rot).mul(HeldWeaponRig.basis(new Vector3f(0,0,-1),new Vector3f(0,-1,0)));var source=HeldWeaponRig.basis(new Vector3f(0,0,axis),new Vector3f(0,sight!=null&&sight.m31()>socket.m31()?1:-1,0));var disp=res.itemDisplay.get(left?"thirdperson_lefthand":"thirdperson_righthand");float size=WeaponSizes.scale(stack,WeaponSizes.heldSpan(stack,geo),disp==null?.72f:disp.scale.z);
            if(compact!=null)size=compact.scale();
            size*=WorldPoseSize.scale(stack);
            var grip=profile!=null&&profile.palmFromSocket()!=null&&"body".equals(profile.main())&&art.handleCenter()!=null
                    ?art.handleCenter():art.main().surface();
            var at=new Matrix4f().translation(new Vector3f(palm).div(16)).mul(new Matrix4f(target.mul(source.transpose()))).scale(size).translate(-grip.x,-grip.y,-grip.z);
            if(compact!=null){
                var inset=new Vector3f(-sign*.48f,-1.25f,0).rotate(rot);
                at.translateLocal(inset.x/16,inset.y/16,inset.z/16);
                arms.faceGrip(left,inset.normalize(),PlayerArmRig.Wrist.STOCKED);
            }
            // The two hands have a slight lead, but both use their own continuous
            // lift phase for the prop, elbow and collision path.
            palm.add(CompactStance.clear(WeaponSizes.hull(geo),p,m,at,palm,root,null,null,sign,0,
                    sidearm?lift:-1));
            float limbScale=compact==null?1.07f:1.12f;
            if(low>.001f){
                // The two palms have independent targets. Correct each item with its
                // own hand, before solving the elbow, rather than lifting the chest.
                pole.lerp(new Vector3f(sign,.25f,-.32f),low);
                var up=TacticalBody.floorNormal(low);
                float floor=TacticalBody.skinsAboveFeet(p,low);
                for(int pass=0;pass<5;pass++){
                    float diff=.55f-floor-TacticalBody.armClearance(PlayerArmRig.checkGrip(root,palm,pole,limbScale),up);
                    if(diff<=.01f)break;
                    palm.fma(diff,up);
                    at.translateLocal(up.x*diff/16,up.y*diff/16,up.z*diff/16);
                    pole.fma(.38f,up);
                }
            }
            CompactStance.follow(root,palm,limbScale);
            arms.pose(left,root,palm,pole,skin,left?m.leftSleeve:m.rightSleeve,limbScale);
            float stow=PairReload.transfer(p,stack,t);
            if(stow>=0){
                var seat=dev.junran.gunworkshop.client.HolsterRenderer.pocketTarget(p,m,hand,geo);
                if(seat!=null){
                    var end=seat.transformPosition(new Vector3f(grip)).mul(16);
                    // Lift clear of the leather lip before seating; the reverse path clears it on draw.
                    float arc=4*stow*(1-stow);
                    palm.lerp(end,stow).add(sign*.75f*arc,-2.15f*arc,-.65f*arc);
                    var orientation=at.getUnnormalizedRotation(new Quaternionf()).normalize()
                            .slerp(seat.getUnnormalizedRotation(new Quaternionf()).normalize(),stow);
                    float scale=Mth.lerp(stow,size,seat.getScale(new Vector3f()).z);
                    at.translation(new Vector3f(palm).div(16)).rotate(orientation).scale(scale).translate(-grip.x,-grip.y,-grip.z);
                    arms.pose(left,new Vector3f(skin.x,skin.y,skin.z),palm,new Vector3f(sign*.65f,1,.55f),skin,left?m.leftSleeve:m.rightSleeve,1.12f);
                }
            }
            next[arm.ordinal()]=new CommonGunPose.Frame(hand,stack,at,palm,new Vector3f(),new Vector3f(),aim,carry,exchange,age,age,null,false,null,null,null);
        }frames.put(p,next);return true;}
}
