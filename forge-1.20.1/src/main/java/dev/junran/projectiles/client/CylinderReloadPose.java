package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import net.minecraft.world.item.ItemStack;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Retarget one SBW iterative load to the authored hinge and individual round meshes. */
public record CylinderReloadPose(int count,int loadedMask,int slot,int stage,float phase,String hinge,String[] rounds, dev.junran.gunworkshop.AmmoStrip.Motion strip) {
    // Seconds in the shipped Trachelium reload. Entry and exit meet at this pose.
    private static final float AT_CYLINDER=1.8f, CLIP_END=3.2f;

    static CylinderReloadPose sample(GunData gun,ModelGrip.Groups rig,float partial) {
        if(rig==null || rig.hinge()==null || rig.rounds()==null || rig.rounds().length==0)return null;
        var reload=gun.reload;
        int count=net.minecraft.util.Mth.clamp(gun.ammo.get(),0,rig.rounds().length);
        var level=net.minecraft.client.Minecraft.getInstance().level;
        var strip=level==null?null:dev.junran.gunworkshop.AmmoStrip.motion(gun.stack,level.getGameTime(),partial);
        if(strip!=null)return new CylinderReloadPose(count,dev.junran.gunworkshop.RevolverCylinder.loadedMask(gun),
                -1,0,0,rig.hinge(),rig.rounds(),strip);
        int stage=reload.stage(),timer=reload.iterativeLoadTimer.get();
        float phase=switch(stage){
            case 1 -> progress(reload.prepareTimer.get(),gun.get(GunProp.PREPARE_TIME),partial,1);
            case 2 -> progress(timer,gun.get(GunProp.ITERATIVE_TIME),partial,0);
            case 3 -> progress(reload.finishTimer.get(),reload.finishTotalTicks.get(),partial,1);
            default -> 0;
        };
        int slot=stage==1?count:-1;
        if(stage==2 && timer>0)slot=count-(timer<=gun.get(GunProp.ITERATIVE_AMMO_LOAD_TIME)?1:0);
        if(slot>=rig.rounds().length)slot=-1;
        int loadedMask=dev.junran.gunworkshop.RevolverCylinder.loadedMask(gun);
        if(slot>=0)slot=dev.junran.gunworkshop.RevolverCylinder.fillSlot(gun,slot);
        return new CylinderReloadPose(count,loadedMask,slot,stage,phase,rig.hinge(),rig.rounds(),null);
    }

    private static float progress(int remaining,int total,float partial,int endTick) {
        return Mth.clamp((total-remaining+partial)/Math.max(1,total-endTick),0,1);
    }

    private static float ramp(float t,float a,float b){return (float)Mth.smoothstep(Mth.clamp((t-a)/(b-a),0,1));}

    float weight(){if(strip!=null)return ramp(strip.age(),0,5)*(1-ramp(strip.age(),30,38));return stage==1?ramp(phase,0,.43f):stage==2?1:stage==3?1-ramp(phase,.16f,1):0;}
    public static float contactWeight(ItemStack gun,float partial,float fallbackPhase){
        var p=sample(GunData.from(gun),ModelGrip.profile(gun),partial);
        return p==null?ramp(fallbackPhase,0,.22f)*(1-ramp(fallbackPhase,.75f,.985f)):p.weight();
    }
    float open(){
        if(strip!=null)return ramp(strip.age(),3,10)*(1-ramp(strip.age(),28,36));
        float time=clipTime();
        return ramp(time,.3333f,.50f)*(1-ramp(time,2.4333f,2.5167f));
    }
    private float clipTime(){return stage==1?AT_CYLINDER*phase:stage==2?AT_CYLINDER:
            stage==3?Mth.lerp(phase,AT_CYLINDER,CLIP_END):0;}
    private float toPort(){return stage==1?ramp(phase,.66f,1):1;}
    private float stroke(){return stage==2?ramp(phase,.08f,.67f)*(1-ramp(phase,.78f,.92f)):0;}
    boolean inHand(){return slot>=0 && (loadedMask&(1<<slot))==0 && (stage==2 || stage==1 && phase>=.60f);}

