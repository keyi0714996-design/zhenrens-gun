package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import static dev.junran.gunworkshop.bridge.ImportedReload.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Verified internal-feed programs. The native timers still own consumption and fire lock. */
public final class InternalReload {
    private static final String KEY="sourceInternalReload", START="WorkshopInternalReloadAmmo";

    static JsonObject discover(PackCompiler c,Entry e,JsonObject source,JsonObject display,JsonObject clips)throws IOException{
        var p=object(source.get("script_param"));
        int intro=ticks(p,"intro"),cycle=ticks(p,"loop"),seat=ticks(p,"loop_feed"),finish=ticks(p,"ending");
        if(intro<1||seat<1||seat>=cycle||finish<1)return null;
        String logic=digest(c.find(e.pack(),resource(str(source,"script",""),"data/%/scripts/",".lua")));
        String view=digest(c.find(e.pack(),resource(str(display,"state_machine",""),"assets/%/scripts/",".lua")));
        JsonObject plan;
        if(logic.equals("e3bc6ca959a41ef960a23d86f8cb6d16f8f5066c35b469bb25953a1164d1d54b")
                &&view.equals("be9ff1515aef1a65a41cb54655e23698186ec98271a31119ba61143e484b382a")){
            int duration=ticks(p,"clip_load"),transfer=ticks(p,"clip_load_feed"),emptyOpen=ticks(p,"intro_empty");
            if(emptyOpen<1||transfer<1||transfer>=duration)return null;
            plan=obj("kind","clip","open","reload_intro","openEmpty","reload_intro_empty","loop","reload_loop",
                "finish","reload_end","emptyOpenTime",emptyOpen,"clip","reload_empty_clip","clipFeed",transfer,"clipTime",duration);
        }else{
            int emptyFinish=ticks(p,"ending_empty"),at=ticks(p,"ending_empty_feed");
            if(at<1||at>=emptyFinish)return null;
            boolean lever=logic.equals("672369e63a377e4fe8628ec6803cfd2dc7bcb19f3e110f28f5c32b060f13f1fd")
                &&view.equals("1bf790267cf1630d1c23bbd33a795e22408483dc9f8fd418740540bec99b715a");
            boolean shared=logic.equals("b57ee9271c97d9a3282afe787316d4923abcf4966bc341cd39cf045b1759bc93")
                &&view.equals("8549b4f7ee3c684ae63dfe3b5ce6cbdce096ea67fba06a9789ef486220d1812d");
            if(!lever&&!shared)return null;
            plan=lever?obj("kind","numbered","open","reload_intro","loop","reload_loop_next",
                "one","reload_loop_1_load","first","reload_loop_intro","last","reload_loop_end",
                "finish","reload_end","finishEmpty","reload_end_empty"):
                obj("kind","shared","open","reload_tactical_start","loop","reload_tactical_loop",
                "finish","reload_tactical_end","finishEmpty","reload_empty_end");
            int emptyOpen=lever?ticks(p,"intro_empty"):intro;
            if(emptyOpen<1)return null;
            plan.addProperty("emptyOpenTime",emptyOpen);
            plan.addProperty("emptyFinishTime",emptyFinish);
            plan.addProperty("emptyFinishEvent",at);
        }
        for(String field:List.of("open","openEmpty","loop","one","first","last","finish","finishEmpty","clip"))
            if(plan.has(field)&&!clips.has(str(plan,field,"")))return null;
        return plan;
    }

    static void apply(JsonObject source,JsonObject plan,JsonObject def,JsonObject meta,JsonObject client){
        var p=object(source.get("script_param"));
        boolean clip=plan.has("clip");
        def.add("ReloadTypes",JSON.toJsonTree(clip?List.of("Clip","Iterative"):List.of("Iterative")));
        def.addProperty("PrepareTime",ticks(p,"intro"));def.add("PrepareEmptyTime",plan.get("emptyOpenTime"));
        def.addProperty("PrepareLoadTime",0);def.addProperty("PrepareAmmoLoadTime",-1);
        def.addProperty("IterativeTime",ticks(p,"loop"));def.addProperty("IterativeAmmoLoadTime",ticks(p,"loop")-ticks(p,"loop_feed"));
        def.addProperty("IterativeLoadAmount",1);def.addProperty("FinishTime",ticks(p,"ending"));
        if(plan.has("openTicks")){
            def.add("PrepareTime",plan.get("openTicks"));def.add("IterativeTime",plan.get("loopTicks"));
            def.addProperty("IterativeAmmoLoadTime",plan.get("loopTicks").getAsInt()-plan.get("seatTick").getAsInt());
            def.add("FinishTime",plan.get("closeTicks"));
        }
        var a=client.getAsJsonObject("Animation");
        a.add("Prepare",plan.get("open"));a.add("Iterative",plan.get("loop"));a.add("Finish",plan.get("finish"));
        if(clip){
            a.add("ReloadEmpty",plan.get("clip"));a.remove("ReloadNormal");
            def.addProperty("HasBarrelBullet",true);def.addProperty("TacticalReload",false);
            meta.add("reloadFeedTicks",obj("empty",List.of(plan.get("clipFeed").getAsInt())));
            meta.add("reloadTimerTotals",obj("empty",List.of(plan.get("clipTime").getAsInt()+1)));
            meta.add("authoredReloads",JSON.toJsonTree(List.of(str(plan,"clip",""))));
            ImportedReload.syncTimers(def,meta);
        }
        meta.add(KEY,plan);
        meta.addProperty("sourceIterative",true);
    }

