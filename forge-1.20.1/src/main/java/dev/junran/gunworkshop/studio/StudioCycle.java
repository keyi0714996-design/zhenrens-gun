package dev.junran.gunworkshop.studio;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.*;
import static dev.junran.gunworkshop.studio.StudioMotion.*;

/** Editor recipe. Only its baked, ordinary SBW Fire animation is required on the player. */
public final class StudioCycle {
  public static final String OUTPUT="ws_compiled_fire_cycle";
  public record Step(String id,boolean fixed) {}
  public record Timing(String id,int original,int frames,boolean fixed) {}
  public record Plan(Clip motion,List<Timing> timing) {}
  private record Lane(String bone,Channel channel) {}
  public static int frames(int rpm){return (int)Math.round(FPS*60d/rpm);}
  public static void check(Book b,int rpm,JsonObject original)throws IOException{
    if(b.fireCycle==null)throw new IOException("循环方案损坏");
    if(b.fireCycle.isEmpty())return;
    var c=plan(b.clips,b.fireCycle,rpm).motion();
    if(original.has(c.name()))throw new IOException("原包占用循环输出编号："+c.name());
  }
  public static boolean eligible(Clip c){return c!=null&&c.template==null&&c.palms.isEmpty()&&
    (!c.bones.isEmpty()||!c.effects.isEmpty()||!c.sounds.isEmpty())&&PartEffects.parts(c).stream().noneMatch(MechanismLibrary::reserved);}
  public static Plan plan(List<Clip> clips,List<Step> steps,int rpm)throws IOException{
    if(rpm<1||rpm>2400||steps==null||steps.isEmpty()||steps.size()>16)throw new IOException("选择 1–16 个机构片段");
    var byId=new HashMap<String,Clip>();for(var c:clips)byId.put(c.id,c);
    if(byId.containsKey(OUTPUT))throw new IOException("请更改与循环输出重名的片段编号："+OUTPUT);
    int target=frames(rpm),fixed=0,flex=0,weight=0;int[] sizes=new int[steps.size()];var parts=new ArrayList<Clip>();
    for(int i=0;i<steps.size();i++){
      var s=steps.get(i);var c=s==null?null:byId.get(s.id());
      if(c==null)throw new IOException("第 "+(i+1)+" 段引用不存在："+(s==null?"空":s.id()));
      if(!eligible(c)||c.end<1||c.end>MAX_FRAME)throw new IOException(c.title()+"：请选择自制枪身机构动作");
      if(s.fixed()){fixed+=c.end;sizes[i]=c.end;}else{weight+=c.end;flex++;}parts.add(c);
    }
    if(target-fixed<flex||flex==0&&fixed!=target)throw new IOException("固定段占 "+fixed+" 帧，目标 "+target+" 帧；请解除固定或调整顺序中的片段");
    // Proportional apportionment, with one frame guaranteed even for a tiny segment.
    int remaining=target-fixed,w=weight;var pending=new ArrayList<Integer>();for(int i=0;i<sizes.length;i++)if(!steps.get(i).fixed())pending.add(i);
    if(!pending.isEmpty()){
      // Each pass removes sub-frame quotas before rounding the remaining shares.
      boolean changed;do{changed=false;for(var iter=pending.iterator();iter.hasNext();){int i=iter.next();if((long)parts.get(i).end*remaining<w){sizes[i]=1;remaining--;w-=parts.get(i).end;iter.remove();changed=true;}}}while(changed);
      final int total=remaining,weights=w;for(int i:pending){sizes[i]=parts.get(i).end*total/weights;remaining-=sizes[i];}
      pending.sort(Comparator.comparingLong((Integer i)->-((long)parts.get(i).end*total%weights)));
      for(int n=0;n<remaining;n++)sizes[pending.get(n)]++;
    }
    var out=new Clip();out.id=OUTPUT;out.libraryTitle="射击循环";out.slot="Fire";out.end=target;
    var timings=new ArrayList<Timing>();var lanes=new LinkedHashSet<Lane>();var world=new HashMap<String,Boolean>();var slices=new ArrayList<Clip>();
    for(int i=0;i<parts.size();i++){
      var src=parts.get(i);try{
        var c=StudioModel.JSON.fromJson(StudioModel.JSON.toJsonTree(src),Clip.class);if(c.end!=sizes[i])c.retime(c.end/(double)sizes[i]);
        slices.add(c);c.bones.forEach((b,cs)->cs.keySet().forEach(ch->lanes.add(new Lane(b,ch))));
        for(String b:c.bones.keySet()){boolean on=Boolean.TRUE.equals(c.thirdVisible)&&!c.thirdHidden.contains(b);var prev=world.putIfAbsent(b,on);
          if(prev!=null&&prev!=on)throw new IOException("同一部件在各段的第三人称同步选项不一致："+b);}
        timings.add(new Timing(src.id,src.end,c.end,steps.get(i).fixed()));
      }catch(IOException ex){throw new IOException("第 "+(i+1)+" 段「"+src.title()+"」："+ex.getMessage(),ex);}
    }
    out.thirdVisible=world.containsValue(true);world.forEach((k,v)->{if(!v)out.thirdHidden.add(k);});
    int offset=0;for(var c:slices){
      for(var lane:lanes){var ch=lane.channel();var keys=c.keys(lane.bone(),ch);var neutral=ch==Channel.scale?new double[]{1,1,1}:new double[3];
        double[] first=keys.isEmpty()?neutral:keys.firstEntry().getValue(),last=keys.isEmpty()?neutral:keys.lastEntry().getValue();
        var old=out.keys(lane.bone(),ch).get(offset);
        if(old!=null&&!Arrays.equals(old,first))throw new IOException("「"+c.title()+"」起始姿势与上一段末帧不一致："+lane.bone()+"；请调整接点关键帧");
        out.key(lane.bone(),ch,offset,first);for(var k:keys.entrySet())out.key(lane.bone(),ch,offset+k.getKey(),k.getValue());out.key(lane.bone(),ch,offset+c.end,last);
      }
      for(var e:c.sounds.entrySet())if(out.sounds.putIfAbsent(offset+e.getKey(),e.getValue())!=null)throw new IOException("「"+c.title()+"」与上一段的声音同帧，请错开接点");
      for(var cue:c.effects)out.effects.add(cue.move(offset+cue.frame()));
      for(var e:c.follows.entrySet()){var h=e.getValue();if(out.follows.putIfAbsent(e.getKey(),h.span(offset+h.from(),offset+h.to(),h.fade(),h.angles()))!=null)throw new IOException("「"+c.title()+"」重复绑定同一只手；当前循环每手支持一个随动区间");}
      offset+=c.end;
    }
    if(out.sounds.size()>1024||!out.effects.isEmpty()&&clips.stream().filter(c->!c.effects.isEmpty()).count()>=64)throw new IOException("合成后的事件轨超过资源上限");
    int keyCount=0;for(var lane:lanes)keyCount+=out.keys(lane.bone(),lane.channel()).size();
    if(keyCount>32000)throw new IOException("合成片段超过 32000 个关键帧；请减少轨道或片段");
    PartEffects.check(out.effects,out.end,null);return new Plan(out,List.copyOf(timings));
  }
  private StudioCycle(){}
}
