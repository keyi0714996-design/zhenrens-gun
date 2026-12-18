package dev.junran.gunworkshop.studio;

import java.io.*;
import java.util.*;
import java.util.function.ToIntFunction;
import dev.junran.gunworkshop.studio.StudioDisplay.Source;
import dev.junran.gunworkshop.studio.DisplaySymbol.MapSpec;

/** Bottom-to-top decals, with an explicit insertion point for the original digits. */
public final class DisplayLayers {
  private DisplayLayers() {}
  public static final int LIMIT=12;
  public record Gate(Source input,int min,int max) {
    public void check() throws IOException {StudioDisplay.bounds("可见区间",input,min,max);}
    public boolean allows(ToIntFunction<Source> read){int n=read.applyAsInt(input);return n>=0&&n>=min&&n<=max;}
  }
  public record Draft(MapSpec map,String png,Gate gate,boolean hidden,DisplayLettering text) {
    public Draft(MapSpec map,String png,Gate gate,boolean hidden){this(map,png,gate,hidden,null);}
    public String name(){return text==null?map.name():text.name();}
    public Draft visible(boolean hide){return new Draft(map,png,gate,hide,text);}
    public Draft copy(){String n=name().substring(0,Math.min(43,name().length()))+" 副本";return text==null?new Draft(named(map,n),png,gate,hidden):new Draft(null,null,gate,hidden,text.named(n));}
  }
  public record Sprite(MapSpec map,String texture,float aspect,Gate gate,boolean hidden,DisplayLettering text) {
    public Sprite(MapSpec map,String texture,float aspect,Gate gate,boolean hidden){this(map,texture,aspect,gate,hidden,null);}
  }
  public record Stack<T>(List<T> layers,int belowDigits) {
    public Stack {layers=List.copyOf(layers);if(layers.size()>LIMIT||belowDigits<0||belowDigits>layers.size())throw new IllegalArgumentException("图层列表或数字位置无效");}
  }
  public static boolean shown(boolean hidden,Gate gate,ToIntFunction<Source> read){return !hidden&&(gate==null||gate.allows(read));}
  public static Stack<Draft> open(StudioDisplay.Spec s){if(s.symbolStack!=null)return s.symbolStack;return s.symbol==null?new Stack<>(List.of(),0):new Stack<>(List.of(new Draft(s.symbol,s.symbolPng,null,false)),1);}
  public static void check(Stack<Draft> stack)throws IOException{for(var row:stack.layers){if(row.gate!=null)row.gate.check();if(row.text!=null){if(row.map!=null||row.png!=null)throw new IOException("文字层不能同时含有图标");row.text.check();}else{if(row.map==null)throw new IOException("图层缺少内容");DisplaySymbol.check(row.map);StudioDisplay.picture(row.png);}}}
  public static MapSpec named(MapSpec s,String name){return new MapSpec(name,s.followGauge(),s.input(),s.min(),s.max(),s.lowSize(),s.highSize(),s.x(),s.y(),s.lowColor(),s.highColor(),s.curve(),s.end());}
  public static Stack<Sprite> publish(Stack<Draft> stack,String ns,Map<String,byte[]> files)throws IOException{
    if(stack==null)return null;var out=new ArrayList<Sprite>();for(var row:stack.layers){if(row.text!=null){out.add(new Sprite(null,null,0,row.gate,row.hidden,row.text));continue;}var im=StudioDisplay.picture(row.png);byte[] bytes=StudioDisplay.encode(im);String path="textures/workshop/readouts/"+StudioAreas.hash(bytes).substring(0,32)+".png";files.putIfAbsent("assets/"+ns+"/"+path,bytes);out.add(new Sprite(row.map,ns+":"+path,im.getWidth()/(float)im.getHeight(),row.gate,row.hidden));}return new Stack<>(out,stack.belowDigits);
  }
}
