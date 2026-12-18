package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;

/** Model candidates describe geometry. Only the settlement recipe may change the reload clock. */
final class MechanismRules {
    record Rule(PackInput owner,String digest,SortedMap<String,String> fields){}
    final Map<String,Rule> byGun=new HashMap<>();
    void read(PackCompiler c,List<PackInput> packs){Set<String> conflicts=new HashSet<>();var ids=new HashSet<String>();for(var e:c.entries)if(e.kind().equals("guns"))ids.add(e.id());
        for(var p:packs){String file=MechanismDesk.path(p.ns);if(!p.names.contains(file))continue;var root=p.obj(file);if(!new JsonPrimitive(1).equals(root.get("version"))||!(root.get("guns") instanceof JsonObject guns)){c.issue(p,file,"机制扩展版本或清单无效");continue;}
            for(var e:guns.entrySet())try{String id=e.getKey();var v=object(e.getValue());if(!ids.contains(id)||!v.keySet().equals(Set.of("source_sha256","set"))||!(v.get("set") instanceof JsonObject fields)||(fields.size()==0)||!str(v,"source_sha256","").matches("[0-9a-f]{64}"))throw new IOException("目标、指纹或字段无效");var rule=new Rule(p,str(v,"source_sha256",""),MechanismDesk.values(fields));if(conflicts.contains(id)||byGun.containsKey(id)){var old=byGun.remove(id);if(old!=null)c.issue(old.owner,id,"机制扩展冲突，全部忽略");conflicts.add(id);throw new IOException("机制扩展冲突，全部忽略");}byGun.put(id,rule);}catch(IOException bad){c.issue(p,e.getKey(),bad.getMessage());}}
    }
    static boolean plainClip(String key){return Set.of("Prepare","Iterative","Finish").contains(key);}
    static boolean timed(String key){return Set.of("openTicks","loopTicks","seatTick","closeTicks").contains(key);}
    static int integer(String s,int min,int max)throws IOException{try{int i=Integer.parseInt(s);if(i>=min&&i<=max)return i;}catch(NumberFormatException ignored){}throw new IOException("请输入 "+min+" 到 "+max+" 的整数");}
    static String field(Map<String,String> set,JsonObject base,String key){return set.getOrDefault(key,str(base,key,""));}
    static void validate(Map<String,String> set,JsonObject report)throws IOException{
        var base=object(report.get("auto"));if(set.keySet().stream().anyMatch(k->!MechanismDesk.FIELDS.contains(k)&&!WholeEvents.isKey(k)))throw new IOException("未知的机制字段");for(var e:set.entrySet()){String k=e.getKey(),v=e.getValue();if(v==null||v.isBlank()||v.length()>256)throw new IOException("覆盖值不能为空");if(MechanismDesk.OPTIONS.containsKey(k)&&!MechanismDesk.OPTIONS.get(k).contains(v))throw new IOException("未知选项："+v);if(k.equals("capacity"))integer(v,1,512);if(timed(k))integer(v,1,1200);if(plainClip(k)&&!array(report,"clips").contains(new JsonPrimitive(v)))throw new IOException("没有这段原动画："+v);}
        String supply=field(set,base,"supply"),settle=field(set,base,"settlement");boolean external=supply.equals("inventory")||supply.equals("none");
        WholeEvents.validate(set,report,settle,external);
        if(set.containsKey("supply")&&supply.equals("box")&&str(report,"boxBone","").isEmpty())throw new IOException("未找到可拆弹匣的模型根节点");
        if(external&&(set.containsKey("capacity")||set.containsKey("settlement")))throw new IOException("直接供给或免弹药时没有弹仓；请恢复容量和装填结算的继承");
        boolean phaseEdit=set.keySet().stream().anyMatch(k->timed(k)||plainClip(k));
        if((phaseEdit||set.containsKey("settlement"))&&settle.equals("individual")&&supply.equals("box"))throw new IOException("逐发结算不能交给实体弹匣，请先选枪内供给");
        if(set.containsKey("supply")&&supply.equals("box")&&settle.equals("individual"))throw new IOException("实体弹匣需要整组结算");
        if(phaseEdit&&(external||!settle.equals("individual")))throw new IOException("阶段片段及入弹时刻只用于逐发结算");
        if(!external&&settle.equals("individual")&&set.containsKey("settlement")&&!"individual".equals(str(base,"settlement",""))){for(String slot:List.of("Prepare","Iterative","Finish"))if(field(set,base,slot).isEmpty())throw new IOException("请选择起段、循环、收尾三段原动画");}
        if(report.has("unloadTick")&&set.containsKey("openTicks")&&integer(set.get("openTicks"),1,1200)<=report.get("unloadTick").getAsInt())throw new IOException("起段必须覆盖原作退弹事件");
        if(!external&&settle.equals("individual")&&phaseEdit){int loop=integer(field(set,base,"loopTicks"),1,1200),seat=integer(field(set,base,"seatTick"),1,1200);if(loop<2||seat>=loop)throw new IOException("入弹点必须早于循环结束");}
    }
    Map<String,String> select(PackCompiler c,Entry e,JsonObject report){var r=byGun.get(e.id());if(r==null)return Map.of();try{if(!r.digest.equals(str(report,"fingerprint","")))throw new IOException("原包/外部来源版本已变，未采用机制覆盖");validate(r.fields,report);report.addProperty("extension",r.owner.key);return r.fields;}catch(IOException ex){c.issue(r.owner,e.id(),ex.getMessage());report.addProperty("warning",ex.getMessage());return Map.of();}}
    static String fingerprint(PackCompiler c,Entry e,JsonObject d,JsonObject display){var idx=e.pack().obj(e.file());var inputs=new TreeSet<String>();inputs.add(e.pack().digest);for(String path:List.of(resource(str(idx,"data",e.id()+"_data"),"data/%/data/guns/",".json"),resource(str(idx,"display",e.id()+"_display"),"assets/%/display/guns/",".json"),resource(str(display,"model",""),"assets/%/geo_models/",".json"),resource(str(display,"animation",e.id()),"assets/%/animations/",".animation.json"),resource(str(display,"animation",e.id()),"assets/%/animations/",".gltf"),resource(str(display,"default_animation",""),"assets/%/animations/",".animation.json"),resource(str(d,"script",""),"data/%/scripts/",".lua"),resource(str(display,"state_machine",""),"assets/%/scripts/",".lua"))){var ref=c.find(e.pack(),path);if(ref!=null)inputs.add(ref.source().digest);}if(inputs.size()==1)return inputs.first();try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(String.join("/",inputs).getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException ex){throw new AssertionError(ex);}}
    static void applyFlow(Map<String,String> set,JsonObject report,JsonObject def,JsonObject meta,JsonObject client){var base=object(report.get("auto"));var a=object(client.get("Animation"));String supply=field(set,base,"supply"),mode=field(set,base,"settlement");boolean external=Set.of("inventory","none").contains(supply);
        if(external){def.addProperty("Magazine",0);def.addProperty("HasBarrelBullet",false);def.add("ReloadTypes",new JsonArray());if(supply.equals("none"))def.addProperty("AmmoCostPerShoot",0);}
        boolean changedMode=set.containsKey("settlement")&&!mode.equals(str(base,"settlement",""));
        if(external||changedMode){for(String k:List.of("reloadFeedTicks","reloadTimerTotals","sourceIterative","sourceUnload"))meta.remove(k);if(!external)def.add("ReloadTypes",JSON.toJsonTree(List.of(mode.equals("individual")?"Iterative":"Magazine")));}
        if(!external&&mode.equals("individual")){
            if(set.containsKey("settlement")&&!str(base,"settlement","").equals("individual")){def.addProperty("PrepareLoadTime",0);def.addProperty("PrepareAmmoLoadTime",-1);def.addProperty("IterativeLoadAmount",1);}
            if(changedMode||set.keySet().stream().anyMatch(MechanismRules::timed)){
                int op=Integer.parseInt(field(set,base,"openTicks")),loop=Integer.parseInt(field(set,base,"loopTicks")),seat=Integer.parseInt(field(set,base,"seatTick"));if(set.containsKey("openTicks")||!def.has("PrepareTime")){def.addProperty("PrepareTime",op);def.addProperty("PrepareEmptyTime",op);}def.addProperty("IterativeTime",loop);def.addProperty("IterativeAmmoLoadTime",Math.max(1,loop-seat));def.addProperty("FinishTime",Integer.parseInt(field(set,base,"closeTicks")));}
            for(String slot:List.of("Prepare","Iterative","Finish")){String clip=field(set,base,slot);if(!clip.isEmpty()&&(set.containsKey(slot)||set.containsKey("settlement")&&!a.has(slot)))a.addProperty(slot,clip);}
        }
        WholeEvents.apply(set,def,meta);
        if(!set.isEmpty())report.add("applied",JSON.toJsonTree(set));
    }
}
