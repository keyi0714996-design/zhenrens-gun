package dev.junran.gunworkshop.bridge;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** Convert TaCZ slot-adapter indexes into native mountable scope hosts. */
public final class ImportedScopeAdapters {
    private static final String RULES = "sourceAdapterScopes";
    private static final String DIRECT = "sourceAdapterOnlyScopes";
    final Map<String,List<String>> topByAdapter = new HashMap<>();
    private final PackCompiler c;

    ImportedScopeAdapters(PackCompiler c) { this.c = c; }

    void make(Entry e) throws IOException {
        var p=e.pack();
        var idx=p.obj(e.file());
        if (!"scope".equals(str(idx,"slot",""))) {
            c.issue(p,e.id(),"槽位转接座暂不支持："+str(idx,"slot",""));
            return;
        }
        String dataPath=resource(str(idx,"data",""),"data/%/data/slot_adapters/",".json");
        var data=c.find(p,dataPath);
        var display=c.read(p,resource(str(idx,"display",""),"assets/%/display/slot_adapters/",".json"));
        String modelId=str(display,"model",""), textureId=str(display,"texture","");
        var geo=c.read(p,resource(modelId,"assets/%/geo_models/",".json")).deepCopy();
        var geometries=array(geo,"minecraft:geometry");
        var offset=array(display,"mount_offset");
        if (data==null || !data.source().json(data.file()).isJsonObject()
                || geometries.size()!=1 || offset.size()!=3
                || offset.asList().stream().anyMatch(v->!v.isJsonPrimitive()||!v.getAsJsonPrimitive().isNumber()||!(Math.abs(v.getAsDouble())<=64))
                || c.find(p,resource(textureId,"assets/%/textures/",".png"))==null) {
            c.issue(p,e.id(),"转接座缺少定义、模型、纹理或有效挂点");
            return;
        }
        var group=object(geometries.get(0));
        var bones=array(group,"bones");
        if (bones.isEmpty() || WorkshopImport.bones(geo).containsKey("scope_pos")) {
            c.issue(p,e.id(),"转接座模型骨骼缺失或挂点冲突");
            return;
        }
        var faces=c.attachmentsFor.expand(array(idx,"allowed_attachments"),false);
        var allowed=new TreeSet<String>();
        for (String id:faces) {
            var target=c.attachment.get(id);
            if (target==null || !c.acceptedAttachments.contains(target.key())) {
                c.issue(p,e.id(),"转接座上层白名单缺失："+id);
            } else if ("scope".equals(str(target.pack().obj(target.file()),"type",""))) {
                allowed.add(NS+":"+target.key());
            }
        }
        if (allowed.isEmpty()) {
            c.issue(p,e.id(),"转接座没有可解析的上层瞄具");
            return;
        }
        // A root locator keeps the offset relative to the attachment origin.
        // Both model renderers translate the authored Y-up Bedrock pivot into render space.
        bones.add(obj("name","scope_pos","pivot",offset.deepCopy()));
        String geometry="workshop_models/ported/"+e.key()+".geo.json";
        c.text("assets/"+NS+"/"+geometry,geo);
        String texture=c.asset(p,textureId,"assets/%/textures/",".png","textures/ported",".png");
        c.text("data/"+NS+"/sbw/attachments/"+e.key()+".json",obj("Slot","Scope","Bone","scope_pos",
            "Model",NS+":"+geometry,"Texture",texture,"AcceptsScope",true,"CanMountOnRaiser",false));
        c.text("assets/"+NS+"/models/item/"+e.key()+".json",obj("parent","minecraft:item/generated",
            "textures",obj("layer0",c.inventoryIcon(p,display))));
        String key=NS+":"+e.key();
        topByAdapter.put(e.id(),List.copyOf(allowed));
        c.items.add(obj("key",e.key(),"pack",p.key,"source",e.id(),"type","scope",
            "slotAdapter",true,"scopeTop",allowed,"mountOffset",offset));
        c.language(e,idx);
    }

    void attach(Set<String> fromTags,Set<String> directOverride,JsonObject slots,JsonObject meta) {
        var direct=new HashSet<String>();
        for (var id:array(slots,"Scope")) direct.add(id.getAsString());
        var byAdapter=new JsonObject();
        var adapterOnly=new TreeSet<String>();
        for (var entry:c.adapters.entrySet()) {
            var id=entry.getKey();
            if (!fromTags.contains(id)&&!directOverride.contains(id)&&!directOverride.contains(NS+":"+entry.getValue().key())) continue;
            var tops=topByAdapter.get(id);
            if (tops==null) continue;
            String base=NS+":"+entry.getValue().key();
            c.attachmentsFor.add(slots,"Scope",base);
            byAdapter.add(base,JSON.toJsonTree(tops));
            for (String top:tops) {
                c.attachmentsFor.add(slots,"Scope",top);
                if (!direct.contains(top)) adapterOnly.add(top);
            }
        }
        if (!byAdapter.isEmpty()) {
            meta.add(RULES,byAdapter);
            meta.add(DIRECT,JSON.toJsonTree(adapterOnly));
        }
    }

    static List<ResourceLocation> filter(JsonObject meta, String base, boolean free, List<ResourceLocation> nativeChoices) {
        var host=object(meta.get(RULES));
        if (host.has(base)) {
            var permitted=new HashSet<String>();
            for (var top:array(host,base)) permitted.add(top.getAsString());
            return nativeChoices.stream().filter(id->permitted.contains(id.toString())).toList();
        }
        var only=array(meta,DIRECT);
        if (free||only.isEmpty()) return nativeChoices;
        return nativeChoices.stream().filter(id->!only.contains(new JsonPrimitive(id.toString()))).toList();
    }

    public static List<ResourceLocation> filter(GunData gun, List<ResourceLocation> nativeChoices) {
        var meta=PackBridge.weapon(gun.stack);
        if (meta==null || !meta.has(RULES)) return nativeChoices;
        var stack=gun.attachment.scopeStack();
        String base=stack.isEmpty()?"":stack.getFirst().getId().toString();
        return filter(meta,base,com.atsuishio.superbwarfare.config.server.GunConfig.getFullyFreeAttachmentMode(),nativeChoices);
    }
}
