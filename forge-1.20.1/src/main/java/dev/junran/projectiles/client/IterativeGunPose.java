package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.TreeModelInstance;
import com.maydaymemory.mae.basic.ArrayPoseBuilder;
import com.maydaymemory.mae.basic.Pose;
import com.maydaymemory.mae.basic.ZYXBoneTransformFactory;
import com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender;
import com.maydaymemory.mae.blend.SimpleInterpolatorBlender;
import dev.junran.gunworkshop.bridge.ImportedReload;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The native server timers drive both views, including the special opening load on empty guns. */
public record IterativeGunPose(String clip,float phase,float weight,IterativeGunPose previous,float mix) {
    public IterativeGunPose(String clip,float phase,float weight){this(clip,phase,weight,null,1);}
    private static final SimpleInterpolatorBlender TRANSITION=
            new SimpleInterpolatorBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
    private static final SimpleEulerAdditiveBlender BLENDER=
            new SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
    private static final Map<GeoGunModel,TreeModelInstance> samples=new WeakHashMap<>();
    private static final Map<LivingEntity,Track[]> playback=new WeakHashMap<>();

    // A slot update can arrive anywhere inside a tick. Its timer is a phase marker,
    // not the integer part of the client's partial tick. Keep the clock across
    // replacement stacks and multiple render passes, separately for each hand.
    private static final class Track {
        Item item;
        int slot,stage,total,position;
        double start,last,duration=1,closingAt=Double.NaN;
        String clip;
        double cut;
        IterativeGunPose source,latest;

        // Interpolate only a cut through the middle of a clip. Do not retime
        // normal authored seams or dispatch an event from the outgoing sample.
        private IterativeGunPose frame(double now){
            last=now;
            var current=pose(clip,stage,(float)((now-start)/duration));
            latest=current;
            if(source==null)return current;
            float fraction=Mth.clamp((float)((now-cut)/2.0),0,1);
            if(fraction>=1){source=null;return current;}
            float mix=(float)Mth.smoothstep(fraction);
            return new IterativeGunPose(clip,current.phase,Mth.lerp(mix,source.weight,current.weight),source,mix);
        }

        IterativeGunPose read(Item held,int index,double now,int next,String name,int ticks,int elapsed){
            boolean fresh=held!=item||slot!=index||now<last-.01||now-last>4||next<stage;
            boolean loop=next==2&&stage==2&&position-elapsed>=Math.max(1,ticks/2);
            double end=start+duration;
            if(!fresh && (next!=stage||loop) && now<end && end-now<=1.6 && elapsed<=1){
                // The last loop ends one server tick earlier than a repeating loop.
                // Sample its remaining keys before entering the closing clip.
                if(next==3&&Double.isNaN(closingAt))closingAt=now;
                return frame(now);
            }
            if(fresh||next!=stage||loop||!name.equals(clip)||ticks!=total){
                double observed=now-elapsed;
                start=!fresh&&Math.abs(observed-end)<1.6?end:observed;
                // A late packet may already be 1+ ticks into the next loop,
                // even if the previous render was only a fraction of a tick ago.
                source=!fresh&&latest!=null&&(latest.phase<.90f||start<last-.05)?latest:null;
                cut=now;
                item=held;slot=index;stage=next;clip=name;total=ticks;
                duration=Math.max(1,total-(stage==2?0:1));
                if(!fresh&&next==3&&!Double.isNaN(closingAt)){
                    // The server's closing clock ran while the last loop landed.
                    duration=Math.max(1,duration-net.minecraft.util.Mth.clamp(start-closingAt,0,1.6));
                }
                closingAt=Double.NaN;
            }
            position=elapsed;
            return frame(now);
        }
    }

    private static IterativeGunPose pose(String name,int stage,float phase){
        float progress=Mth.clamp(phase,0,1);
        float weight=stage==1?progress:stage==3?1-progress:1;
        return new IterativeGunPose(name,progress,(float)Mth.smoothstep(weight));
    }

    public static IterativeGunPose sample(GunData data,float partial) {
        var player=net.minecraft.client.Minecraft.getInstance().player;
        return sample(player!=null&&(player.getMainHandItem()==data.stack||player.getOffhandItem()==data.stack)?player:null,data,partial);
    }

    public static IterativeGunPose sample(LivingEntity actor,GunData data,float partial) {
        var hand=actor!=null&&actor.getOffhandItem()==data.stack?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        return sample(actor,hand,data,partial);
    }

