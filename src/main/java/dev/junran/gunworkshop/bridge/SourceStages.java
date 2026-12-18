package dev.junran.gunworkshop.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import static dev.junran.gunworkshop.bridge.ImportedReload.ticks;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Conservative fallback for empty SBW slots. Only inspect source text; never evaluate it. */
final class SourceStages {
    private static final Pattern CONSTANTS = Pattern.compile(
        "local\\s+CONFIG\\s*=\\s*\\{\\s*intro\\s*=\\s*(\\d{1,4}),\\s*loop\\s*=\\s*(\\d{1,4}),"
        +"\\s*ending\\s*=\\s*(\\d{1,4}),\\s*loop_feed\\s*=\\s*(\\d{1,4})\\s*,?\\s*}");

    static JsonObject discover(PackCompiler c, Entry e, JsonObject data, JsonObject display,
                               JsonObject clips, JsonObject slots) throws IOException {
        int capacity=(int)num(data,"ammo_amount",0);
        if(capacity<2 || !str(object(data.get("reload")),"type","").equals("magazine"))return null;
        for(String k:List.of("ReloadNormal","ReloadEmpty","Prepare","PrepareLoad","Iterative","Finish"))
            if(!str(slots,k,"").isBlank())return null;
        boolean numbered=clips.has("reload_tactical_into");
        String open=numbered?"reload_tactical_into":clips.has("reload_start")?"reload_start":"reload_intro";
        String loop=numbered?"reload_tactical_loop":"reload_loop";
        String end=numbered?"reload_tactical_end":"reload_end";
        if(!clips.keySet().containsAll(List.of(open,loop,end)))return null;
        String logic=ImportedFireControl.script(c,e,str(data,"script",""),"data/%/scripts/");
        String view=ImportedFireControl.script(c,e,str(display,"state_machine",""),"assets/%/scripts/");
        if(!logic.contains("function M.start_reload(api)") ||
           !(logic.contains("api:putAmmoInMagazine(1)")||logic.contains("api:putAmmoInMagazine(magazine_rounds)")))return null;
        for(String clip:List.of(open,loop,end))if(!plays(view,clip))return null;
        var p=object(data.get("script_param"));
        String suffix=numbered?"_tactical":"";
        int start=ticks(p,"intro"+suffix),duration=ticks(p,"loop"+suffix);
        int seat=ticks(p,"loop"+suffix+"_feed"),finish=ticks(p,"ending"+suffix);
        var plan=obj("kind","source_stages","open",open,"loop",loop,"finish",end);
        if(logic.contains("CONFIG.loop_feed")){
            var constants=CONSTANTS.matcher(logic);
            if(numbered||!constants.find()||!logic.contains("CONFIG.intro")||!logic.contains("CONFIG.ending"))return null;
            start=Integer.parseInt(constants.group(1));duration=Integer.parseInt(constants.group(2));
            finish=Integer.parseInt(constants.group(3));seat=Integer.parseInt(constants.group(4));
            plan.addProperty("timingSource","script_constants");
        }else if(!logic.contains("param.loop"+suffix+"_feed"))return null;
        if(!valid(start,duration,seat,finish))return null;
        plan.addProperty("openTicks",start);plan.addProperty("loopTicks",duration);
        plan.addProperty("seatTick",seat);plan.addProperty("closeTicks",finish);
        plan.addProperty("emptyOpenTime",start);
        if(numbered){
            if(!emptyBranch(plan,p,clips,view,capacity))return null;
        }else if(clips.has("reload_start_empty")||p.has("intro_empty")){
            int empty=ticks(p,"intro_empty");
            if(empty<1||empty>1200||!clips.has("reload_start_empty")||!plays(view,"reload_start_empty"))return null;
            plan.addProperty("openEmpty","reload_start_empty");
            plan.addProperty("emptyOpenTime",empty);
        }
        if(p.has("clip_load")||p.has("fanning_intro"))plan.addProperty("extraBranches",true);
        return plan;
    }

    private static boolean plays(String view,String name){
        return view.contains("runAnimation(\""+name+"\"")||view.contains("runAnimation('"+name+"'");
    }
    private static boolean valid(int intro,int loop,int seat,int finish){
        return intro>0&&intro<=1200&&seat>0&&seat<loop&&loop<=1200&&finish>0&&finish<=1200;
    }
    private static boolean emptyBranch(JsonObject plan,JsonObject p,JsonObject clips,String view,int capacity){
        int start=ticks(p,"intro_empty"),loop=ticks(p,"loop_empty"),seat=ticks(p,"loop_empty_feed"),end=ticks(p,"ending_empty");
        if(capacity>128||!valid(start,loop,seat,end)||!view.contains("\"reload_empty_loop\" .. tostring("))return false;
        for(String name:List.of("reload_empty_into","reload_empty_end"))if(!clips.has(name)||!plays(view,name))return false;
        var loops=new JsonArray();
        for(int n=1;n<=capacity;n++){
            String name="reload_empty_loop"+n;
            if(!clips.has(name))return false;
            loops.add(name);
        }
        plan.addProperty("openEmpty","reload_empty_into");plan.addProperty("finishEmpty","reload_empty_end");
        plan.addProperty("emptyOpenTime",start);plan.addProperty("emptyFinishTime",end);
        plan.addProperty("emptyLoopTime",loop);plan.addProperty("emptyLoopSeat",loop-seat);
        plan.add("emptyLoops",loops);
        return true;
    }
}
