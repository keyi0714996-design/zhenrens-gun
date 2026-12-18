package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Separate, disableable packs can select known clips or opt in to a specific authoring recipe. */
final class AnimationExtensions {
    private record Rule(PackInput owner,String reload,Map<String,String> actions,JsonObject anchors,String digest){}
    private final Map<String,Rule> rules=new HashMap<>();
    private static final Set<String> ACTIONS=Set.of("Idle","Draw","Fire","ReloadEmpty","ReloadNormal","HoldOpen","Bolt","Sprint","PutAway","Edit");
    void read(PackCompiler c,List<PackInput> packs){
        Set<String> targets=new HashSet<>(),conflicts=new HashSet<>();
        for(var e:c.entries)if(e.kind().equals("guns"))targets.add(e.id());
        for(var p:packs){
            String file="data/"+p.ns+"/sbw_tacz/first_person.json";
            if(!p.names.contains(file))continue;
            var doc=p.obj(file);
            if(!new JsonPrimitive(1).equals(doc.get("version"))||!(doc.get("guns") instanceof JsonObject guns)){
                c.issue(p,file,"第一人称扩展格式无效；忽略");continue;
            }
            for(var e:guns.entrySet()){
                String id=e.getKey();
                if(!targets.contains(id)){c.issue(p,id,"找不到扩展目标枪；忽略");continue;}
                var cfg=object(e.getValue());var map=new LinkedHashMap<String,String>();
                String recipe=str(cfg,"reload","");
                boolean ok=(!cfg.has("reload")||Set.of("grouped_to_individual","authored").contains(recipe))&&
                    (!cfg.has("actions")||cfg.get("actions").isJsonObject())&&Set.of("reload","actions","anchors","source_sha256").containsAll(cfg.keySet());
                for(var a:object(cfg.get("actions")).entrySet()){
                    var v=a.getValue();if(!ACTIONS.contains(a.getKey())||!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isString()||v.getAsString().isBlank()){ok=false;break;}
                    map.put(a.getKey(),v.getAsString());
                }
                var anchors=object(cfg.get("anchors"));String digest=str(cfg,"source_sha256","");
                if(cfg.has("anchors")&&(!cfg.get("anchors").isJsonObject()||(anchors.size()==0)||!digest.matches("[0-9a-f]{64}")||!MotionDesk.validAnchors(anchors)))ok=false;
                if(cfg.has("source_sha256")&&!cfg.has("anchors"))ok=false;
                if(!ok||(recipe.isEmpty()&&map.isEmpty()&&(anchors.size()==0))){c.issue(p,id,"未知动作设置；沿用原包");continue;}
                if(conflicts.contains(id)||rules.containsKey(id)){
                    if(rules.containsKey(id))c.issue(rules.remove(id).owner,id,"多个扩展修改同一把枪；全部跳过");
                    conflicts.add(id);c.issue(p,id,"多个扩展修改同一把枪；全部跳过");continue;
                }
                rules.put(id,new Rule(p,recipe,map,anchors,digest));
            }
        }
    }
    void apply(PackCompiler c,PackCompiler.Entry e,JsonObject src,JsonObject dest,JsonObject mapping,JsonObject record,boolean loaderRig){
        Rule rule=rules.get(e.id());
        if(rule!=null&&!src.keySet().containsAll(rule.actions.values())){
            c.issue(rule.owner,e.id(),"指定片段不存在；保留原作");rule=null;
        }
        boolean reliable=loaderRig&&Collections.disjoint(src.keySet(),Set.of(LooseCylinder.OPEN,LooseCylinder.PRESS,LooseCylinder.CLOSE));
        boolean split=false; // Adapt authored motion only when an extension explicitly requests it.
        if(rule!=null&&rule.reload.equals("grouped_to_individual")){
            if(!reliable){c.issue(rule.owner,e.id(),"无法验证逐发骨架；沿用原作");return;}
            split=true;
        }
        if(loaderRig)LooseCylinder.readSequence(src,dest,record,split);
        if(split&&record.has("cylinderSequence"))record.addProperty("looseCylinder",true);
        if(rule==null)return;
        if(rule.reload.equals("grouped_to_individual")&&!record.has("looseCylinder")){c.issue(rule.owner,e.id(),"未能验证原换弹关键帧；保留原作");return;}
        rule.actions.forEach(mapping::addProperty);record.addProperty("firstPersonExtension",rule.owner.key);
        if(!(rule.anchors.size()==0)){
            if(rule.digest.equals(e.pack().digest))record.add("anchorDelta",rule.anchors.deepCopy());
            else c.issue(rule.owner,e.id(),"定位校正针对其他版本：未应用定位，请核对新原包");
        }
    }
}
