package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import dev.junran.gunworkshop.ReloadMotion;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.maydaymemory.mae.basic.*;
import com.maydaymemory.mae.blend.SimpleInterpolatorBlender;

/** Separate first-person paths for a free support hand and a hand carrying a shield. */
public final class PistolMagazineExchange {
    private PistolMagazineExchange(){}
    private static final Vector3f FINGERS=new Vector3f(5.5f/16,10.6f/16,-.55f/16);
    private static Frame current;
    private static final SimpleInterpolatorBlender BLEND=new SimpleInterpolatorBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
    private static final com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender ADD=
            new com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
    private record Guide(Object clip,Vector3f stroke){}
    private static final java.util.Map<Object,Guide> GUIDES=new java.util.WeakHashMap<>();

    /** Parent-local model pixels, independent of FOV, hand mirroring and weapon scale.
     * Walk backwards from seating only as far as the authored mag is still straight. */
    public static Vector3f clearance(GeoGunModel model,GunData data){
        var mark=ReloadMotion.magazineMark(data,false);
        var mag=model.getBone("magazine_pos");
        if(mark==null || mag==null || mark.pickup()>=mark.seat())return null;
        var path=GunResource.compute(data.stack).getModel().animation;
        var tracks=path==null?null:GunModelReloadListener.INSTANCE.getAnimation(path);
        if(tracks==null)return null;
        for(var clip:tracks)if(mark.clip().equals(clip.getName())){
            var base=model.getBaseModel();
            var old=GUIDES.get(base);
            if(old!=null && old.clip==clip)return old.stroke==null?null:new Vector3f(old.stroke);
            var sample=base.createInstance();
            var bind=mag.definition();
            var rot=bind.bindRotation();
            Vector3f stroke=null;
            for(int k=1;k<=12;k++){
                float time=clip.getSpecifiedEndTimeS()*Mth.lerp(k/18f,mark.seat(),mark.pickup());
                sample.applyPose(ADD.blend(model.getBindPose(),clip.evaluate(time)));
                var b=sample.getBone(mag.index());
                var offset=new Vector3f(b.x-bind.bindX(),b.y-bind.bindY(),b.z-bind.bindZ());
                if(!offset.isFinite() || Math.abs(b.rotation.dot(rot))<.99995f || Math.abs(offset.x)>.08f)break;
                if(offset.lengthSquared()>4 && offset.lengthSquared()<324)stroke=offset;
            }
            GUIDES.put(base,new Guide(clip,stroke));
            return stroke==null?null:new Vector3f(stroke);
        }
        return null;
    }
    public static final class Frame {
        final Frame previous; BoneState mag,standard,extended,round;
        float x,y,z;boolean rootWas,standardWas,extendedWas,roundWas;
        Vector3f support;float grip; Matrix4f wrist; org.joml.Quaternionf rotation;
        Frame(Frame previous){this.previous=previous;}
    }
    public static Frame begin(ItemDisplayContext context,ItemStack stack){
        boolean enabled=context.firstPerson() && (dev.junran.gunworkshop.MagazineReload.quick(stack)||BallisticShieldView.ownsSupportHand()&&ShieldFirstPerson.inPair());
        if(current==null && !enabled)return null;
        var f=new Frame(current);
        current=enabled?f:null;
        return f;
    }
    public static void end(Frame f){
        if(f==null)return;
        if(f.mag!=null){f.mag.x=f.x;f.mag.y=f.y;f.mag.z=f.z;f.mag.visible=f.rootWas;if(f.rotation!=null)f.mag.rotation.set(f.rotation);}
        if(f.standard!=null)f.standard.visible=f.standardWas;
        if(f.extended!=null)f.extended.visible=f.extendedWas;
        if(f.round!=null)f.round.visible=f.roundWas;
        current=f.previous;
    }
    private static float ease(float t,float a,float b){
        float w=Mth.clamp((t-a)/(b-a),0,1);return w*w*(3-2*w);
    }
    private static Vector3f mix(Vector3f a,Vector3f b,float t){return new Vector3f(a).lerp(b,t);}
    /** No extraction frames enter the intro. From pickup onward, sample the actual
     * magazine/receiver/wrist tracks together, one original tick per elapsed tick. */
    public static Pose tacticalPose(ItemStack stack,float partial,Pose nativePose){
        var m=ReloadMotion.read(stack);if(m==null)return nativePose;
        var data=GunData.from(stack);if(!data.reloading())return nativePose;
        var res=GunResource.compute(stack);var path=res.getModel().animation;if(path==null)return nativePose;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(path);if(clips==null)return nativePose;
        float age=m.age(ReloadViewClock.single(data,partial));
        for(var clip:clips)if(m.clip().equals(clip.getName())){
            float length=clip.getSpecifiedEndTimeS();
            var sample=clip.evaluate(m.sampleTime(age,length));
            if(age>=m.reach())return sample;
            return BLEND.blend(clip.evaluate(0),sample,ReloadMotion.ramp(age,0,m.reach()));
        }
        return nativePose;
    }
    /** Give the incoming magazine room below the receiver. Move the whole rig
     * together; the hand's trip to the pocket still uses the camera's lower edge. */
    public static void frameInsertion(ItemStack stack,GeoGunModel model,PoseStack pose,float partial){
        var clock=ReloadMotion.read(stack);if(clock==null||clock.pocket())return;
        var data=GunData.from(stack);if(!data.reloading())return;
        var grip=model.getGlobalTransform("righthand_pos");if(grip==null)return;
        float age=clock.age(ReloadViewClock.single(data,partial));
        float lift=ReloadMotion.ramp(age,0,clock.reach()+1)*
                (1-ReloadMotion.ramp(age,clock.seated()+2,clock.total()));
        var camera=RenderSystem.getModelViewMatrix();var frame=new Matrix4f(camera).mul(pose.last().pose());
        var depth=-frame.transformPosition(grip.getTranslation(new Vector3f())).z;
        float scale=Math.max(.1f,Math.abs(RenderSystem.getProjectionMatrix().m11()));
        var delta=new Matrix4f(camera).invert().transformDirection(new Vector3f(0,.43f*Mth.clamp(depth,.32f,.8f)*lift/scale,0));
        pose.last().pose().translateLocal(delta.x,delta.y,delta.z);
    }