    static JsonObject profile(GunData gun){
        var meta=PackBridge.weapon(gun.stack);
        return meta==null?null:meta.getAsJsonObject(KEY);
    }
    static boolean useClip(int loaded,boolean optic){return loaded==0&&!optic;}
    public static Object reloadTypes(GunData gun,Object original){
        var p=profile(gun);
        if(p==null||!p.has("clip")||!(original instanceof Set<?> types)
                ||!types.contains(com.atsuishio.superbwarfare.data.gun.ReloadType.CLIP)
                ||useClip(gun.ammo.get(),gun.attachment.id(AttachmentType.SCOPE)!=null))return original;
        return Set.of(com.atsuishio.superbwarfare.data.gun.ReloadType.ITERATIVE);
    }
    public static boolean sharedChamber(GunData gun){
        var p=profile(gun);return p!=null&&p.has("clip");
    }
    public static int iterativeCapacity(GunData gun,int capacity){return sharedChamber(gun)?capacity+1:capacity;}

    public static void begin(GunData gun){
        if(profile(gun)==null||!gun.reload.singleReloadStarter.shouldStart())return;
        // Use a single synchronized start value. Empty finish must survive the first insertion
        // and both first- and third-person views must agree even after re-equipping.
        CustomData.update(DataComponents.CUSTOM_DATA,gun.stack,t->t.putInt(START,gun.ammo.get()));
    }
    private static int openingAmmo(GunData gun){
        var tag=gun.stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe();
        return tag.contains(START)?tag.getInt(START):gun.ammo.get();
    }
    public static boolean wasEmpty(GunData gun){return openingAmmo(gun)==0;}
    public static int loopClock(GunData gun,GunProp<?,?> prop,int fallback){
        var plan=profile(gun);
        if(plan==null||!plan.has("emptyLoopTime")||!wasEmpty(gun))return fallback;
        if(prop==GunProp.ITERATIVE_TIME)return plan.get("emptyLoopTime").getAsInt();
        if(prop==GunProp.ITERATIVE_AMMO_LOAD_TIME)return plan.get("emptyLoopSeat").getAsInt();
        return fallback;
    }
    public static int finishClock(GunData gun,int fallback){
        var p=profile(gun);
        return p!=null&&p.has("emptyFinishTime")&&wasEmpty(gun)?p.get("emptyFinishTime").getAsInt():fallback;
    }
    public static void onFinish(GunData gun){
        var p=profile(gun);
        if(p==null||!p.has("emptyFinishEvent")||gun.reload.stage()!=3||!wasEmpty(gun)||gun.ammo.get()<1)return;
        if(gun.reload.finishTotalTicks.get()-gun.reload.finishTimer.get()==p.get("emptyFinishEvent").getAsInt())
            gun.bolt.needed.set(false); // SBW stores a combined tally. Seating this round does not consume another.
    }
    static String numberedLoop(JsonObject plan,int opening,int beforeSeat,int capacity){
        if(beforeSeat==opening)return str(plan,capacity-opening==1?"one":"first","");
        return str(plan,capacity-beforeSeat==1?"last":"loop","");
    }
    public static String clip(GunData gun,JsonObject plan,String state,String base){
        if((state.equals("ITERATIVE")||state.equals("ITERATIVE_2"))&&plan.has("emptyLoops")
                &&str(plan,"loop","").equals(base)&&wasEmpty(gun)){
            var loops=plan.getAsJsonArray("emptyLoops");
            int seat=loopClock(gun,GunProp.ITERATIVE_AMMO_LOAD_TIME,gun.get(GunProp.ITERATIVE_AMMO_LOAD_TIME));
            // A count update during playback must not switch the current animation.
            int index=gun.ammo.get()-(gun.reload.iterativeLoadTimer.get()<=seat?1:0);
            return index>=loops.size()?base:loops.get(Math.max(0,index)).getAsString();
        }
        if(state.equals("PREPARE")&&plan.has("openEmpty")&&wasEmpty(gun)&&str(plan,"open","").equals(base))
            return str(plan,"openEmpty",base);
        if(state.equals("FINISH")&&plan.has("finishEmpty")&&wasEmpty(gun)&&str(plan,"finish","").equals(base))
            return str(plan,"finishEmpty",base);
        if((state.equals("ITERATIVE")||state.equals("ITERATIVE_2"))&&plan.has("one")&&str(plan,"loop","").equals(base)){
            int open=openingAmmo(gun), now=gun.ammo.get();
            if(gun.reload.iterativeLoadTimer.get()<=gun.get(GunProp.ITERATIVE_AMMO_LOAD_TIME))now=Math.max(open,now-1);
            return numberedLoop(plan,open,now,gun.get(GunProp.MAGAZINE));
        }
        return base;
    }
}
