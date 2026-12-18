package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunDataKt;
import com.google.gson.*;
import dev.junran.gunworkshop.BoxMagazine;
import dev.junran.gunworkshop.MagazineReload;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.resource;
import static dev.junran.gunworkshop.bridge.ImportedReload.*;

/** Declarative translation of the verified two-part animation. No script execution or heat flag reuse. */
final class InterruptedReload {
    private static final String PLAN="interruptedReload", KEY="WorkshopReloadPhase";
    private static final int PENDING=1, PLAYING=2;
    private static final Set<String> LOGIC=Set.of(
        "266b4f933c64b99609d4c624c31861988392f04957b0a47e16dcb94a83193153",
        "e01fac8b198c4c74d45abd00c77448f489e13d8e2d2b7a9cb47fdfb18eca28b8");
    private static final String VIEW="ecc42a06978b51375031161d09ad1c99eda1bf6670b8ccfdd92aa1149217c7d2";

    static JsonObject discover(PackCompiler c,PackCompiler.Entry e,JsonObject data,JsonObject view,
                               JsonObject clips,JsonObject meta,JsonObject slots)throws IOException{
        var release=PackExperience.release(e.pack());
        if(release==null||!object(object(release.get("guns")).get(e.id())).has("InterruptedReload"))return null;
        if(!LOGIC.contains(digest(c.find(e.pack(),resource(str(data,"script",""),"data/%/scripts/",".lua"))))
            ||!VIEW.equals(digest(c.find(e.pack(),resource(str(view,"state_machine",""),"assets/%/scripts/",".lua")))))return null;
        var p=object(data.get("script_param"));
        int levels=num(p,"different_reload_time",0)==1?4:1;
        var first=new JsonObject();var resume=new JsonObject();
        var bindings=new JsonObject();var variants=new JsonObject();
        var authored=array(meta,"authoredReloads").deepCopy();
        for(boolean empty:List.of(false,true)){
            if(!empty&&num(p,"ban_tactical_reload",0)==1)continue;
            String branch=empty?"empty":"tactical", key=empty?"empty":"reload", next=empty?"follow":"continue";
            String base="reload_"+branch, tail="reload_"+next;
            if(!base.equals(str(slots,empty?"ReloadEmpty":"ReloadNormal","")))return null;
            var initial=new JsonArray();var following=new JsonArray();var start=new JsonArray();
            for(int i=0;i<levels;i++){
                String suffix=i==0?"":"_xmag_"+i;
                String a=key+suffix, b=next+suffix;
                int feed=ticks(p,a+"_feed");
                if(!clips.has(base+suffix)||!append(first,branch,feed,ticks(p,a+"_cooldown")))return null;
                initial.add(base+suffix);
                // The source uses > (not >=) at the first boundary and < at the second.
                double division=num(p,a+"_division",-1);
                if(division<0||division>3600)return null;
                int from=(int)Math.floor(division*20+1e-8)+1;
                if(from>=feed)continue;
                if(!clips.has(tail+suffix)||!append(resume,branch,ticks(p,b+"_feed"),ticks(p,b+"_cooldown")))return null;
                following.add(tail+suffix);start.add(from);
            }
            if(levels>1)variants.add(base,initial);
            for(var n:initial)if(!authored.contains(n))authored.add(n);
            if(start.isEmpty())continue;
            String inspect="inspect_out_of_mag"+(empty?"_empty":"");
            if(start.size()!=levels||!clips.has(inspect))return null;
            bindings.addProperty(branch,inspect);
            objectOrCreate(resume,"firstTick").add(branch,start);
            objectOrCreate(resume,"clips").add(base,following);
            for(var n:following)if(!authored.contains(n))authored.add(n);
        }
        if(bindings.isEmpty())return null;
        if(!variants.isEmpty())meta.add("levelReloadClips",variants);
        meta.add("authoredReloads",authored);
        first.add("InspectInterrupted",bindings);first.add(PLAN,resume);
        return first;
    }
    private static JsonObject objectOrCreate(JsonObject parent,String name){
        if(!parent.has(name))parent.add(name,new JsonObject());
        return parent.getAsJsonObject(name);
    }
    private static boolean append(JsonObject clock,String branch,int feed,int end){
        if(feed<=0||end<feed)return false;
        for(String key:List.of("reloadFeedTicks","reloadTimerTotals")){
            var rows=objectOrCreate(clock,key);
            if(!rows.has(branch))rows.add(branch,new JsonArray());
            rows.getAsJsonArray(branch).add(key.equals("reloadFeedTicks")?feed:end+1);
        }
        return true;
    }
    private static int phase(ItemStack stack){
        return stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).getUnsafe().getByte(KEY);
    }
    static void phase(ItemStack stack,int value){
        if(phase(stack)==value)return;
        CustomData.update(DataComponents.CUSTOM_DATA,stack,t->{
            if(value==0)t.remove(KEY);else t.putByte(KEY,(byte)value);
        });
    }
    static String inspect(ItemStack stack,JsonObject meta,boolean empty){
        if(!meta.has("reloadFeedTicks")||!meta.has(PLAN)||(phase(stack)&PENDING)==0)return null;
        return str(meta.getAsJsonObject("InspectInterrupted"),empty?"empty":"tactical",null);
    }
    static JsonArray clips(ItemStack stack,JsonObject meta,String base){
        if(meta.has("reloadFeedTicks")&&meta.has(PLAN)&&(phase(stack)&PLAYING)!=0)
            return array(meta.getAsJsonObject(PLAN).getAsJsonObject("clips"),base);
        return array(object(meta.get("levelReloadClips")),base);
    }
    // Unselected inventory items normally pause their clock. End only this action,
    // retaining its resumable interval on the outgoing stack, not on the player.
    static void unequip(ServerPlayer player,GunData gun){
        if(gun.stack==player.getMainHandItem()||gun.stack==player.getOffhandItem())return;
        var meta=PackBridge.weapon(gun.stack);
        if(meta==null||!meta.has(PLAN)||!meta.has("reloadFeedTicks")||BoxMagazine.uses(player,gun))return;
        gun.reload.reloadStarter.finish();
        gun.reload.setState(com.atsuishio.superbwarfare.data.gun.value.ReloadState.NOT_RELOADING);
        gun.reload.setTime(0);
        phase(gun.stack,phase(gun.stack)&PENDING);
        ImportedReload.reset(gun.stack);
        MagazineReload.clear(gun.stack);
    }
    static void begin(ServerPlayer player,GunData gun){
        if(phase(gun.stack)==0)return;
        var meta=PackBridge.weapon(gun.stack);
        String branch=gun.reload.empty()?"empty":"tactical";
        if(meta!=null&&meta.has("reloadFeedTicks")&&meta.has(PLAN)&&(phase(gun.stack)&PENDING)!=0
                &&!BoxMagazine.uses(player,gun)&&gun.reload.time()>0){
            var plan=meta.getAsJsonObject(PLAN);
            if(plan.getAsJsonObject("reloadTimerTotals").has(branch)){
                // This clip already omits the first section. Do not shorten or drop it twice.
                MagazineReload.clear(gun.stack);
                gun.reload.setTime(at(plan,"reloadTimerTotals",branch,GunDataKt.magazineLevel(gun)));
                phase(gun.stack,PENDING|PLAYING);
                return;
            }
        }
        phase(gun.stack,0);
    }
    static JsonObject activeClock(ItemStack stack,JsonObject meta){
        return meta.has(PLAN)&&(phase(stack)&PLAYING)!=0?meta.getAsJsonObject(PLAN):meta;
    }
    static void beforeFeed(ItemStack stack,JsonObject clock,String branch,int level,long progress,int span){
        if(!clock.has(PLAN))return;
        var plan=clock.getAsJsonObject(PLAN);
        if(plan.getAsJsonObject("firstTick").has(branch)&&progress>=(long)at(plan,"firstTick",branch,level)*span)
            phase(stack,PENDING);
    }
    static void fed(ItemStack stack){
        // Keep PLAYING until the end, so a late observer still selects the correct clip.
        phase(stack,phase(stack)&PLAYING);
    }
}