    public static void unshielded(ItemStack stack,GeoGunModel model,PoseStack pose,float partial){
        var f=current;var mc=Minecraft.getInstance();
        if(f==null || mc.player==null || ShieldFirstPerson.inPair() || !stack.is(mc.player.getMainHandItem().getItem()))return;
        var data=GunData.from(stack);
        if(!data.reloading() || data.reload.stage()!=0)return;
        var camera=new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        var motion=ReloadMotion.read(stack);
        if(motion!=null)tactical(data,model,camera,mc.player.getMainArm()==HumanoidArm.RIGHT?-1:1,partial,motion);
    }

    private static void tactical(GunData data,GeoGunModel model,Matrix4f camera,int side,float partial,ReloadMotion m){
        var f=current;var mag=model.getBone("magazine_pos");var wrist=model.getGlobalTransform("lefthand_pos");
        if(mag==null||wrist==null||mag.parentIndex()<0)return;
        float age=m.age(ReloadViewClock.single(data,partial));
        // Fade out the below-screen offset before the magazine reaches its insertion keyframes.
        float join=m.reach()+Math.min(5f,(m.seated()-m.reach())*.65f);
        float leave=Math.min(m.total(),m.seated()+Math.max(4,m.base()*.14f));
        if(age>=leave&&!m.pocket())return;
        var parent=new Matrix4f(camera).mul(model.getGlobalTransform(mag.parentIndex()));
        var livePalm=new Matrix4f(camera).mul(wrist).transformPosition(new Vector3f(FINGERS));
        var contact=dev.junran.projectiles.client.CommonGunPose.loadedMagazineContact(model,data.stack,
                new Matrix4f(camera).invert().transformDirection(new Vector3f(side,0,0)).x>0);
        var carried=contact==null?new Vector3f(livePalm):camera.transformPosition(contact).add(side*.033f,.025f,.012f);
        // Sample the source ready grip independently: lefthand_pos is often a child of the animated magazine.
        boolean authored=m.sourceSpan()>0||ReloadMotion.authoredInsertion(data.stack);
        var rest=CowboyPistolHands.rest(model,data.stack);
        var ready=rest==null?model.getBindGlobalTransform("lefthand_pos"):new Matrix4f(rest).translateLocal(.53f,1.05f,-.10f);
        if(ready==null)return;
        var start=new Matrix4f(camera).mul(ready).transformPosition(new Vector3f(FINGERS));
        float depth=Mth.clamp(-start.z,.32f,.95f);
        // Below the *current* first-person frustum, including wide FOV and mirrored hands.
        float edge=Math.max(.1f,Math.abs(RenderSystem.getProjectionMatrix().m11()));
        var pocket=new Vector3f(side*.31f,-depth/edge-.48f,-depth);
        if(m.pocket()&&rest!=null)start=new Matrix4f(camera).mul(rest).transformPosition(new Vector3f(FINGERS));
        // The support wrist in these clips already tilts with the mag/drum. Join that actual wrist,
        // rather than pinning an AK or wide drum to the fixed Colt palm offset through the seat.
        if(authored)carried.set(livePalm);
        var target=age<m.reach()?mix(start,pocket,ReloadMotion.ramp(age,0,m.reach())):
                mix(pocket,carried,ReloadMotion.ramp(age,m.reach(),join));
        if(age>=m.seated())target.lerp(m.pocket()?start:livePalm,ReloadMotion.ramp(age,m.seated(),leave));
        f.wrist=new Matrix4f(wrist);f.support=new Matrix4f(camera).invert().transformPosition(new Vector3f(target));f.grip=1;
        if(age>=join)return;
        f.mag=mag;f.x=mag.x;f.y=mag.y;f.z=mag.z;f.rootWas=mag.visible;f.rotation=new org.joml.Quaternionf(mag.rotation);
        if(age<m.release()){
            // Keep the old magazine seated while the empty palm is already departing.
            var b=mag.definition();mag.x=b.bindX();mag.y=b.bindY();mag.z=b.bindZ();
            mag.rotation.set(mag.getBindLocalTransform().getUnnormalizedRotation(new org.joml.Quaternionf()).normalize());
        }else if(age<m.reach())mag.visible=false;
        else{
            // The same displacement for both palm and new magazine preserves their original grip.
            var local=parent.invert().transformDirection(new Vector3f(target).sub(carried)).mul(16);
            mag.x+=local.x;mag.y+=local.y;mag.z+=local.z;
        }
    }

