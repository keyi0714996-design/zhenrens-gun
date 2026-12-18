package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioModel.*;

/** Author labels refer to original cubes or bone subtrees. They never enter the animation hierarchy. */
public final class StudioUsageSets {
    private StudioUsageSets(){}
    public record Entry(String role,List<String> members){}
    public record Plan(List<String> members,Set<String> bones,List<String> details,String groupIssue){}

    static void checkRef(StudioLayout layout,String ref)throws IOException{
        if(ref!=null&&ref.startsWith("b:")&&layout.bones.containsKey(ref.substring(2)))return;
        if(ref!=null&&ref.startsWith("c:")){
            int cut=ref.lastIndexOf("/cube/");
            if(cut>2){var bone=layout.bones.get(ref.substring(2,cut));try{
                int i=Integer.parseInt(ref.substring(cut+6));
                if(bone!=null&&i>=0&&i<arr(bone,"cubes").size()&&ref.endsWith("/cube/"+i))return;
            }catch(NumberFormatException ignored){}}
        }
        throw new IOException("不能定位原部件："+ref);
    }
    static void validate(StudioAreas.Book book,StudioLayout l)throws IOException{
        if(book.usageSets.size()>128)throw new IOException("用途集合最多 128 个");
        for(var pair:book.usageSets.entrySet()){
            var e=pair.getValue();if(pair.getKey().isBlank()||pair.getKey().length()>64||e==null||e.role==null||e.role.isBlank()||e.role.length()>64||e.members==null||e.members.isEmpty()||e.members.size()>8192)throw new IOException("用途集合需要名称、用途和有效成员");
            for(String ref:e.members)checkRef(l,ref);
        }
    }
    static List<String> original(StudioAreas.Editor e,Collection<String> selected)throws IOException{
        var out=new TreeSet<String>();var used=new HashSet<String>();var todo=new ArrayDeque<>(selected);
        while(!todo.isEmpty()){
            String ref=todo.removeFirst();if(!used.add(ref))continue;
            if(!ref.startsWith("g:")){checkRef(e.layout,ref);out.add(ref);continue;}
            var l=StudioHierarchy.find(e.book,ref.substring(2));if(l==null)throw new IOException("所选结构已不存在");
            for(String item:l.members)todo.add(switch(l.mode){case CUBES->"c:"+item;case TRACK->"b:"+item;case STRUCTURE->item;default->throw new IOException("无法将选区定位为原部件");});
        }
        return List.copyOf(out);
    }
    public static void add(StudioAreas.Editor e,String name,String role,Collection<String> selection)throws IOException{
        name=name.strip();role=role.strip();if(e.book.usageSets.containsKey(name))throw new IOException("已存在同名用途集合");
        var next=new Entry(role,original(e,selection));e.book.usageSets.put(name,next);
        try{validate(e.book,e.layout);}catch(IOException ex){e.book.usageSets.remove(name);throw ex;}
    }
    public static Plan inspect(StudioAreas.Editor e,String groupName,String role,Collection<String> selection)throws IOException{
        var members=original(e,selection);var names=SourceStructure.sourceNames(e.book,members);
        var details=new ArrayList<String>();String blocked="";
        var clone=JSON.fromJson(JSON.toJsonTree(e.book),StudioAreas.Book.class);
        // Names are editable in the open dialog. Only report structural problems here.
        String probe="分组检查";var named=new HashSet<String>();for(var layer:e.book.layers)named.add(layer.name);
        while(named.contains(probe))probe+="_";
        try{StudioHierarchy.make(clone,e.layout,probe,"自定义",selection);}catch(IOException ex){blocked=ex.getMessage().replace(probe,"所选部件");}
        try{
            var src=SourceStructure.edit(e);var found=new LinkedHashSet<SourceStructure.Part>();var todo=new ArrayDeque<SourceStructure.Part>();
            for(var p:src.all())if(p.geometry()==0&&names.contains(p.name())){
                if(members.contains("b:"+p.name()))todo.add(p);else found.add(p);
            }
            var walked=new HashSet<String>();while(!todo.isEmpty()){var p=todo.removeFirst();if(walked.add(p.key())){found.add(p);todo.addAll(src.children(p));}}
            var labels=new LinkedHashSet<String>();for(var p:found){
                labels.add("原层级  "+src.path(p));
                for(var a:src.tracks(p))labels.add(a.clip()+"  ·  "+p.name()+"  /  "+(a.own().isEmpty()?"":("本件："+a.own()+"  "))+String.join(" ← ",a.ancestors()));
            }
            details.addAll(labels);
        }catch(IOException ex){details.add("原轨道未读全："+ex.getMessage());}
        return new Plan(members,Set.copyOf(names),List.copyOf(details),blocked);
    }
}