    public static IterativeGunPose sample(LivingEntity actor,InteractionHand hand,GunData data,float partial) {
        int stage=data.reload.stage();
        if(stage<1 || stage>3){
            var tracks=actor==null?null:playback.get(actor);
            if(tracks!=null)tracks[hand.ordinal()].item=null;
            return null;
        }
        var clips=GunResource.compute(data.stack).animation;
        if(clips==null)return null;
        var reload=data.reload;
        String name;
        int timer,total;
        if(stage==1 && reload.prepareLoadTimer.get()>0){
            name=clips.prepareLoad;timer=reload.prepareLoadTimer.get();total=ImportedReload.openingClock(data,GunProp.PREPARE_LOAD_TIME,data.get(GunProp.PREPARE_LOAD_TIME),true);
        } else if(stage==1){
            name=clips.prepare;timer=reload.prepareTimer.get();total=data.get(GunProp.PREPARE_TIME);
            if(data.ammo.get()==0 && data.get(GunProp.PREPARE_EMPTY_TIME)>0)total=data.get(GunProp.PREPARE_EMPTY_TIME);
            total=ImportedReload.openingClock(data,GunProp.PREPARE_TIME,total,true);
        } else if(stage==2){
            name=clips.iterative;timer=reload.iterativeLoadTimer.get();
            total=dev.junran.gunworkshop.bridge.InternalReload.loopClock(data,GunProp.ITERATIVE_TIME,data.get(GunProp.ITERATIVE_TIME));
        } else {
            name=clips.finish;timer=reload.finishTimer.get();total=reload.finishTotalTicks.get();
        }
        String state=stage==1?(reload.prepareLoadTimer.get()>0?"PREPARE_LOAD":"PREPARE"):stage==2?"ITERATIVE":"FINISH";
        name=dev.junran.gunworkshop.bridge.ImportedReload.twinTubeClip(data,state,name);
        if(name==null || total<=0)return null;
        if(actor==null)return pose(name,stage,1-(timer-partial)/total);
        int slot=hand==InteractionHand.MAIN_HAND&&actor instanceof Player p?p.getInventory().selected:-1;
        var track=playback.computeIfAbsent(actor,a->new Track[]{new Track(),new Track()})[hand.ordinal()];
        return track.read(data.stack.getItem(),slot,actor.tickCount+(double)Mth.clamp(partial,0,1),
                stage,name,total,net.minecraft.util.Mth.clamp(total-timer,0,total));
    }

    /** Original whole-magazine progress is always zero during a native iterative reload. */
    static float spanProgress(GunData d,float partial){
        var r=d.reload;int stage=r.stage(),a=Math.max(1,d.get(GunProp.PREPARE_TIME)),b=Math.max(1,d.get(GunProp.ITERATIVE_TIME)),c=Math.max(1,d.get(GunProp.FINISH_TIME));
        if(d.ammo.get()==0&&d.get(GunProp.PREPARE_EMPTY_TIME)>0)a=d.get(GunProp.PREPARE_EMPTY_TIME);
        a=Math.max(1,ImportedReload.openingClock(d,GunProp.PREPARE_TIME,a,true));
        b=Math.max(1,dev.junran.gunworkshop.bridge.InternalReload.loopClock(d,GunProp.ITERATIVE_TIME,b));
        if(stage==1&&r.prepareLoadTimer.get()>0)a=Math.max(1,ImportedReload.openingClock(d,GunProp.PREPARE_LOAD_TIME,d.get(GunProp.PREPARE_LOAD_TIME),true));if(stage==3)c=Math.max(1,r.finishTotalTicks.get());
        int timer=stage==1?Math.max(r.prepareTimer.get(),r.prepareLoadTimer.get()):stage==2?r.iterativeLoadTimer.get():r.finishTimer.get();
        int length=stage==1?a:stage==2?b:c,before=stage==1?0:stage==2?a:a+b;
        return (before+Mth.clamp(length-timer+partial,0,length))/(a+b+c);
    }