    /** A cached bind matrix may be absent (SBM then returns identity). Use the
     * same pivot and folded-parent evaluation as the actual drawn bone. */
    private static Matrix4f installedLocal(BoneState mag){
        var b=mag.definition();
        var saved=new org.joml.Quaternionf(mag.rotation);
        float x=mag.x,y=mag.y,z=mag.z;
        try{
            mag.x=b.bindX();mag.y=b.bindY();mag.z=b.bindZ();mag.rotation.set(b.bindRotation());
            return mag.getLocalTransform();
        }finally{
            mag.x=x;mag.y=y;mag.z=z;mag.rotation.set(saved);
        }
    }

    /** Return the support palm in camera space, shared with the one hand holding the shield. */
    static Vector3f sample(GunData data,GeoGunModel model,Matrix4f camera,int side,float progress,float active){
        var f=current;if(f==null || f.mag!=null)return null;
        boolean quick=dev.junran.gunworkshop.MagazineReload.quick(data.stack);
        var mark=ReloadMotion.magazineMark(data,false);
        float pickup=quick?.38f:mark==null?.42f:Mth.clamp(mark.pickup(),.23f,.64f);
        float seat=quick?.76f:mark==null?.60f:Mth.clamp(mark.seat(),pickup+.1f,.85f);
        float take=quick?.09f:pickup*.49f;
        float grip=ease(progress,quick?0:take*.4f,take)*(1-ease(progress,seat,Math.min(.96f,seat+.12f)))*active;
        if(grip<=0)return null;
        var mag=model.getBone("magazine_pos");if(mag==null || mag.parentIndex()<0)return null;
        var parent=model.getGlobalTransform(mag.parentIndex());
        var nativeMag=model.getGlobalTransform("magazine_pos");
        var cap=model.getGlobalTransform("magazine_standard");
        if(parent==null || nativeMag==null)return null;
        if(cap==null)cap=model.getGlobalTransform("magazine_extend");
        if(cap==null)cap=nativeMag;
        var capLocal=new Matrix4f(nativeMag).invert().transformPosition(cap.getTranslation(new Vector3f())).mul(.78f);
        var toCamera=new Matrix4f(camera).mul(parent);
        var installed=new Matrix4f(toCamera).mul(installedLocal(mag));
        var well=installed.transformPosition(new Vector3f(capLocal));
        boolean pistol=dev.junran.gunworkshop.GunHandling.poseFamily(data.stack)==dev.junran.gunworkshop.GunHandling.SIDEARM;
        var stroke=pistol?clearance(model,data):null;
        var folded=mag.definition().foldedParentTransform();
        var travelFrame=folded==null?toCamera:new Matrix4f(toCamera).mul(folded);
        var below=stroke!=null?travelFrame.transformDirection(new Vector3f(stroke).div(16)):
                pistol?installed.transformDirection(new Vector3f(0,-1,.225f)).normalize(.18f):
                new Vector3f(side*.028f,-.145f,.018f);
        var free=new Vector3f(well).add(below);
        float edge=Math.max(.1f,Math.abs(RenderSystem.getProjectionMatrix().m11()));
        var belt=new Vector3f(side*.30f,-.48f/edge-.16f,-.48f);
        Vector3f hand;boolean swapping;
        if(progress>=pickup){
            // Finish the lateral move below the mouth before starting the push.
            float t=(progress-pickup)/(seat-pickup);
            hand=mix(belt,free,ease(t,0,pistol?.58f:.68f)).lerp(well,ease(t,.58f,1));
            swapping=false;
        }else if(quick){
            float release=dev.junran.gunworkshop.MagazineReload.RELEASE;
            var lip=mix(well,free,.28f);
            hand=progress<release?mix(well,lip,ease(progress,.03f,release)):
                    mix(lip,belt,ease(progress,release,pickup));
            swapping=progress>=release;
        }else{
            // Keep holding the old magazine until the fingers clear the bottom of the viewport.
            float out=pickup*.66f,stow=pickup*.94f;
            hand=progress<out?mix(well,free,ease(progress,take,out)):
                    mix(free,belt,ease(progress,out,stow));
            swapping=progress>=stow;
        }
        if(pistol){
            // The authored wrist twists the mag at the pocket. Undo that twist
            // before insertion and compensate at the contact, not the bone pivot.
            float align=grip*(1-ease(progress,quick?take:pickup*.66f,pickup*.94f)+ease(progress,pickup,pickup+.44f*(seat-pickup)));
            if(align>0){
                f.rotation=new org.joml.Quaternionf(mag.rotation);
                mag.rotation.slerp(mag.definition().bindRotation(),align);
            }
        }
        var original=new Matrix4f(toCamera).mul(mag.getLocalTransform()).transformPosition(new Vector3f(capLocal));
        var delta=new Vector3f(hand).sub(original).mul(grip);
        var local=travelFrame.invert().transformDirection(delta).mul(16);
        f.mag=mag;f.rootWas=mag.visible;if(swapping)mag.visible=false;f.x=mag.x;f.y=mag.y;f.z=mag.z;
        mag.x+=local.x;mag.y+=local.y;mag.z+=local.z;
        f.standard=model.getBone("magazine_standard");f.extended=model.getBone("magazine_extend");f.round=model.getBone("bullet");
        if(f.standard!=null){f.standardWas=f.standard.visible;if(swapping)f.standard.visible=false;}
        if(f.extended!=null){f.extendedWas=f.extended.visible;if(swapping)f.extended.visible=false;}
        if(f.round!=null){f.roundWas=f.round.visible;if(swapping || (data.reload.empty() && progress<pickup))f.round.visible=false;}
        // The support socket is parented to magazine_pos in the source mesh. Supply
        // an independent palm target so it does not fall with the released magazine.
        var palm=new Vector3f(hand).add(side*(pistol?.095f:.052f),pistol?-.035f:-.014f,-.008f);
        f.support=new Matrix4f(camera).invert().transformPosition(new Vector3f(palm));f.grip=grip;
        return palm;
    }
    public static Matrix4f support(Matrix4f wrist){
        var f=current;if(f==null || f.support==null)return wrist;
        if(wrist==null)wrist=f.wrist;if(wrist==null)return null;
        var fingers=wrist.transformPosition(new Vector3f(FINGERS));
        var shift=new Vector3f(f.support).sub(fingers).mul(f.grip);
        return new Matrix4f(wrist).translateLocal(shift.x,shift.y,shift.z);
    }
    static float contact(){return current==null?0:current.grip;}
}
