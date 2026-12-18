package dev.junran.gunworkshop.studio;

import java.io.IOException;
import java.util.*;
import java.util.function.ToIntFunction;
import static dev.junran.gunworkshop.studio.StudioDisplay.Source;

/** A fill mask uses one stationary UV rectangle. Only its illuminated portion moves. */
public final class DisplayGauge {
  private DisplayGauge(){}
  public enum Direction { RIGHT("向右"), LEFT("向左"), UP("向上"), DOWN("向下"), CW("顺时针"), CCW("逆时针"); public final String label;Direction(String v){label=v;} public boolean radial(){return this==CW||this==CCW;} }
  public enum Blend { LINEAR("渐变"), STEP("分档"); public final String label;Blend(String v){label=v;} }
  public record Stop(int at,String color){}
  /** Printed ticks never move; the cursor is driven by the same reading as the fill. */
  public record Markings(int divisions,boolean scaleColors,String ink,boolean cursor,String cursorColor){}
  public static Markings unmarked(){return new Markings(0,false,"97AEB5",false,"FFF1B9");}
  public record Style(String name,List<String> tags,Source input,boolean automatic,int min,int max,Direction direction,
                      int cells,Blend blend,List<Stop> stops,String empty,boolean number,Markings markings,DisplayScale scale) {
    public Style(String name,List<String> tags,Source input,boolean automatic,int min,int max,Direction direction,int cells,Blend blend,List<Stop> stops,String empty,boolean number,Markings markings){this(name,tags,input,automatic,min,max,direction,cells,blend,stops,empty,number,markings,null);}
    public Style(String name,List<String> tags,Source input,boolean automatic,int min,int max,Direction direction,int cells,Blend blend,List<Stop> stops,String empty,boolean number){this(name,tags,input,automatic,min,max,direction,cells,blend,stops,empty,number,null);}
  }
  public static Style initial(){return new Style("余量指示",List.of("余量"),Source.AMMO,true,0,30,Direction.RIGHT,6,Blend.LINEAR,
      List.of(new Stop(0,"F16756"),new Stop(30,"FFBA54"),new Stop(100,"74E7C0")),"27373E",false);}
  public static final List<Source> INPUTS=List.of(Source.AMMO,Source.RESERVE,Source.FUEL,Source.RELOAD);
  public static boolean auto(Source s){return s==Source.AMMO||s==Source.FUEL||s==Source.RELOAD;}
  public static int upper(Style s,ToIntFunction<Source> read){if(!s.automatic)return s.max;
    return switch(s.input){case AMMO->read.applyAsInt(Source.CAPACITY);case FUEL->dev.junran.gunworkshop.CrematorPack.CAPACITY;case RELOAD->1;default->-1;};}
  public static int percentage(int value,int capacity){return value<0||capacity<=0?-1:(int)Math.floor(net.minecraft.util.Mth.clamp(value/(double)capacity,0,1)*100+1e-9);}
  public static double ratio(Style s,int raw,int upper){int low=s.automatic?0:s.min;return raw<0||upper<=low?-1:net.minecraft.util.Mth.clamp((raw-(double)low)/(upper-(double)low),0,1);}
  public static void check(Style s)throws IOException {
    if(s==null||s.name==null||s.name.isBlank()||s.name.length()>64||s.name.chars().anyMatch(Character::isISOControl)||s.tags==null||s.tags.size()>12||s.tags.stream().anyMatch(t->t==null||t.isBlank()||t.length()>32||t.chars().anyMatch(Character::isISOControl)))throw new IOException("请填写显示名称，并使用有效的中文或原文标签");
    if(!INPUTS.contains(s.input)||s.automatic&&!auto(s.input)||s.min<0||s.max<=s.min||s.max>99999999||s.direction==null||s.blend==null||s.cells<1||s.cells>32)throw new IOException("固定量程上限须大于下限，格数须在 1–32 之间");
    if(s.stops==null||s.stops.size()<2||s.stops.size()>8)throw new IOException("色带需要 2–8 个色标");
    if(s.markings!=null){var k=s.markings;if(k.divisions<0||k.divisions>32)throw new IOException("刻度等分数须为 0–32，0 表示隐藏");argb(k.ink);argb(k.cursorColor);}
    if(s.scale!=null)s.scale.check();
    int prev=-1;for(var p:s.stops){if(p==null||p.at<=prev||p.at>100)throw new IOException("色标位置须按 0–100% 递增且不重复");argb(p.color);prev=p.at;}
    if(s.stops.get(0).at!=0||prev!=100)throw new IOException("须保留 0% 和 100% 两端的色标");argb(s.empty);
  }
  public static int argb(String s)throws IOException {if(s==null||!s.matches("[A-Fa-f0-9]{6}([A-Fa-f0-9]{2})?"))throw new IOException("颜色填 RRGGBB，可在末尾加两位透明度");
    return Integer.parseInt(s.substring(0,6),16)|(s.length()==6?255:Integer.parseInt(s.substring(6),16))<<24;}
  public static final class Palette {
    final int[] pos,col;public final int empty,ink,cursor;final Blend blend;
    public Palette(Style s)throws IOException{check(s);ink=s.markings==null?0:argb(s.markings.ink);cursor=s.markings==null?0:argb(s.markings.cursorColor);blend=s.blend;empty=argb(s.empty);pos=new int[s.stops.size()];col=new int[pos.length];
      for(int i=0;i<pos.length;i++){var k=s.stops.get(i);pos[i]=k.at;col[i]=argb(k.color);}}
    public int at(double amount){double t=net.minecraft.util.Mth.clamp(amount,0,1)*100;int k=0;while(k+1<pos.length&&pos[k+1]<=t+1e-9)k++;
      if(k+1==pos.length||blend==Blend.STEP)return col[k];double f=(t-pos[k])/(pos[k+1]-pos[k]);int c=0;
      for(int sh=0;sh<=24;sh+=8){int a=col[k]>>>sh&255,b=col[k+1]>>>sh&255;c|=(int)Math.round(a+(b-a)*f)<<sh;}return c;}
  }
  public interface Rect {void draw(float l,float t,float r,float b,int argb);}
  /** Space reserved for the digits, in surface units. Keep the numerals inside the arc. */
  public static float digitHeight(Style s,float width,float height,float glyphAspect,int digits){
    if(s.direction.radial()){float diameter=Math.min(width,height);return Math.min(.37f*diameter,.49f*diameter/(glyphAspect*digits));}
    return Math.min(.62f*height,.59f*width/(glyphAspect*digits));
  }
  public interface Quad {void draw(float ax,float ay,float bx,float by,float cx,float cy,float dx,float dy,int argb);}
  public static void indicators(Style s,Palette p,double ratio,Quad out){
    var k=s.markings;if(k==null||!Double.isFinite(ratio)||ratio<0)return;
    if(k.divisions>0)for(int i=0;i<=k.divisions;i++){double u=i/(double)k.divisions;int c=k.scaleColors?p.at(u):p.ink;if(c>>>24!=0)indicator(s.direction,DisplayScale.position(s.scale,u),false,i==0||i==k.divisions||i*2==k.divisions,c,out);}
    if(k.cursor&&p.cursor>>>24!=0)indicator(s.direction,DisplayScale.position(s.scale,Math.min(1,ratio)),true,true,p.cursor,out);
  }
  static void indicator(Direction dir,double u,boolean pointer,boolean major,int color,Quad out){
    if(dir.radial()){
      double a=Math.toRadians(135+270*(dir==Direction.CCW?1-u:u)),x=Math.cos(a),y=Math.sin(a),lo=pointer?.237:major?.396:.426,hi=pointer?.475:.483,wa=pointer?.032:.007,wb=pointer?.004:.007;
      out.draw((float)(.5+lo*x-wa*y),(float)(.5+lo*y+wa*x),(float)(.5+hi*x-wb*y),(float)(.5+hi*y+wb*x),
               (float)(.5+hi*x+wb*y),(float)(.5+hi*y-wb*x),(float)(.5+lo*x+wa*y),(float)(.5+lo*y-wa*x),color);
    }else{
      boolean vert=dir==Direction.UP||dir==Direction.DOWN;if(dir==Direction.LEFT||dir==Direction.UP)u=1-u;
      double w=pointer?.026:.005,at=net.minecraft.util.Mth.clamp(u,w,1-w),lo=pointer?.71:.04,hi=pointer?.97:major?.26:.17,w0=pointer?.002:w;
      float a=(float)(at-w0),b=(float)(at+w0),c=(float)(at+w),d=(float)(at-w),f=(float)lo,t=(float)hi;
      if(vert)out.draw(f,a,f,b,t,c,t,d,color);else out.draw(a,f,d,t,c,t,b,f,color);
    }
  }
  public static void mesh(Style s,Palette palette,double ratio,Quad out){
    if(!s.direction.radial()){layout(s,palette,ratio,(l,t,r,b,c)->out.draw(l,t,l,b,r,b,r,t,c));return;}
    if(!Double.isFinite(ratio)||ratio<0)return;
    double f=Math.min(1,ratio);int n=s.cells,lit=palette.at(f);
    if(n==1){arc(s.direction,0,f,lit,out);arc(s.direction,f,1,palette.empty,out);}
    else for(int i=0;i<n;i++){double gap=.055/n;arc(s.direction,i/(double)n+gap,(i+1d)/n-gap,i<(int)Math.floor(f*n+1e-8)?lit:palette.empty,out);}
  }
  // A 270-degree instrument with a bottom opening. Both directions wind the same way for face culling.
  static void arc(Direction d,double start,double end,int color,Quad out){
    if(end<=start||color>>>24==0)return;
    if(d==Direction.CCW){double old=start;start=1-end;end=1-old;}
    int steps=Math.max(1,(int)Math.ceil((end-start)*60));
    double a=Math.toRadians(135+270*start),x=Math.cos(a),y=Math.sin(a);
    for(int i=1;i<=steps;i++){double b=Math.toRadians(135+270*(start+(end-start)*i/steps)),u=Math.cos(b),v=Math.sin(b);
      out.draw((float)(.5+.485*x),(float)(.5+.485*y),(float)(.5+.32*x),(float)(.5+.32*y),
               (float)(.5+.32*u),(float)(.5+.32*v),(float)(.5+.485*u),(float)(.5+.485*v),color);x=u;y=v;}
  }
  public static void layout(Style s,Palette palette,double ratio,Rect out){if(!Double.isFinite(ratio)||ratio<0)return;
    double f=Math.min(1,ratio);int lit=palette.at(f),n=s.cells;
    if(n==1){span(s.direction,0,f,lit,out);span(s.direction,f,1,palette.empty,out);return;}
    int on=(int)Math.floor(f*n+1e-8);for(int i=0;i<n;i++){double gap=.07/n;span(s.direction,i/(double)n+(i==0?0:gap),(i+1d)/n-(i==n-1?0:gap),i<on?lit:palette.empty,out);}}
  static void span(Direction d,double aa,double bb,int c,Rect out){if(bb<=aa||c>>>24==0)return;float a=(float)aa,b=(float)bb;
    switch(d){case RIGHT->out.draw(a,0,b,1,c);case LEFT->out.draw(1-b,0,1-a,1,c);case DOWN->out.draw(0,a,1,b,c);case UP->out.draw(0,1-b,1,1-a,c);default->throw new IllegalStateException("弧形表盘需要使用扇形轨道");}}
}
