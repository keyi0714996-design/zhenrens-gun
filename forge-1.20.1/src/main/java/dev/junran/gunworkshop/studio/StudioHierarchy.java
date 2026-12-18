package dev.junran.gunworkshop.studio;

import static dev.junran.gunworkshop.studio.StudioModel.*;
import com.google.gson.*;
import java.io.*;
import java.util.*;

/** Mixed structure references always address the source model, never indices after a previous cut. */
public final class StudioHierarchy {
  public static boolean rigged(StudioAreas.Layer l){return l.mode==StudioAreas.Mode.STRUCTURE||l.mode==StudioAreas.Mode.CUBES||l.mode==StudioAreas.Mode.TRACK;}
  public static String key(StudioAreas.Layer l){return l.mode==StudioAreas.Mode.STRUCTURE?l.anchor:StudioAreas.track(l.name);}
  public static String token(StudioLayout l,int face,boolean bone){String cube=l.member(StudioAreas.Mode.CUBES,face);return bone||cube.isBlank()?"b:"+l.part(face):"c:"+cube;}
  public static String owner(StudioAreas.Book book,String member){for(var l:book.layers)if(l.mode==StudioAreas.Mode.STRUCTURE&&l.members.contains(member))return key(l);return "";}
  public static StudioAreas.Layer make(StudioAreas.Editor e,String name,String role,Collection<String> selection)throws IOException{
    return make(e.book,e.layout,name,role,selection);
  }
  static StudioAreas.Layer make(StudioAreas.Book book,StudioLayout layout,String name,String role,Collection<String> selection)throws IOException{
    if(selection.isEmpty())throw new IOException("先点选一个部件，Shift＋左键可追加");var l=new StudioAreas.Layer();l.name=name.strip();l.role=role.strip();l.mode=StudioAreas.Mode.STRUCTURE;l.anchor="ws_group_"+UUID.randomUUID().toString().replace("-","");l.members.addAll(selection);
    var owners=new HashSet<String>();for(String m:selection)owners.add(owner(book,m));if(owners.size()!=1)throw new IOException("成员分属不同的作者结构");String parent=owners.iterator().next();var upper=find(book,parent);
    if(upper!=null){upper.members.removeAll(selection);upper.members.add("g:"+l.anchor);}book.layers.add(l);
    try{StudioAreas.validate(book,layout);}catch(Exception ex){book.layers.remove(l);if(upper!=null){upper.members.remove("g:"+l.anchor);upper.members.addAll(selection);}throw ex;}return l;
  }
  public static StudioAreas.Layer find(StudioAreas.Book book,String k){for(var l:book.layers)if(rigged(l)&&key(l).equals(k))return l;return null;}
  public static void move(StudioAreas.Editor e,String child,String dest)throws IOException{
    var c=find(e.book,child);var parent=find(e.book,dest);if(c==null||(!dest.isEmpty()&&(parent==null||parent.mode!=StudioAreas.Mode.STRUCTURE)))throw new IOException("请选择一个已有的目标结构");
    String ref="g:"+child;var old=find(e.book,owner(e.book,ref));if(parent==old)return;if(old!=null&&old.members.size()==1)throw new IOException("旧结构仅剩这一个成员，请先解除该组");
    if(old!=null)old.members.remove(ref);if(parent!=null)parent.members.add(ref);
    try{StudioAreas.validate(e.book,e.layout);}catch(Exception ex){if(parent!=null)parent.members.remove(ref);if(old!=null)old.members.add(ref);throw ex;}
  }
  public static void dissolve(StudioAreas.Editor e,StudioAreas.Layer l)throws IOException{
    if(!l.mounts.isEmpty())throw new IOException("请先移除此结构上的配件安装位");
    if(l.hinge!=null&&!e.mayRemoveAxis(StudioHinge.driver(l.anchor)))throw new IOException("已有动作使用此结构的转轴，请先移除对应动作轨");
    if(l.mode!=StudioAreas.Mode.STRUCTURE)throw new IOException("旧选区请到「涂装与旧选区」修改");var p=find(e.book,owner(e.book,"g:"+key(l)));if(p!=null){p.members.remove("g:"+key(l));p.members.addAll(l.members);}e.book.layers.remove(l);
  }
  public static boolean covers(StudioAreas.Book b,StudioLayout l,String ref,int face){return covers(b,l,ref,face,new HashSet<>());}
  static boolean covers(StudioAreas.Book b,StudioLayout l,String ref,int face,Set<String> seen){
    if(ref.startsWith("g:")){if(!seen.add(ref))return false;var layer=find(b,ref.substring(2));if(layer==null)return false;if(layer.mode!=StudioAreas.Mode.STRUCTURE)return layer.members.contains(l.member(layer.mode,face));for(var m:layer.members)if(covers(b,l,m,face,seen))return true;return false;}
    if(ref.startsWith("c:"))return ref.equals(token(l,face,false));if(!ref.startsWith("b:"))return false;String n=l.part(face);while(l.bones.containsKey(n)){if(n.equals(ref.substring(2)))return true;n=text(l.bones.get(n),"parent","");}return false;
  }
  static void emit(StudioAreas.Book book,Map<String,JsonObject> bones,JsonArray out,Map<String,SortedSet<Integer>> prior)throws IOException{
    var layers=new LinkedHashMap<String,StudioAreas.Layer>();var refs=new HashSet<String>();for(var l:book.layers)if(l.mode==StudioAreas.Mode.STRUCTURE){
      if(l.anchor==null||!l.anchor.matches("ws_group_[a-z0-9_]{1,48}")||bones.containsKey(l.anchor)||layers.put(l.anchor,l)!=null)throw new IOException("重复或无效的结构标识："+l.name);
      for(var m:l.members)if(!refs.add(m))throw new IOException("成员已被另一结构包含："+m);
    }
    var cut=new HashMap<String,SortedSet<Integer>>();var visiting=new HashSet<String>();var done=new HashSet<String>();
    for(String k:layers.keySet())build(k,layers,bones,out,prior,cut,visiting,done);
    for(var en:cut.entrySet()){var arr=bones.get(en.getKey()).getAsJsonArray("cubes");for(int i:com.google.common.collect.Lists.reverse(new java.util.ArrayList<>(en.getValue())))arr.remove(i);}
  }
  static void build(String k,Map<String,StudioAreas.Layer> all,Map<String,JsonObject> bones,JsonArray out,Map<String,SortedSet<Integer>> prior,Map<String,SortedSet<Integer>> cut,Set<String> visiting,Set<String> done)throws IOException{
    if(done.contains(k))return;if(!visiting.add(k))throw new IOException("父子结构不能形成循环");var l=all.get(k);String parent=null;var children=new ArrayList<JsonObject>();var cubes=new JsonArray();double[] pivot=new double[3];
    for(String ref:l.members){String up;double[] center;
      if(ref.startsWith("c:")){String id=ref.substring(2);int at=id.lastIndexOf("/cube/");if(at<0)throw new IOException("方块编号失效："+id);up=id.substring(0,at);var b=bones.get(up);int original;try{original=Integer.parseInt(id.substring(at+6));}catch(NumberFormatException ex){throw new IOException("无效方块编号");}var prev=prior.getOrDefault(up,Collections.emptySortedSet());int i=original-prev.headSet(original).size();if(b==null||!b.has("cubes")||i<0||i>=b.getAsJsonArray("cubes").size()||prev.contains(original)||!cut.computeIfAbsent(up,n->new TreeSet<>()).add(i))throw new IOException("方块不存在或已属于其他结构："+id);
        var c=b.getAsJsonArray("cubes").get(i).getAsJsonObject().deepCopy();for(String prop:List.of("mirror","inflate"))if(!c.has(prop)&&b.has(prop))c.add(prop,b.get(prop).deepCopy());center=vec(c,"origin");var size=vec(c,"size");for(int a=0;a<3;a++)center[a]+=size[a]*.5;cubes.add(c);
      }else if(ref.startsWith("b:")||ref.startsWith("g:")){String n=ref.substring(2);if(ref.startsWith("g:")&&all.containsKey(n))build(n,all,bones,out,prior,cut,visiting,done);var b=bones.get(n);if(b==null||ref.startsWith("b:")&&all.containsKey(n))throw new IOException("找不到成员："+n);children.add(b);up=text(b,"parent","");center=vec(b,"pivot");
      }else throw new IOException("未知成员："+ref);
      if(parent!=null&&!parent.equals(up))throw new IOException(l.name+" 的成员来自不同原始运动层；请选中各自的整组，以保留原动画");parent=up;for(int a=0;a<3;a++)pivot[a]+=center[a];
    }
    for(int a=0;a<3;a++)pivot[a]/=l.members.size();var group=obj("name",k,"pivot",pivot);if(parent!=null&&!parent.isEmpty())group.addProperty("parent",parent);if(!cubes.isEmpty())group.add("cubes",cubes);for(var child:children)child.addProperty("parent",k);bones.put(k,group);out.add(group);visiting.remove(k);done.add(k);
  }
}