    public Pose blend(Pose outgoing,Pose incoming){
        return outgoing==null||incoming==null?incoming:TRANSITION.blend(outgoing,incoming,mix);
    }
    private Pose evaluate(GunData data,GeoGunModel geo){
        var path=GunResource.compute(data.stack).getModel().animation;
        if(path==null)return null;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(path);
        if(clips!=null)for(var anim:clips)if(clip.equals(anim.getName()))
            return BLENDER.blend(geo.getBindPose(),anim.evaluate(phase*anim.getSpecifiedEndTimeS()));
        return null;
    }
    static boolean hasPart(GeoGunModel model,String name){return model.getIndex(name)>=0;}
    static Vector3f mechanism(GunData data,GeoGunModel geo,String name,float phase){
        return mechanism(data,geo,name,phase,null);
    }
    static Vector3f mechanism(GunData data,GeoGunModel geo,String name,float phase,Vector3f contact){
        int index=geo.getIndex(name),root=geo.getIndex("root");
        if(index<0||root<0)return null;
        var res=GunResource.compute(data.stack).animation;
        if(res==null||res.bolt==null)return null;
        var pose=new IterativeGunPose(res.bolt,phase,1).evaluate(data,geo);
        if(pose==null)return null;
        var instance=samples.computeIfAbsent(geo,m->m.getBaseModel().createInstance());
        instance.applyPose(pose);
        var relative=new Matrix4f(geo.getBindGlobalTransform("root")).mul(new Matrix4f(instance.getGlobalTransform(root)).invert());
        var bind=geo.getBindGlobalTransform(name);
        if(contact==null)return relative.transformPosition(instance.getGlobalTransform(index).getTranslation(new Vector3f()))
                .sub(bind.getTranslation(new Vector3f()));
        // A rotating lever does not translate its own pivot. Follow the grip relative
        // to the moving bone, rather than asking how far the pivot travelled.
        return relative.mul(instance.getGlobalTransform(index)).mul(new Matrix4f(bind).invert())
                .transformPosition(new Vector3f(contact)).sub(contact);
    }
    public static void poseBolt(GunData data,GeoGunModel geo,float partial){
        var display=GunResource.compute(data.stack).animation;
        if(display==null||display.bolt==null)return;
        float phase=Mth.lerp(partial,data.bolt.previousProgress(),data.bolt.currentProgress());
        new IterativeGunPose(display.bolt,phase,1).poseGun(data,geo,false);
    }
    public static IterativeGunPose whole(GunData data,float phase){
        var res=GunResource.compute(data.stack).animation;
        if(res==null)return null;
        // The server tags the opening state for the entire exchange. The ammo counter
        // changes before the hands finish, so it cannot select the return clip.
        boolean empty=data.reload.empty();
        boolean drum=com.atsuishio.superbwarfare.data.gun.GunDataKt.isDrumLevel(data);
        String name=empty?(drum&&res.reloadEmptyDrum!=null?res.reloadEmptyDrum:res.reloadEmpty)
                :(drum&&res.reloadNormalDrum!=null?res.reloadNormalDrum:res.reloadNormal);
        return name==null?null:new IterativeGunPose(name,phase,WorldHoldLayers.actionWeight(phase,.16f,.16f));
    }

    public void poseGun(GunData data,GeoGunModel geo,boolean firstPerson){
        var pose=evaluate(data,geo);
        if(pose==null)return;
        if(previous!=null)pose=blend(previous.evaluate(data,geo),pose);
        geo.applyPose(pose);
        // The player rig already positions the whole item in third person.
        if(!firstPerson && geo.getRootBone()!=null)geo.getRootBone().reset();
    }

