package dev.junran.projectiles.client;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import dev.junran.gunworkshop.WorkshopShot;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Avatar shoulder angles are in degrees. World-model clips are independent of the first-person viewmodel. */
public final class WorkshopPoses extends SimpleJsonResourceReloadListener {
    private static final Gson GSON=new Gson();
    private static Map<ResourceLocation,Profile> profiles=Map.of();
    public record Arms(float[] main,float[] support) {}
    public record Key(float at,Arms arms,Arms elbows) {}
    public record Clips(String idle,String empty,String reload,String fire) {}
    /** takeover=true 才由本 Profile 接管姿势，用于模型缺少 thirdperson_hand 握点、
     *  模板无法自动求解的特殊枪。默认 false，一律交给 CommonGunPose 的类别模板。 */
    public record Profile(Arms idle,Key[] reload,Key[] proneReload,Key[] fire,float fireTicks,Arms prone,
                          Map<String,String> gripBones,Map<String,float[]> proneLegs,Clips worldClips,HeldWeaponRig heldRig, boolean holdSupportOnReload,
                          boolean takeover) {}
    public record Pose(Profile profile,Arms start,String clip,float phase,Key[] keys) {
        public float angle(boolean main,int axis) {
            float previousTime=0;
            Arms previous=start;
            for(Key key:keys) {
                if(phase<=key.at()) {
                    float t=key.at()==previousTime ? 1 : Mth.clamp((phase-previousTime)/(key.at()-previousTime),0,1);
                    // Source poses are already sampled at 24 Hz. Easing each interval repeatedly stops the arms.
                    return Mth.lerp(t,value(previous,main,axis),value(key.arms(),main,axis));
                }
                previous=key.arms(); previousTime=key.at();
            }
            return value(previous,main,axis);
        }
        public org.joml.Vector3f elbowMotion(boolean main) {
            var result=new org.joml.Vector3f();
            if(keys.length==0 || keys[0].elbows()==null)return result;
            Key first=keys[0],previous=first,next=keys[keys.length-1];
            for(Key frame:keys) {
                if(frame.at()>=phase){next=frame;break;}
                previous=frame;
            }
            if(previous.elbows()==null || next.elbows()==null)return result;
            float t=next.at()==previous.at()?0:Mth.clamp((phase-previous.at())/(next.at()-previous.at()),0,1);
            for(int i=0;i<3;i++)result.setComponent(i,Mth.lerp(t,value(previous.elbows(),main,i),value(next.elbows(),main,i))-value(first.elbows(),main,i));
            return result;
        }
        private static float value(Arms arms,boolean main,int axis) {
            return (main?arms.main():arms.support())[axis];
        }
    }
    private static final Key[] REST={};
    public WorkshopPoses() { super(GSON,"workshop_third_person"); }
    private static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("junran_gun_workshop/poses");

    /** 一份写坏的配置只应作废它自己。逐条吞掉异常，避免一份 JSON
     *  让整次资源重载失败、连带其它枪械也失去三人称动作。 */
    @Override protected void apply(Map<ResourceLocation,JsonElement> json,ResourceManager manager,ProfilerFiller profiler) {
        var loaded=new HashMap<ResourceLocation,Profile>();
        json.forEach((id,element)->{
            try {
                Profile p=normalize(GSON.fromJson(element,Profile.class));
                // 模板优先：没有显式接管声明的 Profile 一律不加载，
                // 让 CommonGunPose 的类别模板按模型真实握点求解。
                if(p==null || !p.takeover()) return;
                validate(p,id);
                loaded.put(id,p);
            } catch(RuntimeException bad) {
                LOGGER.warn("Skipping third-person profile {}",id,bad);
            }
        });
        profiles=Map.copyOf(loaded);
    }
    /** 渲染层直接对 gripBones / proneLegs 调 get，缺字段会在渲染时炸掉。
     *  在加载端补成空表，省略这两个字段的配置也能用。 */
    private static Profile normalize(Profile p) {
        if(p==null || (p.gripBones()!=null && p.proneLegs()!=null)) return p;
        return new Profile(p.idle(),p.reload(),p.proneReload(),p.fire(),p.fireTicks(),p.prone(),
                p.gripBones()==null?Map.of():p.gripBones(),
                p.proneLegs()==null?Map.of():p.proneLegs(),
                p.worldClips(),p.heldRig(),p.holdSupportOnReload(),p.takeover());
    }
    private static void validate(Profile p,ResourceLocation id) {
        if(p==null) throw new IllegalArgumentException("Empty profile in "+id);
        if(p.idle()==null) throw new IllegalArgumentException("Missing idle shoulders in "+id);
        if(p.prone()==null) throw new IllegalArgumentException("Missing prone shoulders in "+id);
        validateArms(p.idle()); validateArms(p.prone());
        for(Key[] keys:new Key[][]{p.reload(),p.proneReload(),p.fire()}) {
            if(keys==null) throw new IllegalArgumentException("Missing keyframes in "+id);
            float previous=-1;
            for(Key k:keys) {
                if(k==null || k.arms()==null) throw new IllegalArgumentException("Incomplete keyframe in "+id);
                if(!(k.at()>previous && k.at()>=0 && k.at()<=1)) throw new IllegalArgumentException("Invalid animation time in "+id);
                validateArms(k.arms());previous=k.at();
            }
        }
        if(!(p.fireTicks()>0 && p.fireTicks()<=100)) throw new IllegalArgumentException("Invalid shot duration in "+id);
        if(p.worldClips()==null)throw new IllegalArgumentException("Missing third-person clips for "+id);
    }
    private static void validateArms(Arms arms) {
        if(arms==null || arms.main()==null || arms.support()==null)
            throw new IllegalArgumentException("Missing shoulder angles");
        for(float[] angles:new float[][]{arms.main(),arms.support()}) {
            if(angles.length!=3) throw new IllegalArgumentException("Expected three shoulder angles");
            for(float a:angles) if(!Float.isFinite(a)) throw new IllegalArgumentException("Invalid shoulder angle");
        }
    }
    public static Profile profile(ItemStack stack){return profiles.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));}
    public static Pose sample(LivingEntity holder, ItemStack stack, float partial) {
        if(!stack.is(WorkshopShot.ANIMATED) || holder.getMainHandItem().getItem()!=stack.getItem())return null;
        var profile=profiles.get(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if(profile==null)return null;
        var data=GunData.from(stack);
        boolean prone=holder.getPose()==net.minecraft.world.entity.Pose.SWIMMING && !holder.isSwimming();
        var rest=prone?profile.prone():profile.idle();
        var clips=profile.worldClips();
        if(data.reloading()) {
            float t=Mth.clamp(dev.junran.gunworkshop.client.ReloadViewClock.progress(holder,data,partial),0,1);
            return new Pose(profile,rest,clips.reload(),t,prone?profile.proneReload():profile.reload());
        }
        long last=WorkshopShot.time(stack);
        if(last!=Long.MIN_VALUE) {
            float elapsed=holder.level().getGameTime()-last+partial;
            if(elapsed>=0 && elapsed<profile.fireTicks())return new Pose(profile,profile.idle(),clips.fire(),elapsed/profile.fireTicks(),profile.fire());
        }
        return new Pose(profile,rest,data.ammo.get()==0 ? clips.empty() : clips.idle(),1,REST);
    }
}
