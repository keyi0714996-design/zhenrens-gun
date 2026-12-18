package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** A gun contributes the base length and cooldown; the active end contributes its own shape and strike. */
final class PortedMelee {
    static int ticks(double seconds){return (int)net.minecraft.util.Mth.clamp(Math.round(20*seconds),0,1200);}
    static JsonObject shape(JsonObject end){double angle=net.minecraft.util.Mth.clamp(num(end,"range_angle",30),1,180);
        return obj("Type","Cone","Range",Math.max(0,num(end,"distance",1)),"Angle",angle,"Pitch",angle,"Occlusion",true);}
    static JsonObject action(JsonObject end,List<String> candidates,boolean part){
        return obj("Animation",candidates.stream().map(n->"animation.workshop."+n).toList(),"HitTime",ticks(num(end,"prep",.1)),"Hitbox",shape(end),"Knockback",num(end,"knockback",part?0:.2),"Falloff",0);
    }
    static void gun(PackCompiler c,Entry e,JsonObject d,JsonObject display,JsonObject def,JsonObject meta)throws IOException{
        var root=object(d.get("melee"));def.addProperty("MeleeDuration",Math.max(1,ticks(num(root,"cooldown",1))));
        def.addProperty("MeleeRange",Math.max(0,num(root,"distance",1)));def.addProperty("MeleeHeadshot",1);def.addProperty("MeleeLegshot",1);
        var end=object(root.get("default"));if(!root.has("default")||!root.get("default").isJsonObject()){def.addProperty("MeleeDamage",0);meta.addProperty("meleeSource","attachment_only");return;}
        String kind=str(end,"animation_type","melee_push").equals("melee_stock")?"melee_stock":"melee_push";
        meta.addProperty("meleeSource",kind);def.addProperty("MeleeDamage",Math.max(0,num(end,"damage",0)));
        var bound=str(object(object(meta.get("meleeBindings")).get(kind)),"clip",kind);var candidates=new LinkedHashSet<>(List.of(bound,kind,kind+"_1","workshop_bash"));var act=action(end,new ArrayList<>(candidates),false);act.addProperty("Duration",Math.max(1,ticks(num(root,"cooldown",1)+num(end,"cooldown",0))));
        String swing=c.actionSound(e.pack(),str(object(display.get("sounds")),kind,""),meta);if(!swing.isEmpty())act.addProperty("Swing",swing);
        def.add("MeleeActions",JSON.toJsonTree(List.of(act)));
    }
    static void attachment(String slot,JsonObject end,JsonObject def,JsonArray mods){
        if((end.size()==0)||!(slot.equals("Muzzle")||slot.equals("Stock")))return;
        var effects=new JsonArray();for(var el:array(end,"effects")){var f=object(el);String id=str(f,"id","");int time=ticks(num(f,"time",0));if(!id.isBlank()&&time>0)effects.add(obj("Type","superbwarfare:potion","Extra",id,"Duration",time,"Amplifier",Math.max(0,(int)num(f,"amplifier",0))));}
        var acts=new JsonArray();int count=slot.equals("Muzzle")?3:1;
        for(int i=1;i<=count;i++){var act=action(end,slot.equals("Muzzle")?List.of("melee_bayonet_"+i,"melee_bayonet","melee_bayonet_1","workshop_bash"):List.of("melee_stock","melee_stock_1","workshop_bash"),true);if(!effects.isEmpty())act.add("Effects",effects);acts.add(act);}
        var ov=obj("MeleeDamage",Math.max(0,num(end,"damage",0)),"MeleeActions",acts);def.add("Override",ov);int extra=ticks(num(end,"cooldown",0));if(extra>0)mods.add(obj("Prop","MeleeDuration","Op","Add","Value",extra));
    }
}
