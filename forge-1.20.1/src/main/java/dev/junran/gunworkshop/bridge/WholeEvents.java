package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import dev.junran.gunworkshop.studio.ReloadEventPair;
import dev.junran.gunworkshop.studio.StudioFlow;
import java.util.*;
import java.io.IOException;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;

/** Per-branch, per-source-tier events. A scalar source clock is shared across capacity levels. */
public final class WholeEvents {
    public static boolean isKey(String k){return k.matches("whole\\.(empty|tactical)\\.[0-3]\\.(feed|unlock)");}
    public static JsonObject rows(JsonObject report){return object(report.get("wholeEvents"));}
    static void describe(JsonObject report,JsonObject clock,JsonObject meta,JsonObject client,JsonObject clips){
        if(!clock.has("reloadFeedTicks"))return;
        var rows=new JsonObject();var frames=StudioFlow.lengths(clips);var slots=object(client.get("Animation"));
        for(var branch:List.of("empty","tactical")){
            var seats=array(object(clock.get("reloadFeedTicks")),branch);var ends=array(object(clock.get("reloadTimerTotals")),branch);
            String base=str(slots,branch.equals("empty")?"ReloadEmpty":"ReloadNormal","");var variants=array(object(meta.get("levelReloadClips")),base);
            for(int i=0;i<seats.size();i++){
                String clip=variants.isEmpty()?base:variants.get(Math.min(i,variants.size()-1)).getAsString();
                if(variants.isEmpty()&&i>0&&clock.has("useExtendedReloadClip")&&clips.has(base+"_xmag"))clip=base+"_xmag";
                rows.add("whole."+branch+"."+i,obj("feed",seats.get(i),"unlock",ends.get(i).getAsInt()-1,"clip",clip,"frames",frames.getOrDefault(clip,0),"shared",seats.size()==1));
            }
        }
        report.add("wholeEvents",rows);
    }
    static void validate(Map<String,String> set,JsonObject report,String settlement,boolean external)throws IOException{
        Set<String> check=new HashSet<>();for(String k:set.keySet())if(isKey(k))check.add(k.substring(0,k.lastIndexOf('.')));
        for(String prefix:check){var row=object(rows(report).get(prefix));if((row.size()==0)||external||!settlement.equals("whole"))throw new IOException("当前枪没有可继承的这条整装事件或扩容档");
            ReloadEventPair.checked(value(set,prefix,row,"feed"),value(set,prefix,row,"unlock"));}
    }
    private static int value(Map<String,String> set,String prefix,JsonObject row,String event)throws IOException{
        return MechanismRules.integer(set.getOrDefault(prefix+"."+event,row.get(event).getAsString()),1,72000);
    }
    static void apply(Map<String,String> set,JsonObject def,JsonObject meta){boolean edited=false;
        for(var e:set.entrySet())if(isKey(e.getKey())){String[] p=e.getKey().split("\\.");boolean unlock=p[3].equals("unlock");var a=meta.getAsJsonObject(unlock?"reloadTimerTotals":"reloadFeedTicks").getAsJsonArray(p[1]);a.set(Integer.parseInt(p[2]),new JsonPrimitive(Integer.parseInt(e.getValue())+(unlock?1:0)));edited=true;}
        if(edited)ImportedReload.syncTimers(def,meta);
    }
}
