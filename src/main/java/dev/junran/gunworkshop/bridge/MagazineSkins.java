package dev.junran.gunworkshop.bridge;

import com.google.gson.*;
import org.joml.Vector3d;
import java.io.*;
import java.util.*;
import static dev.junran.gunworkshop.bridge.PackCompiler.*;
import static dev.junran.gunworkshop.bridge.PackInput.*;

/** One selected subtree feeds the gun renderer and the detached item baker. */
final class MagazineSkins {
    record Skin(int capacity,String bone,String source){}
    static boolean actor(String s){return s.contains("hand")||s.startsWith("bullet")||s.contains("_view")||s.startsWith("additional_")||s.startsWith("spare_");}
    static Map<String,JsonObject> tree(Map<String,JsonObject> bones,String root){var result=new LinkedHashMap<String,JsonObject>();if(!bones.containsKey(root))return result;result.put(root,bones.get(root));var q=new ArrayDeque<String>();q.add(root);while(!q.isEmpty()){String parent=q.remove();for(var n:bones.entrySet())if(str(n.getValue(),"parent","").equals(parent)&&!actor(n.getKey())&&result.putIfAbsent(n.getKey(),n.getValue())==null)q.add(n.getKey());}return result;}
    static String shape(Map<String,JsonObject> t){var s=new StringBuilder();for(var n:t.values())if(n.has("cubes")){s.append(n.get("rotation")).append(n.get("pivot")).append(n.get("cubes"));}return s.toString();}
    static void transform(JsonObject o,String key,double scale,Vector3d shift){if(array(o,key).size()!=3)return;var v=MagazineMesh.vec(o,key).mul(scale).add(shift);o.add(key,JSON.toJsonTree(List.of(v.x,v.y,v.z)));}
    // Native UVs must be explicit before the shell is resized: box UV dimensions otherwise depend on cube size.
    static void unpackUV(JsonObject c){var uv=array(c,"uv");if(uv.size()!=2)return;double u=uv.get(0).getAsDouble(),v=uv.get(1).getAsDouble();var s=MagazineMesh.vec(c,"size");double x=s.x,y=s.y,z=s.z;var out=new JsonObject();String[] dirs={"west","north","east","south","up","down"};double[][] rows={{0,z,z,y},{z,z,x,y},{z+x,z,z,y},{2*z+x,z,x,y},{z,0,x,z},{z+x,z,x,-z}};for(int i=0;i<6;i++){var r=rows[i];out.add(dirs[i],obj("uv",List.of(u+r[0],v+r[1]),"uv_size",List.of(r[2],r[3])));}c.add("uv",out);}
    // At zero offset all author coordinates and UV syntax stay byte-for-byte equivalent in JSON.
    static Map<String,String> cloneTree(Map<String,JsonObject> tree,String key,JsonArray list,String parent,Vector3d shift){
        var names=new LinkedHashMap<String,String>();int seq=0;for(var e:tree.entrySet()){var n=e.getValue().deepCopy();String id=seq++==0?key:key+"_"+seq;names.put(e.getKey(),id);n.addProperty("name",id);String up=names.getOrDefault(str(n,"parent",""),parent);if(up.isEmpty())n.remove("parent");else n.addProperty("parent",up);n.remove("locators");if(shift.lengthSquared()!=0){transform(n,"pivot",1,shift);for(var el:array(n,"cubes")){var c=object(el);transform(c,"origin",1,shift);transform(c,"pivot",1,shift);}}list.add(n);}return names;
    }
    static List<Skin> compile(JsonObject geo,JsonObject data,JsonObject meta,String root,String family,int cap){
        var list=array(object(array(geo,"minecraft:geometry").get(0)),"bones");var bones=WorkshopImport.bones(geo);var base=tree(bones,root);var same=shape(base);var skins=new ArrayList<Skin>();var toggles=new LinkedHashSet<String>();var caps=new ArrayList<Integer>();caps.add(cap);for(var x:array(data,"extended_mag_ammo_amount"))if(x.isJsonPrimitive()&&x.getAsJsonPrimitive().isNumber()&&x.getAsInt()>0&&caps.size()<4)caps.add(x.getAsInt());
        String parent=str(bones.get(root),"parent","");if(!root.equals("mag_standard")&&!root.equals("magazine_standard")&&!same.isEmpty()){
            var part=bones.get(root);var shell=obj("name","workshop_standard_shell","parent",root,"pivot",List.of(0,0,0));if(part.has("cubes"))shell.add("cubes",part.remove("cubes"));for(var n:base.values())if(str(n,"parent","").equals(root))n.addProperty("parent","workshop_standard_shell");list.add(shell);parent=root;root="workshop_standard_shell";bones=WorkshopImport.bones(geo);base=tree(bones,root);
        }
        // SBW only supplies the family convention for the highest tier. No donor geometry or texture is imported.
        boolean drumFamily=Set.of("rifle","support","precision","shotgun").contains(family);
        var origin=new Skin(cap,root,"author");skins.add(origin);toggles.add(root);for(int i=1;i<=3;i++)if(bones.containsKey("mag_extended_"+i))toggles.add("mag_extended_"+i);
        for(int i=1;i<caps.size();i++){
            int count=caps.get(i);String key="mag_extended_"+i;var authored=tree(bones,key);String auth=shape(authored);Skin pick=origin;
            if(!auth.isEmpty()&&!auth.equals(same))pick=new Skin(count,key,"author");
            else if(count>cap){boolean duplicate=!auth.isEmpty();var from=duplicate?authored:base;var profile=SourceMagazineForm.profile(bones,from);
                if(profile==null)pick=new Skin(count,duplicate?key:root,"author/unchanged-unresolved-base");
                else{boolean drum=drumFamily&&i==caps.size()-1&&count>=cap*1.5;String id=duplicate?key:"workshop_shell_level_"+i;String body=profile.body().bone();
                    if(!duplicate)body=cloneTree(base,id,list,parent,new Vector3d()).get(body);
                    SourceMagazineForm.append(list,"workshop_form_"+i,body,profile,drum,(double)count/cap);toggles.add(id);pick=new Skin(count,id,drum?"derived:original/drum":"derived:original/long");}
            }skins.add(new Skin(count,pick.bone,pick.source));
        }
        // TaCZ draws magazine geometry again at this otherwise empty, independently animated hand locator.
        var finalBones=WorkshopImport.bones(geo);if(finalBones.containsKey("magazine")&&finalBones.containsKey("additional_magazine")&&!array(meta,"additionalMagazineClips").isEmpty()){
            var magTree=tree(finalBones,"magazine");var shift=MagazineMesh.vec(finalBones.get("additional_magazine"),"pivot").sub(MagazineMesh.vec(finalBones.get("magazine"),"pivot"));var mapped=new LinkedHashMap<String,String>();var order=new JsonArray();
            for(var sk:skins){String key=sk.bone();String spare=mapped.get(key);if(spare==null&&magTree.containsKey(key)){spare="workshop_spare_shell_"+mapped.size();cloneTree(tree(finalBones,key),spare,list,"additional_magazine",shift);mapped.put(key,spare);}order.add(spare==null?"":spare);}
            if(!mapped.isEmpty())meta.add("spareShells",order);
        }
        meta.add("magazineSkins",JSON.toJsonTree(skins));meta.add("magazineVisibility",JSON.toJsonTree(toggles));return skins;
    }
}
