package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.util.*;

/** An authored layer on the player's existing hold; the model/FP skeleton is never rewritten. */
public final class ThirdMotion {
  public enum State { REST("常态",60,true), AIM("瞄准",60,true), SPRINT("奔跑",36,true), DRAW("取出",21,false), FIRE("发射",15,false), RELOAD("装填",60,false),
    STRING_PULL("拉弦",30,false), FULL_DRAW("满弦保持",60,true), LOOSE("松弦",15,false), SPAN("上弦装填",48,false), LATCHED("弩已待发",60,true);
    public static List<State> available(StudioProjects.Family family){var common=List.of(REST,AIM,SPRINT,DRAW,FIRE,RELOAD);return switch(family){
      case Bow->List.of(REST,AIM,SPRINT,DRAW,STRING_PULL,FULL_DRAW,LOOSE,RELOAD,FIRE);
      case Crossbow->List.of(REST,AIM,SPRINT,DRAW,SPAN,LATCHED,LOOSE,RELOAD,FIRE);
      default->common;};}
    public final String label;public final int frames;public final boolean loop;
    State(String label,int frames,boolean loop){this.label=label;this.frames=frames;this.loop=loop;} }
  public enum Track { GUN_POS("枪身位移",false),GUN_ROT("枪身转角",true),MAIN("主手位移",false),SUPPORT("副手位移",false),MAIN_ELBOW("主肘方向",true),SUPPORT_ELBOW("副肘方向",true),HEAD("头部转角",true),CHEST("上身转角",true);
    public final String label;public final boolean angle;Track(String label,boolean angle){this.label=label;this.angle=angle;} }
  public enum Ease { LINEAR("线性"),SMOOTH("缓入缓出"),HOLD("保持");public final String label;Ease(String label){this.label=label;} }
  public record Key(float x,float y,float z,Ease ease) { public Key{if(ease==null||!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(z))throw new IllegalArgumentException("关键帧数值无效");} }
  public static final class Clip {
    public int end=60; public Map<Track,TreeMap<Integer,Key>> tracks=new EnumMap<>(Track.class);
    public NavigableMap<Integer,Key> keys(Track t){var k=tracks.get(t);return k==null?Collections.emptyNavigableMap():Collections.unmodifiableNavigableMap(k);}
    public void put(Track t,int frame,Key k)throws IOException{validateKey(t,frame,k,end);tracks.computeIfAbsent(t,n->new TreeMap<>()).put(frame,k);}
    public void remove(Track t,int f){var keys=tracks.get(t);if(keys!=null){keys.remove(f);if(keys.isEmpty())tracks.remove(t);}}
    public void length(int value)throws IOException{if(value<1||value>3600)throw new IOException("片长范围为 1–3600 帧");var next=new EnumMap<Track,TreeMap<Integer,Key>>(Track.class);for(var en:tracks.entrySet())next.put(en.getKey(),StudioMotion.Clip.scaleKeys(en.getValue(),end,value));tracks=next;end=value;}
    public Key sample(Track t,float f){var keys=tracks.get(t);if(keys==null||keys.isEmpty())return ZERO;var a=keys.floorEntry((int)Math.floor(f));return between(keys,a,f);}
    private static Key between(NavigableMap<Integer,Key> keys,Map.Entry<Integer,Key> a,float f){if(a==null)return keys.firstEntry().getValue();var b=keys.higherEntry(a.getKey());var k=a.getValue();if(b==null||f==a.getKey()||k.ease==Ease.HOLD)return k;float u=(f-a.getKey())/(b.getKey()-a.getKey());if(k.ease==Ease.SMOOTH)u=u*u*(3-2*u);var n=b.getValue();return new Key(k.x+(n.x-k.x)*u,k.y+(n.y-k.y)*u,k.z+(n.z-k.z)*u,k.ease);}
  }
  public static final Key ZERO=new Key(0,0,0,Ease.LINEAR);
  public static final class Book {
    public int version=1;public Map<State,Clip> clips=new EnumMap<>(State.class);
    public Clip edit(State s){return clips.computeIfAbsent(s,k->{var c=new Clip();c.end=k.frames;return c;});}
    public int end(State s){var c=clips.get(s);return c==null?s.frames:c.end;}
    public boolean has(State s){var c=clips.get(s);return c!=null&&!c.tracks.isEmpty();}
    public boolean authored(){return Arrays.stream(State.values()).anyMatch(this::has);}
    public Book copy(){return StudioModel.JSON.fromJson(StudioModel.JSON.toJsonTree(this),Book.class);}
    public void validate()throws IOException{if(version!=1||clips==null||clips.size()>State.values().length)throw new IOException("无法读取第三人称动作版本");int count=0;for(var e:clips.entrySet()){var c=e.getValue();if(e.getKey()==null||c==null||c.end<1||c.end>3600||c.tracks==null)throw new IOException("第三人称片段损坏");for(var t:c.tracks.entrySet()){if(t.getKey()==null||t.getValue()==null||t.getValue().isEmpty())throw new IOException("无效的第三人称轨道");for(var k:t.getValue().entrySet()){if(++count>8192)throw new IOException("第三人称关键帧超过 8192 个");validateKey(t.getKey(),k.getKey(),k.getValue(),c.end);}}}}
  }
  static void validateKey(Track t,int frame,Key k,int end)throws IOException{float limit=t.angle?180:32;if(k==null||frame<0||frame>end||!Float.isFinite(k.x)||!Float.isFinite(k.y)||!Float.isFinite(k.z)||Math.abs(k.x)>limit||Math.abs(k.y)>limit||Math.abs(k.z)>limit||k.ease==null)throw new IOException("关键帧超出片长或范围 ±"+(int)limit+(t.angle?"°":" px"));}
  public static final class Pose {
    final float[][] v=new float[Track.values().length][3];
    public void add(Book b,State s,float f,float w){if(w<=0||!b.has(s))return;var c=b.clips.get(s);for(var t:c.tracks.keySet()){var k=c.sample(t,f);var a=v[t.ordinal()];a[0]+=w*k.x;a[1]+=w*k.y;a[2]+=w*k.z;}}
    /** A temporary clip owns only its authored tracks. All other parts retain their base motion. */
    public void overlay(Book b,State s,float f,float w){
      if(w<=0||!b.has(s))return;
      w=Math.min(1,w);
      var clip=b.clips.get(s);
      for(var track:clip.tracks.keySet()){
        var key=clip.sample(track,f);var a=v[track.ordinal()];
        a[0]+=w*(key.x-a[0]);a[1]+=w*(key.y-a[1]);a[2]+=w*(key.z-a[2]);
      }
    }
    public org.joml.Vector3f value(Track t,boolean mirror){var a=v[t.ordinal()];return new org.joml.Vector3f(a[0]*(mirror&&!t.angle?-1:1),a[1]*(mirror&&t.angle?-1:1),a[2]*(mirror&&t.angle?-1:1));}
  }
}
