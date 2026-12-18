package dev.junran.gunworkshop.studio;

import com.google.gson.*;
import java.io.IOException;
import java.util.*;

/** Numeric Blockbench handle intervals. Only the selected linear samples leave the authoring workspace. */
public final class CurveBake {
  private CurveBake(){}
  public static final List<Integer> RATES=List.of(15,30,60,120);
  public static final int DEFAULT=30;
  private static final int RES=200, LIMIT=65536;
  private static double cubic(double a,double b,double c,double d,double t){
    double u=1-t;return u*u*u*a+3*u*u*t*b+3*u*t*t*c+t*t*t*d;
  }
  public record Span(String part,String channel,double start,double end,double[] from,double[] to,double[] rt,double[] rv,double[] lt,double[] lv){
    public String label(){return part+" · "+switch(channel){case "position"->"位移";case "rotation"->"旋转";default->"缩放";};}
    public String unit(){return switch(channel){case "position"->"模型单位";case "rotation"->"°";default->"倍";};}
    int steps(int rate){return Math.max(1,(int)Math.ceil((end-start)*rate-1e-10));}
    double timeAt(int i,int n){return i==n?end:start+(end-start)*i/n;}
    double x(int axis,int i){return cubic(start,start+net.minecraft.util.Mth.clamp(rt[axis],0d,end-start),end+net.minecraft.util.Mth.clamp(lt[axis],start-end,0d),end,i/(double)RES);}
    double y(int axis,int i){return cubic(from[axis],from[axis]+rv[axis],to[axis]+lv[axis],to[axis],i/(double)RES);}
    public double source(int axis,double time){
      if(time<=start)return from[axis];if(time>=end)return to[axis];
      // Blockbench samples the time/value cubic in parameter space and takes the two closest
      // time coordinates (not necessarily a bracketing pair). Monotone X allows a local lookup.
      int lo=0,hi=RES;while(lo<hi){int mid=(lo+hi)>>>1;if(x(axis,mid)<time)lo=mid+1;else hi=mid;}
      int a=-1,b=-1;double best=Double.POSITIVE_INFINITY,next=best;
      for(int i=Math.max(0,lo-2);i<=Math.min(RES,lo+1);i++){
        double diff=Math.abs(x(axis,i)-time);
        if(diff<best){b=a;next=best;a=i;best=diff;}else if(diff<next){b=i;next=diff;}
      }
      double ax=x(axis,a),bx=x(axis,b),ay=y(axis,a);
      return bx==ax?ay:ay+(y(axis,b)-ay)*net.minecraft.util.Mth.clamp((time-ax)/(bx-ax),0d,1d);
    }
    public double baked(int axis,int rate,double time){
      int n=steps(rate);double at=net.minecraft.util.Mth.clamp((time-start)/(end-start)*n,0d,n);
      int i=Math.min((int)at,n-1);double a=source(axis,timeAt(i,n)),b=source(axis,timeAt(i+1,n));
      return a+(b-a)*(at-i);
    }
    public Error error(int axis,int rate){
      int n=steps(rate);double worst=0,when=start;
      for(int i=0;i<n;i++){
        double a=timeAt(i,n),b=timeAt(i+1,n),v=source(axis,a),w=source(axis,b);
        for(int j=1;j<8;j++){double f=j/8d,t=a+(b-a)*f,d=Math.abs(source(axis,t)-(v+(w-v)*f));if(d>worst){worst=d;when=t;}}
      }return new Error(worst,when);
    }
  }
  public record Error(double difference,double time){}
  static JsonObject bake(JsonObject raw,List<Span> spans,int rate,int sourceKeys)throws IOException{
    if(!RATES.contains(rate))throw new IOException("请选择 15、30、60 或 120 次/秒");
    var out=raw.deepCopy();var bones=out.getAsJsonObject("bones");int count=sourceKeys;
    Set<JsonObject> touched=Collections.newSetFromMap(new IdentityHashMap<>());
    for(var s:spans){
      int n=s.steps(rate);count+=n-1;if(count>LIMIT)throw new IOException("生成键超过 65536 个，请降低取样密度或在副本中拆段");
      var track=bones.getAsJsonObject(s.part).getAsJsonObject(s.channel);touched.add(track);
      float previous=(float)s.start;
      for(int i=1;i<n;i++){
        double t=s.timeAt(i,n);if((float)t<=previous||(float)t>=(float)s.end)throw new IOException("关键时间过于接近，播放器无法区分");
        var value=new JsonArray();for(int a=0;a<3;a++)value.add(s.source(a,t));track.add(Double.toString(t),value);previous=(float)t;
      }
    }
    for(var t:touched){
      var sorted=new TreeMap<Double,Map.Entry<String,JsonElement>>();for(var e:t.entrySet())sorted.put(Double.valueOf(e.getKey()),Map.entry(e.getKey(),e.getValue()));
      t.keySet().clear();for(var e:sorted.values())t.add(e.getKey(),e.getValue());
    }
    return out;
  }
}