    void shotgunHands(GunData data,GeoGunModel geo,Matrix4f gun,boolean mirror,
                      Vector3f main,Vector3f support,Vector3f mainRoot,Vector3f supportRoot,boolean whole){
        if(previous!=null){
            // Each clip has its own neutral line and reach constraints. Resolve
            // both sets of contacts before blending in their shared space.
            var a=new Vector3f(main);var b=new Vector3f(support);
            previous.shotgunHands(data,geo,gun,mirror,a,b,mainRoot,supportRoot,whole);
            shotgunContacts(data,geo,gun,mirror,main,support,mainRoot,supportRoot,whole);
            main.lerp(a,1-mix);support.lerp(b,1-mix);
        }else shotgunContacts(data,geo,gun,mirror,main,support,mainRoot,supportRoot,whole);
    }
    private void shotgunContacts(GunData data,GeoGunModel geo,Matrix4f gun,boolean mirror,
                      Vector3f main,Vector3f support,Vector3f mainRoot,Vector3f supportRoot,boolean whole){
        var pose=evaluate(data,geo);
        if(pose==null)return;
        var current=samples.computeIfAbsent(geo,m->m.getBaseModel().createInstance());
        var positions=handPoints(current,pose,geo,mirror);
        if(positions==null)return;
        var start=handPoints(current,evaluateAt(data,geo,0),geo,mirror);
        var end=handPoints(current,evaluateAt(data,geo,1),geo,mirror);
        if(start==null||end==null)return;
        var a=positions[0].sub(new Vector3f(start[0]).lerp(end[0],phase));
        var b=positions[1].sub(new Vector3f(start[1]).lerp(end[1],phase));
        gun.transformDirection(a).mul(16);gun.transformDirection(b).mul(16);
        // Author clips express movement relative to the moving FP prop. Retain the
        // two different tracks, but return each wrist to its world contact at seams.
        float ratio=a.lengthSquared()/(.15f+a.lengthSquared()+b.lengthSquared());
        float rightWorks=(float)Mth.smoothstep(Mth.clamp((ratio-.30f)/.45f,0,1));
        useDelta(main,mainRoot,a,Mth.lerp(rightWorks,.27f,.86f),weight);
        useDelta(support,supportRoot,b,Mth.lerp(rightWorks,.87f,.23f),weight);
        if(whole){
            float work=WorldHoldLayers.actionWeight(phase,.22f,.26f)*(1-Mth.clamp((a.lengthSquared()+b.lengthSquared())/.4f,0,1));
            var down=gun.transformDirection(new Vector3f(0,-1,0)).normalize();
            var outside=gun.transformDirection(new Vector3f(mirror?1:-1,0,0)).normalize();
            support.fma(2f*work,down).fma(1.5f*work,outside);
        }
    }
    private com.maydaymemory.mae.basic.Pose evaluateAt(GunData data,GeoGunModel geo,float t){
        return new IterativeGunPose(clip,t,1).evaluate(data,geo);
    }
    private static Vector3f[] handPoints(TreeModelInstance inst,com.maydaymemory.mae.basic.Pose pose,GeoGunModel geo,boolean mirror){
        int root=geo.getIndex("root"),r=geo.getIndex("righthand_pos"),l=geo.getIndex("lefthand_pos");
        var socket=geo.getBindGlobalTransform("thirdperson_hand");
        if(pose==null||r<0||l<0||root<0||socket==null)return null;
        inst.applyPose(pose);
        var relative=new Matrix4f(geo.getBindGlobalTransform("root")).mul(new Matrix4f(inst.getGlobalTransform(root)).invert());
        var a=inst.getGlobalTransform(r).transformPosition(new Vector3f(-6f/16,11f/16,0));
        var b=inst.getGlobalTransform(l).transformPosition(new Vector3f(6f/16,11f/16,0));
        relative.transformPosition(a);relative.transformPosition(b);
        if(mirror){a.x=2*socket.m30()-a.x;b.x=2*socket.m30()-b.x;}
        return new Vector3f[]{a,b};
    }
    private static void useDelta(Vector3f contact,Vector3f shoulder,Vector3f delta,float influence,float envelope){
        float distance=delta.length();
        if(distance>5.8f)delta.mul(5.8f/distance);
        var reach=new Vector3f(contact).fma(influence,delta).sub(shoulder);
        if(reach.lengthSquared()>112f)reach.normalize(10.58f);
        contact.lerp(reach.add(shoulder),envelope);
    }

    void poseHands(GunData data,GeoGunModel geo,Matrix4f gun,boolean mirror,
                   Vector3f main,Vector3f support,Vector3f mainRoot,Vector3f supportRoot) {
        if(previous!=null){
            var a=new Vector3f(main);var b=new Vector3f(support);
            previous.poseHands(data,geo,gun,mirror,a,b,mainRoot,supportRoot);
            contacts(data,geo,gun,mirror,main,support,mainRoot,supportRoot);
            main.lerp(a,1-mix);support.lerp(b,1-mix);
        }else contacts(data,geo,gun,mirror,main,support,mainRoot,supportRoot);
    }
    private void contacts(GunData data,GeoGunModel geo,Matrix4f gun,boolean mirror,
                   Vector3f main,Vector3f support,Vector3f mainRoot,Vector3f supportRoot) {
        var pose=evaluate(data,geo);
        if(pose==null)return;
        var instance=samples.computeIfAbsent(geo,m->m.getBaseModel().createInstance());
        instance.applyPose(pose);
        int root=geo.getIndex("root");
        var socket=geo.getBindGlobalTransform("thirdperson_hand");
        if(root<0 || socket==null)return;
        var relative=new Matrix4f(geo.getBindGlobalTransform("root")).mul(new Matrix4f(instance.getGlobalTransform(root)).invert());
        hand(instance,geo.getIndex("righthand_pos"),false,relative,gun,mirror,socket.m30(),main,mainRoot);
        hand(instance,geo.getIndex("lefthand_pos"),true,relative,gun,mirror,socket.m30(),support,supportRoot);
    }

    private void hand(TreeModelInstance instance,int index,boolean left,Matrix4f relative,Matrix4f gun,
                      boolean mirror,float centerX,Vector3f target,Vector3f shoulder) {
        if(index<0)return;
        var point=new Vector3f((left?6f:-6f)/16,11f/16,0);
        instance.getGlobalTransform(index).transformPosition(point);
        relative.transformPosition(point);
        if(mirror)point.x=2*centerX-point.x;
        gun.transformPosition(point).mul(16);
        // Native first-person clips can put the palm well below the viewport.
        var reach=point.sub(shoulder);
        if(reach.lengthSquared()>110.25f)reach.normalize(10.5f);
        target.lerp(reach.add(shoulder),weight);
    }
}
