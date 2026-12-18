package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** Extract a repeating hand stroke from an authored cylinder exchange. Decline unknown rigs. */
final class LooseCylinder {
    static final String OPEN="workshop.round.open", PRESS="workshop.round.press", CLOSE="workshop.round.close";
    record Landmarks(double ready,double seat,double peel,double end){}
    static int ticks(double seconds){return Math.max(1,(int)Math.round(seconds*20));}
    static Landmarks landmarks(JsonObject clip){
        var b=object(clip.get("bones"));if(!b.has("mag_and_hand")||!b.has("mab")||!b.has("reloader")||!b.has("lefthand"))return null;
        for(int i=1;i<=6;i++)if(!b.has("bullet_"+i)) return null;
        double ready=-1,seat=-1,peel=-1,end=num(clip,"animation_length",0);
        for(var e:object(clip.get("sound_effects")).entrySet())if(str(object(e.getValue()),"effect","").contains("/bullet_in"))ready=Double.parseDouble(e.getKey());
        for(var e:object(object(b.get("bullets")).get("scale")).entrySet()){
            var v=object(e.getValue()); if(v.has("pre")&&v.has("post")&&v.getAsJsonArray("pre").get(0).getAsDouble()==0&&v.getAsJsonArray("post").get(0).getAsDouble()==1)seat=Double.parseDouble(e.getKey());}
        for(var e:object(object(b.get("reloader")).get("scale")).entrySet()){
            var v=object(e.getValue());if(v.has("pre")&&v.has("post")&&v.getAsJsonArray("pre").get(0).getAsDouble()==1&&v.getAsJsonArray("post").get(0).getAsDouble()==0)peel=Double.parseDouble(e.getKey());}
        return 0<ready&&ready<seat&&seat<peel&&peel<end&&end<30?new Landmarks(ready,seat,peel,end):null;
    }
    static JsonElement vector(JsonElement key,String side){if(!key.isJsonObject())return key;var k=key.getAsJsonObject();return k.has(side)?k.get(side):k.has("post")?k.get("post"):k.get("pre");}
    static JsonElement at(NavigableMap<Double,JsonElement> keys,double t){
        var a=keys.floorEntry(t);var b=keys.ceilingEntry(t);if(a==null)return vector(b.getValue(),"pre");if(b==null||a.getKey().equals(b.getKey()))return vector(a.getValue(),"post");
        var v=vector(a.getValue(),"post").getAsJsonArray();var w=vector(b.getValue(),"pre").getAsJsonArray();var out=new JsonArray();double h=(t-a.getKey())/(b.getKey()-a.getKey());for(int i=0;i<3;i++)out.add(v.get(i).getAsDouble()*(1-h)+w.get(i).getAsDouble()*h);return out;
    }
    static String key(double t){return String.format(Locale.ROOT,"%.5f",t);}
    static JsonElement slice(JsonElement channel,double[][] knots,boolean bridge){
        if(!channel.isJsonObject())return channel.deepCopy();var keys=new TreeMap<Double,JsonElement>();for(var e:channel.getAsJsonObject().entrySet())keys.put(Double.valueOf(e.getKey()),e.getValue());if(keys.isEmpty())return channel.deepCopy();var out=new JsonObject();
        for(int i=1;i<knots.length;i++){double[] l=knots[i-1],r=knots[i];out.add(key(l[0]),at(keys,l[1]).deepCopy());
            if(!(bridge&&i==1))for(var e:keys.subMap(Math.min(l[1],r[1]),false,Math.max(l[1],r[1]),false).entrySet()){
                double time=l[0]+(r[0]-l[0])*(e.getKey()-l[1])/(r[1]-l[1]);out.add(key(time),r[1]<l[1]?vector(e.getValue(),"post").deepCopy():e.getValue().deepCopy());}
            out.add(key(r[0]),at(keys,r[1]).deepCopy());}return out;
    }
    static JsonObject clip(JsonObject src,double[][] knots,int mode){var bones=new JsonObject();
        for(var e:object(src.get("bones")).entrySet()){
            String n=e.getKey();if(n.equals("bullets")||n.matches("bullet_[1-6]")||n.equals("bullets2")||n.equals("reloader"))continue;
            var channels=new JsonObject();for(var k:object(e.getValue()).entrySet())channels.add(k.getKey(),slice(k.getValue(),knots,mode==2));bones.add(n,channels);}
        var sounds=new JsonObject();for(var e:object(src.get("sound_effects")).entrySet()){
            String sound=str(object(e.getValue()),"effect","");double t=Double.parseDouble(e.getKey());double[][] k=knots;
            if(mode==0&&t<k[1][1]&&!sound.contains("bullet_out"))sounds.add(key(t),e.getValue());
            if(mode==1&&sound.contains("/bullet_in"))sounds.add(key(k[1][0]),e.getValue());
            if(mode==2&&sound.contains("/mag_in"))sounds.add(key(Math.max(.02,k[1][0]+t-k[1][1])),e.getValue());}
        return obj("animation_length",knots[knots.length-1][0],"bones",bones,"sound_effects",sounds);
    }
    static void readSequence(JsonObject src,JsonObject dest,JsonObject record,boolean generate){
        if(!"pistol".equals(str(record,"type","")))return;
        try{var tac=object(src.get("reload_tactical"));var empty=object(src.get("reload_empty"));var t=landmarks(tac);var e=landmarks(empty);if(t==null||e==null)return;
            int open=ticks(t.ready),push=Math.max(3,ticks(t.seat-t.ready)),back=Math.max(3,push),release=Math.max(3,ticks(t.peel-t.seat)),close=release+ticks(t.end-t.peel);
            if(generate){var intro=clip(tac,new double[][]{{0,0},{open/20.,t.ready}},0);var loop=clip(tac,new double[][]{{0,t.ready},{push/20.,t.seat},{(push+back)/20.,t.ready}},1);var exit=clip(tac,new double[][]{{0,t.ready},{release/20.,t.peel},{close/20.,t.end}},2);
            dest.add(OPEN,intro);dest.add(PRESS,loop);dest.add(CLOSE,exit);}
            var info=obj("open",open,"press",push+back,"remaining",back,"close",close);
            for(var mode:List.of("empty","tactical")){var l=mode.equals("empty")?e:t;var clip=mode.equals("empty")?empty:tac;var sounds=new JsonObject();for(var cue:object(clip.get("sound_effects")).entrySet())sounds.addProperty(Integer.toString(ticks(Double.parseDouble(cue.getKey()))),str(object(cue.getValue()),"effect",""));info.add(mode,obj("duration",(int)Math.ceil(l.end*20),"seat",ticks(l.seat),"sounds",sounds));}
            record.add("cylinderSequence",info);
        }catch(IllegalArgumentException|IllegalStateException|UnsupportedOperationException|NullPointerException|IndexOutOfBoundsException unsupported){record.addProperty("cylinderDiagnostic","无法可靠分段，保留作者原动画");}
    }
}