    public static void firstPerson(ItemStack stack,GeoGunModel geo,float partial) {
        if(dev.junran.gunworkshop.bridge.PackBridge.originalMotion(stack))return;
        var groups=ModelGrip.profile(stack);
        if(groups==null || groups.hinge()==null)return;
        var pose=sample(GunData.from(stack),groups,partial);
        if(pose==null)return;
        var palm=geo.getGlobalTransform("lefthand_pos");
        var carry=palm==null?null:palm.transformPosition(new Vector3f(4.25f/16,11.65f/16,-1.6f/16)).mul(16);
        if(pose.strip!=null||pose.hinge.equals("mab"))pose.render(geo,new Matrix4f(),null);
        else pose.roundMeshes(geo,new Matrix4f(),carry);
    }

    private static CylinderReloadPose stripPose(ItemStack stack,float partial) {
        if(!stack.is(dev.junran.gunworkshop.RoundLoading.REVOLVERS))return null;
        if(dev.junran.gunworkshop.bridge.PackBridge.originalMotion(stack))return null;
        var p=sample(GunData.from(stack),ModelGrip.profile(stack),partial);
        return p!=null && p.strip!=null?p:null;
    }

    // Pose both the palm and its prop from the same point in gun-model space.
    private Vector3f firstContact(GeoGunModel model) {
        var center=new Vector3f();
        for(String name:rounds){
            var bone=model.getGlobalTransform(name);
            if(bone==null)return null;
            center.add(bone.m30(),bone.m31(),bone.m32());
        }
        center.div(rounds.length);
        var axis=model.getGlobalTransform("lun");
        if(axis!=null)center.add(axis.transformDirection(new Vector3f(0,0,.065f)));
        else center.add(0,0,.065f);
        var belt=new Vector3f(center).add(-.25f,-.30f,.17f);
        var presentation=new Vector3f(center).add(-.15f,.035f,.12f);
        var aligned=new Vector3f(center);
        if(axis!=null)aligned.add(axis.transformDirection(new Vector3f(0,0,.10f)));
        float age=strip.age();
        var point=belt.lerp(presentation,ramp(age,2,11));
        point.lerp(aligned,ramp(age,15,20));
        point.lerp(center,ramp(age,20,23));
        point.lerp(presentation,ramp(age,24,29));
        return point.lerp(new Vector3f(center).add(-.30f,-.32f,.22f),ramp(age,29,36));
    }

    public static Matrix4f firstStripHand(ItemStack stack,GeoGunModel model,float partial,Matrix4f arm){
        var p=stripPose(stack,partial);
        if(p==null)return null;
        if(arm==null)arm=model.getGlobalTransform("lefthand_pos");
        var contact=p.firstContact(model);
        if(arm==null || contact==null)return null;
        var delta=contact.add(-.035f,-.025f,0).sub(arm.transformPosition(new Vector3f(4.25f/16,11.65f/16,-1.6f/16))).mul(p.weight());
        return new Matrix4f(arm).translateLocal(delta.x,delta.y,delta.z);
    }

    public static void firstStrip(ItemStack stack,GeoGunModel model,float partial,com.mojang.blaze3d.vertex.PoseStack matrices,
                                  net.minecraft.client.renderer.MultiBufferSource buffers,int light){
        var p=stripPose(stack,partial);
        if(p==null)return;
        var at=p.firstContact(model);
        if(at!=null){
            var axis=model.getGlobalTransform("lun");
            if(axis!=null)drawStrip(p.strip,at,axis,matrices,buffers,light);
        }
    }

