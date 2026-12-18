package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunDataKt;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.google.gson.*;
import dev.junran.gunworkshop.BoxMagazine;
import dev.junran.gunworkshop.MagazineReload;
import dev.junran.gunworkshop.ReloadMotion;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import java.io.*;
import java.security.*;
import java.util.HexFormat;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Source ammo transfer and firing lock are separate clocks. Only recognized magazine logic opts in. */
public final class ImportedReload {
    private static final String FED="WorkshopImportedAmmoCommitted";
    private static final String XMAG="a064de5966e9855c0967319f3efc6894a402e0a2d419bbfa8ac7562eed5b489c";
    private static final String GLOCK_VIEW="7472e6fa62553eff1c643adebb1578cd9c5c5de4f1c739caaa6095f293213570";
    static String digest(Ref ref) throws IOException {
        if(ref==null)return "";
        try(var in=ref.source().open(ref.file())){
            var hash=MessageDigest.getInstance("SHA-256");in.transferTo(new DigestOutputStream(OutputStream.nullOutputStream(),hash));
            return HexFormat.of().formatHex(hash.digest());
        } catch(NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    static int ticks(JsonObject o,String key){
        double value=num(o,key,-1);
        return value<0||value>3600?-1:(int)Math.ceil(value*20-1e-8);
    }
    static JsonObject twinTube(PackCompiler c,Entry e,JsonObject data,JsonObject display,JsonObject clips)throws IOException{
        var params=object(data.get("script_param"));
        for(String k:new String[]{"intro_left","intro_right","intro_empty","intro_empty_feed","loop","loop_feed","ending"})if(ticks(params,k)<=0)return null;
        if(ticks(params,"intro_empty_feed")>=ticks(params,"intro_empty")||ticks(params,"loop_feed")>=ticks(params,"loop"))return null;
        var names=java.util.List.of("reload_intro_left","reload_intro_right","reload_intro_empty","reload_loop_left","reload_loop_right","reload_loop_right_to_left","reload_end_left","reload_end_right");
        if(!clips.keySet().containsAll(names))return null;
        String logic=ImportedFireControl.script(c,e,str(data,"script",""),"data/%/scripts/");
        String view=ImportedFireControl.script(c,e,str(display,"state_machine",""),"assets/%/scripts/");
        if(!logic.contains("putAmmoInMagazine(1)")||!logic.contains("setAmmoInBarrel(true)")||!names.stream().allMatch(view::contains))return null;
        var threshold=java.util.regex.Pattern.compile("getAmmoCount\\(\\)\\s*>=\\s*(\\d{1,3})").matcher(view);
        if(!threshold.find())return null;
        int switchAt=Integer.parseInt(threshold.group(1)); if(switchAt<1||switchAt>=num(data,"ammo_amount",0))return null;
        return obj("switchAt",switchAt,"startLeft",ticks(params,"intro_left"),"startRight",ticks(params,"intro_right"));
    }
    static void applyTwinTube(JsonObject data,JsonObject profile,JsonObject def,JsonObject meta,JsonObject client){
        tube(data,def,meta,client);
        def.addProperty("PrepareTime",profile.get("startRight").getAsInt());
        meta.add("twinTubeReload",profile);
        var a=object(client.get("Animation"));a.addProperty("Prepare","reload_intro_right");
        a.addProperty("Iterative","reload_loop_right");a.addProperty("Finish","reload_end_right");
    }
    static String authoredRounds(PackCompiler c,Entry e,JsonObject data,JsonObject display,JsonObject clips)throws IOException{
        var params=object(data.get("script_param"));
        if(ticks(params,"loop_feed")<=0||ticks(params,"loop")<=ticks(params,"loop_feed")||ticks(params,"ending")<=0)return "";
        String logic=ImportedFireControl.script(c,e,str(data,"script",""),"data/%/scripts/");
        String machine=ImportedFireControl.script(c,e,str(display,"state_machine",""),"assets/%/scripts/");
        if(!logic.contains("api:putAmmoInMagazine(1)")||!logic.contains("reloaded_count"))return "";
        if(ticks(params,"intro")>0&&ticks(params,"intro_empty")>0
                &&clips.keySet().containsAll(java.util.Set.of("reload_start","reload_start_empty","reload_loop","reload_loop_start","reload_loop_empty","reload_loop_end","reload_end","reload_end_empty"))
                &&machine.contains("reload_loop_start")&&machine.contains("reload_loop_end"))return "first_and_last";
        if(ticks(params,"intro_left")>0&&ticks(params,"intro_right")>0&&logic.contains("cache.mode")
                &&clips.keySet().containsAll(java.util.Set.of("reload_intro_right","reload_intro_left","reload_loop_right","reload_loop_left","reload_end_right","reload_end_left"))
                &&machine.contains("getFireMode() == BURST"))return "tube_by_mode";
        if(ticks(params,"intro")>0&&ticks(params,"intro_empty")>0&&
            clips.keySet().containsAll(java.util.Set.of("reload_start","reload_loop","reload_end","fanning_reload_start","fanning_reload_end"))){
            String l=digest(c.find(e.pack(),resource(str(data,"script",""),"data/%/scripts/",".lua")));
            String v=digest(c.find(e.pack(),resource(str(display,"state_machine",""),"assets/%/scripts/",".lua")));
            if(l.equals("94debcec407f93725cddd1370a770b27dadb3853579e3279dc597de656c02ae2")&&
                v.equals("650d9e77a8a50cfb6713e83063cd4c368c1bce95b6b1c6970b281467fbdaa4c6"))return "gate_shared";
            if(l.equals("8eb0f00c905ab1b9b596796d841073e2bd55b8f298661f8cb62a6abba975db46")&&
                v.equals("f71d3521c075988a1279482fbf98af9a5c6e20c99c5b251053492eba0b310d36")&&
                ticks(params,"fanning_intro")>0&&clips.has("fanning_reload_loop"))return "gate_chain";
        }
        return "";
    }
    static void applyAuthoredRounds(String spec,JsonObject data,JsonObject def,JsonObject meta,JsonObject client){
        var params=object(data.get("script_param"));
        int loop=ticks(params,"loop");
        boolean mode=spec.equals("tube_by_mode");
        def.add("ReloadTypes",JSON.toJsonTree(java.util.List.of("Iterative")));
        def.addProperty("PrepareTime",ticks(params,mode?"intro_right":"intro"));
        def.addProperty("PrepareEmptyTime",ticks(params,mode?"intro_right":spec.equals("gate_chain")?"intro":"intro_empty"));
        def.addProperty("PrepareLoadTime",0);
        def.addProperty("PrepareAmmoLoadTime",-1);
        def.addProperty("IterativeTime",loop);
        def.addProperty("IterativeAmmoLoadTime",loop-ticks(params,"loop_feed"));
        def.addProperty("IterativeLoadAmount",1);
        def.addProperty("FinishTime",ticks(params,"ending"));
        var a=object(client.get("Animation"));
        a.addProperty("Prepare",mode?"reload_intro_right":"reload_start");
        a.addProperty("Iterative",mode?"reload_loop_right":"reload_loop");
        a.addProperty("Finish",mode?"reload_end_right":"reload_end");
        client.add("Animation",a);
        meta.addProperty("sourceIterative",true);
        meta.addProperty("authoredRounds",spec);
        if(spec.equals("gate_chain"))meta.addProperty("sourceGateAlternateOpen",ticks(params,"fanning_intro"));
    }
    private static final java.util.Map<ItemStack,Boolean> openedEmpty=new java.util.WeakHashMap<>();
    public static String twinTubeClip(GunData gun,String state,String base){
        var m=PackBridge.weapon(gun.stack);if(m==null)return base;
        var internal=InternalReload.profile(gun);if(internal!=null)return InternalReload.clip(gun,internal,state,base);
        if(m.has("sourceTubeStages"))return TubeReload.clip(gun,state,base);
        String authored=str(m,"authoredRounds","");
        if(authored.startsWith("gate_"))
            return gateClip(authored,gun.selectedFireModeInfo().mode!=com.atsuishio.superbwarfare.data.gun.FireMode.SEMI,state,base);
        if(authored.equals("tube_by_mode")){
            String side=gun.selectedFireModeInfo().mode==com.atsuishio.superbwarfare.data.gun.FireMode.BURST?"left":"right";
            return switch(state){
                case "PREPARE","PREPARE_LOAD" -> "reload_intro_"+side;
                case "ITERATIVE","ITERATIVE_2" -> "reload_loop_"+side;
                case "FINISH" -> "reload_end_"+side;
                default -> base;
            };
        }
        if(authored.equals("first_and_last")){
            if("PREPARE".equals(state)||"PREPARE_LOAD".equals(state))openedEmpty.put(gun.stack,gun.ammo.get()==0);
            boolean empty=openedEmpty.getOrDefault(gun.stack,false);
            return switch(state){
                case "PREPARE","PREPARE_LOAD" -> empty?"reload_start_empty":"reload_start";
                case "ITERATIVE","ITERATIVE_2" -> !empty?"reload_loop":gun.ammo.get()==0?"reload_loop_start":
                        gun.ammo.get()>=gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.MAGAZINE)-1?"reload_loop_end":"reload_loop_empty";
                case "FINISH" -> empty?"reload_end_empty":"reload_end";
                default -> base;
            };
        }
        if(!m.has("twinTubeReload"))return base;
        int switchAt=m.getAsJsonObject("twinTubeReload").get("switchAt").getAsInt(), n=gun.ammo.get();
        return switch(state){
            case "PREPARE" -> n>=switchAt?"reload_intro_left":"reload_intro_right";
            case "ITERATIVE","ITERATIVE_2" -> n>=switchAt?"reload_loop_left":n==switchAt-1?"reload_loop_right_to_left":"reload_loop_right";
            case "FINISH" -> n>=switchAt?"reload_end_left":"reload_end_right";
            default -> base;
        };
    }
    static String gateClip(String profile,boolean alternate,String state,String base){
        if(!alternate)return base;
        return switch(state){
            case "PREPARE" -> "reload_start".equals(base)?"fanning_reload_start":base;
            case "ITERATIVE","ITERATIVE_2" -> profile.equals("gate_chain")&&"reload_loop".equals(base)?"fanning_reload_loop":base;
            case "FINISH" -> "reload_end".equals(base)?"fanning_reload_end":base;
            default -> base;
        };
    }
    public static int openingClock(GunData gun,GunProp<?,?> prop,int fallback,boolean render){
        if(prop==GunProp.PREPARE_LOAD_TIME||prop==GunProp.PREPARE_AMMO_LOAD_TIME)return TubeReload.prepareProperty(gun,prop,fallback);
        if(prop!=GunProp.PREPARE_TIME&&prop!=GunProp.PREPARE_EMPTY_TIME)return fallback;
        var m=PackBridge.weapon(gun.stack);
        if(m==null)return fallback;
        if(InternalReload.profile(gun)!=null&&render&&prop==GunProp.PREPARE_TIME&&InternalReload.wasEmpty(gun))
            return gun.get(GunProp.PREPARE_EMPTY_TIME);
        if(!str(m,"authoredRounds","").startsWith("gate_"))return fallback;
        if(m.has("sourceGateAlternateOpen")&&gun.selectedFireModeInfo().mode!=com.atsuishio.superbwarfare.data.gun.FireMode.SEMI)
            return m.get("sourceGateAlternateOpen").getAsInt();
        // Native GeoGunAnimationInstance asks for ordinary PREPARE_TIME even on an empty start.
        if(render&&prop==GunProp.PREPARE_TIME&&gun.ammo.get()==0){
            int empty=gun.get(GunProp.PREPARE_EMPTY_TIME);if(empty>0)return empty;
        }
        return fallback;
    }
    static boolean shotgun(PackCompiler c,Entry e,JsonObject data,JsonObject display) throws IOException {
        String script=str(data,"script",""), view=str(display,"state_machine","");
        if(script.isEmpty()||view.isEmpty())return false;
        var param=object(data.get("script_param"));for(String key:new String[]{"intro","intro_empty","loop","ending","intro_empty_feed","loop_feed"})if(ticks(param,key)<0)return false;
        if(ticks(param,"loop")<=0||ticks(param,"loop_feed")>ticks(param,"loop")||ticks(param,"intro_empty_feed")>ticks(param,"intro_empty"))return false;
        String logic=digest(c.find(e.pack(),resource(script,"data/%/scripts/",".lua"))), machine=digest(c.find(e.pack(),resource(view,"assets/%/scripts/",".lua")));
        boolean known=switch(logic){
            case "87f515a3af32ad94a110c387893b813effc8017c3a7b086c84e10c1e56a3cd36" -> machine.equals("a9cceac0fcade1ac7dd044d1548370448fa3cb2acbca68e2c264d65f1c5ab716");
            case "07729619eec55838a30c9499189cd97f5402808d2a222db33be5fcc582cd1f91" -> java.util.Set.of(
                "08b61e3ab2e85af60bf470a92b92dbbd0736f8f0262f87517bcebf30d5a47cec",
                "1b517bef08081e08ac3a49ece5e5c3284468d5c0eeb4194258ef2825ed7debb2").contains(machine);
            case "4877b79372494307ac3963f66a33a3ef55359e4d7dc08ed1d3548a923afc8824" -> java.util.Set.of("8688976397719e2d9bcd0e635f22dda2076876d0f014ea2ccac1f99402f32fe1","04ab7f9609ac3d7a9539c18d095b2426aaf0560ce97a82b8a2ca873deb5cf6df").contains(machine);
            default -> false;};
        if(!known)return false;
        var clips=object(c.read(e.pack(),resource(str(display,"animation",e.id()),"assets/%/animations/",".animation.json")).get("animations"));
        return clips.keySet().containsAll(java.util.Set.of("reload_intro","reload_intro_empty","reload_loop","reload_end"));
    }
    // No Lua is executed. Match both programs as well as their inputs and the clips they call.
    static boolean cylinderLoop(PackCompiler c,Entry e,JsonObject d,JsonObject view,JsonObject clips)throws IOException{
        var p=object(d.get("script_param"));if(!p.has("unload_time")||!clips.keySet().containsAll(java.util.Set.of("reload_intro","reload_loop","reload_end")))return false;
        int intro=ticks(p,"intro"),loop=ticks(p,"loop"),feed=ticks(p,"loop_feed"),unload=ticks(p,"unload_time");
        if(intro<1||loop<2||feed<1||feed>=loop||ticks(p,"ending")<1||unload<0||unload>intro||!p.has("unload_magazine")||!p.get("unload_magazine").isJsonPrimitive()||!p.getAsJsonPrimitive("unload_magazine").isBoolean())return false;
        double amount=num(p,"unload_amount",-1);if(amount!=Math.rint(amount)||amount < -1||amount>Integer.MAX_VALUE)return false;
        return digest(c.find(e.pack(),resource(str(d,"script",""),"data/%/scripts/",".lua"))).equals("14c39a8faa17b84a21f9af82bf7c7974396e68752572cb598963a679b5ec614c")&&digest(c.find(e.pack(),resource(str(view,"state_machine",""),"assets/%/scripts/",".lua"))).equals("4c5b578590b0addd6dce29dc629390d2c654de6283583aa1a52ea7a7cac06c4f");
    }
    static void cylinder(JsonObject d,JsonObject def,JsonObject meta,JsonObject client){var p=object(d.get("script_param"));int open=ticks(p,"intro"),loop=ticks(p,"loop");
        def.add("ReloadTypes",JSON.toJsonTree(java.util.List.of("Iterative")));def.addProperty("PrepareTime",open);def.addProperty("PrepareEmptyTime",open);def.addProperty("PrepareLoadTime",0);def.addProperty("PrepareAmmoLoadTime",-1);def.addProperty("IterativeTime",loop);def.addProperty("IterativeLoadAmount",1);def.addProperty("IterativeAmmoLoadTime",loop-ticks(p,"loop_feed"));def.addProperty("FinishTime",ticks(p,"ending"));
        var a=object(client.get("Animation"));a.addProperty("Prepare","reload_intro");a.addProperty("Iterative","reload_loop");a.addProperty("Finish","reload_end");meta.addProperty("sourceIterative",true);
        if(p.get("unload_magazine").getAsBoolean())meta.add("sourceUnload",obj("at",ticks(p,"unload_time"),"amount",(int)num(p,"unload_amount",-1)));
    }
    public static void onPreparation(ServerPlayer player,GunData gun){
        if(gun.reload.stage()!=1)return;var m=PackBridge.weapon(gun.stack);if(m==null||!m.has("sourceUnload"))return;var spec=m.getAsJsonObject("sourceUnload");int total=gun.get(com.atsuishio.superbwarfare.data.gun.GunProp.PREPARE_TIME);
        if(gun.reload.prepareTimer.get()!=Math.max(0,total-spec.get("at").getAsInt()))return;
        int amount=spec.get("amount").getAsInt(),held=gun.ammo.get();int n=amount<0?held:Math.min(held,amount);if(n<1)return;
        // SBW virtualAmmo is a reserve, not ammunition in the weapon. Never debit it on ejection.
        int returned=player.getAbilities().instabuild?n:Math.clamp(gun.selectedAmmoConsumer().withdraw(player,n),0,n);
        gun.ammo.set(held-returned);gun.cachedBackupAmmo=-1;gun.save();if(returned<n)dev.junran.gunworkshop.RoundLoading.stopAfterCurrentRound(gun);
    }
    static void tube(JsonObject data,JsonObject def,JsonObject meta,JsonObject client){
        var p=object(data.get("script_param")); int start=ticks(p,"intro"),empty=ticks(p,"intro_empty"),loop=ticks(p,"loop");
        def.add("ReloadTypes",JSON.toJsonTree(java.util.List.of("Iterative")));
        def.addProperty("PrepareTime",start);def.addProperty("PrepareLoadTime",empty);
        def.addProperty("PrepareAmmoLoadTime",Math.max(1,empty-ticks(p,"intro_empty_feed")));
        def.addProperty("IterativeTime",loop);def.addProperty("IterativeAmmoLoadTime",Math.max(1,loop-ticks(p,"loop_feed")));
        def.addProperty("FinishTime",ticks(p,"ending"));var a=object(client.get("Animation"));
        a.addProperty("Prepare","reload_intro");a.addProperty("PrepareLoad","reload_intro_empty");a.addProperty("Iterative","reload_loop");a.addProperty("Finish","reload_end");a.remove("ReloadNormal");a.remove("ReloadEmpty");meta.addProperty("sourceIterative",true);
    }
    static JsonObject sourceClock(PackCompiler c,Entry e,JsonObject data,JsonObject display,String sourceFeed) throws IOException {
        var meta=new JsonObject();var reload=object(data.get("reload"));
        if(!str(reload,"type","").equals("magazine") || "melee".equals(sourceFeed))return meta;
        String script=str(data,"script","");
        boolean extended=script.equals("tacz:xmag_reload_logic")&&XMAG.equals(digest(c.find(e.pack(),resource(script,"data/%/scripts/",".lua"))));
        if(script.equals("suffuse:qjb_201")&&"5f25d34f7866fa928d2c937d52a2a5e14c47adce1cbf727d5b58114f33755f46".equals(digest(c.find(e.pack(),resource(script,"data/%/scripts/",".lua")))))extended=true;
        if(!script.isEmpty()&&!extended){meta.addProperty("reloadDiagnostic","自定义逻辑未验证；保留卓越默认换弹");return meta;}
        var params=object(data.get("script_param"));var feed=object(reload.get("feed"));var cool=object(reload.get("cooldown"));
        var timings=new JsonObject();var totals=new JsonObject();
        // A single direct-loaded round with no separate chamber only ever uses the empty action.
        boolean emptyOnly=!extended && "direct".equals(sourceFeed)
            && num(data,"ammo_amount",0)==1 && "open_bolt".equals(str(data,"bolt",""))
            && array(data,"extended_mag_ammo_amount").isEmpty()
            && ((!feed.has("tactical")&&!cool.has("tactical")) || (num(feed,"tactical",-1)==0 && num(cool,"tactical",-1)==0));
        for(String mode:new String[]{"tactical","empty"}){
            if(emptyOnly&&mode.equals("tactical"))continue;
            var seats=new JsonArray();var ends=new JsonArray();
            for(int level=0;level<(extended?4:1);level++){
                String prefix=(mode.equals("tactical")?"reload":"empty")+(level==0?"":"_xmag_"+level);
                int at=extended?ticks(params,prefix+"_feed"):ticks(feed,mode);
                int until=extended?ticks(params,prefix+"_cooldown"):ticks(cool,mode);
                if(at<0 || until<1 || at>until){meta.addProperty("reloadDiagnostic","供弹/解锁时刻缺失或不合法；保留卓越默认换弹");return meta;}
                seats.add(Math.max(1,at));ends.add(until+1); // SBW completes at remaining == 1.
            }
            timings.add(mode,seats);totals.add(mode,ends);
        }
        meta.add("reloadFeedTicks",timings);meta.add("reloadTimerTotals",totals);
        String view=str(display,"state_machine","");
        if(extended && view.equals("tacz:glock_17_state_machine") && GLOCK_VIEW.equals(digest(c.find(e.pack(),resource(view,"assets/%/scripts/",".lua")))))
            meta.addProperty("useExtendedReloadClip",true);
        return meta;
    }
    static void applySource(JsonObject clock,JsonObject def,JsonObject meta){
        for(var e:clock.entrySet())meta.add(e.getKey(),e.getValue().deepCopy());
        if(!meta.has("reloadTimerTotals"))return;
        syncTimers(def,meta);
    }
    static void syncTimers(JsonObject def,JsonObject meta){
        var totals=meta.getAsJsonObject("reloadTimerTotals");def.addProperty("TacticalReload",totals.has("tactical"));
        if(totals.has("tactical"))def.add("NormalReloadTime",totals.get("tactical").deepCopy());
        def.add("EmptyReloadTime",totals.get("empty").deepCopy());
    }
    static int at(JsonObject w,String kind,String mode,int level){
        var a=w.getAsJsonObject(kind).getAsJsonArray(mode);
        return a.get(Math.clamp(level,0,a.size()-1)).getAsInt();
    }
    private static JsonObject clock(ItemStack s, boolean client){
        var imported=PackBridge.weapon(s);if(imported!=null)return imported;
        return (client?dev.junran.gunworkshop.studio.NativeReloadEvents.CLIENT:dev.junran.gunworkshop.studio.NativeReloadEvents.SERVER).get(s);
    }
    public static boolean hasClock(ItemStack s){
        var m=clock(s,true);return m!=null&&m.has("reloadFeedTicks");
    }
    public static boolean authored(ItemStack s,String clip){
        var m=clock(s,true);return clip!=null&&m!=null&&m.has("reloadFeedTicks")&&m.has("authoredReloads")&&m.getAsJsonArray("authoredReloads").contains(new JsonPrimitive(clip));
    }
    public static boolean authored(ItemStack s,String clip,boolean empty){
        var m=clock(s,true);if(m==null||clip==null)return false;
        if(m.has("branchClips"))return clip.equals(str(object(m.get("branchClips")),empty?"empty":"tactical",""));
        return authored(s,clip);
    }
    public static String levelClip(ItemStack stack,String base){var m=PackBridge.weapon(stack);if(m==null)return base;var a=InterruptedReload.clips(stack,m,base);return a.isEmpty()?base:a.get(Math.clamp(GunDataKt.magazineLevel(GunData.from(stack)),0,a.size()-1)).getAsString();}
    public static boolean extendedClip(ItemStack s){
        var m=PackBridge.weapon(s);return m!=null&&m.has("useExtendedReloadClip")&&GunDataKt.magazineLevel(GunData.from(s))>0;
    }
    public static boolean committed(ItemStack s){
        return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).contains(FED);
    }
    public static void reset(ItemStack s){
        if(committed(s))CustomData.update(DataComponents.CUSTOM_DATA,s,t->t.remove(FED));
    }
    public static void begin(ServerPlayer actor,GunData gun){
        reset(gun.stack);
        InterruptedReload.begin(actor,gun);
    }
    public static void unequip(ServerPlayer actor,GunData gun){
        if(gun.reload.time()>0||gun.reload.reloadStarter.shouldStart())InterruptedReload.unequip(actor,gun);
    }
    public static void finish(ItemStack stack){
        reset(stack);
        InterruptedReload.phase(stack,0);
    }
    public static void tick(ServerPlayer actor,GunData g){
        int remaining=g.reload.time();
        if(remaining<=1||!g.reloading())return; // On the final step SBW already owns the commit.
        var m=clock(g.stack,false);
        if(m==null||!m.has("reloadFeedTicks")||BoxMagazine.uses(actor,g)||committed(g.stack))return;
        m=InterruptedReload.activeClock(g.stack,m);
        String mode=g.reload.empty()?"empty":"tactical";int level=GunDataKt.magazineLevel(g);
        if(!m.getAsJsonObject("reloadFeedTicks").has(mode))return;
        int feed=at(m,"reloadFeedTicks",mode,level), expected=at(m,"reloadTimerTotals",mode,level)-1;
        int total=g.reload.totalTicks.get();
        int elapsed=total-remaining;
        if(MagazineReload.quick(g.stack)){
            var motion=ReloadMotion.read(g.stack);
            if(motion==null||motion.sourceSpan()<=0||motion.total()!=total||elapsed<motion.reach())return;
            elapsed+=motion.cut()-motion.reach();
            total=motion.base();
        }
        if((long)elapsed*expected<(long)feed*(total-1)){
            InterruptedReload.beforeFeed(g.stack,m,mode,level,(long)elapsed*expected,total-1);
            return;
        }
        var state=g.reload.state();
        g.reloadAmmo(actor,InternalReload.sharedChamber(g)||g.reload.normal()&&g.item.hasBulletInBarrel(g));
        g.reload.setState(state); // Native reloadAmmo also unlocks; hold the source's finishing window.
        InterruptedReload.fed(g.stack);
        CustomData.update(DataComponents.CUSTOM_DATA,g.stack,t->t.putBoolean(FED,true));
    }
}
