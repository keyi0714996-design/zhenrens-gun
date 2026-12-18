package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunDataKt;
import com.google.gson.*;
import dev.junran.gunworkshop.ReloadMotion;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.obj;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Import the same motion landmarks as art/reload_marks.py, including animated parent groups. */
public final class ImportedMagazineMotion {
    private static final String KEY="tacticalMotion";
    private record Point(double time,double depth,double travel){}

    static void index(JsonObject meta,JsonObject live,JsonObject clips,Map<String,JsonObject> rig){
        if(meta.has("sourceNoReload")||!"box".equals(str(meta,"feed",""))||
                !"detachable_magazine".equals(str(meta,"reloadMethod","")))return;
        var chain=new LinkedHashSet<String>();
        String bone=str(meta,"magBone","");
        while(!bone.isBlank()&&rig.containsKey(bone)&&chain.add(bone)){
            bone=str(rig.get(bone),"parent","");
            if(!bone.toLowerCase(Locale.ROOT).matches(".*(mag|clip|shell).*"))break;
        }
        var marks=new JsonObject();
        for(var entry:WholeEvents.rows(live).entrySet()){
            var row=object(entry.getValue());
            String name=str(row,"clip","");
            var clip=object(clips.get(name));
            double length=num(clip,"animation_length",0),unlock=num(row,"unlock",0);
            if(length<=0||length>3600||unlock<4||!array(meta,"authoredReloads").contains(new JsonPrimitive(name)))continue;
            var tracks=object(clip.get("bones"));
            for(String node:chain){
                var track=object(object(tracks.get(node)).get("position"));
                var mark=landmarks(track,length);
                if(mark==null)continue;
                // TaCZ's tactical branch means non-empty, not a held key. Index both branches
                // independently, and never steal a clip from a different capacity tier.
                if(mark[0]*20>=num(row,"feed",0)||mark[1]*20>=unlock)break;
                marks.add(entry.getKey(),obj("clip",name,"bone",node,"pickup",mark[0],"seat",mark[1],"length",length));
                break;
            }
        }
        if(!(marks.size()==0)){meta.add(KEY,marks);live.add(KEY,marks);}
    }

    private static double[] landmarks(JsonObject keys,double length){
        if(keys.size()<3)return null;
        var points=new ArrayList<Point>();
        double depth=0,travel=0;
        for(var entry:keys.entrySet()){
            double time;
            try{time=Double.parseDouble(entry.getKey());}catch(NumberFormatException ex){return null;}
            if(!Double.isFinite(time)||time<0||time>length+.001)return null;
            var value=entry.getValue();
            if(value.isJsonObject()){
                var k=value.getAsJsonObject();value=k.get(k.has("post")?"post":"pre");
            }
            if(value==null||!value.isJsonArray()||value.getAsJsonArray().size()!=3)return null;
            var xyz=value.getAsJsonArray();double distance=0;
            for(var axis:xyz){
                if(!axis.isJsonPrimitive()||!axis.getAsJsonPrimitive().isNumber())return null;
                double n=axis.getAsDouble();distance+=n*n;
            }
            if(!Double.isFinite(distance))return null;
            var p=new Point(time,-xyz.get(1).getAsDouble(),distance);
            points.add(p);
            if(time>0&&time<length*.82){depth=Math.max(depth,p.depth);travel=Math.max(travel,distance);}
        }
        if(travel<4)return null;
        double pickup=0,seat=Double.POSITIVE_INFINITY;
        for(var p:points)if(p.time<length*.82&&(depth>4?p.depth>=depth-.15:p.travel>=travel*.99))
            pickup=Math.max(pickup,p.time);
        for(var p:points)if(p.time>pickup&&p.travel<.12)seat=Math.min(seat,p.time);
        return pickup>=.15&&seat>pickup+.05&&seat<length?new double[]{pickup,seat}:null;
    }

    public static ReloadMotion.Mark find(GunData data,int base){
        var meta=PackBridge.weapon(data.stack);
        if(meta==null||!meta.has(KEY))return null;
        String branch=data.reload.empty()?"empty":"tactical";
        var totals=array(object(meta.get("reloadTimerTotals")),branch);
        if(totals.isEmpty())return null;
        int level=net.minecraft.util.Mth.clamp(GunDataKt.magazineLevel(data),0,totals.size()-1);
        var mark=object(object(meta.get(KEY)).get("whole."+branch+"."+level));
        if((mark.size()==0))return null;
        float rate=20f*(base-1)/(totals.get(level).getAsInt()-1);
        return new ReloadMotion.Mark(str(mark,"clip",""),mark.get("pickup").getAsFloat()*rate,
                mark.get("seat").getAsFloat()*rate,mark.get("length").getAsFloat()*rate);
    }
}