    public static boolean worldStrip(net.minecraft.world.entity.LivingEntity actor,net.minecraft.world.entity.HumanoidArm side,
             com.mojang.blaze3d.vertex.PoseStack matrices,net.minecraft.client.renderer.MultiBufferSource buffers,int light){
        var f=CommonGunPose.frame(actor);
        if(f==null || side==ShieldCarry.arm(actor,f.gunHand()) || f.cylinder()==null || f.cylinder().strip==null || f.carriedRound()==null)return false;
        var orientation=new Matrix4f(f.gun()).rotateX(-77.5f*Mth.DEG_TO_RAD*f.cylinder().open());
        drawStrip(f.cylinder().strip,new Vector3f(f.carriedRound()).div(16),orientation,matrices,buffers,light);
        return true;
    }
    private static void drawStrip(dev.junran.gunworkshop.AmmoStrip.Motion motion,Vector3f at,Matrix4f orientation,
             com.mojang.blaze3d.vertex.PoseStack matrices,net.minecraft.client.renderer.MultiBufferSource buffers,int light){
        if(motion.age()<2 || motion.age()>35)return;
        matrices.pushPose();
        matrices.mulPoseMatrix(new Matrix4f(orientation).setTranslation(at));
        float fold=ramp(motion.age(),6,14)*(1-ramp(motion.age(),27,34));
        float tilt=1-fold;
        matrices.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-32*tilt));
        matrices.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(16*tilt));
        dev.junran.gunworkshop.client.FoldingChainRenderer.draw(matrices,buffers,light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,fold,motion.visible(),motion.shells());
        matrices.popPose();
    }

    // Each stroke starts and ends at the same point just outside the cylinder.
    // The individual chamber matters only during insertion. Switching to the next
    // cartridge or to the finish clip therefore cannot teleport the palm.
    Vector3f portContact(GeoGunModel geo,Matrix4f gun) {
        var pivot=geo.getBindGlobalTransform(hinge);
        if(pivot==null)return null;
        var center=new Vector3f();
        for(String name:rounds){
            var round=geo.getBindGlobalTransform(name);
            if(round==null)return null;
            center.add(round.m30(),round.m31(),round.m32());
        }
        center.div(rounds.length).add(1.4f/16,.25f/16,2.1f/16);
        if(slot>=0)center.lerp(geo.getBindGlobalTransform(rounds[slot]).getTranslation(new Vector3f()),stroke());
        var opened=new Matrix4f(gun).mul(pivot).rotateX(-77.5f*Mth.DEG_TO_RAD*open()).mul(new Matrix4f(pivot).invert());
        return opened.transformPosition(center).mul(16);
    }

    Vector3f hand(Vector3f belt,Vector3f port) {
        if(strip!=null){
            float approach=ramp(strip.age(),2,19)*(1-ramp(strip.age(),25,35));
            var point=new Vector3f(belt).lerp(port,approach);
            // Lift outward on approach, then peel the open links away on a separate return arc.
            float arc=4*approach*(1-approach);
            var span=new Vector3f(port).sub(belt);
            point.x+=span.y*arc*(strip.age()<23?.18f:-.18f);
            point.z+=span.y*arc*.14f;
            return point;
        }
        return stage==1?new Vector3f(belt).lerp(port,toPort()):port;
    }
    void render(GeoGunModel geo,Matrix4f gun,Vector3f carry) {
        var joint=geo.getBone(hinge);
        if(joint==null)return;
        if(hinge.equals("mab"))joint.rotation.rotateZ(-117.5f*Mth.DEG_TO_RAD*open());else joint.rotation.rotateX(-77.5f*Mth.DEG_TO_RAD*open());
        roundMeshes(geo,gun,carry);
    }

    private void roundMeshes(GeoGunModel geo,Matrix4f gun,Vector3f carry){
        for(int i=0;i<rounds.length;i++){
            var part=geo.getBone(rounds[i]);
            if(part==null)continue;
            boolean carried=i==slot && inHand() && carry!=null;
            part.visible=(loadedMask&(1<<i))!=0 || carried;
            if(carried){
                var delta=new Vector3f(carry).sub(gun.transformPosition(
                        geo.getGlobalTransform(part.index()).getTranslation(new Vector3f())).mul(16));
                new Matrix4f(gun).mul(geo.getGlobalTransform(part.parentIndex())).invert().transformDirection(delta);
                part.x+=delta.x;part.y+=delta.y;part.z+=delta.z;
            }
        }
    }
}
