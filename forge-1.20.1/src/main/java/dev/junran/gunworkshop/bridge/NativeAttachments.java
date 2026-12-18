package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import dev.junran.gunworkshop.studio.StudioMountVisibility;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;
import static dev.junran.gunworkshop.bridge.WorkshopImport.*;

/** SBW's own catalog is additive. The pack's allow-list continues to govern its own items. */
final class NativeAttachments {
    private NativeAttachments() {}
    private record Slot(String key,String tag) {}
    private record Option(String slot,String id,String bone,int level) {}
    private static final List<Slot> SLOTS=List.of(
        new Slot("Scope","scope"),new Slot("Muzzle","muzzle"),new Slot("Grip","grip"),
        new Slot("Stock","stock"),new Slot("Magazine","magazine"),new Slot("Charm","charm"),
        new Slot("SubWeapon","subweapon"),new Slot("UpperRail","upper_rail"),
        new Slot("LowerRail","lower_rail"),new Slot("LeftRail","left_rail"),new Slot("RightRail","right_rail"));
    // The importer runs before registry tags are bound. Read only the SBW mod's own data.
    private static final List<Option> CATALOG=readCatalog();
    private static final Map<String,Double> STOCK_EDGES=stockEdges();
    static byte[] signature(){return ("display-adapters-v2-initial-options:"+CATALOG+STOCK_EDGES).getBytes(StandardCharsets.UTF_8);}
    // Only an explicit default populates a slot. A display ID or a list of
    // permitted choices alone is not a request to equip the first choice.
    static void initialOptions(PackCompiler compiler,JsonObject def,JsonObject builtin,JsonObject meta){
        var allowed=object(def.get("AvailableAttachments"));
        var initial=new JsonObject();
        for(var entry:builtin.entrySet()){
            if(!entry.getValue().isJsonObject())continue;
            var spec=entry.getValue().getAsJsonObject();
            String id=str(spec,spec.has("default_attached")?"default_attached":"default","");
            String type=slot(entry.getKey());
            var part=compiler.attachment.get(id);
            if(type.isEmpty()||part==null||!compiler.acceptedAttachments.contains(part.key()))continue;
            String item=NS+":"+part.key();
            if(array(allowed,type).contains(new JsonPrimitive(item)))initial.addProperty(type,item);
        }
        if(!(initial.size()==0))meta.add("initialOptions",initial);
    }
    private static Map<String,Double> stockEdges(){
        var edges=new TreeMap<String,Double>();
        for(var option:CATALOG){
            if(!option.slot().equals("Stock")||!option.bone().equals("custom_stock_adapter"))continue;
            var spec=nativeJson(resource(option.id(),"data/%/sbw/attachments/",".json"));
            var path=resource(str(spec,"Model",""),"assets/%/","");
            if(path.isEmpty()||!path.startsWith("assets/superbwarfare/"))continue;
            double edge=StockJoin.edge(nativeJson(path));
            if(Double.isFinite(edge))edges.put(option.id(),edge);
        }
        return edges;
    }
    private static List<Option> readCatalog(){
        var catalog=new ArrayList<Option>();
        for(var slot:SLOTS){
            var visited=new HashSet<String>();var ids=new TreeSet<String>();
            var queue=new ArrayDeque<String>();queue.add("#superbwarfare:attachment/"+slot.tag());
            while(!queue.isEmpty()){
                String entry=queue.removeFirst();if(!visited.add(entry))continue;
                if(entry.startsWith("superbwarfare:")){ids.add(entry);continue;}
                if(!entry.startsWith("#superbwarfare:"))continue;
                String path=resource(entry.substring(1),"data/%/tags/items/",".json");if(path.isEmpty())continue;
                for(var v:array(nativeJson(path),"values"))queue.add(v.isJsonPrimitive()?v.getAsString():str(object(v),"id",""));
            }
            for(var id:ids){
                String path=resource(id,"data/%/sbw/attachments/",".json");if(path.isEmpty())continue;
                var spec=nativeJson(path);
                if(!slot.key().equals(str(spec,"Slot",""))&&!array(spec,"ExtraSlots").contains(new JsonPrimitive(slot.key())))continue;
                String fallback=switch(slot.key()){
                    case "Stock"->"custom_stock_adapter";case "SubWeapon"->"sub_weapon_pos";
                    default->slot.tag()+"_pos";
                };
                catalog.add(new Option(slot.key(),id,str(spec,"Bone",fallback),(int)num(spec,"Level",0)));
            }
        }
        return List.copyOf(catalog);
    }
    static void merge(PackCompiler compiler,Entry e,JsonObject geo,JsonObject def,JsonObject builtin)throws IOException{
        var parts=array(geo,"minecraft:geometry");if(parts.isEmpty())return;
        var list=array(object(parts.get(0)),"bones");var b=bones(geo);if(b.isEmpty())return;
        boolean generated=!b.containsKey("custom_stock_adapter")&&!BridgeMounts.gun(e.id()).has("stock_pos");
        alias(list,b,"custom_stock_adapter","stock_pos");
        alias(list,b,"charm_pos","trinket_pos","charm_mount","attachment_charm");
        alias(list,b,"sub_weapon_pos","subweapon_pos","underbarrel_pos","attachment_underbarrel");
        for(String side:List.of("upper","left","right"))alias(list,b,side+"_rail_pos","rail_"+side+"_pos",side+"_rail_mount");
        String shared=sharedRail(list,b);
        if(!b.containsKey("charm_pos"))charm(list,b,e.key().substring(e.key().lastIndexOf('/')+1));
        var slots=object(def.get("AvailableAttachments"));var sizes=array(def,"Magazine");
        for(var option:CATALOG){
            if(option.slot().equals("Magazine")){
                int tier=option.level();
                if(tier<=0||tier>=sizes.size()||sizes.get(tier).getAsInt()<=sizes.get(0).getAsInt())continue;
            }else if(!b.containsKey(option.bone()))continue;
            compiler.attachmentsFor.add(slots,option.slot(),option.id());
        }
        if(!shared.isEmpty()&&slots.has(shared)&&slots.has("LowerRail")){
            var conflicts=object(def.get("AttachmentConflicts"));
            compiler.attachmentsFor.add(conflicts,"LowerRail",shared);
            compiler.attachmentsFor.add(conflicts,shared,"LowerRail");
            def.add("AttachmentConflicts",conflicts);
        }
        var defaults=new JsonObject();var meshes=StudioMountVisibility.candidates(geo);
        for(String slot:List.of("Stock","Grip","Muzzle","Scope")){
            if(!slots.has(slot))continue;
            var names=new HashSet<String>();names.add(slot.toLowerCase(Locale.ROOT)+"_default");
            if(slot.equals("Scope")&&b.containsKey("sight_folded"))names.add("sight");
            names.retainAll(meshes);if(names.isEmpty())continue;
            defaults.add(slot.toUpperCase(Locale.ROOT),JSON.toJsonTree(StudioMountVisibility.hidden(geo,names)));
        }
        if(generated&&defaults.has("STOCK"))StockJoin.bake(list,b,defaults,STOCK_EDGES);
        adapters(compiler,geo,b,meshes,slots,builtin,defaults);
        if(!(defaults.size()==0))compiler.text("assets/"+NS+"/"+StudioMountVisibility.DIR+"/"+e.key()+".json",defaults);
    }
    // TaCZ's display.adapter names a direct child, not a part ID, slot adapter or attachment point.
    private static void adapters(PackCompiler compiler,JsonObject geo,Map<String,JsonObject> bones,
                                 List<String> meshes,JsonObject slots,JsonObject builtin,JsonObject out)throws IOException{
        if(!bones.containsKey("attachment_adapter"))return;
        var groups=new JsonObject();
        for(String name:meshes){
            if(!"attachment_adapter".equals(str(bones.get(name),"parent","")))continue;
            var nodes=new LinkedHashSet<String>();nodes.add(name);
            nodes.addAll(StudioMountVisibility.hidden(geo,Set.of(name)));
            groups.add(name,JSON.toJsonTree(nodes));
        }
        if((groups.size()==0))return;
        var choices=new JsonObject();
        for(var entry:slots.entrySet()){
            var ids=new JsonObject();
            for(var value:array(slots,entry.getKey())){
                String id=value.getAsString(),node=compiler.displayAdapters.get(id);
                if(node!=null&&groups.has(node))ids.addProperty(id,node);
            }
            if(!(ids.size()==0))choices.add(entry.getKey(),ids);
        }
        for(var entry:builtin.entrySet()){
            String type=slot(entry.getKey());
            String id=str(object(entry.getValue()),"default_attached",str(builtin,entry.getKey(),""));
            String node=compiler.displayAdapters.get(NS+":a/"+id.replace(':','/'));
            if(type.isEmpty()||node==null||!groups.has(node))continue;
            if(!choices.has(type))choices.add(type,new JsonObject());
            choices.getAsJsonObject(type).addProperty("default",node);
        }
        out.add("adapterGroups",groups);
        out.add("adapterChoices",choices);
    }
    // TaCZ has one tactical socket. Keep its old slot for saved attachments, but also
    // expose the corresponding SBW side, with mutual exclusion on this one socket.
    private static String sharedRail(JsonArray list,Map<String,JsonObject> b){
        var lower=b.get("lower_rail_pos");if(lower==null)return "";
        String source=str(lower,"parent","");
        if(!Set.of("laser_pos","tactical_pos").contains(source)||!b.containsKey(source))return "";
        var marker=b.get(source);
        if(!Objects.equals(marker.get("pivot"),lower.get("pivot"))||lower.has("rotation"))return "";
        var rot=MagazineMesh.vec(marker,"rotation");var pivot=MagazineMesh.vec(marker,"pivot");
        String side;
        if(Math.abs(Math.abs(rot.z)-180)<1)side="upper";
        else if(Math.abs(Math.abs(rot.z)-90)<1&&Math.abs(pivot.x)>.05)side=pivot.x>0?"left":"right";
        else return "";
        String name=side+"_rail_pos";if(b.containsKey(name))return "";
        var node=obj("name",name,"pivot",marker.get("pivot"),"rotation",List.of(rot.x,rot.y,side.equals("upper")?-180:side.equals("left")?-90:90));
        if(marker.has("parent"))node.add("parent",marker.get("parent").deepCopy());
        list.add(node);b.put(name,node);
        return Character.toUpperCase(side.charAt(0))+side.substring(1)+"Rail";
    }
    // Find an actual static side face near the rear of the receiver. Never use a hand,
    // a magazine, or an animated replacement as a fallback for the pendant.
    private static void charm(JsonArray list,Map<String,JsonObject> b,String itemName){
        var sight=b.get("scope_pos");var front=b.get("muzzle_pos");
        if(front==null||array(front,"pivot").size()!=3)return;
        var axis=MagazineMesh.vec(front,"pivot");
        double targetZ=sight==null?0:MagazineMesh.vec(sight,"pivot").z;
        var candidates=new LinkedHashSet<>(List.of("receiver","gun_body","body","gun","receiver_upper","upper_receiver","core"));
        // Names vary across packs. Follow the locator to its rigid parent, stopping
        // before any common transform of the player's hands and the item.
        String root=str(sight==null?front:sight,"parent","");
        var seen=new HashSet<String>();
        while(b.containsKey(root)&&seen.add(root)&&!under(b,"righthand_pos",root)&&!under(b,"lefthand_pos",root)){
            if(!root.equals("muzzle_flash")&&!root.contains("positioning")&&!root.endsWith("_pos")){
                candidates.add(root);
                String body=root;
                b.entrySet().stream().filter(en->body.equals(str(en.getValue(),"parent","")))
                    .filter(en->en.getKey().matches("(?i)bone[0-9]*|.*_body|rear_part|core")
                            ||en.getKey().equalsIgnoreCase(itemName))
                    .max(Comparator.comparingInt(en->array(en.getValue(),"cubes").size()))
                    .ifPresent(en->candidates.add(en.getKey()));
                break;
            }
            root=str(b.get(root),"parent","");
        }
        double best=Double.POSITIVE_INFINITY;JsonObject mount=null;
        for(String name:candidates){
            var part=b.get(name);if(part==null||MagazineMesh.vec(part,"rotation").lengthSquared()>1e-6)continue;
            for(var el:array(part,"cubes")){
                var cube=object(el);var size=MagazineMesh.vec(cube,"size");
                if(size.x<=0||size.y<.2||size.z<.25||MagazineMesh.vec(cube,"rotation").lengthSquared()>1e-6)continue;
                var p=MagazineMesh.vec(cube,"origin");double x=p.x+size.x+num(cube,"inflate",0);
                if(x<.35||x>2.75||p.x>1.8)continue;
                double y=net.minecraft.util.Mth.clamp(axis.y,p.y,p.y+size.y),z=net.minecraft.util.Mth.clamp(targetZ,p.z,p.z+size.z);
                double distance=Math.hypot(y-axis.y,z-targetZ);
                if(distance>2.5||distance-.65*x>=best)continue;
                best=distance-.65*x;
                mount=obj("name","charm_pos","parent",name,"pivot",List.of(x+.03,y,z));
            }
        }
        if(mount!=null){list.add(mount);b.put("charm_pos",mount);}
    }
}
