package dev.junran.gunworkshop.client;

import com.atsuishio.superbwarfare.client.animation.gun.GunAnimationState;
import com.atsuishio.superbwarfare.client.model.gun.GeoGunModel;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.atsuishio.superbwarfare.resource.model.GunModelReloadListener;
import com.maydaymemory.mae.basic.ArrayPoseBuilder;
import com.maydaymemory.mae.basic.ZYXBoneTransformFactory;
import com.maydaymemory.mae.blend.SimpleEulerAdditiveBlender;
import dev.junran.gunworkshop.AmmoStrip;
import java.util.WeakHashMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class CowboyPistolHands {
    private CowboyPistolHands(){}
    private static final ResourceLocation COLT=ResourceLocation.parse("superbwarfare:m_1911");
    private static final ResourceLocation GLOCK=ResourceLocation.parse("superbwarfare:glock_17");
    private static final SimpleEulerAdditiveBlender ADD=new SimpleEulerAdditiveBlender(new ZYXBoneTransformFactory(),ArrayPoseBuilder::new);
    private record Rest(ResourceLocation file,String idle,Matrix4f matrix){}
    private static final WeakHashMap<GeoGunModel,Rest> REST=new WeakHashMap<>();

    /** 0 follows the actual magazine/cylinder; 1 has fully withdrawn to the side. */
    static float release(LocalPlayer p,ItemStack held,GunData gun,GunAnimationState state){
        var chain=AmmoStrip.motion(held,p.level().getGameTime(),0);
        if(chain!=null)return ramp(chain.age(),31,38);
        if(gun.reloading()){
            int stage=gun.reload.stage();
            if(stage==1 || stage==2)return 0;
            // The finish clip's native hand returns to its two-hand grip at 0.57 of 1.3533 seconds.
            if(stage==3)return ramp(gun.reload.finishCurrentProgress(),.235f,.43f);
            float progress=gun.reload.currentProgress();
            var m=dev.junran.gunworkshop.ReloadMotion.read(held);
            if(m!=null)return ramp(m.age(progress),m.seated(),Math.min(m.total(),m.seated()+5));
            var id=BuiltInRegistries.ITEM.getKey(held.getItem());
            if(COLT.equals(id) || GLOCK.equals(id)){
                // Native mag seats at 1.25 s. The left hand re-grips at 1.575 s.
                float duration=gun.reload.empty()?2.25f:2.075f;
                return ramp(progress,1.25f/duration,1.575f/duration);
            }
            return ramp(progress,.73f,.93f);
        }
        // Native animation states can linger after completion. Its idle grip is already wrong here.
        return state==GunAnimationState.MELEE || state==GunAnimationState.BOLT?0:1;
    }
    private static float ramp(float value,float from,float to){return Mth.clamp((value-from)/(to-from),0,1);}

    static Matrix4f rest(GeoGunModel model,ItemStack stack){
        var resource=GunResource.compute(stack);
        var path=resource.getModel().animation;
        if(path==null || resource.animation==null || resource.animation.idle==null)return null;
        String idle=resource.animation.idle;
        var old=REST.get(model);
        if(old!=null && old.file.equals(path) && old.idle.equals(idle))return old.matrix;
        var clips=GunModelReloadListener.INSTANCE.getAnimation(path);
        int wrist=model.getIndex("lefthand_pos");
        if(clips==null || wrist<0)return null;
        for(var clip:clips){
            if(!idle.equals(clip.getName()))continue;
            var instance=model.getBaseModel().createInstance();
            instance.applyPose(ADD.blend(model.getBindPose(),clip.evaluate(0)));
            // Keep the destination independent of the live mag, cylinder, or gun recoil.
            var matrix=new Matrix4f(instance.getGlobalTransform(wrist)).translateLocal(-.53f,-1.05f,.10f);
            REST.put(model,new Rest(path,idle,matrix));return matrix;
        }
        return null;
    }
    static Matrix4f blend(Matrix4f from,Matrix4f to,float t){
        if(t>=1)return new Matrix4f(to);
        if(t<=0)return from;
        var pos=from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()),t);
        var rot=from.getUnnormalizedRotation(new Quaternionf()).normalize().slerp(to.getUnnormalizedRotation(new Quaternionf()).normalize(),t);
        var scale=from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()),t);
        return new Matrix4f().translationRotateScale(pos,rot,scale);
    }
}
