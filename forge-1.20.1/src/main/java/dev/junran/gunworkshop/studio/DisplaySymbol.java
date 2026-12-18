package dev.junran.gunworkshop.studio;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.function.ToIntFunction;
import dev.junran.gunworkshop.studio.StudioDisplay.Source;

/** A second instrument channel, drawn in coordinates relative to the complete selected window. */
public final class DisplaySymbol {
  private DisplaySymbol() {}
  public enum Curve { LINEAR("线性"), SMOOTH("缓入缓出"), SWITCH("半程切换"); public final String label;Curve(String s){label=s;} }
  public record MapSpec(String name, boolean followGauge, Source input, int min, int max,
      int lowSize, int highSize, int x, int y, String lowColor, String highColor, Curve curve, Anchor end) {
    public MapSpec(String name,boolean followGauge,Source input,int min,int max,int lowSize,int highSize,int x,int y,String lowColor,String highColor,Curve curve){this(name,followGauge,input,min,max,lowSize,highSize,x,y,lowColor,highColor,curve,null);}
  }
  public record Anchor(int x,int y){}
  public static MapSpec warning(){return new MapSpec("余量警示",true,Source.AMMO_PERCENT,0,100,28,12,50,95,"FF9D54FF","9FD5C399",Curve.LINEAR);}
  public static void check(MapSpec s)throws IOException{
    if(s==null||s.name==null||s.name.isBlank()||s.name.length()>48||s.name.chars().anyMatch(Character::isISOControl)||s.input==null||s.curve==null)throw new IOException("请填写图标名称并选择数据和过渡方式");
    if(s.min<0||s.max<=s.min||s.max>99999999||!s.followGauge&&((s.input==Source.RELOAD&&s.max>1)||((s.input==Source.AMMO_PERCENT||s.input==Source.FUEL_PERCENT)&&s.max>100)))throw new IOException("请检查图标输入范围；换弹为 0–1，百分比为 0–100");
    for(int v:new int[]{s.lowSize,s.highSize,s.x,s.y})if(v<0||v>100)throw new IOException("图标大小和位置都须在 0–100% 之间");
    if(s.end!=null&&(s.end.x<0||s.end.x>100||s.end.y<0||s.end.y>100))throw new IOException("终点位置须在 0–100% 之间");
    DisplayGauge.argb(s.lowColor);DisplayGauge.argb(s.highColor);
  }
  public static double ratio(MapSpec s,double gauge,ToIntFunction<Source> read){if(s.followGauge)return gauge;int v=read.applyAsInt(s.input);return v<0?-1:net.minecraft.util.Mth.clamp((v-(double)s.min)/(s.max-(double)s.min),0,1);}
  public record Box(float left,float top,float width,float height,int color){}
  public static final class Ink {
    final MapSpec s;final int low,high;
    public Ink(MapSpec s)throws IOException{check(s);this.s=s;low=DisplayGauge.argb(s.lowColor);high=DisplayGauge.argb(s.highColor);}
    public Box layout(double ratio,float w,float h,float aspect){if(!Double.isFinite(ratio)||ratio<0||!(w>0&&h>0&&aspect>0))return null;
      double f=Math.min(1,ratio);f=switch(s.curve){case LINEAR->f;case SMOOTH->f*f*(3-2*f);case SWITCH->f<.5?0:1;};
      int col=0;for(int shift=0;shift<=24;shift+=8){int a=low>>>shift&255,b=high>>>shift&255;col|=(int)Math.round(a+(b-a)*f)<<shift;}
      float edge=(float)(Math.min(w,h)*(s.lowSize+(s.highSize-s.lowSize)*f)/100);if(edge<=0||col>>>24==0)return null;
      float rw=edge*Math.min(1,aspect)/w,rh=edge*Math.min(1,1/aspect)/h;float x=s.end==null?s.x:(float)(s.x+(s.end.x-s.x)*f),y=s.end==null?s.y:(float)(s.y+(s.end.y-s.y)*f);return new Box((1-rw)*x/100,(1-rh)*y/100,rw,rh,col);
    }
  }
  /** Editable single-color warning stencil. PNG import can supply any artwork with alpha. */
  public static BufferedImage stamp(){var im=new BufferedImage(25,21,BufferedImage.TYPE_INT_ARGB);
    for(int y=1;y<20;y++)for(int x=0;x<25;x++){double edge=y*.56,dx=Math.abs(x-12);if(dx<=edge&&(edge-dx<1.65||y>=18||dx<=1&&(y>=8&&y<=12||y==15)))im.setRGB(x,y,-1);}return im;}
}
